// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// archive.txt in the library root: yt-dlp's own "already downloaded" list, one "<extractor> <id>" per line.
package io.github.iliank.ytdlpgui.data

import io.github.iliank.ytdlpgui.core.ArchiveEntry
import io.github.iliank.ytdlpgui.core.archivePath
import java.io.File

object Archive {
    private fun file(libraryRoot: String) = File(archivePath(libraryRoot))

    fun entries(libraryRoot: String): List<ArchiveEntry> {
        val f = file(libraryRoot)
        if (!f.exists()) return emptyList()
        return try {
            f.readLines().mapNotNull { line ->
                val parts = line.trim().split(Regex("\\s+"))
                if (parts.size >= 2) ArchiveEntry(parts[0], parts[1]) else null
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun ids(libraryRoot: String): Set<String> = entries(libraryRoot).map { it.id }.toSet()

    /** Removes these ids; returns how many lines went. */
    fun remove(libraryRoot: String, ids: Collection<String>): Int {
        val f = file(libraryRoot)
        if (!f.exists()) return 0
        val drop = ids.toSet()
        val lines = f.readLines()
        val kept = lines.filter { line -> line.trim().split(Regex("\\s+")).getOrNull(1) !in drop }
        f.writeText(kept.joinToString("\n") + if (kept.isNotEmpty()) "\n" else "")
        return lines.size - kept.size
    }

    fun clear(libraryRoot: String) {
        val f = file(libraryRoot)
        if (f.exists()) f.writeText("")
    }
}
