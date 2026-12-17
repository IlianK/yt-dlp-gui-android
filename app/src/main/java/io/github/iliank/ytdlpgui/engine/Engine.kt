// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// yt-dlp, Python and ffmpeg as bundled by youtubedl-android: start-up, version and updates, link lookups
// and download runs. The desktop app's electron/ytdlpBin.ts, minus the parts Android does differently.
package io.github.iliank.ytdlpgui.engine

import android.content.Context
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import io.github.iliank.ytdlpgui.core.FormatRow
import io.github.iliank.ytdlpgui.core.PRIVATE_VIDEO_RE
import io.github.iliank.ytdlpgui.core.ResolvedMeta
import io.github.iliank.ytdlpgui.core.ResolvedPlaylist
import io.github.iliank.ytdlpgui.core.ResolvedSingle
import io.github.iliank.ytdlpgui.core.SEARCH_RESULTS
import io.github.iliank.ytdlpgui.core.SearchHit
import io.github.iliank.ytdlpgui.core.formatBytes
import io.github.iliank.ytdlpgui.core.formatCount
import io.github.iliank.ytdlpgui.core.formatDuration
import io.github.iliank.ytdlpgui.core.formatUploadDate
import io.github.iliank.ytdlpgui.core.isPlaylistUrl
import io.github.iliank.ytdlpgui.data.Archive
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

data class EngineState(
    val status: String = "starting", // starting | ready | failed
    val version: String? = null,
    val latest: String? = null,
    val updating: Boolean = false,
    val message: String? = null,
    val error: String? = null,
)

sealed interface RunResult {
    data object Ok : RunResult
    data object Canceled : RunResult
    data class Failed(val message: String) : RunResult
}

sealed interface ProbeResult {
    data class Ok(val meta: ResolvedMeta) : ProbeResult
    data class Err(val error: String) : ProbeResult
}

sealed interface SearchResult {
    data class Ok(val hits: List<SearchHit>) : SearchResult
    data class Err(val error: String) : SearchResult
}

