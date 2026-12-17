// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// Fields for the Advanced sheet and Settings → Access & network. Each carries the real yt-dlp argv,
// so one table drives the UI, the command preview and the process that runs (port of shared/fields.ts).
package io.github.iliank.ytdlpgui.core

import kotlinx.serialization.json.JsonPrimitive

data class SelectOption(val label: String, val args: List<String>, val inherit: Boolean = false)

sealed interface FieldDef {
    val id: String
    val label: String
    val note: String
}

data class SelectFieldDef(
    override val id: String,
    override val label: String,
    val default: String,
    override val note: String,
    val options: List<SelectOption>,
) : FieldDef

data class ToggleFieldDef(
    override val id: String,
    override val label: String,
    val default: Boolean,
    val args: List<String>,
    override val note: String,
) : FieldDef

data class TextFieldDef(
    override val id: String,
    override val label: String,
    val default: String,
    val placeholder: String,
    override val note: String,
    val argsFor: (String) -> List<String>,
) : FieldDef

/** Android has no browser cookie store yt-dlp could read, so cookies come from a cookies.txt the user
 *  imports in Settings. This stands for its path in option args; CommandBuilder swaps in the real one. */
const val COOKIES_FILE_TOKEN = "\u0000cookies.txt"

object AppPaths {
    /** Set by App at startup to the imported cookies.txt inside the app's private storage. */
    @Volatile var cookiesFile: String = "cookies.txt"
}

object UA {
    const val CHROME_MAC =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
    const val FIREFOX_WIN = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:130.0) Gecko/20100101 Firefox/130.0"
    const val SAFARI_IOS =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.6 Mobile/15E148 Safari/604.1"
}

private fun isDirectProxy(value: String) = Regex("^(direct|none)$", RegexOption.IGNORE_CASE).matches(value.trim())

private const val INHERIT = "Use the default from Settings"

