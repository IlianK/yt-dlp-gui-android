// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// Song search: turns a Shazam share (or typed "artist - title" text) into a YouTube search, and ranks the
// results so the version Shazam named comes first. Android-only; the desktop app has no equivalent.
package io.github.iliank.ytdlpgui.core

/** What to search for. [artist] is known only when Shazam said "<title> by <artist>". */
data class SongQuery(val title: String, val artist: String?, val fromShazam: Boolean) {
    val query: String get() = if (artist != null) "$artist - $title" else title
}

/** One YouTube search result, from yt-dlp's flat `ytsearch` output. */
data class SearchHit(
    val id: String,
    val url: String,
    val title: String,
    val channel: String,
    val duration: String,
    val views: String,
    val thumbnail: String?,
    val inArchive: Boolean = false,
)

const val SEARCH_RESULTS = 5

/** A card for a search result before its full lookup is back: already enough to download it (the real
 *  command doesn't depend on these rows); the lookup then fills in formats, sizes and the upload date. */
fun SearchHit.toPreliminaryMeta() = ResolvedSingle(
    url = url, title = title, uploader = channel, site = "Youtube", thumbnail = thumbnail,
    date = "—", views = views, duration = duration, notes = emptyList(), alreadyInArchive = inArchive, videoId = id,
    formats = listOf(
        FormatRow("Best audio only", "best audio stream", ""),
        FormatRow("Best audio, converted", "-x --audio-format opus", ""),
        FormatRow("Best video + audio", "best video up to 1080p + audio", ""),
    ),
)

// shazam.com/track/6005533/red-right-hand, also /song/… and locale prefixes like /de-de/song/….
private val SHAZAM_URL = Regex("""https?://(?:www\.)?shazam\.com/(?:[a-z]{2}(?:-[a-z]{2})?/)?(?:track|song)/\d+(?:/([^?\s#/]+))?\S*""", RegexOption.IGNORE_CASE)
private val ANY_URL = Regex("""https?://\S+""")
private val SHAZAM_PREFIX = Regex("""^I used Shazam to discover\s+""", RegexOption.IGNORE_CASE)

/**
 * The song to search for in shared or typed text, or null when the text is a link to look up as it is.
 * A Shazam share ("Red Right Hand (Single Version) [1998 Remaster] by Nick Cave & The Bad Seeds https://www.shazam.com/track/…")
 * becomes title + artist; plain text without a link is searched as written.
 */
fun songQueryFrom(text: String): SongQuery? {
    val shazam = SHAZAM_URL.find(text)
    val rest = text.replace(ANY_URL, " ").replace(Regex("\\s+"), " ").trim()
    if (shazam == null) {
        if (ANY_URL.containsMatchIn(text) || rest.isEmpty() || rest.length > 200) return null
        return SongQuery(rest, null, fromShazam = false)
    }
    val said = rest.replace(SHAZAM_PREFIX, "").trimEnd('.', '!', ' ')
    if (said.isEmpty()) {
        // Only the link was shared: its last part is the title, lower-cased and dashed ("red-right-hand").
        val slug = shazam.groupValues[1].replace('-', ' ').trim()
        return if (slug.isEmpty()) null else SongQuery(slug, null, fromShazam = true)
    }
    val by = said.lastIndexOf(" by ")
    if (by > 0 && by + 4 < said.length) return SongQuery(said.substring(0, by).trim(), said.substring(by + 4).trim(), fromShazam = true)
    return SongQuery(said, null, fromShazam = true)
}

/** "www.youtube.com/watch?v=…" typed without https:// — a link, not a search. */
fun looksLikeBareLink(s: String): Boolean = Regex("""^(?:www\.)?[\w-]+(?:\.[\w-]+)+/\S*$""").matches(s.trim())

private fun norm(s: String) = s.lowercase().replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()

/** The title without "(Single Version)", "[1998 Remaster]", "- 2011 Remaster" and the like. */
private fun coreTitle(title: String) = title
    .replace(Regex("""\s*[(\[][^)\]]*[)\]]"""), "")
    .replace(Regex("""\s+-\s+[^-]*\b(remaster(ed)?|version|edit|mix|mono|stereo)\b.*$""", RegexOption.IGNORE_CASE), "")
    .trim()

// Versions nobody wants by accident: only penalised when Shazam's own title doesn't mention them.
private val UNWANTED = listOf("remix", "live", "cover", "karaoke", "instrumental", "sped up", "slowed", "nightcore", "reaction", "8d", "reverb", "tutorial", "lesson")

internal fun hitScore(song: SongQuery, hit: SearchHit): Int {
    val title = " ${norm(hit.title)} "
    val wanted = " ${norm(song.title)} "
    var score = 0
    song.artist?.let { a -> if (norm(hit.channel).contains(norm(a)) || title.contains(" ${norm(a)} ")) score += 2 }
    val core = norm(coreTitle(song.title))
    if (core.isNotEmpty() && title.contains(" $core ")) score += 2
    // The exact version ("single version 1998 remaster") beats the plain title.
    if (wanted != " $core " && title.contains(wanted)) score += 2
    UNWANTED.forEach { w -> if (title.contains(" $w ") && !wanted.contains(" $w ")) score -= 3 }
    return score
}

/** Best match first; ties keep YouTube's own order, which is usually right. */
fun rankHits(song: SongQuery, hits: List<SearchHit>): List<SearchHit> =
    hits.withIndex().sortedWith(compareByDescending<IndexedValue<SearchHit>> { hitScore(song, it.value) }.thenBy { it.index }).map { it.value }
