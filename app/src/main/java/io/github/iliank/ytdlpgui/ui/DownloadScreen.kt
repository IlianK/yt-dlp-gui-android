// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.iliank.ytdlpgui.ui

import io.github.iliank.ytdlpgui.engine.Engine
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.github.iliank.ytdlpgui.START_MODES
import io.github.iliank.ytdlpgui.core.ADV_FIELDS
import io.github.iliank.ytdlpgui.core.ADV_TABS
import io.github.iliank.ytdlpgui.core.AppData
import io.github.iliank.ytdlpgui.core.DownloadSpec
import io.github.iliank.ytdlpgui.core.EXTRAS
import io.github.iliank.ytdlpgui.core.FILE_FLAG_DEFS
import io.github.iliank.ytdlpgui.core.FieldDef
import io.github.iliank.ytdlpgui.core.PL_MODES
import io.github.iliank.ytdlpgui.core.PlFolder
import io.github.iliank.ytdlpgui.core.PlOrder
import io.github.iliank.ytdlpgui.core.ResolvedPlaylist
import io.github.iliank.ytdlpgui.core.ResolvedSingle
import io.github.iliank.ytdlpgui.core.SearchHit
import io.github.iliank.ytdlpgui.core.SelectFieldDef
import io.github.iliank.ytdlpgui.core.TextFieldDef
import io.github.iliank.ytdlpgui.core.ToggleFieldDef
import io.github.iliank.ytdlpgui.core.approxPlaylistSize
import io.github.iliank.ytdlpgui.core.argsText
import io.github.iliank.ytdlpgui.core.bool
import io.github.iliank.ytdlpgui.core.buildDownloadCommand
import io.github.iliank.ytdlpgui.core.commandLine
import io.github.iliank.ytdlpgui.core.downloadExample
import io.github.iliank.ytdlpgui.core.fieldArgs
import io.github.iliank.ytdlpgui.core.fieldDisplay
import io.github.iliank.ytdlpgui.core.formatIndexFor
import io.github.iliank.ytdlpgui.core.formatWhen
import io.github.iliank.ytdlpgui.core.isMixRadioUrl
import io.github.iliank.ytdlpgui.core.str
import io.github.iliank.ytdlpgui.core.tab
import kotlinx.serialization.json.JsonPrimitive

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DownloadScreen(vm: MainViewModel, storageOk: Boolean, requestStorage: () -> Unit) {
    val d by vm.data.collectAsState()
    val engine by vm.engine.collectAsState()
    val ctx = LocalContext.current
    var showCommand by remember { androidx.compose.runtime.mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenTitle("Download", "Paste or share a link, or a song from Shazam") {
            IconButton(onClick = { vm.importOpen = true }) { Icon(Icons.AutoMirrored.Outlined.PlaylistAdd, "Import a list", tint = Noc.accent) }
        }

        if (!storageOk) {
            NocCard(border = Noc.accent.copy(alpha = 0.45f)) {
                Kicker("One-time setup")
                Text("Allow access to your files", style = MaterialTheme.typography.titleSmall)
                Hint("yt-dlp writes straight into your library folder (${d.settings.libraryRoot}), sorted by your library rules — that needs Android's \"All files access\" for yt-dlp-gui.")
                NocButton("Allow access", requestStorage, kind = Btn.Primary, icon = Icons.Outlined.FolderOpen)
            }
        }
        when (engine.status) {
            "starting" -> NocCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = Noc.accent, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Hint("Getting yt-dlp ready — the first start unpacks Python and ffmpeg, which takes a few seconds.")
                }
            }
            "failed" -> NocCard(border = Noc.b400.copy(alpha = 0.5f)) {
                Text("yt-dlp couldn't start", style = MaterialTheme.typography.titleSmall)
                Hint(engine.error ?: "Unknown error")
            }
        }
        if (engine.status == "ready" && (engine.updating || Engine.isNewer(engine.latest, engine.version))) {
            UpdateCard(engine.version, engine.latest, engine.updating, vm::updateYtDlp)
        }

        // The link field
        OutlinedTextField(
            value = vm.url,
            onValueChange = vm::changeUrl,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Link, or artist – song title", color = Noc.faint) },
            singleLine = true,
            shape = CardShape,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { vm.fetchMeta() }),
            trailingIcon = {
                if (vm.url.isEmpty()) {
                    IconButton(onClick = { pasteInto(ctx, vm) }) { Icon(Icons.Outlined.ContentPaste, "Paste", tint = Noc.accent) }
                } else {
                    IconButton(onClick = { vm.fetchMeta() }) { Icon(Icons.Outlined.Search, "Fetch", tint = Noc.accent) }
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Noc.accent, unfocusedBorderColor = Noc.divider, cursorColor = Noc.accent,
                focusedContainerColor = Noc.surface, unfocusedContainerColor = Noc.surface,
            ),
        )

        vm.songSearch?.let { SongSearchCard(vm, it) }

        if (vm.resolving) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), color = Noc.accent, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Hint(
                    when {
                        vm.resolved != null -> "Loading formats and sizes — you can already download."
                        io.github.iliank.ytdlpgui.core.isPlaylistUrl(vm.url) -> "Fetching… (a long playlist can take a minute)"
                        else -> "Fetching…"
                    },
                )
            }
        }
        vm.resolveError?.let { err ->
            NocCard(border = Noc.b400.copy(alpha = 0.4f)) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Outlined.ErrorOutline, null, tint = Noc.b400, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(err, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        val r = vm.resolved
        if (r == null && !vm.resolving && vm.url.isEmpty()) {
            NocCard(onClick = { pasteInto(ctx, vm) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.ContentPaste, null, tint = Noc.n600, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Paste a link to a video, playlist or channel", style = MaterialTheme.typography.bodyMedium)
                        Hint("Or use Share → yt-dlp-gui from YouTube, a browser or any other app. A song shared from Shazam is searched on YouTube for you.")
                    }
                }
            }
            if (d.history.isNotEmpty()) {
                SectionLabel("Recently downloaded")
                d.history.take(3).forEach { h ->
                    Row(
                        Modifier.fillMaxWidth().clip(CardShape).clickable { vm.acceptLinkText(h.sourceUrl) }.padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(iconFor(if (h.kind == "Video") "ph-film-slate" else "ph-vinyl-record"), null, tint = Noc.n500, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(h.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        Text(formatWhen(h.`when`), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        if (r != null) {
            val example = downloadExample(
                d.settings.libraryRoot, vm.activeRule().tokens, r is ResolvedPlaylist, vm.draft.playlist, vm.draft.advanced, r, d.settings.fileFlags.restrict,
            )
            when (r) {
                is ResolvedSingle -> SingleCard(vm, r)
                is ResolvedPlaylist -> PlaylistCard(vm, r)
            }

            SectionLabel("Preset")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                d.presets.forEach { p -> NocChip(p.label, vm.draft.presetKey == p.key, { vm.pickPreset(p.key) }, iconFor(p.icon)) }
            }

            SectionLabel("After download")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EXTRAS.forEach { e -> NocChip(e.label, vm.extraOn(e.key), { vm.toggleExtra(e.key) }, iconFor(e.icon)) }
            }

            NocCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Kicker("Lands at")
                    Spacer(Modifier.weight(1f))
                    RulePicker(vm, d)
                }
                Text(example, fontFamily = Mono, fontSize = 12.5.sp, color = Noc.a200)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                NocButton("Advanced", vm::openAdv, icon = Icons.Outlined.Tune)
                NocButton("Command", { showCommand = true }, icon = Icons.Outlined.Terminal)
                Spacer(Modifier.weight(1f))
            }
            val watching = r is ResolvedPlaylist && vm.draft.playlist.mode == "watch"
            NocButton(
                if (watching) "Queue it and keep watching" else "Download",
                { vm.enqueue() },
                Modifier.fillMaxWidth(),
                kind = Btn.Primary,
                icon = if (watching) Icons.Outlined.Visibility else Icons.Outlined.Download,
                enabled = engine.status != "failed",
            )
        }
        Spacer(Modifier.height(12.dp))
    }

    if (vm.advOpen) AdvancedSheet(vm)
    if (showCommand) CommandSheet(vm) { showCommand = false }
    if (vm.importOpen) ImportSheet(vm)
}

private fun pasteInto(ctx: Context, vm: MainViewModel) {
    val cm = ctx.getSystemService(ClipboardManager::class.java)
    val text = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
    if (text.isNullOrBlank()) vm.toast("The clipboard is empty — copy a link to a video, playlist or channel first.")
    else vm.acceptLinkText(text)
}

@Composable
private fun RulePicker(vm: MainViewModel, d: AppData) {
    var open by remember { androidx.compose.runtime.mutableStateOf(false) }
    Box {
        Text(
            "Rule: ${vm.activeRule().label} ▾",
            Modifier.clip(CardShape).clickable { open = true }.padding(4.dp),
            color = Noc.accent, style = MaterialTheme.typography.labelMedium,
        )
        androidx.compose.material3.DropdownMenu(open, { open = false }, containerColor = Noc.surface) {
            d.rules.forEach { rule ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(rule.label, color = if (rule.key == vm.activeRuleKey) Noc.a300 else Noc.text) },
                    leadingIcon = { Icon(iconFor(rule.icon), null, tint = Noc.muted) },
                    onClick = {
                        vm.activeRuleKey = rule.key
                        open = false
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SingleCard(vm: MainViewModel, r: ResolvedSingle) {
    val selected = formatIndexFor(vm.draft.advanced)
    NocCard(padding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
        if (r.thumbnail != null) {
            AsyncImage(
                model = r.thumbnail, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Noc.n900),
            )
        }
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Kicker(r.site)
            Text(r.title, style = MaterialTheme.typography.titleMedium)
            Hint(listOf(r.uploader, r.date, r.views, r.duration).filter { it != "—" }.joinToString(" · "))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (r.alreadyInArchive) Tag("Already in your archive", TagKind.Accent2)
                r.notes.forEach { Tag(it) }
            }
            if (r.alreadyInArchive) Hint("Already in your archive — adding it again will ask first.")
            Spacer(Modifier.height(4.dp))
            SectionLabel("Format")
            val codecDef = ADV_FIELDS.getValue("Audio").first { it.id == "audioCodec" }
            r.formats.forEachIndexed { i, f ->
                val code = if (i == 1) argsText(listOf("-x") + fieldArgs(codecDef, JsonPrimitive(io.github.iliank.ytdlpgui.core.convertedAudioCodec(vm.draft.advanced)))) else f.code
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(CardShape)
                        .background(if (selected == i) Noc.accentSoft else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { vm.pickFormat(i) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(f.label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected == i) FontWeight.Medium else FontWeight.Normal)
                        FlagText(code, color = Noc.muted)
                    }
                    Text(f.size, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun PlaylistCard(vm: MainViewModel, r: ResolvedPlaylist) {
    val pl = vm.draft.playlist
    NocCard {
        Kicker(r.site + " · playlist")
        Text(r.title, style = MaterialTheme.typography.titleMedium)
        Hint(listOf(r.uploader, r.totalLabel).joinToString(" · "))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Tag("${r.newCount} new", TagKind.Accent)
            approxPlaylistSize(r, vm.draft.advanced)?.let { Tag("≈ $it") }
        }
        if (isMixRadioUrl(r.url)) Hint("This is a YouTube Mix (list=RD…): a personalised queue, so what it contains can change between runs.")
        if (Regex("[?&]v=|youtu\\.be/").containsMatchIn(r.url)) {
            NocButton("Just this one video", vm::stripUrlPlaylist, kind = Btn.Ghost, icon = Icons.Outlined.LinkOff)
        }
        SectionLabel("How much")
        PL_MODES.forEach { m -> RadioRow(m.label, pl.mode == m.key, { vm.setPlaylist { it.copy(mode = m.key) } }, m.note) }
        NocTextField(
            pl.range, { v -> vm.setPlaylist { it.copy(range = v, mode = "range") } },
            label = "Items (ranges allowed)", placeholder = "1-20, 25, 30-", mono = true,
        )
        SelectRow("Order", pl.order, PlOrder.ALL, { v -> vm.setPlaylist { it.copy(order = v) } })
        SelectRow("Folder per playlist", pl.folder, PlFolder.ALL, { v -> vm.setPlaylist { it.copy(folder = v) } })
    }
}

/** Why a field has no effect on this download, if it hasn't. */
private fun unusedReason(tab: String, def: FieldDef, vm: MainViewModel): String? {
    val adv = vm.draft.advanced
    val extracting = adv.tab("Audio").bool("extract")
    val subs = vm.draft.extras["sub"] == true || vm.draft.extras["lyrics"] == true
    return when {
        tab == "Video" && extracting -> "skipped while Audio → Extract audio is on"
        tab == "Audio" && def.id in setOf("audioCodec", "audioQuality", "loudness") && !extracting -> "only used with Extract audio on"
        tab == "Subs" && def.id in setOf("subLangs", "autoSubs", "convertSubs") && !subs -> "only used with the Subtitles or Lyrics chip"
        def.id == "convertSubs" && (extracting || vm.draft.extras["lyrics"] == true) -> "the Lyrics chip / audio-only download sets this itself"
        else -> null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdvancedSheet(vm: MainViewModel) {
    val d by vm.data.collectAsState()
    var tabIndex by remember { mutableIntStateOf(0) }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = vm::cancelAdv, sheetState = state, containerColor = Noc.bg) {
        Column(Modifier.fillMaxWidth()) {
            Text("Advanced", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleLarge)
            Hint("For this download — \"Save to preset\" keeps it for next time.", Modifier.padding(horizontal = 16.dp))
            SecondaryScrollableTabRow(
                selectedTabIndex = tabIndex, containerColor = Noc.bg, contentColor = Noc.a300, edgePadding = 12.dp,
                indicator = { TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(tabIndex), color = Noc.accent) },
                divider = {},
            ) {
                ADV_TABS.forEachIndexed { i, t ->
                    Tab(selected = i == tabIndex, onClick = { tabIndex = i }, text = { Text(t, color = if (i == tabIndex) Noc.a300 else Noc.muted) })
                }
            }
            val tab = ADV_TABS[tabIndex]
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                ADV_FIELDS.getValue(tab).forEach { def ->
                    val value = vm.draft.advanced.tab(tab)[def.id]
                    val args = argsText(fieldArgs(def, value))
                    val reason = unusedReason(tab, def, vm)
                    val hint = reason ?: args.ifEmpty { if (def is SelectFieldDef && def.options.firstOrNull { it.label == fieldDisplay(def, value) }?.inherit == true) "from Settings" else "no flag" }
                    when (def) {
                        is SelectFieldDef -> SelectRow(def.label, fieldDisplay(def, value), def.options.map { it.label }, { vm.setAdvField(tab, def.id, JsonPrimitive(it)) }, hint)
                        is ToggleFieldDef -> ToggleRow(def.label, vm.draft.advanced.tab(tab).bool(def.id), { vm.setAdvField(tab, def.id, JsonPrimitive(it)) }, reason ?: argsText(def.args))
                        is TextFieldDef -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            NocTextField(vm.draft.advanced.tab(tab).str(def.id) ?: "", { vm.setAdvField(tab, def.id, JsonPrimitive(it)) }, label = def.label, placeholder = def.placeholder)
                            if (reason != null) FlagText(reason, color = Noc.muted)
                        }
                    }
                }
                if (tab == "Files") {
                    SectionLabel("File handling (applies to every download)")
                    FILE_FLAG_DEFS.forEach { def ->
                        CheckRow(def.label, d.settings.fileFlags[def.id], { vm.setFileFlag(def.id, !d.settings.fileFlags[def.id]) }, def.note, argsText(def.args))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NocButton("Cancel", vm::cancelAdv, kind = Btn.Ghost)
                Spacer(Modifier.weight(1f))
                NocButton("Save to preset", vm::saveAdvToPreset)
                NocButton("Apply", vm::applyAdv, kind = Btn.Primary)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CommandSheet(vm: MainViewModel, onClose: () -> Unit) {
    val d by vm.data.collectAsState()
    val ctx = LocalContext.current
    val r = vm.resolved
    val rule = vm.activeRule()
    val isPlaylist = r is ResolvedPlaylist
    val built = buildDownloadCommand(
        DownloadSpec(
            url = r?.url ?: vm.url, isPlaylist = isPlaylist, presetKey = vm.draft.presetKey, ruleKey = rule.key, tokens = rule.tokens,
            extras = vm.draft.extras, advanced = vm.draft.advanced, fileFlags = d.settings.fileFlags, libraryRoot = d.settings.libraryRoot,
            playlist = if (isPlaylist) vm.draft.playlist else null,
        ),
        d.settings.access,
    )
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Noc.drawer) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Command", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                NocButton("Copy", {
                    ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("yt-dlp command", commandLine(built)))
                    vm.toast("Command copied")
                }, kind = Btn.Primary)
            }
            Text(
                built.segments.joinToString(" ") { it.text },
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Noc.bg).padding(12.dp),
                fontFamily = Mono, fontSize = 12.sp, color = Noc.a200,
            )
            SectionLabel("What each part does")
            built.segments.filter { it.kind == "flag" && it.note != null }.forEach { s ->
                Column(Modifier.fillMaxWidth()) {
                    FlagText(s.text, color = Noc.a300)
                    Hint(s.note!!)
                }
            }
            Hint("yt-dlp-gui also passes its bundled ffmpeg and JavaScript runtime locations; they don't change what gets downloaded.")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImportSheet(vm: MainViewModel) {
    val d by vm.data.collectAsState()
    val ctx = LocalContext.current
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                vm.batchText = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
            } catch (e: Exception) {
                vm.toast("Couldn't read that file: ${e.message}")
            }
        }
    }
    val count = vm.batchText.lines().count { it.isNotBlank() && !it.trim().startsWith("#") }
    ModalBottomSheet(onDismissRequest = { vm.importOpen = false }, containerColor = Noc.bg) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Import a list", style = MaterialTheme.typography.titleLarge)
            Hint("One link per line; lines starting with # are skipped.")
            NocTextField(vm.batchText, { vm.batchText = it }, placeholder = "https://…\nhttps://…", singleLine = false, minLines = 5, mono = true)
            NocButton("Load a .txt file", { pickFile.launch(arrayOf("text/*")) }, icon = Icons.Outlined.FolderOpen)
            val preset = d.presets.firstOrNull { it.key == vm.batchPresetKey } ?: d.presets.first()
            SelectRow("Apply preset", preset.label, d.presets.map { it.label }, { label -> d.presets.firstOrNull { it.label == label }?.let { vm.batchPresetKey = it.key } })
            SectionLabel("Start")
            START_MODES.forEach { m -> RadioRow(m, vm.batchStart == m, { vm.batchStart = m }) }
            NocButton(
                if (count > 0) "Add $count link${if (count == 1) "" else "s"}" else "Add these items",
                vm::submitImport, Modifier.fillMaxWidth(), kind = Btn.Primary, enabled = count > 0,
            )
        }
    }
}

/** A song search: what was searched for, and its YouTube matches — the picked one is fetched below. */
@Composable
private fun SongSearchCard(vm: MainViewModel, s: SongSearch) {
    var showAll by remember(s.song) { androidx.compose.runtime.mutableStateOf(false) }
    NocCard {
        Kicker(if (s.song.fromShazam) "From Shazam" else "YouTube search")
        Text(s.song.title, style = MaterialTheme.typography.titleSmall)
        s.song.artist?.let { Hint(it) }
        when {
            s.searching -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), color = Noc.accent, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Hint("Searching YouTube…")
            }
            s.error != null -> Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.ErrorOutline, null, tint = Noc.b400, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(s.error, style = MaterialTheme.typography.bodyMedium)
            }
            else -> {
                val others = s.hits.size - 1
                Hint(if (s.pickedId == s.hits.first().id) "Best match below — check it before you download." else "Your pick is below.")
                if (others > 0) {
                    Text(
                        if (showAll) "Hide the other matches ▴" else "Not it? $others other match${if (others == 1) "" else "es"} ▾",
                        Modifier.clip(CardShape).clickable { showAll = !showAll }.padding(vertical = 4.dp),
                        color = Noc.accent, style = MaterialTheme.typography.labelLarge,
                    )
                }
                if (showAll) s.hits.forEach { hit -> HitRow(hit, hit.id == s.pickedId) { vm.pickHit(hit) } }
            }
        }
    }
}

