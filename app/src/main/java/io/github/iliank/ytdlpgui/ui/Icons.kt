// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// The desktop app stores Phosphor icon names ("ph-vinyl-record") in presets, rules and jobs;
// these are the closest Material icons, so backups move between the two unchanged.
package io.github.iliank.ytdlpgui.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Star
import androidx.compose.ui.graphics.vector.ImageVector

fun iconFor(name: String): ImageVector = when (name) {
    "ph-vinyl-record" -> Icons.Outlined.Album
    "ph-film-slate" -> Icons.Outlined.Movie
    "ph-microphone" -> Icons.Outlined.Mic
    "ph-archive" -> Icons.Outlined.Archive
    "ph-queue" -> Icons.AutoMirrored.Outlined.QueueMusic
    "ph-link-simple" -> Icons.Outlined.Link
    "ph-image-square" -> Icons.Outlined.Image
    "ph-tag" -> Icons.Outlined.Sell
    "ph-scissors" -> Icons.Outlined.ContentCut
    "ph-quotes" -> Icons.Outlined.FormatQuote
    "ph-copy-simple" -> Icons.Outlined.ContentCopy
    "ph-playlist" -> Icons.AutoMirrored.Outlined.PlaylistAdd
    "ph-prohibit" -> Icons.Outlined.Block
    "ph-closed-captioning" -> Icons.Outlined.ClosedCaption
    "ph-folder", "ph-folder-simple" -> Icons.Outlined.Folder
    else -> Icons.Outlined.Star
}
