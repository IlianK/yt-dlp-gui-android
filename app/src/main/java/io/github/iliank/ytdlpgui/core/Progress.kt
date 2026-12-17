// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// What one line of yt-dlp output means for a queue job (port of parseProgressLine in electron/ytdlpBin.ts).
package io.github.iliank.ytdlpgui.core

data class ProgressUpdate(
    val pct: Double? = null,
    val speedMBs: Double? = null,
    val etaSeconds: Long? = null,
    val stage: String? = null,
    val fragments: String? = null,
    val error: String? = null,
    val isCookiesError: Boolean = false,
    val itemIndex: Int? = null,
    val itemCount: Int? = null,
    /** A path yt-dlp is writing; whichever came last names the item. */
    val destination: String? = null,
    /** yt-dlp just wrote this (extractor, id) to archive.txt. */
    val archived: Pair<String, String>? = null,
)

val PRIVATE_VIDEO_RE = Regex("private video|video is private", RegexOption.IGNORE_CASE)
private val COOKIES_RE = Regex("sign in|cookies", RegexOption.IGNORE_CASE)

private val STAGE_TAGS = mapOf(
    "Merger" to "merging video + audio",
    "ExtractAudio" to "extracting audio",
    "EmbedThumbnail" to "embedding cover art",
    "Metadata" to "writing tags",
    "SponsorBlock" to "removing sponsor segments",
    "VideoRemuxer" to "remuxing container",
    "VideoConvertor" to "re-encoding video",
    "SubtitlesConvertor" to "converting subtitles",
    "EmbedSubtitle" to "embedding subtitles",
    "FixupM3u8" to "finishing up",
    "FFmpegConcat" to "joining fragments",
)

private val ITEM_RE = Regex("Downloading item (\\d+) of (\\d+)")
private val ARCHIVED_RE = Regex("^\\[download\\].*has already been recorded in the archive")
private val ALREADY_RE = Regex("^\\[download\\] (.+) has already been downloaded")
private val ADDING_RE = Regex("Adding to archive:\\s+(\\S+)\\s+(\\S+)\\s*$")
private val FRAG_RE = Regex("\\(frag (\\d+)(?:/(\\d+))?\\)")
private val DL_RE = Regex("^\\[download]\\s+([\\d.]+)% of\\s+~?\\s*([\\d.]+\\w+)(?:\\s+at\\s+([\\d.]+\\w+/s|Unknown speed))?(?:\\s+ETA\\s+(\\S+))?")
private val UNSIZED_RE = Regex("^\\[download]\\s+([\\d.]+\\w+)\\s+at\\s+([\\d.]+\\w+/s)?")
private val DEST_RE = Regex("^\\[download] Destination:\\s*(.+)$")
private val DONE_RE = Regex("^\\[download]\\s+100%")
private val FINAL_RES = listOf(
    Regex("^\\[Merger] Merging formats into \"(.+)\"$"),
    Regex("^\\[ExtractAudio] Destination:\\s*(.+)$"),
    // Greedy: the path may itself contain "; ", yt-dlp's reason never does.
    Regex("^\\[ExtractAudio] Not converting audio (.+); "),
    Regex("^\\[(?:VideoRemuxer|VideoConvertor)] .*; Destination:\\s*(.+)$"),
    Regex("^\\[(?:VideoRemuxer|VideoConvertor)] Not \\w+ media file \"(.+)\"; "),
)
private val TAG_RE = Regex("^\\[(\\w+)]")
private val ERROR_RE = Regex("^ERROR:\\s*(.+)$")

fun parseProgressLine(line: String): ProgressUpdate? {
    val l = line.trim()
    if (l.isEmpty()) return null

    ITEM_RE.find(l)?.let { m ->
        val (i, n) = m.destructured
        return ProgressUpdate(itemIndex = i.toInt(), itemCount = n.toInt(), stage = "item $i of $n")
    }
    if (ARCHIVED_RE.containsMatchIn(l)) return ProgressUpdate(pct = 100.0, stage = "already in your archive — skipped")
    ALREADY_RE.find(l)?.let { m ->
        val dest = m.groupValues[1].takeIf { it != "The file" }
        return ProgressUpdate(pct = 100.0, stage = "file already exists on disk — skipped", destination = dest)
    }
    ADDING_RE.find(l)?.let { m -> return ProgressUpdate(archived = m.groupValues[1] to m.groupValues[2]) }

    // A fragmented (HLS/DASH) download appends "(frag 3/40)" to its progress lines.
    val frag = FRAG_RE.find(l)?.let { m ->
        "frag ${m.groupValues[1]}${if (m.groupValues[2].isNotEmpty()) "/" + m.groupValues[2] else ""}"
    } ?: ""

    DL_RE.find(l)?.let { m ->
        val speed = m.groupValues[3]
        val eta = m.groupValues[4]
        return ProgressUpdate(
            pct = m.groupValues[1].toDoubleOrNull(),
            speedMBs = if (speed.isNotEmpty() && speed != "Unknown speed") parseHumanRate(speed) else null,
            etaSeconds = if (eta.isNotEmpty()) parseEtaSeconds(eta) else null,
            fragments = listOf(if (m.groupValues[2].isNotEmpty()) "of ${m.groupValues[2]}" else "", frag)
                .filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { null },
        )
    }
    // Total size unknown (live streams, some HLS).
    UNSIZED_RE.find(l)?.let { m ->
        return ProgressUpdate(
            speedMBs = m.groupValues[2].takeIf { it.isNotEmpty() }?.let { parseHumanRate(it) },
            fragments = listOf("${m.groupValues[1]} so far", frag).filter { it.isNotEmpty() }.joinToString(" · "),
        )
    }
    DEST_RE.find(l)?.let { m -> return ProgressUpdate(stage = "downloading", destination = m.groupValues[1]) }
    if (DONE_RE.containsMatchIn(l)) return ProgressUpdate(pct = 100.0)

    val finalPath = FINAL_RES.firstNotNullOfOrNull { it.find(l)?.groupValues?.get(1) }
    val tag = TAG_RE.find(l)?.groupValues?.get(1)
    val stage = tag?.let { STAGE_TAGS[it] }
    if (stage != null) return ProgressUpdate(stage = stage, destination = finalPath)

    ERROR_RE.find(l)?.let { m ->
        val msg = m.groupValues[1]
        val isPrivate = PRIVATE_VIDEO_RE.containsMatchIn(msg)
        val isCookies = !isPrivate && COOKIES_RE.containsMatchIn(msg)
        val friendly = when {
            isPrivate -> "private video — only the uploader and accounts they shared it with can watch it"
            isCookies -> "sign-in required — import a cookies.txt in Settings → Access & network"
            Regex("error opening output files", RegexOption.IGNORE_CASE).containsMatchIn(msg) ->
                "ffmpeg couldn't write the output file (${msg.take(100)}) — check the library folder is writable, and open this job's log for the full output."
            else -> msg.take(140)
        }
        return ProgressUpdate(error = friendly, isCookiesError = isCookies)
    }
    return null
}

/** A display title from an output path, without extension, a merge part's ".f<format id>" or the
 *  " [<video id>]" suffix the built-in rules add. */
fun titleFromPath(p: String): String =
    p.substringAfterLast('/')
        .replace(Regex("\\.[^./]+$"), "")
        .replace(Regex("\\.f[^.\\s/\\\\]*\\d[^.\\s/\\\\]*$"), "")
        .replace(Regex(" \\[[\\w-]{11}]$"), "")

fun dirOf(path: String): String = path.substringBeforeLast('/', "") + "/"
