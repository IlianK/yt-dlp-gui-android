// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// Values the screens show that are worked out from state (port of the relevant parts of src/state/derive.ts).
package io.github.iliank.ytdlpgui.core

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.util.UUID

/** Same quoting the command sheet uses, so a chip reads exactly like that part of the command. */
fun argsText(args: List<String>): String = args.joinToString(" ") { quoteForDisplay(it) }

private fun substitutePath(root: String, tokens: List<String>, ext: String, valueFor: (String) -> String): String {
    // The trailing %(ext)s must be swapped first: the generic field regex below would match it too.
    val withExt = outputTemplate(root, tokens).replace(Regex("\\.%\\(ext\\)s$"), ".$ext")
    return Regex("%\\([^)]+\\)s").replace(withExt) { valueFor(it.value) }
}

fun substitutedExample(root: String, tokens: List<String>, sample: Map<String, String> = SAMPLE_VALUES, ext: String = "ext"): String =
    substitutePath(root, tokens, ext) { m -> sample[m] ?: m.replace(Regex("[%()]"), "") }

/** A field value as yt-dlp writes it into a path: "/" and "\" become "⧸"/"⧹", or "_" with --restrict-filenames. */
fun pathSafeValue(value: String, restrict: Boolean): String =
    value.replace(Regex("[/\\\\]")) { if (restrict) "_" else if (it.value == "/") "⧸" else "⧹" }

private fun knownFields(meta: ResolvedMeta, restrict: Boolean): Map<String, String> {
    val raw = mutableMapOf<String, String>()
    if (meta.uploader.isNotEmpty() && !Regex("^Unknown( uploader)?$").matches(meta.uploader) && meta.uploader != meta.site) {
        raw["uploader"] = meta.uploader
        raw["channel"] = meta.uploader
    }
    when (meta) {
        is ResolvedSingle -> {
            raw["title"] = meta.title
            meta.videoId?.let { raw["id"] = it }
            Regex("(\\d{4})$").find(meta.date)?.let { raw["upload_date>%Y"] = it.groupValues[1] }
        }
        is ResolvedPlaylist -> {
            raw["playlist"] = meta.title
            raw["playlist_title"] = meta.title
        }
    }
    return raw.mapValues { pathSafeValue(it.value, restrict) }
}

/** Renders one %(...)s field as yt-dlp would: the first known alternative, else its |default,
 *  else a <placeholder> for a value only the download will know. */
fun previewField(token: String, known: Map<String, String>): String {
    val inner = token.substring(2, token.length - 2)
    val bar = inner.indexOf('|')
    val fields = (if (bar == -1) inner else inner.substring(0, bar)).split(",").map { it.trim() }
    for (f in fields) known[f]?.takeIf { it.isNotEmpty() }?.let { return it }
    if (bar != -1) return inner.substring(bar + 1)
    val parts = fields[0].split(">")
    return "<${if (parts.getOrNull(1) == "%Y") "year" else parts[0]}>"
}

/** The file extension the current draft will most likely produce. */
fun guessExtension(advanced: AdvancedState, resolved: ResolvedMeta?): String {
    val audio = advanced.tab("Audio")
    if (audio.bool("extract")) {
        val codec = audio.str("audioCodec") ?: ""
        Regex("^(opus|m4a|mp3|flac|wav)").find(codec)?.let { return it.groupValues[1] }
        val source = (resolved as? ResolvedSingle)?.formats?.firstOrNull()?.code ?: ""
        return when {
            Regex("mp4a|aac").containsMatchIn(source) -> "m4a"
            source.contains("vorbis") -> "ogg"
            source.contains("mp3") -> "mp3"
            else -> "opus"
        }
    }
    val video = advanced.tab("Video")
    val container = video.str("container") ?: ""
    if (container.startsWith("mkv")) return "mkv"
    if (container.startsWith("mp4")) return "mp4"
    return if ((video.str("codec") ?: "").startsWith("h264")) "mkv" else "webm"
}

