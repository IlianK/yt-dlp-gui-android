// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// Builds the exact argv yt-dlp runs with, plus the command sheet's segments, so the preview always
// matches what really runs. A line-by-line port of the desktop app's shared/commandBuilder.ts.
package io.github.iliank.ytdlpgui.core

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlin.math.pow

/** The option a stored select value stands for; an unknown label resolves to the field's default. */
fun selectedOption(def: SelectFieldDef, value: JsonPrimitive?): SelectOption? {
    val label = value?.takeIf { it.isString }?.contentOrNull
    return (if (label != null) def.options.firstOrNull { it.label == label } else null)
        ?: def.options.firstOrNull { it.label == def.default }
}

private fun resolveTokens(args: List<String>): List<String> =
    args.map { if (it == COOKIES_FILE_TOKEN) AppPaths.cookiesFile else it }

fun fieldArgs(def: FieldDef, value: JsonPrimitive?): List<String> = when (def) {
    is ToggleFieldDef -> if (value?.booleanOrNull == true) def.args else emptyList()
    is TextFieldDef -> def.argsFor(value?.takeIf { it.isString }?.contentOrNull ?: "")
    is SelectFieldDef -> resolveTokens(selectedOption(def, value)?.args ?: emptyList())
}

/** The label the UI shows for a value (a select's option, "on"/"off", or the text). */
fun fieldDisplay(def: FieldDef, value: JsonPrimitive?): String = when (def) {
    is ToggleFieldDef -> if (value?.booleanOrNull == true) "on" else "off"
    is TextFieldDef -> value?.takeIf { it.isString }?.contentOrNull?.trim()?.ifEmpty { null } ?: "(not set)"
    is SelectFieldDef -> selectedOption(def, value)?.label ?: def.default
}

fun fieldNote(def: FieldDef, value: JsonPrimitive?): String = def.note.replace("{value}", fieldDisplay(def, value))

fun isInherit(def: FieldDef, value: JsonPrimitive?): Boolean =
    def is SelectFieldDef && selectedOption(def, value)?.inherit == true

/** Readability-only quoting for the command sheet (spaces, empty values like --proxy ""). Not shell-safe. */
fun quoteForDisplay(arg: String): String =
    if (arg.isEmpty() || Regex("[\\s\"]").containsMatchIn(arg)) "\"" + arg.replace("\"", "\\\"") + "\"" else arg

private val SHELL_SAFE = Regex("^[A-Za-z0-9_@%+:,./-][A-Za-z0-9_@%+=:,./-]*$")

/** POSIX single-quoting for any non-trivial argument, so a pasted command runs exactly this argv. */
fun shellQuote(arg: String): String =
    if (SHELL_SAFE.matches(arg)) arg else "'" + arg.replace("'", "'\\''") + "'"

/** Splits a static flag list into options (flag plus its values) for per-option dedup. Only for argv
 *  this file owns (EXTRAS): a user value starting with '-' would be misread. */
private fun optionGroups(args: List<String>): List<List<String>> {
    val groups = mutableListOf<MutableList<String>>()
    for (a in args) {
        if (a.startsWith("-") || groups.isEmpty()) groups.add(mutableListOf(a)) else groups.last().add(a)
    }
    return groups
}

/** The --playlist-items value. yt-dlp rejects whitespace and empty entries in it. */
fun playlistItems(range: String?): String =
    (range ?: "").replace(Regex("\\s+"), "").split(",").filter { it.isNotEmpty() }.joinToString(",").ifEmpty { "1-20" }

/** Loudnorm can't run on a stream copy, which ExtractAudio does when the codec matches, so the encoder is
 *  passed explicitly ("Keep source" gets no loudnorm; opus uses 160k, not ffmpeg's 96k). */
private fun loudnessArgs(base: List<String>, audio: FieldState): List<String> {
    if (base.size != 2) return emptyList()
    val codec = fieldArgs(advField("Audio", "audioCodec"), audio["audioCodec"]).getOrNull(1)
    val quality = fieldArgs(advField("Audio", "audioQuality"), audio["audioQuality"]).getOrNull(1) ?: "0"
    val kbps = Regex("^(\\d+)K$", RegexOption.IGNORE_CASE).find(quality)?.groupValues?.get(1)
    val bitrate = if (kbps != null) listOf("-b:a", "${kbps}k") else emptyList()
    val encoder = when (codec) {
        "opus" -> listOf("-c:a", "libopus", "-b:a", "${kbps ?: 160}k")
        "m4a" -> listOf("-c:a", "aac") + bitrate
        "mp3" -> listOf("-c:a", "libmp3lame") + (if (kbps != null) bitrate else listOf("-q:a", quality))
        "flac" -> listOf("-c:a", "flac")
        "wav" -> listOf("-c:a", "pcm_s16le")
        else -> null
    } ?: return emptyList()
    return listOf(base[0], "${base[1]} ${encoder.joinToString(" ")}")
}

