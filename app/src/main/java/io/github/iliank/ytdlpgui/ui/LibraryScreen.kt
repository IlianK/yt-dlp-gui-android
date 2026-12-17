// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// Presets and Library rules (the desktop's Presets and Library screens, as two tabs).
package io.github.iliank.ytdlpgui.ui

import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.iliank.ytdlpgui.core.AppData
import io.github.iliank.ytdlpgui.core.BUILTIN_PRESET_KEYS
import io.github.iliank.ytdlpgui.core.FILE_FLAG_DEFS
import io.github.iliank.ytdlpgui.core.PALETTE_TOKENS
import io.github.iliank.ytdlpgui.core.Preset
import io.github.iliank.ytdlpgui.core.argsText
import io.github.iliank.ytdlpgui.core.builtinPresets
import io.github.iliank.ytdlpgui.core.presetFlagChips
import io.github.iliank.ytdlpgui.core.substitutedExample

@Composable
fun LibraryScreen(vm: MainViewModel, storageOk: Boolean, requestStorage: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Library", if (tab == 0) "What each kind of download does" else "Where each kind of download lands")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("Presets", "Library rules").forEachIndexed { i, label ->
                SegmentedButton(
                    selected = tab == i, onClick = { tab = i }, shape = SegmentedButtonDefaults.itemShape(i, 2),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = Noc.accentSoft, activeContentColor = Noc.a300, activeBorderColor = Noc.a600,
                        inactiveContainerColor = Noc.bg, inactiveContentColor = Noc.muted, inactiveBorderColor = Noc.divider,
                    ),
                ) { Text(label) }
            }
        }
        if (tab == 0) PresetsTab(vm) else RulesTab(vm, storageOk, requestStorage)
        Spacer(Modifier.height(12.dp))
    }
}

