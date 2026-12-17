// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.iliank.ytdlpgui.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.iliank.ytdlpgui.core.Component
import io.github.iliank.ytdlpgui.core.License
import io.github.iliank.ytdlpgui.core.Licenses
import io.github.iliank.ytdlpgui.core.THIRD_PARTY

/** Settings → About → Open-source licenses: everything bundled in the APK, its license, and where its source lives. */
@Composable
fun LicensesDialog(onDismiss: () -> Unit) {
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    val license = shown?.let { id -> Licenses.ALL.firstOrNull { it.id == id } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Noc.bg).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (license != null) {
                    IconButton({ shown = null }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back to the list", tint = Noc.text) }
                }
                Text(
                    license?.name ?: "Open-source licenses",
                    Modifier.weight(1f).padding(horizontal = if (license == null) 12.dp else 0.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
                IconButton(onDismiss) { Icon(Icons.Outlined.Close, "Close", tint = Noc.text) }
            }
            if (license != null) {
                BackHandler { shown = null }
                LicenseText(license)
            } else {
                ComponentList { shown = it.id }
            }
        }
    }
}

@Composable
private fun ComponentList(onLicense: (License) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Hint(
                "yt-dlp-gui is free software under the GNU GPL v3 or later. It bundles the software below; tap a license " +
                    "to read it, or a link for the project's source and its exact copyright notice.",
            )
        }
        THIRD_PARTY.forEach { group ->
            item(key = group.title) {
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionLabel(group.title)
                    Hint(group.note)
                }
            }
            items(group.items, key = { group.title + it.name }) { ComponentRow(it, onLicense) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComponentRow(c: Component, onLicense: (License) -> Unit) {
    val uri = LocalUriHandler.current
    NocCard(padding = PaddingValues(12.dp)) {
        Text(c.name, style = MaterialTheme.typography.bodyMedium)
        Hint("${c.role} · ${c.terms}")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            c.licenses.forEach { l ->
                Tag(l.id, TagKind.Outline, Modifier.clickable { if (l.bundled) onLicense(l) else runCatching { uri.openUri(l.url) } })
            }
            Text(
                c.source.removePrefix("https://").removePrefix("http://").removeSuffix("/"),
                Modifier.clickable { runCatching { uri.openUri(c.source) } }.padding(vertical = 3.dp),
                color = Noc.accent,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LicenseText(l: License) {
    val ctx = LocalContext.current
    val text = remember(l.id) {
        l.asset?.let { path -> runCatching { ctx.assets.open(path).bufferedReader().use { it.readText() } }.getOrNull() }
            ?: "This license's text isn't bundled; read it at ${l.url}"
    }
    // License files are hard-wrapped at ~72 columns; rejoin each paragraph so it wraps to the screen instead.
    val paragraphs = remember(text) {
        text.split(Regex("\n[ \t]*\n")).map { p -> p.lines().joinToString(" ") { it.trim() }.trim() }.filter { it.isNotEmpty() }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        paragraphs.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = Noc.text) }
        Spacer(Modifier.height(24.dp))
    }
}
