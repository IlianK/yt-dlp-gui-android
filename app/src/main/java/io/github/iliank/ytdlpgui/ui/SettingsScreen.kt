// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.iliank.ytdlpgui.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.unit.dp
import io.github.iliank.ytdlpgui.BuildConfig
import io.github.iliank.ytdlpgui.core.ACCESS_FIELDS
import io.github.iliank.ytdlpgui.core.AutoUpdate
import io.github.iliank.ytdlpgui.core.MAX_PARALLEL_SLOTS
import io.github.iliank.ytdlpgui.core.SelectFieldDef
import io.github.iliank.ytdlpgui.core.TextFieldDef
import io.github.iliank.ytdlpgui.core.ToggleFieldDef
import io.github.iliank.ytdlpgui.core.UpdatePolicy
import io.github.iliank.ytdlpgui.core.argsText
import io.github.iliank.ytdlpgui.core.fieldArgs
import io.github.iliank.ytdlpgui.core.fieldDisplay
import io.github.iliank.ytdlpgui.core.str
import io.github.iliank.ytdlpgui.core.throttleGuard
import kotlinx.serialization.json.JsonPrimitive

// .netrc would have to live in the bundled Python's home folder, which nothing on a phone can reach.
private val HIDDEN_ACCESS = setOf("auth")

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val d by vm.data.collectAsState()
    val engine by vm.engine.collectAsState()
    val ctx = LocalContext.current
    var cookiesPresent by remember { mutableStateOf(vm.core.cookiesFile.exists()) }
    var showLicenses by remember { mutableStateOf(false) }

    val importCookies = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                ctx.contentResolver.openInputStream(uri)?.use { input -> vm.core.cookiesFile.outputStream().use { input.copyTo(it) } }
                cookiesPresent = true
                vm.core.updateSettings { s -> s.copy(access = s.access + ("cookies" to JsonPrimitive("cookies.txt (imported below)"))) }
                vm.toast("cookies.txt imported and switched on")
            } catch (e: Exception) {
                vm.toast("Couldn't read that file: ${e.message}")
            }
        }
    }
    val exportBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            try {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(vm.core.exportBackup().toByteArray()) }
                vm.toast("Presets and library rules exported")
            } catch (e: Exception) {
                vm.toast("Couldn't write that file: ${e.message}")
            }
        }
    }
    val importBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val text = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                vm.toast(vm.core.importBackup(text))
            } catch (e: Exception) {
                vm.toast("Couldn't read that file: ${e.message}")
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenTitle("Settings")

        // ── Access & network
        NocCard {
            Text("Access & network", style = MaterialTheme.typography.titleMedium)
            Hint("Defaults for every download; Advanced → Network can override them per download.")
            val guard = throttleGuard(d.settings.access)
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.Shield, null, tint = if (guard.state == "off") Noc.b400 else Noc.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(guard.text, style = MaterialTheme.typography.bodySmall)
            }
            ACCESS_FIELDS.filter { it.id !in HIDDEN_ACCESS }.forEach { def ->
                val value = d.settings.access[def.id]
                val set = { v: JsonPrimitive -> vm.core.updateSettings { s -> s.copy(access = s.access + (def.id to v)) } }
                when (def) {
                    is SelectFieldDef -> SelectRow(def.label, fieldDisplay(def, value), def.options.map { it.label }, { set(JsonPrimitive(it)) }, argsText(fieldArgs(def, value)).ifEmpty { "no flag" })
                    is TextFieldDef -> NocTextField(d.settings.access.str(def.id) ?: "", { set(JsonPrimitive(it)) }, label = def.label, placeholder = def.placeholder, mono = true)
                    is ToggleFieldDef -> ToggleRow(def.label, value?.content == "true", { set(JsonPrimitive(it)) })
                }
                if (def.id == "cookies") {
                    Hint(
                        if (cookiesPresent) "A cookies.txt is imported. Re-import to replace it."
                        else "Phones don't let yt-dlp read a browser's cookies. Export cookies.txt from a desktop browser (e.g. with a \"Get cookies.txt\" extension) and import it here, for sign-in-only or age-restricted videos.",
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NocButton("Import cookies.txt", { importCookies.launch(arrayOf("text/*", "application/octet-stream")) }, icon = Icons.Outlined.FileUpload)
                        if (cookiesPresent) NocButton("Remove", {
                            vm.core.cookiesFile.delete()
                            cookiesPresent = false
                            vm.core.updateSettings { s -> s.copy(access = s.access + ("cookies" to JsonPrimitive("None"))) }
                        }, kind = Btn.Ghost)
                    }
                }
            }
        }

        // ── Parallel downloads
        NocCard {
            Text("Parallel downloads", style = MaterialTheme.typography.titleMedium)
            Hint("How many queue jobs run at once. More than one shares your bandwidth and makes throttling likelier.")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                (1..MAX_PARALLEL_SLOTS).forEach { n ->
                    SegmentedButton(
                        selected = d.settings.parallelSlots == n,
                        onClick = { vm.core.updateSettings { it.copy(parallelSlots = n) } },
                        shape = SegmentedButtonDefaults.itemShape(n - 1, MAX_PARALLEL_SLOTS),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = Noc.accentSoft, activeContentColor = Noc.a300, activeBorderColor = Noc.a600,
                            inactiveContainerColor = Noc.surface, inactiveContentColor = Noc.muted, inactiveBorderColor = Noc.divider,
                        ),
                    ) { Text("$n") }
                }
            }
        }

        // ── Engine & updates
        NocCard {
            Text("Engine & updates", style = MaterialTheme.typography.titleMedium)
            EngineRow("yt-dlp", "downloads and extracts", engine.version ?: if (engine.status == "starting") "starting…" else "unknown", engine.latest)
            EngineRow("ffmpeg", "merges, converts, embeds", "bundled", null)
            EngineRow("yt-dlp-gui", "this app", BuildConfig.VERSION_NAME, null)
            if (engine.updating) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = Noc.accent, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Hint("Updating yt-dlp…")
                }
            }
            engine.message?.let { Hint(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NocButton("Check", { vm.checkForUpdate() }, icon = Icons.Outlined.Refresh, enabled = !engine.updating)
                NocButton("Update yt-dlp", { vm.updateYtDlp() }, kind = Btn.Primary, icon = Icons.Outlined.CloudDownload, enabled = !engine.updating && engine.status == "ready")
            }
            SelectRow("Channel", d.settings.updateChannel, listOf("stable", "nightly", "master"), { v -> vm.core.updateSettings { it.copy(updateChannel = v) } })
            SelectRow("Check automatically", d.settings.autoUpdate, AutoUpdate.ALL, { v -> vm.core.updateSettings { it.copy(autoUpdate = v) } })
            SelectRow("When an update lands", d.settings.updatePolicy, UpdatePolicy.ALL, { v -> vm.core.updateSettings { it.copy(updatePolicy = v) } })
            Hint("YouTube changes often; when downloads start failing, updating yt-dlp is the usual fix. ffmpeg and Python update with the app itself.")
        }

        // ── Backup
        NocCard {
            Text("Backup", style = MaterialTheme.typography.titleMedium)
            Hint("Save your Presets and Library rules to a file, or bring them over from another device — files exported by the desktop app work too.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NocButton("Export…", { exportBackup.launch("yt-dlp-gui-config.json") }, icon = Icons.Outlined.FileDownload)
                NocButton("Import…", { importBackup.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }, icon = Icons.Outlined.FileUpload)
            }
        }

        NocCard {
            Text("About", style = MaterialTheme.typography.titleMedium)
            Hint("yt-dlp-gui ${BuildConfig.VERSION_NAME} — a front end for yt-dlp and ffmpeg (bundled via youtubedl-android). Free software under the GNU GPL v3 or later.")
            Hint("Only download content you have the right to download, and respect the terms of the sites you use and the copyright law where you live.")
            Hint("yt-dlp-gui is not meant for copyright infringement, and its developers don't condone it.")
            Hint("Not affiliated with or endorsed by YouTube, Google, Shazam or Apple.")
            NocButton("Open-source licenses", { showLicenses = true }, icon = Icons.Outlined.Description)
        }
        if (showLicenses) LicensesDialog { showLicenses = false }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun EngineRow(name: String, role: String, version: String, latest: String?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium)
            Hint(role)
        }
        Column(horizontalAlignment = Alignment.End) {
            FlagText(version, color = Noc.a300)
            if (latest != null && latest != version) Tag("$latest available", TagKind.Accent)
        }
    }
}
