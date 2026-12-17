// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.iliank.ytdlpgui.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Subject
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.iliank.ytdlpgui.core.QueueJob
import io.github.iliank.ytdlpgui.core.Status
import io.github.iliank.ytdlpgui.core.formatEta
import java.util.Locale

@Composable
fun QueueScreen(vm: MainViewModel) {
    val jobs by vm.jobs.collectAsState()
    val engine by vm.engine.collectAsState()
    val d by vm.data.collectAsState()
    val paused by vm.globalPause.collectAsState()
    var logFor by remember { mutableStateOf<QueueJob?>(null) }
    val ctx = LocalContext.current

    val running = jobs.count { it.status == Status.RUN }
    val waiting = jobs.count { it.status == Status.WAIT || it.status == Status.PAUSED }
    val done = jobs.count { it.status == Status.DONE }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            ScreenTitle("Queue", "$running running · $waiting queued · $done finished · ${d.settings.parallelSlots} parallel slots")
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NocButton(
                    if (paused) "Resume all" else "Pause all",
                    { if (paused) vm.core.queue.resumeAll() else vm.core.queue.pauseAll() },
                    icon = if (paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                    enabled = jobs.isNotEmpty(),
                )
                NocButton("Clear finished", vm.core.queue::clearFinished, enabled = done > 0)
            }
        }
        if (jobs.isEmpty()) {
            item {
                NocCard {
                    Text("Nothing queued", style = MaterialTheme.typography.titleSmall)
                    Hint("Downloads you start, import or watch show up here, with their progress and output.")
                }
            }
        }
        itemsIndexed(jobs, key = { _, j -> j.id }) { i, job ->
            JobRow(
                job,
                isFirst = i == 0,
                isLast = i == jobs.lastIndex,
                heldByPauseAll = paused && job.status == Status.WAIT,
                onToggle = { vm.core.queue.togglePrimary(job.id) },
                onRemove = { vm.core.queue.removeJob(job.id) },
                onMove = { delta -> vm.core.queue.reorderJob(job.id, i + delta) },
                onLog = { logFor = job },
                onOpenFolder = { openFolder(ctx, job.dest) { vm.toast(it) } },
                onUpdateEngine = vm::updateYtDlp,
                engineUpdating = engine.updating,
            )
        }
        item {
            Spacer(Modifier.heightIn(min = 6.dp))
            SectionLabel("While the queue runs")
        }
        items(d.settings.behaviour.size) { i ->
            val b = d.settings.behaviour[i]
            CheckRow(b.label, b.on, {
                vm.core.updateSettings { s -> s.copy(behaviour = s.behaviour.map { if (it.key == b.key) it.copy(on = !it.on) else it }) }
            }, b.desc)
        }
    }

    logFor?.let { job -> LogSheet(vm, job) { logFor = null } }
}

