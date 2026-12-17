// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// The data model, mirroring the desktop app's shared/types.ts so presets, rules and backups
// mean the same thing on both.
package io.github.iliank.ytdlpgui.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** One Advanced tab's values by field id: a select's option label, a toggle's boolean or a text value. */
typealias FieldState = Map<String, JsonPrimitive>

/** Advanced tabs by name (Video, Audio, Subs, Network, Files, Segments). */
typealias AdvancedState = Map<String, FieldState>

fun FieldState.str(id: String): String? = this[id]?.takeIf { it.isString }?.contentOrNull
fun FieldState.bool(id: String): Boolean = this[id]?.booleanOrNull == true
fun AdvancedState.tab(name: String): FieldState = this[name] ?: emptyMap()

fun AdvancedState.with(tab: String, id: String, value: JsonPrimitive): AdvancedState =
    this + (tab to (tab(tab) + (id to value)))

val ADV_TABS = listOf("Video", "Audio", "Subs", "Network", "Files", "Segments")

@Serializable
data class LibraryRule(
    val key: String,
    val label: String,
    val icon: String,
    val tokens: List<String>,
    val removable: Boolean,
)

@Serializable
data class Preset(
    val key: String,
    val label: String,
    val icon: String,
    val body: String,
    val ruleKey: String,
    val extras: Map<String, Boolean>,
    val advanced: AdvancedState,
)

@Serializable
data class FileFlags(
    val archive: Boolean = true,
    val restrict: Boolean = false,
    val nooverwrite: Boolean = true,
    val continueDl: Boolean = true,
    val partfolder: Boolean = true,
) {
    operator fun get(id: String): Boolean = when (id) {
        "archive" -> archive
        "restrict" -> restrict
        "nooverwrite" -> nooverwrite
        "continueDl" -> continueDl
        "partfolder" -> partfolder
        else -> false
    }

    fun with(id: String, on: Boolean): FileFlags = when (id) {
        "archive" -> copy(archive = on)
        "restrict" -> copy(restrict = on)
        "nooverwrite" -> copy(nooverwrite = on)
        "continueDl" -> copy(continueDl = on)
        "partfolder" -> copy(partfolder = on)
        else -> this
    }
}

object PlOrder {
    const val PLAYLIST = "Playlist order"
    const val REVERSE = "Reverse (oldest first)"
    const val RANDOM = "Random"
    val ALL = listOf(PLAYLIST, REVERSE, RANDOM)
}

object PlFolder {
    const val RULE = "Use library rule"
    const val PER_PLAYLIST = "One folder named after the playlist"
    const val FLAT = "Flat — no extra folder"
    val ALL = listOf(RULE, PER_PLAYLIST, FLAT)
}

@Serializable
data class PlaylistOptions(
    /** all | new | range | watch */
    val mode: String = "all",
    val range: String = "",
    val order: String = PlOrder.PLAYLIST,
    val folder: String = PlFolder.RULE,
)

@Serializable
data class DownloadSpec(
    val url: String,
    val isPlaylist: Boolean,
    val presetKey: String,
    val ruleKey: String,
    val tokens: List<String>,
    val extras: Map<String, Boolean>,
    val advanced: AdvancedState,
    val fileFlags: FileFlags,
    val libraryRoot: String,
    val playlist: PlaylistOptions? = null,
    val videoId: String? = null,
)

data class CommandSegment(val text: String, val kind: String, val note: String? = null)

data class FlagNote(val flag: String, val note: String)

data class BuiltCommand(val argv: List<String>, val segments: List<CommandSegment>, val notes: List<FlagNote>)

object Status {
    const val RUN = "run"
    const val WAIT = "wait"
    const val DONE = "done"
    const val ERR = "err"
    const val PAUSED = "paused"
}

@Serializable
data class ArchivedItem(val videoId: String, val title: String, val dest: String)

