// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// Built-in presets, rules and chips (port of shared/defaults.ts).
package io.github.iliank.ytdlpgui.core

import kotlinx.serialization.json.JsonPrimitive

const val MAX_PARALLEL_SLOTS = 3

data class ExtraDef(val key: String, val label: String, val icon: String, val args: List<String>, val note: String)

/** "After download" chips, applied on top of the preset and Advanced tabs. `dupe` has no args: it mirrors
 *  the archive file flag. `cover` and `sub` are the only switches for their flags. */
val EXTRAS: List<ExtraDef> = listOf(
    ExtraDef("cover", "Cover art", "ph-image-square", listOf("--embed-thumbnail"), "writes the artwork into the file"),
    ExtraDef("tags", "Tag editor", "ph-tag", listOf("--embed-metadata"), "artist / album / track written as real tags"),
    ExtraDef("chapters", "Split chapters", "ph-scissors", listOf("--split-chapters"), "one file per chapter"),
    ExtraDef("lyrics", "Lyrics", "ph-quotes", listOf("--write-subs", "--convert-subs", "lrc"), "subtitle track saved as an .lrc lyric file"),
    ExtraDef("dupe", "Skip duplicates", "ph-copy-simple", emptyList(), "ids already in the archive are skipped"),
    ExtraDef("m3u", "Add to m3u", "ph-playlist", listOf("--write-playlist-metafiles"), "keeps a playlist file next to the tracks"),
    // No args: an alias for Advanced → Segments → "Remove SponsorBlock segments", which picks the categories.
    ExtraDef("sponsor", "Strip sponsors", "ph-prohibit", emptyList(), "SponsorBlock segments removed — pick which categories in Advanced → Segments"),
    // No --sub-langs here: Advanced → Subs → "Languages offered" picks the language per download.
    ExtraDef("sub", "Subtitles", "ph-closed-captioning", listOf("--write-subs", "--embed-subs"), "subs fetched and muxed into the file, in whatever language Advanced → Subs is set to"),
)

val PALETTE_TOKENS = listOf(
    "%(artist)s", "%(album)s", "%(title)s", "%(track_number)s", "%(uploader)s", "%(playlist)s",
    "%(playlist_index)s", "%(upload_date)s", "%(upload_date>%Y)s", "%(release_year)s", "%(id)s",
    "%(resolution)s", "%(genre)s",
)

/** Sample values for the filename preview until a resolved video supplies metadata, keyed by exact token text. */
val SAMPLE_VALUES: Map<String, String> = mapOf(
    "%(artist)s" to "Artist Name", "%(album)s" to "Album Title", "%(title)s" to "Video Title", "%(track_number)s" to "03",
    "%(uploader)s" to "Channel Name", "%(upload_date)s" to "20260814", "%(upload_date>%Y)s" to "2026",
    "%(playlist)s" to "Playlist Title", "%(playlist_index)s" to "07", "%(release_year)s" to "2026",
    "%(id)s" to "VIDEO_ID", "%(resolution)s" to "1080p", "%(genre)s" to "Genre",
    "%(artist,creator,uploader)s" to "Artist Name", "%(album,playlist_title|Singles)s" to "Album Title",
    "%(series,playlist_title|Podcast)s" to "Show Name",
)

fun builtinRules(): List<LibraryRule> = listOf(
    LibraryRule("music", "Music", "ph-vinyl-record", listOf("Music", "%(artist,creator,uploader)s", "%(album,playlist_title|Singles)s", "%(title)s"), false),
    LibraryRule("video", "Video", "ph-film-slate", listOf("Video", "%(uploader)s", "%(upload_date>%Y)s", "%(title)s [%(id)s]"), false),
    LibraryRule("podcast", "Podcasts", "ph-microphone", listOf("Podcasts", "%(series,playlist_title|Podcast)s", "%(upload_date)s - %(title)s [%(id)s]"), false),
)