private fun rateBytes(value: String?): Double {
    val m = Regex("^(\\d+(?:\\.\\d+)?)([KMG]?)$", RegexOption.IGNORE_CASE).find(value ?: "") ?: return Double.POSITIVE_INFINITY
    val unit = m.groupValues[2].ifEmpty { " " }.uppercase()
    return m.groupValues[1].toDouble() * 1024.0.pow(" KMG".indexOf(unit))
}

fun joinPath(vararg parts: String): String =
    parts.map { it.trim() }
        .filter { it.isNotEmpty() }
        .mapIndexed { i, p -> if (i == 0) p.replace(Regex("/+$"), "") else p.replace(Regex("^/+|/+$"), "") }
        .joinToString("/")

fun archivePath(libraryRoot: String): String = joinPath(libraryRoot, "archive.txt")

private const val FALLBACK_FILENAME = "%(title)s [%(id)s]"

/** A rule token as a path inside the library folder. A typed "../../DCIM", "/storage/emulated/0/DCIM" or "~/x" would
 *  otherwise send downloads outside it (yt-dlp lets an absolute -o override -P): backslashes become "/", and empty,
 *  "." and ".." parts, drive letters and a leading "~" are dropped. Each part is trimmed. Same as the desktop's safeToken. */
fun safeToken(token: String): String = token
    .replace('\\', '/')
    .split('/')
    .map { it.trim().trimStart('~').trim() }
    .filter { it.isNotEmpty() && it != "." && it != ".." && !Regex("^[A-Za-z]:$").matches(it) }
    .joinToString("/")

/** The last token is the filename; a rule that is empty or ends in a plain folder gets a fallback. */
private fun withFilename(tokens: List<String>): List<String> {
    val real = tokens.map(::safeToken).filter { it.isNotEmpty() }
    val last = real.lastOrNull()
    return if (last != null && last.contains("%(")) real else real + FALLBACK_FILENAME
}

/** Applies the playlist-folder choice to the output path tokens. */
fun resolveOutputTokens(baseTokens: List<String>, isPlaylist: Boolean, playlist: PlaylistOptions?): List<String> {
    if (isPlaylist && playlist?.folder == PlFolder.PER_PLAYLIST) {
        return listOf("%(playlist)s") + withFilename(baseTokens)
    }
    if (isPlaylist && playlist?.folder == PlFolder.FLAT) {
        // Keep the rule's leading plain folders (its category, e.g. "Music") and the filename.
        val tokens = withFilename(baseTokens)
        val lead = mutableListOf<String>()
        for (t in tokens.dropLast(1)) {
            if (t.contains("%(")) break
            lead.add(t)
        }
        return lead + uniqueFilename(tokens.last())
    }
    return baseTokens
}

/** Flattened, same-titled items would share one file; the video id keeps each name distinct. */
private fun uniqueFilename(token: String): String =
    if (Regex("%\\(id\\b").containsMatchIn(token)) token else "$token [%(id)s]"

/** The rule as a template relative to the library root. */
fun relativeTemplate(tokens: List<String>): String = withFilename(tokens).joinToString("/") + ".%(ext)s"

fun outputTemplate(libraryRoot: String, tokens: List<String>): String = joinPath(libraryRoot, relativeTemplate(tokens))

/** Per-chapter files: same folder and base name as the main file, relative to the library root. */
fun chapterTemplate(tokens: List<String>): String {
    val t = withFilename(tokens)
    return (t.dropLast(1) + "${t.last()} - %(section_number)03d %(section_title)s").joinToString("/") + ".%(ext)s"
}

/** The folder a job's file will land in (everything but the final filename token). */
fun destFolder(spec: DownloadSpec): String {
    val tokens = withFilename(resolveOutputTokens(spec.tokens, spec.isPlaylist, spec.playlist))
    return joinPath(spec.libraryRoot, tokens.dropLast(1).joinToString("/")) + "/"
}