object Engine {
    private const val TAG = "Engine"
    private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }
    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state.asStateFlow()
    private val ready = CompletableDeferred<Boolean>()

    /** Unpacks Python/ffmpeg on first run (a few seconds), then reads the yt-dlp version. */
    suspend fun init(context: Context) = withContext(Dispatchers.IO) {
        try {
            YoutubeDL.getInstance().init(context)
            FFmpeg.getInstance().init(context)
            _state.update { it.copy(status = "ready") }
            ready.complete(true)
            _state.update { it.copy(version = readVersion(context)) }
        } catch (e: Throwable) {
            Log.e(TAG, "init failed", e)
            _state.update { it.copy(status = "failed", error = e.message ?: e.toString()) }
            ready.complete(false)
        }
    }

    suspend fun awaitReady(): Boolean = ready.await()

    private fun readVersion(context: Context): String? {
        YoutubeDL.version(context)?.let { return it }
        // Never updated in-app: ask the bundled copy itself.
        return try {
            val req = YoutubeDLRequest(emptyList()).addOption("--version")
            YoutubeDL.getInstance().execute(req, null, null).out.trim().lines().firstOrNull()
        } catch (e: Exception) {
            null
        }
    }

    private fun channelApi(channel: String): String = when (channel) {
        "nightly" -> "https://api.github.com/repos/yt-dlp/yt-dlp-nightly-builds/releases/latest"
        "master" -> "https://api.github.com/repos/yt-dlp/yt-dlp-master-builds/releases/latest"
        else -> "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"
    }

    /** The newest release tag on the channel, or null if GitHub can't be reached. */
    suspend fun checkLatest(channel: String): String? = withContext(Dispatchers.IO) {
        try {
            val conn = URL(channelApi(channel)).openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "yt-dlp-gui-android")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val tag = lenientJson.parseToJsonElement(body).jsonObject["tag_name"]?.jsonPrimitive?.contentOrNull
            _state.update { it.copy(latest = tag) }
            tag
        } catch (e: Exception) {
            Log.w(TAG, "latest check failed", e)
            null
        }
    }

    /** True when [latest] is a newer yt-dlp than [current] ("2026.03.01" vs "2025.11.12", nightly suffixes included). */
    fun isNewer(latest: String?, current: String?): Boolean {
        if (latest.isNullOrBlank() || current.isNullOrBlank()) return false
        val a = latest.split('.').map { it.toLongOrNull() ?: 0L }
        val b = current.split('.').map { it.toLongOrNull() ?: 0L }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0L }
            val y = b.getOrElse(i) { 0L }
            if (x != y) return x > y
        }
        return false
    }

    suspend fun update(context: Context, channel: String): String = withContext(Dispatchers.IO) {
        if (!awaitReady()) return@withContext "yt-dlp isn't available, so it can't be updated."
        _state.update { it.copy(updating = true, message = null) }
        val ch = when (channel) {
            "nightly" -> YoutubeDL.UpdateChannel.NIGHTLY
            "master" -> YoutubeDL.UpdateChannel.MASTER
            else -> YoutubeDL.UpdateChannel.STABLE
        }
        val msg = try {
            when (YoutubeDL.getInstance().updateYoutubeDL(context, ch)) {
                YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "yt-dlp is already up to date."
                else -> "yt-dlp updated."
            }
        } catch (e: Exception) {
            "Update failed: ${e.message ?: e}"
        }
        val v = YoutubeDL.version(context) ?: readVersion(context)
        _state.update { it.copy(updating = false, version = v, message = msg) }
        msg
    }

    /** One yt-dlp run. Every output line (stdout and stderr together) goes to [onLine] as it arrives. */
    suspend fun run(argv: List<String>, processId: String, onLine: (String) -> Unit): RunResult = withContext(Dispatchers.IO) {
        if (!awaitReady()) return@withContext RunResult.Failed("yt-dlp couldn't start on this phone: ${_state.value.error}")
        // The url is the last argument; youtubedl-android appends its own options before ours.
        val url = argv.last()
        val req = YoutubeDLRequest(url).addCommands(argv.dropLast(1) + listOf("--newline", "--no-color", "--no-warnings", "--verbose"))
        try {
            YoutubeDL.getInstance().execute(req, processId, true) { _, _, line -> onLine(line) }
            RunResult.Ok
        } catch (e: YoutubeDL.CanceledException) {
            RunResult.Canceled
        } catch (e: InterruptedException) {
            RunResult.Canceled
        } catch (e: Exception) {
            RunResult.Failed(e.message?.trim()?.lines()?.lastOrNull { it.isNotBlank() } ?: "yt-dlp exited with an error")
        }
    }

    fun cancel(processId: String) {
        try {
            YoutubeDL.getInstance().destroyProcessById(processId)
        } catch (e: Exception) {
            Log.w(TAG, "cancel failed", e)
        }
    }

    /** Runs yt-dlp and returns stdout, stopping it after [timeoutMs]. */
    private suspend fun capture(args: List<String>, url: String, timeoutMs: Long): Triple<Boolean, String, String> = coroutineScope {
        val pid = "probe-" + UUID.randomUUID()
        val work = async(Dispatchers.IO) {
            try {
                val res = YoutubeDL.getInstance().execute(YoutubeDLRequest(url).addCommands(args), pid, false, null)
                Triple(true, res.out, res.err)
            } catch (e: Exception) {
                Triple(false, "", e.message ?: "")
            }
        }
        try {
            withTimeout(timeoutMs) { work.await() }
        } catch (e: TimeoutCancellationException) {
            cancel(pid)
            Triple(false, "", "\u0000timeout")
        } catch (e: kotlinx.coroutines.CancellationException) {
            // The link was edited or the screen left: stop the lookup rather than let it run on.
            cancel(pid)
            throw e
        }
    }

    suspend fun probe(url: String, libraryRoot: String, accessArgs: List<String>): ProbeResult {
        if (!awaitReady()) return ProbeResult.Err("yt-dlp couldn't start on this phone: ${_state.value.error}")
        val playlist = isPlaylistUrl(url)
        val args = listOf("--ignore-config", "-J", "--no-warnings", "--no-download-archive") + accessArgs +
            listOf("--flat-playlist", "--playlist-items", if (playlist) "1-500" else "1")
        val (ok, stdout, stderr) = capture(args, url, if (playlist) 180_000 else 60_000)
        if (!ok) {
            val friendly = when {
                stderr == "\u0000timeout" ->
                    if (playlist) "This playlist took too long to fully enumerate (large playlists can take a while) — try again, or open just one video from it first to confirm the link itself is fine."
                    else "yt-dlp took too long to respond — try again."
                PRIVATE_VIDEO_RE.containsMatchIn(stderr) -> "This video is private — only the uploader and accounts they shared it with can watch it."
                Regex("sign in|cookies", RegexOption.IGNORE_CASE).containsMatchIn(stderr) ->
                    "This video needs sign-in — import a cookies.txt in Settings → Access & network."
                Regex("unsupported url|no extractor", RegexOption.IGNORE_CASE).containsMatchIn(stderr) -> "yt-dlp doesn't recognise this link."
                else -> stderr.lines().firstOrNull { it.trim().startsWith("ERROR") }?.removePrefix("ERROR:")?.trim()
                    ?: stderr.lines().firstOrNull { it.isNotBlank() } ?: "yt-dlp could not resolve this link."
            }
            return ProbeResult.Err(friendly)
        }
        val data = try {
            lenientJson.parseToJsonElement(stdout).jsonObject
        } catch (e: Exception) {
            return ProbeResult.Err("yt-dlp returned something yt-dlp-gui could not parse.")
        }
        return ProbeResult.Ok(toMeta(url, data, libraryRoot))
    }

    /** A YouTube search via yt-dlp's `ytsearchN:` (flat: titles, channels and lengths only, a few seconds). */
    suspend fun search(query: String, libraryRoot: String, accessArgs: List<String>): SearchResult {
        if (!awaitReady()) return SearchResult.Err("yt-dlp couldn't start on this phone: ${_state.value.error}")
        val args = listOf("--ignore-config", "-J", "--no-warnings", "--flat-playlist") + accessArgs
        // "ytsearch5:" in front keeps the text from ever being read as an option or a link.
        val (ok, stdout, stderr) = capture(args, "ytsearch$SEARCH_RESULTS:$query", 60_000)
        if (!ok) {
            return SearchResult.Err(
                if (stderr == "\u0000timeout") "The YouTube search took too long — try again."
                else stderr.lines().firstOrNull { it.trim().startsWith("ERROR") }?.removePrefix("ERROR:")?.trim()
                    ?: "The YouTube search failed.",
            )
        }
        val entries = try {
            lenientJson.parseToJsonElement(stdout).jsonObject.arr("entries")
        } catch (e: Exception) {
            return SearchResult.Err("yt-dlp returned something yt-dlp-gui could not parse.")
        }
        val archived = withContext(Dispatchers.IO) { Archive.ids(libraryRoot) }
        return SearchResult.Ok(
            entries.mapNotNull { e ->
                val id = e["id"].str() ?: return@mapNotNull null
                if (e["live_status"].str() == "is_upcoming") return@mapNotNull null
                SearchHit(
                    id = id,
                    url = e["url"].str()?.takeIf { it.startsWith("https://") } ?: "https://www.youtube.com/watch?v=$id",
                    title = e["title"].str() ?: "Untitled",
                    channel = e["channel"].str() ?: e["uploader"].str() ?: "",
                    duration = formatDuration(e["duration"].num()),
                    views = formatCount(e["view_count"].num()),
                    thumbnail = thumbnailOf(e),
                    inArchive = id in archived,
                )
            },
        )
    }

    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
    private fun JsonElement?.num(): Double = (this as? JsonPrimitive)?.doubleOrNull ?: 0.0
    private fun JsonObject.arr(key: String): List<JsonObject> =
        (this[key] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

    private fun thumbnailOf(data: JsonObject): String? =
        data["thumbnail"].str() ?: data.arr("thumbnails").lastOrNull()?.get("url").str()

    private fun toMeta(url: String, data: JsonObject, libraryRoot: String): ResolvedMeta {
        val site = data["extractor_key"].str() ?: data["ie_key"].str() ?: "web"
        val archiveIds = Archive.ids(libraryRoot)
        if (data["_type"].str() == "playlist" || data["entries"] is JsonArray) {
            val entries = data.arr("entries")
            val newCount = entries.count { e -> e["id"].str()?.let { it !in archiveIds } == true }
            val total = entries.sumOf { it["duration"].num() }
            return ResolvedPlaylist(
                url = url,
                title = data["title"].str() ?: "Playlist",
                uploader = data["uploader"].str() ?: data["channel"].str() ?: "Unknown uploader",
                site = site,
                thumbnail = thumbnailOf(data) ?: entries.firstOrNull()?.let { thumbnailOf(it) },
                count = entries.size,
                totalLabel = if (total > 0) "${entries.size} items · ${formatDuration(total)}" else "${entries.size} items",
                totalDurationSec = total,
                newCount = newCount,
            )
        }
        val formats = data.arr("formats")
        val audioOnly = formats.filter { it["vcodec"].str() == "none" && it["acodec"].str()?.let { a -> a != "none" } == true }
        val bestAudio = audioOnly.maxByOrNull { it["abr"].num() }
        val videoFormats = formats.filter { it["vcodec"].str()?.let { v -> v != "none" } == true }
        val bestVideo = videoFormats.filter { it["height"].num() <= 1080 }.maxByOrNull { it["height"].num() }
            ?: videoFormats.maxByOrNull { it["height"].num() }
        fun sizeOf(f: JsonObject?): Double = f?.let { it["filesize"].num().takeIf { s -> s > 0 } ?: it["filesize_approx"].num() } ?: 0.0
        val notes = mutableListOf<String>()
        bestAudio?.let {
            val abr = it["abr"].num()
            notes.add("${it["acodec"].str()} ${if (abr > 0) "${abr.toInt()}k" else ""} available".replace("  ", " ").trim())
        }
        val chapters = (data["chapters"] as? JsonArray)?.size ?: 0
        notes.add(if (chapters > 0) "$chapters chapters" else "chapters: none")
        data.arr("thumbnails").lastOrNull()?.let { t ->
            val w = t["width"].num().toInt()
            val h = t["height"].num().toInt()
            if (w > 0 && h > 0) notes.add("cover art $w×$h")
        }
        val id = data["id"].str()
        return ResolvedSingle(
            url = url,
            title = data["title"].str() ?: "Untitled",
            uploader = data["uploader"].str() ?: data["channel"].str() ?: data["extractor_key"].str() ?: "Unknown",
            site = site,
            thumbnail = thumbnailOf(data),
            date = formatUploadDate(data["upload_date"].str()),
            views = formatCount(data["view_count"].num()),
            duration = formatDuration(data["duration"].num()),
            notes = notes,
            alreadyInArchive = id != null && id in archiveIds,
            videoId = id,
            formats = listOf(
                FormatRow("Best audio only", bestAudio?.let { "${it["format_id"].str()} · ${it["acodec"].str()}" } ?: "not offered", formatBytes(sizeOf(bestAudio))),
                FormatRow("Best audio, converted", "-x --audio-format opus", formatBytes(sizeOf(bestAudio))),
                FormatRow(
                    "Best video + audio",
                    bestVideo?.let { "${it["format_id"].str()}+${bestAudio?.get("format_id").str() ?: "ba"} · ${it["height"].num().toInt()}p" } ?: "not offered",
                    formatBytes(sizeOf(bestVideo) + sizeOf(bestAudio)),
                ),
            ),
        )
    }
}