/** Where the current draft's file will land, filled in with what the probe told us. */
fun downloadExample(
    libraryRoot: String, ruleTokens: List<String>, isPlaylist: Boolean, playlist: PlaylistOptions,
    advanced: AdvancedState, resolved: ResolvedMeta?, restrict: Boolean,
): String {
    val tokens = resolveOutputTokens(ruleTokens, isPlaylist, playlist)
    val ext = guessExtension(advanced, resolved)
    if (resolved == null) return substitutedExample(libraryRoot, tokens, SAMPLE_VALUES, ext)
    val known = knownFields(resolved, restrict)
    return substitutePath(libraryRoot, tokens, ext) { previewField(it, known) }
}

/** Which format row (audio as-is / converted / video + audio) the draft's Audio settings amount to. */
fun formatIndexFor(advanced: AdvancedState): Int {
    val audio = advanced.tab("Audio")
    if (!audio.bool("extract")) return 2
    return if (audio.str("audioCodec") == "Keep source") 0 else 1
}

/** The codec the "converted" row stands for: the draft's own when it already converts, else opus. */
fun convertedAudioCodec(advanced: AdvancedState): String {
    val codec = advanced.tab("Audio").str("audioCodec")
    return if (codec != null && codec != "Keep source") codec else "opus (source, 160k)"
}

fun pickFormat(advanced: AdvancedState, index: Int): AdvancedState = when (index) {
    0 -> advanced.with("Audio", "extract", JsonPrimitive(true)).with("Audio", "audioCodec", JsonPrimitive("Keep source"))
    1 -> advanced.with("Audio", "extract", JsonPrimitive(true)).with("Audio", "audioCodec", JsonPrimitive(convertedAudioCodec(advanced)))
    else -> advanced.with("Audio", "extract", JsonPrimitive(false))
}

/** Rough playlist size from total duration and target format; --flat-playlist carries no per-video size. */
fun approxPlaylistSize(resolved: ResolvedMeta?, advanced: AdvancedState): String? {
    val pl = resolved as? ResolvedPlaylist ?: return null
    if (pl.totalDurationSec <= 0) return null
    val audio = advanced.tab("Audio")
    val kbps: Int = if (audio.bool("extract")) {
        val codec = audio.str("audioCodec") ?: ""
        val quality = audio.str("audioQuality") ?: ""
        val explicit = Regex("^(\\d+) kbps$").find(quality)?.groupValues?.get(1)?.toInt()
        when {
            codec.startsWith("flac") -> 900
            codec.startsWith("wav") -> 1411
            codec == "Keep source" -> 160
            explicit != null -> explicit
            quality.startsWith("2") -> 128
            quality.startsWith("5") -> 96
            Regex("opus|m4a|aac").containsMatchIn(codec) -> 160
            else -> 192
        }
    } else {
        when (advanced.tab("Video").str("resolution")) {
            "1080p" -> 4500
            "720p" -> 2500
            "480p" -> 1200
            "360p" -> 700
            "Smallest file" -> 600
            else -> 6000
        }
    }
    return formatBytes(pl.totalDurationSec * kbps * 1000 / 8)
}

private fun accessLabel(access: FieldState, id: String): String {
    val def = ACCESS_FIELDS.firstOrNull { it.id == id } ?: return ""
    return fieldDisplay(def, access[id])
}

data class ThrottleGuard(val state: String, val text: String)