fun buildDownloadCommand(spec: DownloadSpec, access: FieldState): BuiltCommand {
    val segments = mutableListOf(CommandSegment("yt-dlp", "bin"))
    val argv = mutableListOf<String>()
    val seen = HashSet<String>()

    // One call = one segment in the sheet. Dedup is per option (a flag plus its values).
    fun pushGroups(groups: List<List<String>>, note: String? = null) {
        val fresh = groups.filter { g ->
            if (g.isEmpty()) return@filter false
            seen.add(g.joinToString("\u0000"))
        }
        if (fresh.isEmpty()) return
        val args = fresh.flatten()
        argv.addAll(args)
        segments.add(CommandSegment(args.joinToString(" ") { quoteForDisplay(it) }, "flag", note))
    }

    fun push(args: List<String>, note: String? = null) = pushGroups(listOf(args), note)

    push(listOf("--ignore-config"), "config files are not read, so this command is everything that runs")

    val audio = spec.advanced.tab("Audio")
    // With -x, Video tab flags are skipped; without it, the Audio tab's codec/quality/loudness are skipped.
    val extractingAudio = audio["extract"]?.booleanOrNull == true
    val subtitleFields = setOf("subLangs", "autoSubs", "convertSubs")
    val fetchingSubs = spec.extras["sub"] == true || spec.extras["lyrics"] == true
    val tabsToApply = if (extractingAudio) listOf("Audio", "Subs") else listOf("Video", "Audio", "Subs")
    for (tab in tabsToApply) {
        val sortKeys = mutableListOf<String>()
        val sortNotes = mutableListOf<String>()
        for (def in ADV_FIELDS.getValue(tab)) {
            if (def.id in subtitleFields && !fetchingSubs) continue
            // The Lyrics chip converts to lrc itself; a second --convert-subs would contradict it.
            if (def.id == "convertSubs" && (extractingAudio || spec.extras["lyrics"] == true)) continue
            if (!extractingAudio && tab == "Audio" && def.id in setOf("audioCodec", "audioQuality", "loudness")) continue
            val value = spec.advanced.tab(tab)[def.id]
            val args = if (def.id == "loudness") loudnessArgs(fieldArgs(def, value), audio) else fieldArgs(def, value)
            if (args.firstOrNull() == "-S") {
                sortKeys.addAll(args.drop(1))
                sortNotes.add(fieldNote(def, value))
                continue
            }
            push(args, fieldNote(def, value))
        }
        // One combined -S in field order: yt-dlp puts each later -S in front of earlier ones.
        if (sortKeys.isNotEmpty()) push(listOf("-S", sortKeys.joinToString(",")), sortNotes.joinToString("; "))
    }

    // Network: the per-download choice wins; inherit or blank falls back to Settings → Access & network.
    val network = spec.advanced.tab("Network")
    for (def in ADV_FIELDS.getValue("Network")) {
        val value = network[def.id]
        val blankText = def is TextFieldDef && (value?.takeIf { it.isString }?.contentOrNull?.isBlank() ?: true)
        if (isInherit(def, value) || blankText) {
            val accessDef = ACCESS_FIELDS.firstOrNull { it.id == def.id }
            if (accessDef != null) push(fieldArgs(accessDef, access[def.id]), fieldNote(accessDef, access[def.id]))
        } else {
            push(fieldArgs(def, value), fieldNote(def, value))
        }
    }
    // Access-only fields with no per-download override.
    for (def in ACCESS_FIELDS) {
        if (ADV_FIELDS.getValue("Network").any { it.id == def.id }) continue
        val args = fieldArgs(def, access[def.id])
        // A rate limit at or below the throttle floor would trip the guard over and over.
        val rIdx = argv.indexOf("-r")
        val rate = if (rIdx >= 0) rateBytes(argv.getOrNull(rIdx + 1)) else Double.POSITIVE_INFINITY
        if (args.firstOrNull() == "--throttled-rate" && rate <= rateBytes(args.getOrNull(1))) continue
        push(args, fieldNote(def, access[def.id]))
    }

    val toWav = extractingAudio && fieldArgs(advField("Audio", "audioCodec"), audio["audioCodec"]).contains("wav")
    for (extra in EXTRAS) {
        if (spec.extras[extra.key] != true) continue
        if (extra.key == "cover" && toWav) {
            push(listOf("--write-thumbnail"), "WAV can't hold artwork, so the cover is saved next to the file")
            continue
        }
        var groups = optionGroups(extra.args)
        // An .lrc can't be muxed into a video, so with Lyrics on the subtitles stay separate files.
        if (extra.key == "sub" && spec.extras["lyrics"] == true) groups = groups.filter { it[0] != "--embed-subs" }
        pushGroups(groups, extra.note)
    }
    // Chapter files are stream copies; an embedded cover is a picture stream audio containers can't take.
    if (extractingAudio && argv.contains("--split-chapters") && argv.contains("--embed-thumbnail")) {
        push(listOf("--postprocessor-args", "SplitChapters+ffmpeg_o:-map -0:v?"), "chapter files leave out the cover picture")
    }

    val pl = spec.playlist
    if (spec.isPlaylist && pl != null) {
        if (pl.mode == "all") push(listOf("--yes-playlist"), "treat the link as a playlist, not the single video in it")
        if (pl.mode == "range") push(listOf("--playlist-items", playlistItems(pl.range)), "only these positions in the playlist")
        // The archive alone makes these "only new": it skips known ids and carries on, whatever the order.
        if (pl.mode == "new" || pl.mode == "watch") {
            push(listOf("--download-archive", archivePath(spec.libraryRoot)), "ids already fetched are skipped; everything else downloads")
        }
        if (pl.order == PlOrder.REVERSE) push(listOf("--playlist-reverse"), "start at the oldest item")
        if (pl.order == PlOrder.RANDOM) push(listOf("--playlist-random"), "shuffle the order")
    }

    for (def in FILE_FLAG_DEFS) {
        val on = spec.fileFlags[def.id]
        if (def.id == "archive") {
            if (on) push(listOf("--download-archive", archivePath(spec.libraryRoot)), def.note)
            continue
        }
        if (def.id == "nooverwrite") {
            // Always one of the two: yt-dlp's default keeps the file but may re-run postprocessors on it.
            // --no-post-overwrites: converting audio (-x) would otherwise replace an existing file of the same name.
            push(
                if (on) listOf("--no-overwrites", "--no-post-overwrites") else listOf("--force-overwrites"),
                if (on) def.note else "existing files are always redone from scratch, never half-skipped (partial downloads restart too)",
            )
            continue
        }
        // --force-overwrites implies --no-continue in yt-dlp, so -c would be ignored.
        if (def.id == "continueDl" && !spec.fileFlags.nooverwrite) continue
        if (!on) continue
        push(def.args, def.note)
    }

    val files = spec.advanced.tab("Files")
    val trim = advField("Files", "trim")
    push(fieldArgs(trim, files["trim"]), fieldNote(trim, files["trim"]))

    val segs = spec.advanced.tab("Segments")
    val sponsorblock = advField("Segments", "sponsorblock")
    push(fieldArgs(sponsorblock, segs["sponsorblock"]), fieldNote(sponsorblock, segs["sponsorblock"]))

    // Clip start/end are separate fields but yt-dlp takes one range, so they are read together here.
    val clipStart = segs.str("clipStart")?.trim() ?: ""
    val clipEnd = segs.str("clipEnd")?.trim() ?: ""
    if (clipStart.isNotEmpty() || clipEnd.isNotEmpty()) {
        push(
            listOf("--download-sections", "*${clipStart.ifEmpty { "0" }}-${clipEnd.ifEmpty { "inf" }}"),
            "only ${clipStart.ifEmpty { "the start" }} to ${clipEnd.ifEmpty { "the end" }} is kept",
        )
        push(listOf("--force-keyframes-at-cuts"), "re-encodes just enough to cut exactly on the times above")
    }

    val tokens = resolveOutputTokens(spec.tokens, spec.isPlaylist, spec.playlist)
    // -P keeps the root out of the template, so --trim-filenames only shortens the rule's part.
    push(listOf("-P", spec.libraryRoot.trim().replace(Regex("/+$"), "").ifEmpty { "/" }), "the library folder")
    push(listOf("-o", relativeTemplate(tokens)), "the library rule, as an output template")
    if (argv.contains("--split-chapters")) {
        push(listOf("-o", "chapter:" + chapterTemplate(tokens)), "per-chapter files land next to the full one")
    }

    segments.add(CommandSegment(spec.url.ifEmpty { "URL" }, "url", "the link you pasted"))
    argv.add(spec.url)

    val notes = segments.filter { it.kind == "flag" && !it.note.isNullOrEmpty() }
        .map { FlagNote(it.text.split(" ")[0], it.note!!) }

    return BuiltCommand(argv, segments, notes)
}