@Composable
private fun JobRow(
    job: QueueJob,
    isFirst: Boolean,
    isLast: Boolean,
    heldByPauseAll: Boolean,
    onToggle: () -> Unit,
    onRemove: () -> Unit,
    onMove: (Int) -> Unit,
    onLog: () -> Unit,
    onOpenFolder: () -> Unit,
    onUpdateEngine: () -> Unit,
    engineUpdating: Boolean,
) {
    val forbidden = job.status == Status.ERR && isForbidden(job.error)
    val (statusText, statusColor) = when (job.status) {
        Status.RUN -> "Downloading" to Noc.a300
        Status.WAIT -> "Queued" to Noc.muted
        Status.PAUSED -> "Paused" to Noc.muted
        Status.DONE -> "Done" to Noc.n500
        else -> "Needs attention" to Noc.b400
    }
    val sub = when (job.status) {
        Status.RUN -> String.format(Locale.US, "%.1f MB/s", job.speedMBs) + formatEta(job.etaSeconds).let { if (it.isNotEmpty()) " · $it" else "" }
        Status.DONE -> ""
        Status.ERR -> when {
            job.errorIsCookies == true -> "retry, or add cookies in Settings"
            forbidden -> "YouTube refused the file — usually an outdated yt-dlp. Update it, then retry."
            else -> "retry, or view the log for details"
        }
        else -> "${job.pct.toInt()}%"
    }
    var menu by remember { mutableStateOf(false) }
    NocCard(border = if (job.status == Status.ERR) Noc.b400.copy(alpha = 0.4f) else Noc.hairline, padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(iconFor(job.icon), null, tint = Noc.n500, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(job.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(statusText, color = statusColor, style = MaterialTheme.typography.labelMedium)
                    Text(" · ${job.presetLabel}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
            }
            IconButton(onClick = if (job.status == Status.DONE) onOpenFolder else onToggle) {
                Icon(
                    when {
                        job.status == Status.DONE -> Icons.Outlined.FolderOpen
                        job.status == Status.RUN -> Icons.Outlined.Pause
                        job.status == Status.ERR -> Icons.Outlined.Refresh
                        else -> Icons.Outlined.PlayArrow
                    },
                    contentDescription = null, tint = Noc.accent,
                )
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More", tint = Noc.muted) }
                DropdownMenu(menu, { menu = false }, containerColor = Noc.surface) {
                    DropdownMenuItem({ Text("View log") }, { menu = false; onLog() }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Subject, null) })
                    if (!isFirst) DropdownMenuItem({ Text("Move up") }, { menu = false; onMove(-1) }, leadingIcon = { Icon(Icons.Outlined.ArrowUpward, null) })
                    if (!isLast) DropdownMenuItem({ Text("Move down") }, { menu = false; onMove(1) }, leadingIcon = { Icon(Icons.Outlined.ArrowDownward, null) })
                    DropdownMenuItem({ Text("Open folder") }, { menu = false; onOpenFolder() }, leadingIcon = { Icon(Icons.Outlined.FolderOpen, null) })
                    DropdownMenuItem({ Text("Remove") }, { menu = false; onRemove() }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null) })
                }
            }
        }
        ProgressBar(
            (job.pct / 100).toFloat(),
            color = when (job.status) {
                Status.RUN -> Noc.a400
                Status.DONE -> Noc.n700
                Status.ERR -> Noc.b700
                else -> Noc.n700
            },
        )
        if (job.status == Status.ERR) {
            // A failure message can run long: give it the full width, with what to do next below it.
            Text(job.error ?: job.stage, style = MaterialTheme.typography.bodySmall, color = Noc.b400, maxLines = 4, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall)
            if (forbidden) {
                NocButton(if (engineUpdating) "Updating yt-dlp…" else "Update yt-dlp", onUpdateEngine, icon = Icons.Outlined.CloudDownload, enabled = !engineUpdating)
            }
        } else {
            Row {
                Text(
                    if (heldByPauseAll && job.stage == "queued") "queued — waiting for Resume all" else job.stage,
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                    color = Noc.muted, maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                if (sub.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text(sub, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (job.fragments.isNotEmpty() && job.status == Status.RUN) FlagText(job.fragments, color = Noc.faint)
        FlagText(job.dest, color = Noc.faint)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LogSheet(vm: MainViewModel, job: QueueJob, onClose: () -> Unit) {
    val ctx = LocalContext.current
    // Re-read on every queue update so a running job's log follows along.
    val jobs by vm.jobs.collectAsState()
    val lines = remember(jobs) { vm.core.queue.logFor(job.id) }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Noc.drawer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("yt-dlp / ffmpeg output", style = MaterialTheme.typography.titleMedium)
                    Hint(job.title)
                }
                NocButton("Copy", {
                    ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("yt-dlp log", lines.joinToString("\n")))
                    vm.toast("Log copied")
                })
            }
            SelectionContainer {
                Text(
                    lines.takeLast(300).joinToString("\n").ifEmpty { "No output yet." },
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp)
                        .background(Noc.bg, RoundedCornerShape(8.dp))
                        .verticalScroll(rememberScrollState(Int.MAX_VALUE))
                        .padding(10.dp),
                    fontFamily = Mono, fontSize = 11.sp, color = Noc.n300,
                )
            }
        }
    }
}

/** Opens a library folder in the system Files app (or any app that handles folders). */
fun openFolder(ctx: Context, path: String, onFail: (String) -> Unit) {
    val root = Environment.getExternalStorageDirectory().absolutePath
    val clean = path.trimEnd('/')
    val rel = clean.removePrefix(root).trimStart('/')
    val docId = "primary:$rel"
    val uri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", docId)
    val intents = listOf(
        Intent(Intent.ACTION_VIEW).setDataAndType(uri, DocumentsContract.Document.MIME_TYPE_DIR),
        Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("file://$clean"), "resource/folder"),
    )
    for (i in intents) {
        try {
            ctx.startActivity(i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: Exception) {
        }
    }
    onFail("No app here can open folders — it's in $clean")
}

/** yt-dlp's "HTTP Error 403: Forbidden" — on YouTube nearly always an outdated yt-dlp. */
internal fun isForbidden(error: String?): Boolean = error != null && Regex("""\b403\b|Forbidden""").containsMatchIn(error)