val ADV_FIELDS: Map<String, List<FieldDef>> = mapOf(
    // CommandBuilder joins these '-S' terms into one -S in field order, since yt-dlp puts each later
    // -S in front of earlier ones.
    "Video" to listOf(
        SelectFieldDef(
            "resolution", "Resolution ceiling", "1080p", "caps the picked format at {value}",
            listOf(
                SelectOption("Best available", emptyList()),
                SelectOption("1080p", listOf("-S", "res:1080")),
                SelectOption("720p", listOf("-S", "res:720")),
                SelectOption("480p", listOf("-S", "res:480")),
                SelectOption("360p", listOf("-S", "res:360")),
                SelectOption("Smallest file", listOf("-S", "+size")),
            ),
        ),
        SelectFieldDef(
            "codec", "Prefer codec", "av01, then vp9", "sorts formats to prefer {value}",
            listOf(
                SelectOption("av01, then vp9", listOf("-S", "vcodec:av01")),
                SelectOption("vp9", listOf("-S", "vcodec:vp9")),
                SelectOption("h264 (most compatible)", listOf("-S", "vcodec:h264")),
                SelectOption("No preference", emptyList()),
            ),
        ),
        SelectFieldDef(
            "container", "Container", "mp4 (remux)", "repackages the result as {value}",
            listOf(
                SelectOption("Leave as downloaded", emptyList()),
                SelectOption("mp4 (remux)", listOf("--remux-video", "mp4")),
                SelectOption("mkv (remux)", listOf("--remux-video", "mkv")),
                SelectOption("mp4 (re-encode)", listOf("--recode-video", "mp4")),
            ),
        ),
        SelectFieldDef(
            "fps", "Frame rate", "Highest offered (60)", "frame-rate preference: {value}",
            listOf(
                SelectOption("Highest offered (60)", emptyList()),
                SelectOption("Cap at 30", listOf("-S", "fps:30")),
                SelectOption("No preference", emptyList()),
            ),
        ),
        ToggleFieldDef("chapters", "Embed chapters", true, listOf("--embed-chapters"), "chapter markers written into the file"),
        ToggleFieldDef("keepVideo", "Keep the video as well as the audio", false, listOf("-k"), "the merged/converted file's source parts aren't deleted"),
    ),
    "Audio" to listOf(
        ToggleFieldDef("extract", "Extract audio", false, listOf("-x"), "pull the audio stream out and drop the video"),
        SelectFieldDef(
            "audioCodec", "Codec", "opus (source, 160k)", "convert with ffmpeg to {value}",
            listOf(
                SelectOption("Keep source", emptyList()),
                SelectOption("opus (source, 160k)", listOf("--audio-format", "opus")),
                SelectOption("m4a / aac (source, 128k)", listOf("--audio-format", "m4a")),
                SelectOption("mp3 (converted)", listOf("--audio-format", "mp3")),
                SelectOption("flac (converted)", listOf("--audio-format", "flac")),
                SelectOption("wav (converted)", listOf("--audio-format", "wav")),
            ),
        ),
        SelectFieldDef(
            "audioQuality", "Quality", "0 — best", "target bitrate: {value}",
            listOf(
                SelectOption("0 — best", listOf("--audio-quality", "0")),
                SelectOption("2 — good", listOf("--audio-quality", "2")),
                SelectOption("5 — small", listOf("--audio-quality", "5")),
                SelectOption("320 kbps", listOf("--audio-quality", "320K")),
                SelectOption("192 kbps", listOf("--audio-quality", "192K")),
                SelectOption("128 kbps", listOf("--audio-quality", "128K")),
            ),
        ),
        // Scoped to ExtractAudio: stream-copying steps like EmbedThumbnail reject a filter.
        // CommandBuilder appends the encoder for the chosen codec.
        SelectFieldDef(
            "loudness", "Loudness", "Leave alone", "loudness normalisation: {value} (re-encodes the audio)",
            listOf(
                SelectOption("Leave alone", emptyList()),
                SelectOption("Normalise to -14 LUFS", listOf("--postprocessor-args", "ExtractAudio+ffmpeg_o:-af loudnorm=I=-14:TP=-1.5")),
                SelectOption("Normalise to -18 LUFS", listOf("--postprocessor-args", "ExtractAudio+ffmpeg_o:-af loudnorm=I=-18:TP=-1.5")),
            ),
        ),
        ToggleFieldDef("splitChapters", "Split by chapter", false, listOf("--split-chapters"), "one file per chapter"),
    ),
    // The subtitle fields only apply while the "Subtitles" or "Lyrics" chip is on (writeDescInfo always does).
    "Subs" to listOf(
        SelectFieldDef(
            "subLangs", "Languages offered", "en, en-orig", "languages: {value}",
            listOf(
                SelectOption("en", listOf("--sub-langs", "en")),
                SelectOption("en, en-orig", listOf("--sub-langs", "en,en-orig")),
                SelectOption("de", listOf("--sub-langs", "de")),
                SelectOption("es", listOf("--sub-langs", "es")),
                SelectOption("fr", listOf("--sub-langs", "fr")),
                SelectOption("pt", listOf("--sub-langs", "pt")),
                SelectOption("ja", listOf("--sub-langs", "ja")),
                SelectOption("ko", listOf("--sub-langs", "ko")),
                SelectOption("zh", listOf("--sub-langs", "zh")),
                SelectOption("All available", listOf("--sub-langs", "all")),
                SelectOption("None", emptyList()),
            ),
        ),
        ToggleFieldDef("autoSubs", "Auto-generated captions too", false, listOf("--write-auto-subs"), "includes machine-generated captions"),
        SelectFieldDef(
            "convertSubs", "Convert to", "srt", "subtitle format: {value}",
            listOf(
                SelectOption("Leave as-is (vtt)", emptyList()),
                SelectOption("srt", listOf("--convert-subs", "srt")),
                SelectOption("ass", listOf("--convert-subs", "ass")),
                SelectOption("lrc (lyrics)", listOf("--convert-subs", "lrc")),
            ),
        ),
        ToggleFieldDef(
            "writeDescInfo", "Write description and info json", false,
            listOf("--write-description", "--write-info-json"), "sidecar .description and .info.json files",
        ),
    ),
    "Network" to listOf(
        SelectFieldDef(
            "cookies", "Cookies", INHERIT, "cookies: {value}",
            listOf(
                SelectOption(INHERIT, emptyList(), inherit = true),
                SelectOption("None", emptyList()),
                SelectOption("cookies.txt (imported in Settings)", listOf("--cookies", COOKIES_FILE_TOKEN)),
            ),
        ),
        SelectFieldDef(
            "rate", "Rate limit", INHERIT, "download speed capped at {value}",
            listOf(
                SelectOption(INHERIT, emptyList(), inherit = true),
                // No flag at all: yt-dlp rejects -r 0 ("rate limit must be positive").
                SelectOption("Unlimited", emptyList()),
                SelectOption("8M", listOf("-r", "8M")),
                SelectOption("4M", listOf("-r", "4M")),
                SelectOption("1M", listOf("-r", "1M")),
                SelectOption("500K", listOf("-r", "500K")),
            ),
        ),
        SelectFieldDef(
            "frag", "Concurrent fragments", INHERIT, "{value} fragments in parallel",
            listOf(
                SelectOption(INHERIT, emptyList(), inherit = true),
                SelectOption("1", listOf("-N", "1")),
                SelectOption("4", listOf("-N", "4")),
                SelectOption("8", listOf("-N", "8")),
                SelectOption("16", listOf("-N", "16")),
            ),
        ),
        SelectFieldDef(
            "sleep", "Spacing between requests", INHERIT, "waits {value} between requests",
            listOf(
                SelectOption(INHERIT, emptyList(), inherit = true),
                SelectOption("None", emptyList()),
                SelectOption("1.5s", listOf("--sleep-requests", "1.5")),
                SelectOption("5s", listOf("--sleep-requests", "5")),
                SelectOption("10s", listOf("--sleep-requests", "10")),
            ),
        ),
        SelectFieldDef(
            "retries", "Retries", INHERIT, "retries {value} times",
            listOf(
                SelectOption(INHERIT, emptyList(), inherit = true),
                SelectOption("3", listOf("--retries", "3", "--fragment-retries", "3")),
                SelectOption("10", listOf("--retries", "10", "--fragment-retries", "10")),
                SelectOption("Infinite", listOf("--retries", "infinite", "--fragment-retries", "infinite")),
            ),
        ),
        SelectFieldDef(
            "agent", "User agent", INHERIT, "user agent: {value}",
            listOf(
                SelectOption(INHERIT, emptyList(), inherit = true),
                SelectOption("Default (yt-dlp)", emptyList()),
                SelectOption("Chrome on macOS", listOf("--user-agent", UA.CHROME_MAC)),
                SelectOption("Firefox on Windows", listOf("--user-agent", UA.FIREFOX_WIN)),
                SelectOption("Safari on iOS", listOf("--user-agent", UA.SAFARI_IOS)),
            ),
        ),
        SelectFieldDef(
            "geo", "Geo bypass", INHERIT, "geo-restriction handling: {value}",
            listOf(
                SelectOption(INHERIT, emptyList(), inherit = true),
                SelectOption("Off", emptyList()),
                SelectOption("Auto (proxy country)", listOf("--geo-bypass")),
                SelectOption("US", listOf("--geo-bypass-country", "US")),
                SelectOption("GB", listOf("--geo-bypass-country", "GB")),
                SelectOption("DE", listOf("--geo-bypass-country", "DE")),
                SelectOption("JP", listOf("--geo-bypass-country", "JP")),
            ),
        ),
        // Blank uses the Settings proxy; "direct"/"none" sends --proxy "", which yt-dlp reads as no proxy.
        TextFieldDef(
            "proxy", "Proxy for this download", "", "Settings proxy · \"direct\" = none", "proxy for this download: {value}",
        ) { v ->
            val t = v.trim()
            when {
                t.isEmpty() -> emptyList()
                isDirectProxy(t) -> listOf("--proxy", "")
                else -> listOf("--proxy", t)
            }
        },
    ),
    "Files" to listOf(
        SelectFieldDef(
            "trim", "Trim long filenames at", "120 characters", "filenames capped at {value}",
            listOf(
                SelectOption("80 characters", listOf("--trim-filenames", "80")),
                SelectOption("120 characters", listOf("--trim-filenames", "120")),
                SelectOption("200 characters", listOf("--trim-filenames", "200")),
                SelectOption("No limit", emptyList()),
            ),
        ),
    ),
    // Which part of the source is kept: a time range clip and SponsorBlock removal.
    "Segments" to listOf(
        // No argv of their own: CommandBuilder combines both into one --download-sections range.
        TextFieldDef("clipStart", "Clip start", "", "0:00 (leave blank for the start)", "starts at {value}") { emptyList() },
        TextFieldDef("clipEnd", "Clip end", "", "1:23:45 (leave blank for the end)", "ends at {value}") { emptyList() },
        SelectFieldDef(
            "sponsorblock", "Remove SponsorBlock segments", "Off", "strips {value} (community-submitted, sponsor.ajay.app)",
            listOf(
                SelectOption("Off", emptyList()),
                SelectOption("Sponsor segments", listOf("--sponsorblock-remove", "sponsor")),
                SelectOption("Sponsor + self-promo", listOf("--sponsorblock-remove", "sponsor,selfpromo")),
                SelectOption("Sponsor + intro/outro", listOf("--sponsorblock-remove", "sponsor,intro,outro")),
                SelectOption(
                    "All common categories",
                    listOf("--sponsorblock-remove", "sponsor,selfpromo,interaction,intro,outro,preview,music_offtopic"),
                ),
            ),
        ),
    ),
)

