// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// History, the download archive and watched playlists.
package io.github.iliank.ytdlpgui.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.iliank.ytdlpgui.core.HistoryEntry
import io.github.iliank.ytdlpgui.core.formatWhen

@Composable
fun HistoryScreen(vm: MainViewModel) {
    val d by vm.data.collectAsState()
    val archive by vm.archive.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { vm.refreshArchive() }
    val archiveIds = remember(archive) { archive?.map { it.id }?.toSet() ?: emptySet() }
    val q = query.trim().lowercase()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            ScreenTitle("History", "Everything that was ever fetched and downloaded or archived.")
        }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("History", "Archive", "Watched").forEachIndexed { i, label ->
                    SegmentedButton(
                        selected = tab == i, onClick = { tab = i }, shape = SegmentedButtonDefaults.itemShape(i, 3),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = Noc.accentSoft, activeContentColor = Noc.a300, activeBorderColor = Noc.a600,
                            inactiveContainerColor = Noc.bg, inactiveContentColor = Noc.muted, inactiveBorderColor = Noc.divider,
                        ),
                    ) { Text(label) }
                }
            }
        }
        if (tab != 2) item {
            NocTextField(
                query, { query = it }, placeholder = "Search title, channel, folder…",
                trailing = {
                    if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Outlined.Close, "Clear", tint = Noc.muted) }
                    else Icon(Icons.Outlined.Search, null, tint = Noc.muted)
                },
            )
        }

        when (tab) {
            0 -> {
                val rows = d.history.filter { q.isEmpty() || "${it.title} ${it.dest} ${it.sourceUrl} ${it.kind}".lowercase().contains(q) }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Hint("${rows.size} of ${d.history.size}", Modifier.weight(1f))
                        if (d.history.isNotEmpty()) NocButton("Clear history", {
                            vm.confirm = ConfirmRequest("Clear the whole history? Files and archive.txt stay as they are.", "Clear history") { vm.core.clearHistory() }
                        }, kind = Btn.Ghost)
                    }
                }
                if (rows.isEmpty()) item { Hint(if (d.history.isEmpty()) "Nothing downloaded yet." else "No matches.") }
                items(rows, key = { it.id }) { h ->
                    HistoryRow(
                        h, inArchive = h.videoId != null && h.videoId in archiveIds,
                        onAgain = { vm.downloadAgain(h.id) },
                        onOpen = { openFolder(ctx, h.dest) { vm.toast(it) } },
                        onRemove = { vm.core.removeHistory(setOf(h.id)) },
                        onRemoveArchive = { h.videoId?.let { vm.removeArchiveIds(listOf(it)) } },
                    )
                }
            }
            1 -> {
                val entries = archive ?: emptyList()
                val byVideo = d.history.filter { it.videoId != null }.associateBy { it.videoId!! }
                val rows = entries.map { e ->
                    val meta = d.archiveMeta[e.id]
                    Triple(e, meta?.title ?: byVideo[e.id]?.title, meta?.dest ?: byVideo[e.id]?.dest)
                }.filter { (e, title, dest) -> q.isEmpty() || "${e.id} ${title ?: ""} ${dest ?: ""}".lowercase().contains(q) }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Hint(
                            if (archive == null) "Reading archive.txt…" else "${entries.size} ids in ${d.settings.libraryRoot.trimEnd('/')}/archive.txt",
                            Modifier.weight(1f),
                        )
                        if (entries.isNotEmpty()) NocButton("Clear archive", vm::clearArchive, kind = Btn.Ghost)
                    }
                }
                if (archive != null && rows.isEmpty()) item { Hint(if (entries.isEmpty()) "The archive is empty." else "No matches.") }
                items(rows, key = { it.first.extractor + ":" + it.first.id }) { (e, title, dest) ->
                    NocCard(padding = PaddingValues(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(title ?: "Unknown — not in yt-dlp-gui's history", style = MaterialTheme.typography.bodyMedium, color = if (title == null) Noc.muted else Noc.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                FlagText("${e.extractor} ${e.id}", color = Noc.muted)
                                if (dest != null) FlagText(dest, color = Noc.faint)
                            }
                            IconButton({ vm.removeArchiveIds(listOf(e.id)) }) { Icon(Icons.Outlined.Close, "Remove from archive", tint = Noc.muted) }
                        }
                    }
                }
            }
            else -> {
                item { Hint("Playlists and channels queued with \"Queue it and keep watching it\" — re-checked for new items when the app opens (at most once an hour), or on demand.") }
                if (d.watchedPlaylists.isEmpty()) item { Hint("Nothing watched yet.") }
                items(d.watchedPlaylists, key = { it.id }) { w ->
                    NocCard(padding = PaddingValues(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(iconFor(w.icon), null, tint = Noc.n500, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(w.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Hint("${w.presetLabel} · checked ${w.lastCheckedAt?.let { formatWhen(it) } ?: "never"}")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NocButton("Check now", { vm.core.checkWatchedNow(w.id); vm.toast("Checking ${w.title}") }, kind = Btn.Primary, icon = Icons.Outlined.Refresh)
                            NocButton("Stop watching", { vm.core.removeWatched(w.id) }, kind = Btn.Ghost)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(h: HistoryEntry, inArchive: Boolean, onAgain: () -> Unit, onOpen: () -> Unit, onRemove: () -> Unit, onRemoveArchive: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    NocCard(padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(h.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Tag(h.kind)
                    if (inArchive) Tag("in archive", TagKind.Accent)
                    Hint(formatWhen(h.`when`))
                }
                FlagText(h.dest, color = Noc.faint)
            }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Outlined.MoreVert, "More", tint = Noc.muted) }
                DropdownMenu(menu, { menu = false }, containerColor = Noc.surface) {
                    DropdownMenuItem({ Text("Download again") }, { menu = false; onAgain() })
                    DropdownMenuItem({ Text("Open folder") }, { menu = false; onOpen() })
                    if (inArchive) DropdownMenuItem({ Text("Remove from archive") }, { menu = false; onRemoveArchive() })
                    DropdownMenuItem({ Text("Remove from history") }, { menu = false; onRemove() })
                }
            }
        }
    }
}
