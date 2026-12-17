// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// App-wide state and actions that outlive any screen: data store, queue, watched playlists, batch import,
// the overnight window and the archive. The desktop app's electron/ipc.ts, without the IPC.
package io.github.iliank.ytdlpgui

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import io.github.iliank.ytdlpgui.core.AppData
import io.github.iliank.ytdlpgui.core.AppSettings
import io.github.iliank.ytdlpgui.core.ArchiveEntry
import io.github.iliank.ytdlpgui.core.Backup
import io.github.iliank.ytdlpgui.core.DownloadSpec
import io.github.iliank.ytdlpgui.core.LibraryRule
import io.github.iliank.ytdlpgui.core.PlaylistOptions
import io.github.iliank.ytdlpgui.core.Preset
import io.github.iliank.ytdlpgui.core.QueueJob
import io.github.iliank.ytdlpgui.core.Status
import io.github.iliank.ytdlpgui.core.WatchedPlaylist
import io.github.iliank.ytdlpgui.core.archiveMetaFromJob
import io.github.iliank.ytdlpgui.core.destFolder
import io.github.iliank.ytdlpgui.core.historyEntryFromJob
import io.github.iliank.ytdlpgui.core.isHttpUrl
import io.github.iliank.ytdlpgui.core.isPlaylistUrl
import io.github.iliank.ytdlpgui.data.AppJson
import io.github.iliank.ytdlpgui.data.Archive
import io.github.iliank.ytdlpgui.data.Store
import io.github.iliank.ytdlpgui.engine.DownloadService
import io.github.iliank.ytdlpgui.engine.Engine
import io.github.iliank.ytdlpgui.engine.QueueManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.UUID

/** The stage a batch import's "Overnight (00:00–07:00)" job waits with; the overnight check starts exactly these. */
const val OVERNIGHT_STAGE = "waiting — overnight window"
const val LATER_STAGE = "waiting — you'll start it"
const val START_NOW = "Right away"
const val START_LATER = "Paused — I'll start it"
const val START_OVERNIGHT = "Overnight (00:00–07:00)"
val START_MODES = listOf(START_NOW, START_LATER, START_OVERNIGHT)

// A watched playlist is re-checked on launch at most this often.
private const val WATCH_RECHECK_INTERVAL_MS = 60 * 60 * 1000L

fun inOvernightWindow(now: Calendar = Calendar.getInstance()): Boolean = now.get(Calendar.HOUR_OF_DAY) < 7