fun advField(tab: String, id: String): FieldDef = ADV_FIELDS.getValue(tab).first { it.id == id }

/** Global file-handling toggles, edited on the Library rules screen and mirrored in Advanced → Files. */
val FILE_FLAG_DEFS: List<ToggleFieldDef> = listOf(
    ToggleFieldDef("archive", "Remember what I already have", true, listOf("--download-archive"), "ids already downloaded are skipped"),
    ToggleFieldDef("restrict", "Plain ASCII filenames", false, listOf("--restrict-filenames"), "ASCII-only names, safe on any filesystem"),
    ToggleFieldDef("nooverwrite", "Never overwrite a file", true, listOf("--no-overwrites", "--no-post-overwrites"), "existing files are never clobbered, converted ones included"),
    ToggleFieldDef("continueDl", "Resume interrupted downloads", true, listOf("-c"), "a partial file picks up where it stopped"),
    ToggleFieldDef("partfolder", "Hide files until they are finished", true, listOf("--part", "--no-mtime"), "half-written files keep a .part name until they finish"),
)

// ── Settings → Access & network (global defaults) ──────────────────────────

val ACCESS_FIELDS: List<FieldDef> = listOf(
    SelectFieldDef(
        "rate", "Default rate limit", "4M", "download speed capped at {value}",
        listOf(
            SelectOption("Unlimited", emptyList()),
            SelectOption("8M", listOf("-r", "8M")),
            SelectOption("4M", listOf("-r", "4M")),
            SelectOption("1M", listOf("-r", "1M")),
            SelectOption("500K", listOf("-r", "500K")),
        ),
    ),
    SelectFieldDef(
        "sleep", "Spacing between requests", "1.5s", "waits {value} between requests",
        listOf(
            SelectOption("None", emptyList()),
            SelectOption("1.5s", listOf("--sleep-requests", "1.5")),
            SelectOption("5s", listOf("--sleep-requests", "5")),
            SelectOption("10s", listOf("--sleep-requests", "10")),
        ),
    ),
    SelectFieldDef(
        "throttle", "Restart if throttled below", "100K", "restarts a stalled download under {value}",
        listOf(
            SelectOption("Off", emptyList()),
            SelectOption("100K", listOf("--throttled-rate", "100K")),
            SelectOption("500K", listOf("--throttled-rate", "500K")),
        ),
    ),
    SelectFieldDef(
        "frag", "Concurrent fragments", "4", "{value} fragments in parallel",
        listOf(
            SelectOption("1", listOf("-N", "1")),
            SelectOption("4", listOf("-N", "4")),
            SelectOption("8", listOf("-N", "8")),
            SelectOption("16", listOf("-N", "16")),
        ),
    ),
    SelectFieldDef(
        "retries", "Retry count", "10", "retries {value} times",
        listOf(
            SelectOption("3", listOf("--retries", "3", "--fragment-retries", "3")),
            SelectOption("10", listOf("--retries", "10", "--fragment-retries", "10")),
            SelectOption("Infinite", listOf("--retries", "infinite", "--fragment-retries", "infinite")),
        ),
    ),
    SelectFieldDef(
        "agent", "User agent", "Default (yt-dlp)", "user agent: {value}",
        listOf(
            SelectOption("Default (yt-dlp)", emptyList()),
            SelectOption("Chrome on macOS", listOf("--user-agent", UA.CHROME_MAC)),
            SelectOption("Firefox on Windows", listOf("--user-agent", UA.FIREFOX_WIN)),
            SelectOption("Safari on iOS", listOf("--user-agent", UA.SAFARI_IOS)),
        ),
    ),
    SelectFieldDef(
        "cookies", "Cookies", "None", "cookies: {value}",
        listOf(
            SelectOption("None", emptyList()),
            SelectOption("cookies.txt (imported below)", listOf("--cookies", COOKIES_FILE_TOKEN)),
        ),
    ),
    SelectFieldDef(
        "auth", "Authentication", "None", "authentication: {value}",
        listOf(
            SelectOption("None", emptyList()),
            SelectOption(".netrc file", listOf("--netrc")),
        ),
    ),
    SelectFieldDef(
        "geo", "Geo restriction", "Off", "geo-restriction handling: {value}",
        listOf(
            SelectOption("Off", emptyList()),
            SelectOption("Auto (proxy country)", listOf("--geo-bypass")),
            SelectOption("US", listOf("--geo-bypass-country", "US")),
            SelectOption("GB", listOf("--geo-bypass-country", "GB")),
            SelectOption("DE", listOf("--geo-bypass-country", "DE")),
            SelectOption("JP", listOf("--geo-bypass-country", "JP")),
        ),
    ),
    TextFieldDef("proxy", "Proxy", "", "socks5://127.0.0.1:9050", "routed through {value}") { v ->
        if (v.trim().isNotEmpty()) listOf("--proxy", v.trim()) else emptyList()
    },
    SelectFieldDef(
        "ipv", "IP protocol", "Automatic", "IP protocol: {value}",
        listOf(
            SelectOption("Automatic", emptyList()),
            SelectOption("Force IPv4", listOf("-4")),
            SelectOption("Force IPv6", listOf("-6")),
        ),
    ),
    SelectFieldDef(
        "client", "Player client", "Automatic", "player client: {value}",
        listOf(
            SelectOption("Automatic", emptyList()),
            SelectOption("web_safari", listOf("--extractor-args", "youtube:player_client=web_safari")),
            SelectOption("ios", listOf("--extractor-args", "youtube:player_client=ios")),
            SelectOption("android", listOf("--extractor-args", "youtube:player_client=android")),
            SelectOption("tv", listOf("--extractor-args", "youtube:player_client=tv")),
        ),
    ),
)

fun defaultValue(def: FieldDef): JsonPrimitive = when (def) {
    is SelectFieldDef -> JsonPrimitive(def.default)
    is ToggleFieldDef -> JsonPrimitive(def.default)
    is TextFieldDef -> JsonPrimitive(def.default)
}

fun defaultFieldState(defs: List<FieldDef>): FieldState = defs.associate { it.id to defaultValue(it) }

fun defaultAdvancedState(): AdvancedState = ADV_TABS.associateWith { defaultFieldState(ADV_FIELDS.getValue(it)) }