private sealed interface PresetEdit {
    data class Rename(val key: String, val value: String) : PresetEdit
    data class Body(val key: String, val value: String) : PresetEdit
    data object New : PresetEdit
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetsTab(vm: MainViewModel) {
    val d by vm.data.collectAsState()
    var edit by remember { mutableStateOf<PresetEdit?>(null) }
    d.presets.forEach { p -> PresetCard(vm, d, p) { edit = it } }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NocButton("New preset", { edit = PresetEdit.New }, kind = Btn.Primary, icon = Icons.Outlined.Add)
        val missing = builtinPresets().count { b -> d.presets.none { it.key == b.key } }
        if (missing > 0) NocButton("Restore built-in presets", vm::restoreBuiltinPresets)
    }
    when (val e = edit) {
        is PresetEdit.Rename -> TextDialog("Rename preset", e.value, "Name", { vm.renamePreset(e.key, it) }) { edit = null }
        is PresetEdit.Body -> TextDialog("Description", e.value, "Shown on the card", { vm.editPresetBody(e.key, it) }, singleLine = false) { edit = null }
        PresetEdit.New -> NewPresetDialog(vm, d) { edit = null }
        null -> {}
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetCard(vm: MainViewModel, d: AppData, p: Preset, onEdit: (PresetEdit) -> Unit) {
    val active = d.settings.activePreset == p.key
    val flags = remember(p, d.settings, d.rules) { presetFlagChips(p, d.rules, d.settings) }
    var menu by remember { mutableStateOf(false) }
    var ruleMenu by remember { mutableStateOf(false) }
    NocCard(border = if (active) Noc.accent else Noc.hairline) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(iconFor(p.icon), null, tint = Noc.accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(p.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Tag(if (active) "Active" else "Saved", if (active) TagKind.Accent else TagKind.Neutral)
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More", tint = Noc.muted) }
                DropdownMenu(menu, { menu = false }, containerColor = Noc.surface) {
                    DropdownMenuItem({ Text("Rename") }, { menu = false; onEdit(PresetEdit.Rename(p.key, p.label)) })
                    DropdownMenuItem({ Text("Edit description") }, { menu = false; onEdit(PresetEdit.Body(p.key, p.body)) })
                    DropdownMenuItem({ Text("Duplicate") }, {
                        menu = false
                        vm.duplicatePreset(p.key)?.let { k -> onEdit(PresetEdit.Rename(k, p.label + " copy")) }
                    })
                    if (p.key in BUILTIN_PRESET_KEYS) DropdownMenuItem({ Text("Reset to default") }, { menu = false; vm.resetPreset(p.key) })
                    DropdownMenuItem({ Text("Delete") }, { menu = false; vm.deletePreset(p.key) })
                }
            }
        }
        Text(p.body, style = MaterialTheme.typography.bodyMedium, color = Noc.text.copy(alpha = 0.8f))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            flags.take(6).forEach { TokenChip(it) }
            if (flags.size > 6) Tag("+${flags.size - 6} more")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val rule = d.rules.firstOrNull { it.key == p.ruleKey }
            Box {
                Text(
                    "Library rule: ${rule?.label ?: "—"} ▾",
                    Modifier.clip(CardShape).clickable { ruleMenu = true }.padding(vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
                DropdownMenu(ruleMenu, { ruleMenu = false }, containerColor = Noc.surface) {
                    d.rules.forEach { r ->
                        DropdownMenuItem({ Text(r.label) }, { ruleMenu = false; vm.setPresetRule(p.key, r.key) })
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            NocButton("Edit", { vm.editPreset(p.key) }, kind = Btn.Ghost, icon = Icons.Outlined.Tune)
            NocButton("Use", { vm.usePreset(p.key) }, kind = Btn.Primary)
        }
    }
}

@Composable
fun TextDialog(title: String, initial: String, label: String, onSave: (String) -> Unit, singleLine: Boolean = true, onDismiss: () -> Unit) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Noc.surface,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = { NocTextField(value, { value = it }, label = label, singleLine = singleLine, minLines = if (singleLine) 1 else 3) },
        confirmButton = { TextButton({ onSave(value); onDismiss() }) { Text("Save", color = Noc.accent) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel", color = Noc.muted) } },
    )
}

@Composable
private fun NewPresetDialog(vm: MainViewModel, d: AppData, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var ruleKey by remember { mutableStateOf(d.rules.first().key) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Noc.surface,
        title = { Text("New preset", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                NocTextField(name, { name = it }, label = "Name", placeholder = "Late-night gaming clips")
                NocTextField(body, { body = it }, label = "Description", placeholder = "Optional — shown on the card", singleLine = false)
                SelectRow("Library rule", d.rules.firstOrNull { it.key == ruleKey }?.label ?: "", d.rules.map { it.label }, { l ->
                    d.rules.firstOrNull { it.label == l }?.let { ruleKey = it.key }
                })
                Hint("It starts from the defaults; Advanced opens next so you can set it up, then \"Save to preset\".")
            }
        },
        confirmButton = {
            TextButton({ vm.addPreset(name, ruleKey, body); onDismiss() }, enabled = name.isNotBlank()) { Text("Create", color = Noc.accent) }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel", color = Noc.muted) } },
    )
}

/** A folder picked in the system picker, as a path yt-dlp can write to (primary storage only). */
private fun treeUriToPath(uri: Uri): String? {
    val docId = DocumentsContract.getTreeDocumentId(uri)
    val (volume, rel) = docId.split(":", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
    if (volume != "primary") return null
    return Environment.getExternalStorageDirectory().absolutePath + if (rel.isEmpty()) "" else "/$rel"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RulesTab(vm: MainViewModel, storageOk: Boolean, requestStorage: () -> Unit) {
    val d by vm.data.collectAsState()
    val archive by vm.archive.collectAsState()
    var adding by remember { mutableStateOf(false) }
    var customBit by remember { mutableStateOf("") }
    var rootText by remember(d.settings.libraryRoot) { mutableStateOf(d.settings.libraryRoot) }
    val rule = vm.activeRule()
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val path = treeUriToPath(uri)
            if (path == null) vm.toast("Pick a folder on the phone's internal storage — yt-dlp can't write to SD cards directly.")
            else vm.core.updateSettings { it.copy(libraryRoot = path) }
        }
    }
    LaunchedEffect(Unit) { vm.refreshArchive() }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        d.rules.forEach { r -> NocChip(r.label, r.key == vm.activeRuleKey, { vm.activeRuleKey = r.key }, iconFor(r.icon)) }
        NocChip("Add", false, { adding = true }, Icons.Outlined.Add)
    }

    NocCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Kicker("${rule.label} path")
            Spacer(Modifier.weight(1f))
            if (rule.removable) NocButton("Delete rule", { vm.removeRule(rule.key) }, kind = Btn.Ghost)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            rule.tokens.forEachIndexed { i, t ->
                TokenChip(t) {
                    if (i > 0) SmallIcon(Icons.Outlined.ChevronLeft) { vm.moveToken(i, i - 1) }
                    if (i < rule.tokens.lastIndex) SmallIcon(Icons.Outlined.ChevronRight) { vm.moveToken(i, i + 1) }
                    SmallIcon(Icons.Outlined.Close) { vm.removeToken(i) }
                }
            }
        }
        Kicker("Example")
        Text(substitutedExample(d.settings.libraryRoot, rule.tokens), fontFamily = Mono, fontSize = 12.5.sp, color = Noc.a200)
    }

    SectionLabel("Add to the path")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val palette = if (rule.label !in rule.tokens) listOf(rule.label) + PALETTE_TOKENS else PALETTE_TOKENS
        palette.forEach { t -> Box(Modifier.clip(CardShape).clickable { vm.addToken(t) }) { TokenChip(t) } }
    }
    NocTextField(
        customBit, { customBit = it }, label = "Your own folder name or pattern", placeholder = "Documentaries / %(uploader)s", mono = true,
        trailing = { IconButton({ if (vm.addToken(customBit)) customBit = "" }) { Icon(Icons.Outlined.Add, "Add", tint = Noc.accent) } },
    )

    SectionLabel("Library root")
    NocTextField(
        rootText, { rootText = it }, mono = true,
        trailing = {
            if (rootText != d.settings.libraryRoot) {
                TextButton({ vm.core.updateSettings { s -> s.copy(libraryRoot = rootText.trim().trimEnd('/').ifEmpty { vm.core.defaultRoot }) } }) {
                    Text("Save", color = Noc.accent)
                }
            }
        },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NocButton("Choose folder", { pickFolder.launch(null) }, icon = Icons.Outlined.FolderOpen)
        if (d.settings.libraryRoot != vm.core.defaultRoot) NocButton("Use default", { vm.core.updateSettings { it.copy(libraryRoot = vm.core.defaultRoot) } }, kind = Btn.Ghost)
    }
    if (!storageOk) {
        Hint("yt-dlp-gui doesn't have \"All files access\" yet, so it can't write here.")
        NocButton("Allow access", requestStorage, kind = Btn.Primary)
    }

    SectionLabel("File handling")
    FILE_FLAG_DEFS.forEach { def ->
        CheckRow(def.label, d.settings.fileFlags[def.id], { vm.setFileFlag(def.id, !d.settings.fileFlags[def.id]) }, def.note, argsText(def.args))
    }

    NocCard {
        Text("Download archive", style = MaterialTheme.typography.titleSmall)
        Hint(
            when (val a = archive) {
                null -> "Checking…"
                else -> "${a.size} id${if (a.size == 1) "" else "s"} in ${d.settings.libraryRoot.trimEnd('/')}/archive.txt — yt-dlp skips these."
            },
        )
        if (!archive.isNullOrEmpty()) NocButton("Clear archive", vm::clearArchive)
    }

    if (adding) {
        TextDialog("New library rule", "", "Documentaries", { vm.addCategory(it) }) { adding = false }
    }
}

@Composable
private fun SmallIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Icon(icon, null, Modifier.size(22.dp).clip(CardShape).clickable(onClick = onClick).padding(3.dp), tint = Noc.muted)
}