fun throttleGuard(access: FieldState): ThrottleGuard {
    val sleep = accessLabel(access, "sleep")
    val throttle = accessLabel(access, "throttle")
    val frag = accessLabel(access, "frag")
    val on = mutableListOf<String>()
    val off = mutableListOf<String>()
    if (sleep.isNotEmpty() && sleep != "None") on.add("requests are spaced $sleep apart") else off.add("requests aren't spaced out")
    if (throttle.isNotEmpty() && throttle != "Off") on.add("a download that drops below $throttle/s restarts itself rather than crawling")
    else off.add("a stalled download isn't restarted")
    val frags = "$frag fragment${if (frag == "1") "" else "s"} download${if (frag == "1") "s" else ""} at a time"
    return when {
        off.isEmpty() -> ThrottleGuard("on", "Throttling guard is on: ${on.joinToString(", and ")}; $frags. This is what keeps long channel runs from being cut off.")
        on.isEmpty() -> ThrottleGuard("off", "Throttling guard is off: ${off.joinToString(" and ")}, so long channel runs are more likely to be cut off; $frags.")
        else -> ThrottleGuard("partly on", "Throttling guard is partly on: ${on[0]}, but ${off[0]}; $frags.")
    }
}

/** Command parts that come from Settings and Library rules rather than from a preset. */
private fun globalFlagTexts(settings: AppSettings): Set<String> {
    val out = mutableSetOf<String>()
    for (def in ACCESS_FIELDS) {
        val args = fieldArgs(def, settings.access[def.id])
        if (args.isNotEmpty()) out.add(argsText(args))
    }
    for (def in FILE_FLAG_DEFS) out.add(argsText(def.args))
    out.add("--force-overwrites")
    out.add("--ignore-config")
    out.add(argsText(listOf("--download-archive", archivePath(settings.libraryRoot))))
    return out
}

/** A preset card's flag chips, from the command that preset really builds, minus what every preset shares. */
fun presetFlagChips(p: Preset, rules: List<LibraryRule>, settings: AppSettings): List<String> {
    val rule = rules.firstOrNull { it.key == p.ruleKey } ?: rules.firstOrNull()
    val built = buildDownloadCommand(
        DownloadSpec(
            url = "", isPlaylist = false, presetKey = p.key, ruleKey = rule?.key ?: p.ruleKey, tokens = rule?.tokens ?: emptyList(),
            extras = p.extras, advanced = p.advanced, fileFlags = settings.fileFlags, libraryRoot = settings.libraryRoot,
        ),
        settings.access,
    )
    val global = globalFlagTexts(settings)
    return built.segments
        .filter { it.kind == "flag" && !Regex("^-[oP] ").containsMatchIn(it.text) && it.text !in global }
        .map { it.text }
}

/** The History/Archive kind, from the command; the queue icon doesn't tell for batch or playlist jobs. */
fun kindFromSpec(spec: DownloadSpec): String {
    if (spec.advanced.tab("Audio")["extract"]?.booleanOrNull != true) return "Video"
    return if (spec.presetKey == "podcast" || spec.ruleKey == "podcast") "Podcast" else "Audio"
}

fun historyEntryFromJob(job: QueueJob, spec: DownloadSpec): HistoryEntry = HistoryEntry(
    id = UUID.randomUUID().toString(), `when` = System.currentTimeMillis(), title = job.title, kind = kindFromSpec(spec),
    dest = job.dest, sourceUrl = job.url, videoId = job.videoId, presetKey = spec.presetKey, ruleKey = spec.ruleKey,
)

/** The ids this job wrote to archive.txt, kept apart from History so they outlive clearing it. */
fun archiveMetaFromJob(job: QueueJob, spec: DownloadSpec): List<ArchiveMeta> {
    val kind = kindFromSpec(spec)
    val now = System.currentTimeMillis()
    if (job.archivedItems.isNotEmpty()) {
        return job.archivedItems.map { ArchiveMeta(it.videoId, it.title, kind, it.dest, job.url, now) }
    }
    return job.videoId?.let { listOf(ArchiveMeta(it, job.title, kind, job.dest, job.url, now)) } ?: emptyList()
}

fun newKey(prefix: String): String = prefix + "_" + System.currentTimeMillis().toString(36) + UUID.randomUUID().toString().take(4)
