// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// The download queue: parallel slots, pause/resume, Pause all, reorder, per-job log, persistence.
// A port of the desktop app's electron/queue.ts.
package io.github.iliank.ytdlpgui.engine

import io.github.iliank.ytdlpgui.core.ArchivedItem
import io.github.iliank.ytdlpgui.core.DownloadSpec
import io.github.iliank.ytdlpgui.core.FieldState
import io.github.iliank.ytdlpgui.core.PersistedQueueJob
import io.github.iliank.ytdlpgui.core.ProgressUpdate
import io.github.iliank.ytdlpgui.core.QueueJob
import io.github.iliank.ytdlpgui.core.Status
import io.github.iliank.ytdlpgui.core.buildDownloadCommand
import io.github.iliank.ytdlpgui.core.dirOf
import io.github.iliank.ytdlpgui.core.parseProgressLine
import io.github.iliank.ytdlpgui.core.titleFromPath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

// Stage labels that double as markers so resumeAll() only undoes pauseAll()'s own pause.
const val PAUSED_BY_ALL_STAGE = "paused with Pause all"
const val HELD_BY_PAUSE_ALL_STAGE = "queued — waiting for Resume all"
private const val MAX_LOG_LINES = 500
private const val PERSIST_DEBOUNCE_MS = 800L
private const val PERSIST_MAX_WAIT_MS = 5_000L

private data class ItemError(val message: String, val isCookies: Boolean)

private fun summarizeErrors(errors: List<ItemError>): String =
    if (errors.size == 1) errors[0].message else "${errors.size} errors — first: ${errors[0].message} (the log has the rest)"