@Composable
private fun HitRow(hit: SearchHit, picked: Boolean, onPick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(if (picked) Noc.accentSoft else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onPick)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(96.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(6.dp)).background(Noc.n900)) {
            if (hit.thumbnail != null) AsyncImage(model = hit.thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(hit.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (picked) FontWeight.Medium else FontWeight.Normal)
            Hint(listOf(hit.channel, hit.duration, hit.views).filter { it.isNotEmpty() && it != "—" }.joinToString(" · "))
            if (hit.inArchive) Tag("In your archive", TagKind.Accent2)
        }
    }
}

/** Shown when GitHub has a newer yt-dlp than the phone; the "Ask me first" update policy asks here. */
@Composable
fun UpdateCard(current: String?, latest: String?, updating: Boolean, onUpdate: () -> Unit) {
    NocCard(border = Noc.accent.copy(alpha = 0.45f)) {
        Kicker("yt-dlp update")
        if (updating) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), color = Noc.accent, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Hint("Updating yt-dlp…")
            }
        } else {
            Text("A newer yt-dlp is out: ${current ?: "?"} → ${latest ?: "?"}", style = MaterialTheme.typography.titleSmall)
            Hint("YouTube changes often, and an old yt-dlp is the usual reason downloads fail with \"403 Forbidden\".")
            NocButton("Update now", onUpdate, kind = Btn.Primary, icon = Icons.Outlined.CloudDownload)
        }
    }
}