/** Args for the given access ids, a per-download Network value winning over Settings as in downloads. */
fun accessArgs(ids: List<String>, access: FieldState, network: FieldState? = null): List<String> {
    val out = mutableListOf<String>()
    for (id in ids) {
        val accessDef = ACCESS_FIELDS.firstOrNull { it.id == id }
        val netDef = ADV_FIELDS.getValue("Network").firstOrNull { it.id == id }
        val value = network?.get(id)
        val blankText = netDef is TextFieldDef && (value?.takeIf { it.isString }?.contentOrNull?.isBlank() ?: true)
        if (netDef != null && network != null && !isInherit(netDef, value) && !blankText) out.addAll(fieldArgs(netDef, value))
        else if (accessDef != null) out.addAll(fieldArgs(accessDef, access[id]))
    }
    return out
}

private val LOOKUP_FIELD_IDS = listOf("cookies", "auth", "agent", "geo", "proxy", "ipv", "client", "sleep")

/** Access values a metadata lookup needs to reach the same content a download would. */
fun lookupArgs(access: FieldState, network: FieldState? = null): List<String> = accessArgs(LOOKUP_FIELD_IDS, access, network)

/** The copy-pasteable command: the real argv, shell-quoted (not the sheet's display text). */
fun commandLine(built: BuiltCommand): String = (listOf("yt-dlp") + built.argv).joinToString(" ") { shellQuote(it) }