class Core(private val app: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val defaultRoot: String = File(Environment.getExternalStorageDirectory(), "yt-dlp-gui").absolutePath
    val store = Store(File(app.filesDir, "data.json"), defaultRoot, scope)
    val cookiesFile = File(app.filesDir, "cookies.txt")

    val queue = QueueManager(
        scope = scope,
        getAccess = { store.value.settings.access },
        getMaxSlots = { store.value.settings.parallelSlots },
        onFinished = ::onJobFinished,
        persistQueue = { entries -> store.update { it.copy(queue = entries) } },
    )

    /** archive.txt as last read; null until first read. */
    private val _archive = MutableStateFlow<List<ArchiveEntry>?>(null)
    val archive: StateFlow<List<ArchiveEntry>?> = _archive.asStateFlow()

    private var uiLaunched = false
    private var overnightArmed: Boolean? = null

    init {
        queue.restore(store.value.queue)
        startOvernightJobs()
        scope.launch {
            // The overnight window is checked every minute while the process lives; the alarm covers the rest.
            while (true) {
                delay(60_000)
                startOvernightJobs()
            }
        }
        scope.launch {
            queue.jobs.collect { jobs ->
                if (jobs.any { it.status == Status.RUN || it.status == Status.WAIT }) DownloadService.start(app)
                scheduleOvernightAlarm(jobs)
            }
        }
    }

    val settings: AppSettings get() = store.value.settings

    private fun onJobFinished(job: QueueJob, spec: DownloadSpec, dirs: Set<String>) {
        // Archive metadata only for ids actually written to archive.txt. One job can cover many videos.
        val metas = if (spec.fileFlags.archive) archiveMetaFromJob(job, spec) else emptyList()
        store.update { d ->
            val history = (listOf(historyEntryFromJob(job, spec)) + d.history).take(500)
            d.copy(history = history, archiveMeta = d.archiveMeta + metas.associateBy { it.videoId })
        }
        scope.launch(Dispatchers.IO) {
            scanMedia(dirs)
            refreshArchive()
        }
    }

    /** Makes new files show up in music and gallery apps right away. */
    private fun scanMedia(dirs: Set<String>) {
        val files = dirs.flatMap { d ->
            File(d).listFiles()?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }?.map { it.absolutePath }
                ?: emptyList()
        }
        if (files.isNotEmpty()) MediaScannerConnection.scanFile(app, files.toTypedArray(), null, null)
    }

    // ── Downloads ────────────────────────────────────────────────────────

    fun startDownload(spec: DownloadSpec, title: String, icon: String, presetLabel: String): QueueJob {
        val url = spec.url.trim()
        require(isHttpUrl(url)) { "Only full web links starting with http:// or https:// can be downloaded." }
        val s = spec.copy(url = url)
        val dest = destFolder(s)
        ensureLibraryRoot(s.libraryRoot)
        val job = queue.enqueue(s, title, icon, presetLabel, dest)
        if (s.isPlaylist && s.playlist?.mode == "watch") {
            val now = System.currentTimeMillis()
            store.update { d ->
                d.copy(watchedPlaylists = d.watchedPlaylists + WatchedPlaylist(UUID.randomUUID().toString(), s.url, title, icon, presetLabel, dest, s, now, now))
            }
        }
        return job
    }

    private fun ensureLibraryRoot(root: String) {
        try {
            File(root).mkdirs()
        } catch (_: Exception) {
        }
    }

    /** All-or-nothing, so the user can correct the list and resubmit it without queuing good lines twice. */
    fun importBatch(urls: List<String>, preset: Preset, rule: LibraryRule, startMode: String): Int {
        val trimmed = urls.map { it.trim() }
        val bad = trimmed.filter { !isHttpUrl(it) }
        if (bad.isNotEmpty()) {
            val shown = bad.take(3).joinToString(", ") { "\"${it.take(80)}\"" }
            val more = if (bad.size > 3) " and ${bad.size - 3} more" else ""
            throw IllegalArgumentException("Only full web links starting with http:// or https:// can be downloaded — not $shown$more.")
        }
        val st = settings
        ensureLibraryRoot(st.libraryRoot)
        for (url in trimmed) {
            val isPlaylist = isPlaylistUrl(url)
            val spec = DownloadSpec(
                url = url, isPlaylist = isPlaylist, presetKey = preset.key, ruleKey = rule.key, tokens = rule.tokens,
                extras = preset.extras, advanced = preset.advanced, fileFlags = st.fileFlags, libraryRoot = st.libraryRoot,
                // A batch import has no per-item UI, so a playlist/channel link means all of it.
                playlist = if (isPlaylist) PlaylistOptions() else null,
            )
            val deferred = when (startMode) {
                START_NOW -> null
                START_OVERNIGHT -> OVERNIGHT_STAGE
                else -> LATER_STAGE
            }
            queue.enqueue(spec, url.replace(Regex("^https?://"), "").take(60), "ph-link-simple", preset.label, destFolder(spec), deferred)
        }
        // Imported while already inside the window: start now, not tomorrow night.
        startOvernightJobs()
        return trimmed.size
    }

    fun startOvernightJobs() {
        if (inOvernightWindow()) queue.resumeWithStage(OVERNIGHT_STAGE)
    }

    /** An exact alarm at the next 00:00 while overnight jobs wait, so they start even if the app was closed. */
    @SuppressLint("ScheduleExactAlarm")
    private fun scheduleOvernightAlarm(jobs: List<QueueJob>) {
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            app, 1, Intent(app, OvernightReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // Re-armed only when that changes: this runs on every queue update, several per second.
        val waiting = jobs.any { it.status == Status.PAUSED && it.stage == OVERNIGHT_STAGE }
        if (waiting == overnightArmed) return
        overnightArmed = waiting
        if (!waiting) {
            am.cancel(pi)
            return
        }
        val at = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 5)
        }.timeInMillis
        val exactOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        try {
            if (exactOk) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    // ── Watched playlists ───────────────────────────────────────────────

    /** Reruns a watched playlist, reusing its pending job: two runs would share .part files and archive.txt. */
    private fun recheckWatched(wp: WatchedPlaylist, resumePaused: Boolean): Boolean {
        val pending = queue.snapshot().filter { it.url == wp.spec.url && it.status != Status.DONE }
        if (pending.any { it.status == Status.RUN || it.status == Status.WAIT }) return true
        val again = pending.firstOrNull { it.status == Status.ERR } ?: if (resumePaused) pending.firstOrNull { it.status == Status.PAUSED } else null
        if (again != null) {
            queue.togglePrimary(again.id)
            return true
        }
        if (pending.isNotEmpty()) return false
        queue.enqueue(wp.spec, wp.title, wp.icon, wp.presetLabel, wp.dest)
        return true
    }

    fun checkWatchedNow(id: String) {
        val wp = store.value.watchedPlaylists.firstOrNull { it.id == id } ?: return
        recheckWatched(wp, true)
        val now = System.currentTimeMillis()
        store.update { d -> d.copy(watchedPlaylists = d.watchedPlaylists.map { if (it.id == id) it.copy(lastCheckedAt = now) else it }) }
    }

    fun removeWatched(id: String) = store.update { d -> d.copy(watchedPlaylists = d.watchedPlaylists.filter { it.id != id }) }

    /** The app was opened: re-check watched playlists that are due (at most once an hour each). */
    /** Python reads yt-dlp's zip as it runs, so it's only replaced while nothing is downloading. */
    suspend fun updateEngine(): String {
        if (queue.snapshot().any { it.status == Status.RUN }) {
            return "Pause or finish the running downloads first — yt-dlp can't be replaced mid-download."
        }
        return Engine.update(app, settings.updateChannel)
    }

    fun onUiLaunch() {
        if (uiLaunched) return
        uiLaunched = true
        val now = System.currentTimeMillis()
        val due = store.value.watchedPlaylists.filter { it.lastCheckedAt == null || now - it.lastCheckedAt > WATCH_RECHECK_INTERVAL_MS }
        val checked = due.filter { recheckWatched(it, false) }.map { it.id }.toSet()
        if (checked.isNotEmpty()) {
            store.update { d -> d.copy(watchedPlaylists = d.watchedPlaylists.map { if (it.id in checked) it.copy(lastCheckedAt = now) else it }) }
        }
        scope.launch { refreshArchive() }
        scope.launch {
            val st = settings
            if (st.autoUpdate == io.github.iliank.ytdlpgui.core.AutoUpdate.ON_LAUNCH) {
                Engine.awaitReady()
                val latest = Engine.checkLatest(st.updateChannel)
                val current = Engine.state.value.version
                if (latest != null && current != null && latest != current &&
                    st.updatePolicy == io.github.iliank.ytdlpgui.core.UpdatePolicy.QUIET &&
                    queue.snapshot().none { it.status == Status.RUN }
                ) {
                    updateEngine()
                }
            }
        }
    }

    // ── Archive & history ───────────────────────────────────────────────

    suspend fun refreshArchive() = withContext(Dispatchers.IO) {
        _archive.value = Archive.entries(settings.libraryRoot)
    }

    suspend fun removeArchiveIds(ids: Collection<String>) = withContext(Dispatchers.IO) {
        Archive.remove(settings.libraryRoot, ids)
        refreshArchive()
    }

    suspend fun clearArchive() = withContext(Dispatchers.IO) {
        Archive.clear(settings.libraryRoot)
        refreshArchive()
    }

    /** Requeues a History entry with the preset/rule it was downloaded with (if they still exist). */
    fun downloadAgain(id: String) {
        val d = store.value
        val entry = d.history.firstOrNull { it.id == id } ?: return
        val url = entry.sourceUrl.trim()
        require(isHttpUrl(url)) { "That entry has no web link to download again." }
        val preset = d.presets.firstOrNull { it.key == entry.presetKey }
            ?: d.presets.firstOrNull { it.key == d.settings.activePreset } ?: d.presets.first()
        val rule = d.rules.firstOrNull { it.key == entry.ruleKey }
            ?: d.rules.firstOrNull { it.key == preset.ruleKey } ?: d.rules.first()
        val isPlaylist = isPlaylistUrl(url)
        val spec = DownloadSpec(
            url = url, isPlaylist = isPlaylist, presetKey = preset.key, ruleKey = rule.key, tokens = rule.tokens,
            extras = preset.extras, advanced = preset.advanced, fileFlags = d.settings.fileFlags, libraryRoot = d.settings.libraryRoot,
            playlist = if (isPlaylist) PlaylistOptions() else null, videoId = entry.videoId,
        )
        queue.enqueue(spec, entry.title, preset.icon, preset.label, destFolder(spec))
    }

    fun removeHistory(ids: Set<String>) = store.update { d -> d.copy(history = d.history.filter { it.id !in ids }) }

    fun clearHistory() = store.update { it.copy(history = emptyList()) }

    // ── Settings, presets, rules ────────────────────────────────────────

    fun updateSettings(fn: (AppSettings) -> AppSettings) {
        val before = settings
        store.update { it.copy(settings = fn(it.settings)) }
        if (before.parallelSlots != settings.parallelSlots) queue.refreshSlots()
        if (before.libraryRoot != settings.libraryRoot) scope.launch { refreshArchive() }
    }

    fun updatePresets(fn: (List<Preset>) -> List<Preset>) = store.update { it.copy(presets = fn(it.presets)) }

    fun updateRules(fn: (List<LibraryRule>) -> List<LibraryRule>) = store.update { it.copy(rules = fn(it.rules)) }

    fun exportBackup(): String {
        val d = store.value
        return AppJson.encodeToString(Backup.serializer(), Backup(presets = d.presets, rules = d.rules))
    }

    /** Replaces presets and rules from a backup (the desktop app's export works too). Returns a summary. */
    fun importBackup(text: String): String {
        val backup = AppJson.decodeFromString(Backup.serializer(), text)
        require(backup.presets.isNotEmpty() || backup.rules.isNotEmpty()) { "That file has no presets or rules in it." }
        store.update { d ->
            val rules = backup.rules.ifEmpty { d.rules }
            val presets = backup.presets.ifEmpty { d.presets }.map { it.copy(advanced = Store.normalizeAdvanced(it.advanced)) }
            d.copy(rules = rules, presets = presets)
        }
        return "Imported ${backup.presets.size} presets and ${backup.rules.size} library rules."
    }

    fun flush() {
        queue.persistNow()
        store.flush()
    }

    fun data(): AppData = store.value
}