private fun advOverride(patch: Map<String, Map<String, Any>>): AdvancedState {
    var out = defaultAdvancedState()
    for ((tab, values) in patch) {
        for ((id, v) in values) {
            out = out.with(tab, id, if (v is Boolean) JsonPrimitive(v) else JsonPrimitive(v.toString()))
        }
    }
    return out
}

private fun extras(vararg on: String): Map<String, Boolean> =
    listOf("cover", "tags", "chapters", "lyrics", "dupe", "m3u", "sponsor", "sub").associateWith { it in on }

fun builtinPresets(): List<Preset> = listOf(
    Preset(
        "music", "Music", "ph-vinyl-record",
        "Best audio, converted to Opus, art and tags embedded, filed by artist and album.", "music",
        extras("cover", "tags", "dupe", "m3u"),
        advOverride(mapOf("Audio" to mapOf("extract" to true, "audioCodec" to "opus (source, 160k)"))),
    ),
    Preset(
        "video", "Video 1080p", "ph-film-slate",
        "Capped at 1080p, remuxed to MP4, chapters and English subs baked in.", "video",
        extras("dupe", "sub"),
        // keepVideo: false is explicit so -k's leftover per-stream files never land beside the output.
        advOverride(
            mapOf(
                "Video" to mapOf("resolution" to "1080p", "container" to "mp4 (remux)", "chapters" to true, "keepVideo" to false),
                "Audio" to mapOf("extract" to false),
            ),
        ),
    ),
    Preset(
        "podcast", "Podcast", "ph-microphone",
        "M4A audio, chapters split into tracks, show notes written beside the file.", "podcast",
        extras("chapters", "dupe"),
        advOverride(
            mapOf(
                "Audio" to mapOf("extract" to true, "audioCodec" to "m4a / aac (source, 128k)", "splitChapters" to true),
                "Subs" to mapOf("writeDescInfo" to true),
            ),
        ),
    ),
    Preset(
        "archive", "Archive channel", "ph-archive",
        "Everything at source quality, archive-aware so re-runs are cheap.", "video",
        extras("dupe"),
        advOverride(
            mapOf(
                "Video" to mapOf("resolution" to "Best available", "container" to "Leave as downloaded", "keepVideo" to false),
                "Audio" to mapOf("extract" to false),
            ),
        ),
    ),
)

val BUILTIN_PRESET_KEYS: Set<String> = builtinPresets().map { it.key }.toSet()

// App-level behaviours shown in Queue, not yt-dlp flags; file-handling toggles live in FILE_FLAG_DEFS.
fun builtinBehaviour(): List<BehaviourFlag> = listOf(
    BehaviourFlag(
        "notify", "Notify me about the queue",
        "A job that fails notifies right away; otherwise one summary notification once every running/queued job has landed — never one per successful file.",
        on = true,
    ),
    BehaviourFlag(
        "sleepwake", "Keep the phone awake mid-queue",
        "Holds a wake lock while anything is running, so downloads keep going with the screen off, then releases it the moment the queue is empty.",
        on = true,
    ),
)

data class PlMode(val key: String, val label: String, val note: String, val flag: String)

val PL_MODES = listOf(
    PlMode("all", "Download the whole playlist", "every item, in order", "--yes-playlist"),
    PlMode("new", "Only what I don't have yet", "skips ids already in your archive", "--download-archive"),
    PlMode("range", "Just these items", "use the range field below", "--playlist-items"),
    PlMode("watch", "Queue it and keep watching it", "re-checked each time yt-dlp-gui starts, or on demand", "--download-archive"),
)

fun defaultAccess(): FieldState = defaultFieldState(ACCESS_FIELDS)

fun defaultAppData(libraryRoot: String): AppData = AppData(
    settings = AppSettings(
        libraryRoot = libraryRoot,
        access = defaultAccess(),
        behaviour = builtinBehaviour(),
    ),
    rules = builtinRules(),
    presets = builtinPresets(),
)