@Serializable
data class QueueJob(
    val id: String,
    val url: String,
    val title: String,
    val icon: String,
    val status: String,
    val pct: Double = 0.0,
    val speedMBs: Double = 0.0,
    val etaSeconds: Long = 0,
    val dest: String,
    val stage: String,
    val fragments: String = "",
    val presetLabel: String,
    val error: String? = null,
    val errorIsCookies: Boolean? = null,
    val createdAt: Long,
    val videoId: String? = null,
    val rawLog: List<String> = emptyList(),
    val archivedItems: List<ArchivedItem> = emptyList(),
)

@Serializable
data class HistoryEntry(
    val id: String,
    val `when`: Long,
    val title: String,
    val kind: String,
    val dest: String,
    val size: String = "—",
    val sourceUrl: String,
    val videoId: String? = null,
    val presetKey: String? = null,
    val ruleKey: String? = null,
)

data class ArchiveEntry(val extractor: String, val id: String)

@Serializable
data class ArchiveMeta(
    val videoId: String,
    val title: String,
    val kind: String,
    val dest: String,
    val sourceUrl: String,
    val addedAt: Long,
)

@Serializable
data class BehaviourFlag(
    val key: String,
    val label: String,
    val desc: String,
    val flag: String = "(yt-dlp-gui)",
    val on: Boolean,
)

object AutoUpdate {
    const val ON_LAUNCH = "On launch"
    const val NEVER = "Never — I'll do it"
    val ALL = listOf(ON_LAUNCH, NEVER)
}

object UpdatePolicy {
    const val ASK = "Ask me first"
    const val QUIET = "Install quietly"
    val ALL = listOf(ASK, QUIET)
}

@Serializable
data class AppSettings(
    val libraryRoot: String,
    val access: FieldState,
    val behaviour: List<BehaviourFlag>,
    val autoUpdate: String = AutoUpdate.ON_LAUNCH,
    val updatePolicy: String = UpdatePolicy.ASK,
    /** stable | nightly | master: which yt-dlp release stream "Update" installs from. */
    val updateChannel: String = "stable",
    val fileFlags: FileFlags = FileFlags(),
    val activePreset: String = "music",
    val parallelSlots: Int = 2,
) {
    fun behaviourOn(key: String): Boolean = behaviour.firstOrNull { it.key == key }?.on == true
}

@Serializable
data class WatchedPlaylist(
    val id: String,
    val url: String,
    val title: String,
    val icon: String,
    val presetLabel: String,
    val dest: String,
    val spec: DownloadSpec,
    val addedAt: Long,
    val lastCheckedAt: Long? = null,
)

@Serializable
data class PersistedQueueJob(val job: QueueJob, val spec: DownloadSpec)

@Serializable
data class AppData(
    val settings: AppSettings,
    val rules: List<LibraryRule>,
    val presets: List<Preset>,
    val history: List<HistoryEntry> = emptyList(),
    val archiveMeta: Map<String, ArchiveMeta> = emptyMap(),
    val watchedPlaylists: List<WatchedPlaylist> = emptyList(),
    val queue: List<PersistedQueueJob> = emptyList(),
)

/** Presets and rules only: the part of AppData that is worth carrying between devices. */
@Serializable
data class Backup(
    val app: String = "yt-dlp-gui",
    val version: Int = 1,
    val presets: List<Preset>,
    val rules: List<LibraryRule>,
)

data class FormatRow(val label: String, val code: String, val size: String)

sealed interface ResolvedMeta {
    val url: String
    val title: String
    val uploader: String
    val site: String
    val thumbnail: String?
}

data class ResolvedSingle(
    override val url: String,
    override val title: String,
    override val uploader: String,
    override val site: String,
    override val thumbnail: String?,
    val date: String,
    val views: String,
    val duration: String,
    val notes: List<String>,
    val alreadyInArchive: Boolean,
    val videoId: String?,
    val formats: List<FormatRow>,
) : ResolvedMeta

data class ResolvedPlaylist(
    override val url: String,
    override val title: String,
    override val uploader: String,
    override val site: String,
    override val thumbnail: String?,
    val count: Int,
    val totalLabel: String,
    val totalDurationSec: Double,
    val newCount: Int,
) : ResolvedMeta