class QueueManager(
    private val scope: CoroutineScope,
    private val getAccess: () -> FieldState,
    private val getMaxSlots: () -> Int,
    /** A job finished (or failed after some playlist items made it); [dirs] are the folders it wrote to. */
    private val onFinished: (job: QueueJob, spec: DownloadSpec, dirs: Set<String>) -> Unit,
    private val persistQueue: (List<PersistedQueueJob>) -> Unit,
) {
    private val lock = Any()
    private var list: MutableList<QueueJob> = mutableListOf()
    private val _jobs = MutableStateFlow<List<QueueJob>>(emptyList())
    val jobs: StateFlow<List<QueueJob>> = _jobs.asStateFlow()

    private val specs = HashMap<String, DownloadSpec>()
    /** The yt-dlp process id each running job owns; only that process may update the job. */
    private val procs = HashMap<String, String>()
    private val attempts = HashMap<String, Int>()
    private val itemErrors = HashMap<String, MutableList<ItemError>>()
    private val itemLabels = HashMap<String, String>()
    private val resumedDuringPause = HashSet<String>()
    private val logs = HashMap<String, ArrayDeque<String>>()
    private val dirs = HashMap<String, MutableSet<String>>()

    private val _globalPause = MutableStateFlow(false)
    val globalPause: StateFlow<Boolean> = _globalPause.asStateFlow()

    private var persistJob: Job? = null
    private var persistDueAt: Long? = null

    fun specFor(id: String): DownloadSpec? = synchronized(lock) { specs[id] }

    fun logFor(id: String): List<String> = synchronized(lock) { logs[id]?.toList() ?: emptyList() }

    private fun emitUpdate() {
        _jobs.value = list.toList()
        schedulePersist()
    }

    private fun schedulePersist() {
        val now = System.currentTimeMillis()
        if (persistDueAt == null) persistDueAt = now + PERSIST_MAX_WAIT_MS
        persistJob?.cancel()
        val wait = maxOf(0L, minOf(PERSIST_DEBOUNCE_MS, persistDueAt!! - now))
        persistJob = scope.launch(Dispatchers.IO) {
            delay(wait)
            synchronized(lock) { persistDueAt = null }
            persistNow()
        }
    }

    /** Every non-`done` job with its spec; `run` is saved as `wait` with progress zeroed. */
    fun persistNow() {
        val entries = synchronized(lock) {
            list.filter { it.status != Status.DONE }.mapNotNull { job ->
                val spec = specs[job.id] ?: return@mapNotNull null
                val withLog = job.copy(rawLog = logs[job.id]?.toList() ?: emptyList())
                val restorable = if (withLog.status == Status.RUN) {
                    withLog.copy(status = Status.WAIT, stage = "queued", pct = 0.0, speedMBs = 0.0, etaSeconds = 0)
                } else withLog
                PersistedQueueJob(restorable, spec)
            }
        }
        persistQueue(entries)
    }

    /** Restores the saved queue at startup. Pause all doesn't survive a restart, so jobs it held come back paused. */
    fun restore(entries: List<PersistedQueueJob>) = synchronized(lock) {
        for (entry in entries) {
            var job = entry.job
            if (job.status == Status.RUN) job = job.copy(status = Status.WAIT, stage = "queued", pct = 0.0, speedMBs = 0.0, etaSeconds = 0)
            if (job.status == Status.WAIT && job.stage == HELD_BY_PAUSE_ALL_STAGE) job = job.copy(status = Status.PAUSED, stage = PAUSED_BY_ALL_STAGE)
            logs[job.id] = ArrayDeque(job.rawLog)
            list.add(job.copy(rawLog = emptyList()))
            specs[job.id] = entry.spec
        }
        if (entries.isNotEmpty()) emitUpdate()
        pump()
    }

    /** On the way out: stops every download and saves at once. */
    fun shutdown() {
        val ids = synchronized(lock) { procs.keys.toList() }
        ids.forEach { stopProc(it) }
        persistNow()
    }

    private val running get() = list.count { it.status == Status.RUN }

    /** `deferred` creates the job already paused (batch import's "start later"). */
    fun enqueue(spec: DownloadSpec, title: String, icon: String, presetLabel: String, dest: String, deferredStage: String? = null): QueueJob =
        synchronized(lock) {
            val job = QueueJob(
                id = UUID.randomUUID().toString(), url = spec.url, title = title, icon = icon,
                status = if (deferredStage != null) Status.PAUSED else Status.WAIT,
                dest = dest,
                stage = deferredStage ?: if (_globalPause.value) HELD_BY_PAUSE_ALL_STAGE else "queued",
                presetLabel = presetLabel, createdAt = System.currentTimeMillis(), videoId = spec.videoId,
            )
            list.add(job)
            specs[job.id] = spec
            emitUpdate()
            pump()
            job
        }

    /** Called when the slot count in Settings changes. */
    fun refreshSlots() = synchronized(lock) { pump() }

    /** Fills free slots. Must hold the lock. */
    private fun pump() {
        val maxSlots = getMaxSlots().coerceAtLeast(1)
        while (running < maxSlots) {
            val next = list.firstOrNull { it.status == Status.WAIT && (!_globalPause.value || it.id in resumedDuringPause) } ?: break
            start(next.id)
        }
    }

    private fun replace(id: String, fn: (QueueJob) -> QueueJob): QueueJob? {
        val i = list.indexOfFirst { it.id == id }
        if (i < 0) return null
        val next = fn(list[i])
        list[i] = next
        return next
    }

    private fun job(id: String) = list.firstOrNull { it.id == id }

    private fun isCurrent(id: String, attempt: Int): Boolean =
        attempts[id] == attempt && job(id)?.status == Status.RUN

    private fun start(id: String) {
        val attempt = (attempts[id] ?: 0) + 1
        attempts[id] = attempt
        resumedDuringPause.remove(id)
        itemErrors.remove(id)
        itemLabels.remove(id)
        replace(id) { it.copy(status = Status.RUN, stage = "starting", error = null, errorIsCookies = null) }
        emitUpdate()
        val spec = specs[id] ?: return
        val pid = "$id#$attempt"
        procs[id] = pid
        dirs.getOrPut(id) { mutableSetOf() }
        scope.launch(Dispatchers.IO) {
            val built = buildDownloadCommand(spec, getAccess())
            synchronized(lock) {
                appendLog(id, "[yt-dlp-gui] " + built.argv.joinToString(" "))
                if (!isCurrent(id, attempt) || procs[id] != pid) return@launch
            }
            val result = Engine.run(built.argv, pid) { line ->
                synchronized(lock) {
                    if (procs[id] != pid) {
                        // Paused or removed in the instant before yt-dlp started: stop it now.
                        scope.launch(Dispatchers.IO) { Engine.cancel(pid) }
                        return@synchronized
                    }
                    appendLog(id, line)
                    parseProgressLine(line)?.let { applyUpdate(id, it) }
                }
            }
            finish(id, pid, result)
        }
    }

    private fun appendLog(id: String, line: String) {
        if (line.isBlank()) return
        val log = logs.getOrPut(id) { ArrayDeque() }
        log.addLast(line)
        while (log.size > MAX_LOG_LINES) log.removeFirst()
    }

    private fun applyUpdate(id: String, u: ProgressUpdate) {
        if (u.itemIndex != null && u.itemCount != null) itemLabels[id] = "item ${u.itemIndex} of ${u.itemCount}"
        // A playlist job keeps "item N of M" in front of every later stage.
        val item = itemLabels[id]
        var archived: ArchivedItem? = null
        val updated = replace(id) { j0 ->
            var j = j0
            u.pct?.let { j = j.copy(pct = it) }
            u.speedMBs?.let { j = j.copy(speedMBs = it) }
            u.etaSeconds?.let { j = j.copy(etaSeconds = it) }
            u.stage?.let { s -> j = j.copy(stage = if (item != null && s != item) "$item · $s" else s) }
            u.fragments?.let { j = j.copy(fragments = it) }
            u.destination?.let { d ->
                j = j.copy(dest = dirOf(d), title = titleFromPath(d))
                dirs.getOrPut(id) { mutableSetOf() }.add(dirOf(d))
            }
            u.error?.let { e ->
                // Recorded only: yt-dlp moves on to the next item, and finish() decides the outcome.
                val entry = ItemError(if (item != null) "$item: $e" else e, u.isCookiesError)
                itemErrors.getOrPut(id) { mutableListOf() }.add(entry)
                j = j.copy(stage = entry.message)
            }
            u.archived?.let { (_, vid) ->
                // title/dest belong to this item: its "Destination:" line always precedes "Adding to archive".
                archived = ArchivedItem(vid, j.title, j.dest)
                j = j.copy(archivedItems = j.archivedItems + archived!!)
            }
            j
        }
        if (updated != null) emitUpdate()
    }

    private fun finish(id: String, pid: String, result: RunResult) {
        synchronized(lock) {
            if (procs[id] != pid) {
                pump()
                return
            }
            procs.remove(id)
            val job = job(id)
            if (job?.status == Status.RUN) {
                val spec = specs[id]
                val errors = itemErrors[id] ?: emptyList()
                val jobDirs = (dirs[id] ?: mutableSetOf()).toMutableSet().apply { add(job.dest) }
                if (result is RunResult.Ok) {
                    val done = replace(id) { it.copy(status = Status.DONE, pct = 100.0, stage = "in your library") }!!
                    if (spec != null) onFinished(done.copy(rawLog = emptyList()), spec, jobDirs)
                } else {
                    val message = when {
                        errors.isNotEmpty() -> summarizeErrors(errors)
                        result is RunResult.Failed -> result.message
                        else -> "yt-dlp was stopped before it finished"
                    }
                    val failed = replace(id) {
                        it.copy(status = Status.ERR, error = message, errorIsCookies = errors.any { e -> e.isCookies })
                    }!!
                    // Items that made it are in archive.txt, so record them now; cleared so a retry doesn't repeat them.
                    if (spec != null && failed.archivedItems.isNotEmpty()) {
                        onFinished(failed, spec, jobDirs)
                        replace(id) { it.copy(archivedItems = emptyList()) }
                    }
                }
            }
            if (job != null) emitUpdate()
            pump()
        }
    }

    /** Stops the job's process, if it has one, along with what it started (its ffmpeg step included). */
    private fun stopProc(id: String) {
        val pid = synchronized(lock) { procs.remove(id) } ?: return
        scope.launch(Dispatchers.IO) { Engine.cancel(pid) }
    }

    private fun forget(id: String) {
        specs.remove(id)
        attempts.remove(id)
        itemErrors.remove(id)
        itemLabels.remove(id)
        resumedDuringPause.remove(id)
        logs.remove(id)
        dirs.remove(id)
    }

    /** The single control each queue row's play/pause/retry button drives. */
    fun togglePrimary(id: String) = synchronized(lock) {
        val job = job(id) ?: return@synchronized
        when {
            job.status == Status.RUN -> {
                replace(id) { it.copy(status = Status.PAUSED, stage = "paused") }
                stopProc(id)
                emitUpdate()
                pump()
            }
            job.status == Status.WAIT && _globalPause.value && id !in resumedDuringPause -> {
                // Held back by Pause all: start just this one.
                replace(id) { it.copy(stage = "queued") }
                resumedDuringPause.add(id)
                emitUpdate()
                pump()
            }
            job.status == Status.WAIT -> {
                replace(id) { it.copy(status = Status.PAUSED, stage = "paused") }
                resumedDuringPause.remove(id)
                emitUpdate()
            }
            job.status == Status.PAUSED || job.status == Status.ERR -> {
                stopProc(id)
                replace(id) { it.copy(status = Status.WAIT, stage = "queued", error = null) }
                if (_globalPause.value) resumedDuringPause.add(id)
                emitUpdate()
                pump()
            }
        }
    }

    /** Moves a job in the list; pump() starts the first `wait` job, so order sets what runs next. */
    fun reorderJob(id: String, toIndex: Int) = synchronized(lock) {
        val from = list.indexOfFirst { it.id == id }
        if (from == -1 || toIndex < 0 || toIndex >= list.size || from == toIndex) return@synchronized
        val job = list.removeAt(from)
        list.add(toIndex, job)
        emitUpdate()
        pump()
    }

    fun removeJob(id: String) = synchronized(lock) {
        stopProc(id)
        list.removeAll { it.id == id }
        forget(id)
        emitUpdate()
        pump()
    }

    fun clearFinished() = synchronized(lock) {
        list.filter { it.status == Status.DONE }.forEach { forget(it.id) }
        list.removeAll { it.status == Status.DONE }
        emitUpdate()
    }

    fun pauseAll() = synchronized(lock) {
        _globalPause.value = true
        resumedDuringPause.clear()
        for (j in list.toList()) {
            if (j.status == Status.RUN) {
                replace(j.id) { it.copy(status = Status.PAUSED, stage = PAUSED_BY_ALL_STAGE) }
                stopProc(j.id)
            } else if (j.status == Status.WAIT) {
                replace(j.id) { it.copy(stage = HELD_BY_PAUSE_ALL_STAGE) }
            }
        }
        emitUpdate()
    }

    /** Undoes pauseAll() only: jobs paused one by one, or created paused by "start later", stay paused. */
    fun resumeAll() = synchronized(lock) {
        _globalPause.value = false
        resumedDuringPause.clear()
        for (j in list.toList()) {
            if (j.status == Status.PAUSED && j.stage == PAUSED_BY_ALL_STAGE) {
                replace(j.id) { it.copy(status = Status.WAIT, stage = "queued") }
            } else if (j.status == Status.WAIT && j.stage == HELD_BY_PAUSE_ALL_STAGE) {
                replace(j.id) { it.copy(stage = "queued") }
            }
        }
        emitUpdate()
        pump()
    }

    /** Resumes every paused job whose stage is exactly [stage] (overnight and "start later" jobs). */
    fun resumeWithStage(stage: String) = synchronized(lock) {
        if (_globalPause.value) return@synchronized
        list.filter { it.status == Status.PAUSED && it.stage == stage }.forEach { j ->
            replace(j.id) { it.copy(status = Status.WAIT, stage = "queued") }
        }
        emitUpdate()
        pump()
    }

    fun snapshot(): List<QueueJob> = synchronized(lock) { list.toList() }
}
