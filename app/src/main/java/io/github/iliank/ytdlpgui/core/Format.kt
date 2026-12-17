// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// Display formatting and link helpers (port of shared/format.ts and shared/url.ts).
package io.github.iliank.ytdlpgui.core

import java.net.URI
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToLong

private fun fixed1(v: Double) = String.format(Locale.US, "%.1f", v)
private fun fixed0(v: Double) = String.format(Locale.US, "%.0f", v)

fun formatBytes(n: Double): String {
    if (n <= 0 || n.isNaN()) return "—"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var v = n
    var i = 0
    while (v >= 1024 && i < units.size - 1) {
        v /= 1024
        i++
    }
    return "${if (v >= 100) v.roundToLong().toString() else fixed1(v)} ${units[i]}"
}

fun formatDuration(seconds: Double): String {
    if (seconds <= 0 || seconds.isNaN()) return "—"
    val h = floor(seconds / 3600).toLong()
    val m = floor((seconds % 3600) / 60).toLong()
    val s = floor(seconds % 60).toLong()
    val mm = if (h > 0) m.toString().padStart(2, '0') else m.toString()
    val ss = s.toString().padStart(2, '0')
    return if (h > 0) "$h:$mm:$ss" else "$mm:$ss"
}

fun formatCount(n: Double): String {
    if (n <= 0 || n.isNaN()) return "0 views"
    if (n >= 1_000_000) return "${if (n >= 10_000_000) fixed0(n / 1_000_000) else fixed1(n / 1_000_000)}M views"
    if (n >= 1_000) return "${if (n >= 10_000) fixed0(n / 1_000) else fixed1(n / 1_000)}K views"
    return "${n.toLong()} views"
}

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

fun formatUploadDate(yyyymmdd: String?): String {
    if (yyyymmdd == null || yyyymmdd.length != 8) return "—"
    val y = yyyymmdd.substring(0, 4)
    val m = yyyymmdd.substring(4, 6).toIntOrNull()?.minus(1)
    return "${MONTHS.getOrNull(m ?: -1) ?: "?"} $y"
}

/** Parses yt-dlp's own human-readable size/speed strings ("4.10MiB", "812.00KiB/s") into MB(/s). */
fun parseHumanRate(s: String?): Double {
    if (s == null) return 0.0
    val m = Regex("^([\\d.]+)\\s*([KMGT]?i?B)").find(s.trim()) ?: return 0.0
    val v = m.groupValues[1].toDoubleOrNull() ?: return 0.0
    val unit = m.groupValues[2].uppercase()
    return when {
        unit.startsWith("K") -> v / 1024
        unit.startsWith("G") -> v * 1024
        unit.startsWith("T") -> v * 1024 * 1024
        unit.startsWith("M") -> v
        else -> v / (1024 * 1024)
    }
}

fun parseEtaSeconds(s: String?): Long {
    if (s == null || s == "Unknown") return 0
    val parts = s.split(":").map { it.toLongOrNull() ?: return 0 }
    return parts.fold(0L) { acc, v -> acc * 60 + v }
}

/** "3 min ago" style label for History and recent links. */
fun formatWhen(ms: Long, now: Long = System.currentTimeMillis()): String {
    val d = (now - ms) / 1000
    return when {
        d < 60 -> "just now"
        d < 3600 -> "${d / 60} min ago"
        d < 86_400 -> "${d / 3600} h ago"
        d < 7 * 86_400 -> "${d / 86_400} d ago"
        else -> java.text.SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(java.util.Date(ms))
    }
}

fun formatEta(seconds: Long): String = when {
    seconds <= 0 -> ""
    seconds < 60 -> "${seconds}s left"
    seconds < 3600 -> "${seconds / 60}m ${seconds % 60}s left"
    else -> "${seconds / 3600}h ${(seconds % 3600) / 60}m left"
}

// ── Links ──────────────────────────────────────────────────────────────────

/** YouTube's personalized "Mix"/Radio queue (list=RD…), only for an informational note. */
fun isMixRadioUrl(url: String): Boolean = Regex("[?&]list=RD(?!CLAK)").containsMatchIn(url)

private val PLAYLIST_RE = Regex(
    "[?&]list=|/playlist(\\?|$|/)|/channel/|/@[\\w.-]+([/?#]|$)|/c/|/user/|soundcloud\\.com/[^/?#]+/sets/|bandcamp\\.com/album/",
)

fun isPlaylistUrl(url: String): Boolean = PLAYLIST_RE.containsMatchIn(url)

/** Only a plain http(s) link may become yt-dlp's last argument (text starting with "-" would be an option). */
fun isHttpUrl(s: String): Boolean {
    if (!Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(s)) return false
    return try {
        val u = URI(s)
        (u.scheme.equals("http", true) || u.scheme.equals("https", true)) && !u.host.isNullOrEmpty()
    } catch (_: Exception) {
        false
    }
}

/** Strips list/index/start_radio off a watch link that has its own video id, leaving just that video. */
fun stripPlaylistParams(url: String): String {
    return try {
        val u = URI(url)
        val query = u.rawQuery ?: return url
        val params = query.split("&").filter { it.isNotEmpty() }
        val names = params.map { it.substringBefore("=") }
        val shortLink = u.host == "youtu.be" && (u.path?.length ?: 0) > 1
        if ("v" !in names && !shortLink) return url
        val drop = setOf("list", "index", "start_radio")
        if (names.none { it in drop }) return url
        val kept = params.filter { it.substringBefore("=") !in drop }
        "${u.scheme}://${u.rawAuthority}${u.rawPath ?: ""}" +
            (if (kept.isNotEmpty()) "?" + kept.joinToString("&") else "") +
            (u.rawFragment?.let { "#$it" } ?: "")
    } catch (_: Exception) {
        url
    }
}

/** The first link in shared text ("Check this out https://youtu.be/…" from a share sheet). */
fun firstUrlIn(text: String): String? = Regex("https?://\\S+").find(text)?.value?.trimEnd('.', ',', ')', '"', '\'')
