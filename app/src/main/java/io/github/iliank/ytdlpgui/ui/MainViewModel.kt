// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// Screen state and actions (the desktop's zustand store, src/state/store.ts, minus what Core keeps).
package io.github.iliank.ytdlpgui.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.iliank.ytdlpgui.App
import io.github.iliank.ytdlpgui.START_NOW
import io.github.iliank.ytdlpgui.core.AdvancedState
import io.github.iliank.ytdlpgui.core.BUILTIN_PRESET_KEYS
import io.github.iliank.ytdlpgui.core.DownloadSpec
import io.github.iliank.ytdlpgui.core.LibraryRule
import io.github.iliank.ytdlpgui.core.PlaylistOptions
import io.github.iliank.ytdlpgui.core.Preset
import io.github.iliank.ytdlpgui.core.ResolvedMeta
import io.github.iliank.ytdlpgui.core.ResolvedPlaylist
import io.github.iliank.ytdlpgui.core.ResolvedSingle
import io.github.iliank.ytdlpgui.core.SearchHit
import io.github.iliank.ytdlpgui.core.SongQuery
import io.github.iliank.ytdlpgui.core.builtinPresets
import io.github.iliank.ytdlpgui.core.defaultAdvancedState
import io.github.iliank.ytdlpgui.core.firstUrlIn
import io.github.iliank.ytdlpgui.core.isHttpUrl
import io.github.iliank.ytdlpgui.core.looksLikeBareLink
import io.github.iliank.ytdlpgui.core.lookupArgs
import io.github.iliank.ytdlpgui.core.rankHits
import io.github.iliank.ytdlpgui.core.songQueryFrom
import io.github.iliank.ytdlpgui.core.toPreliminaryMeta
import io.github.iliank.ytdlpgui.core.newKey
import io.github.iliank.ytdlpgui.core.stripPlaylistParams
import io.github.iliank.ytdlpgui.core.tab
import io.github.iliank.ytdlpgui.core.with
import io.github.iliank.ytdlpgui.engine.Engine
import io.github.iliank.ytdlpgui.engine.ProbeResult
import io.github.iliank.ytdlpgui.engine.SearchResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive

enum class Screen(val label: String) { Download("Download"), Queue("Queue"), Library("Library"), History("History"), Settings("Settings") }

/** What the next download will use: starts from the active preset; chips, format and Advanced change it for this download only. */
data class Draft(
    val presetKey: String,
    val extras: Map<String, Boolean>,
    val advanced: AdvancedState,
    val playlist: PlaylistOptions = PlaylistOptions(),
)

fun draftFromPreset(p: Preset) = Draft(p.key, p.extras, p.advanced)

/** A song search (from Shazam or typed text): its matches, and which one is fetched below it. */
data class SongSearch(
    val song: SongQuery,
    val searching: Boolean = true,
    val hits: List<SearchHit> = emptyList(),
    val pickedId: String? = null,
    val error: String? = null,
)

data class ConfirmRequest(val text: String, val confirmLabel: String, val title: String? = null, val onConfirm: () -> Unit)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val core = App.core
    val data = core.store.data
    val jobs = core.queue.jobs
    val globalPause = core.queue.globalPause
    val engine = Engine.state
    val archive = core.archive

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()
    fun toast(msg: String) {
        _messages.tryEmit(msg)
    }

    var screen by mutableStateOf(Screen.Download)
    var confirm by mutableStateOf<ConfirmRequest?>(null)

    // ── Download ─────────────────────────────────────────────────────────
    var url by mutableStateOf("")
        private set
    var resolving by mutableStateOf(false)
        private set
    var resolved by mutableStateOf<ResolvedMeta?>(null)
        private set
    var resolveError by mutableStateOf<String?>(null)
        private set
    /** [resolved] came straight from a search result; the full lookup is still on its way (or failed). */
    var preliminary by mutableStateOf(false)
        private set
    private var probeJob: Job? = null
    var songSearch by mutableStateOf<SongSearch?>(null)
        private set
    private var searchJob: Job? = null

    private fun activePreset(): Preset {
        val d = data.value
        return d.presets.firstOrNull { it.key == d.settings.activePreset } ?: d.presets.first()
    }

    var draft by mutableStateOf(draftFromPreset(activePreset()))
    var activeRuleKey by mutableStateOf(activePreset().ruleKey)

    fun activeRule(): LibraryRule {
        val rules = data.value.rules
        return rules.firstOrNull { it.key == activeRuleKey } ?: rules.first()
    }

    fun changeUrl(u: String) {
        // Editing the field abandons any lookup or search still running for the old text.
        searchJob?.cancel()
        songSearch = null
        setLink(u)
    }

    private fun setLink(u: String) {
        probeJob?.cancel()
        url = u
        resolving = false
        resolved = null
        resolveError = null
        preliminary = false
    }

    fun fetchMeta() {
        var u = url.trim()
        if (u.isEmpty()) return
        if (!isHttpUrl(u)) {
            if (!looksLikeBareLink(u)) {
                // Not a link: search YouTube for it ("artist - title").
                startSongSearch(SongQuery(u, null, fromShazam = false))
                return
            }
            u = "https://$u"
            url = u
        }
        probeJob?.cancel()
        resolving = true
        resolveError = null
        probeJob = viewModelScope.launch {
            val settings = data.value.settings
            val res = Engine.probe(u, settings.libraryRoot, lookupArgs(settings.access, draft.advanced.tab("Network")))
            resolving = false
            when (res) {
                is ProbeResult.Ok -> {
                    resolved = res.meta
                    preliminary = false
                }
                is ProbeResult.Err -> if (preliminary) {
                    // Keep the search result's card: the download itself may well still work.
                    resolveError = "Couldn't load the formats and sizes (${res.error}). You can still try the download."
                } else {
                    resolved = null
                    resolveError = res.error
                }
            }
        }
    }

    /** Lets the JVM screenshot test show a looked-up link without running yt-dlp. */
    @androidx.annotation.VisibleForTesting
    internal fun showResolvedForTest(meta: ResolvedMeta) {
        url = meta.url
        resolved = meta
    }

    /** A link shared from another app, or pasted: the first link in the text is looked up straight away.
     *  A song shared from Shazam, or text without a link, is searched on YouTube instead. */
    fun acceptLinkText(text: String) {
        songQueryFrom(text)?.let {
            screen = Screen.Download
            startSongSearch(it)
            return
        }
        val link = firstUrlIn(text) ?: text.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return
        screen = Screen.Download
        changeUrl(link)
        fetchMeta()
    }

    /** Searches YouTube, then fetches the best match so it can be checked before downloading. */
    private fun startSongSearch(song: SongQuery) {
        searchJob?.cancel()
        setLink(song.query)
        songSearch = SongSearch(song)
        searchJob = viewModelScope.launch {
            val settings = data.value.settings
            when (val res = Engine.search(song.query, settings.libraryRoot, lookupArgs(settings.access, draft.advanced.tab("Network")))) {
                is SearchResult.Ok -> {
                    val hits = rankHits(song, res.hits)
                    if (hits.isEmpty()) {
                        songSearch = SongSearch(song, searching = false, error = "YouTube found nothing for \"${song.query}\". Edit the text and search again.")
                    } else {
                        songSearch = SongSearch(song, searching = false, hits = hits)
                        pickHit(hits.first())
                    }
                }
                is SearchResult.Err -> songSearch = SongSearch(song, searching = false, error = res.error)
            }
        }
    }

    /** Shows a match at once, ready to download, and looks up its formats and sizes in the background. */
    fun pickHit(hit: SearchHit) {
        val s = songSearch ?: return
        songSearch = s.copy(pickedId = hit.id)
        setLink(hit.url)
        resolved = hit.toPreliminaryMeta()
        preliminary = true
        fetchMeta()
    }

    /** Lets the JVM screenshot test show a song search without running yt-dlp. */
    @androidx.annotation.VisibleForTesting
    internal fun showSongSearchForTest(search: SongSearch, meta: ResolvedMeta?, loadingDetails: Boolean = false) {
        searchJob?.cancel()
        setLink(meta?.url ?: search.song.query)
        songSearch = search
        resolved = meta
        preliminary = loadingDetails
        resolving = loadingDetails
    }

    fun stripUrlPlaylist() {
        changeUrl(stripPlaylistParams(url))
        fetchMeta()
    }

    fun pickPreset(key: String) {
        val preset = data.value.presets.firstOrNull { it.key == key } ?: return
        draft = draftFromPreset(preset).copy(playlist = draft.playlist)
        activeRuleKey = preset.ruleKey
        core.updateSettings { it.copy(activePreset = key) }
    }

    fun toggleExtra(key: String) {
        when (key) {
            // "Skip duplicates" mirrors the archive file flag, "Strip sponsors" the SponsorBlock field.
            "dupe" -> setFileFlag("archive", !data.value.settings.fileFlags.archive)
            "sponsor" -> {
                val on = (draft.advanced.tab("Segments")["sponsorblock"]?.content ?: "Off") != "Off"
                setAdvField("Segments", "sponsorblock", JsonPrimitive(if (on) "Off" else "Sponsor segments"))
            }
            else -> draft = draft.copy(extras = draft.extras + (key to (draft.extras[key] != true)))
        }
    }

    fun extraOn(key: String): Boolean = when (key) {
        "dupe" -> data.value.settings.fileFlags.archive
        "sponsor" -> (draft.advanced.tab("Segments")["sponsorblock"]?.content ?: "Off") != "Off"
        else -> draft.extras[key] == true
    }

    fun pickFormat(index: Int) {
        draft = draft.copy(advanced = io.github.iliank.ytdlpgui.core.pickFormat(draft.advanced, index))
    }

    fun setAdvField(tab: String, id: String, value: JsonPrimitive) {
        draft = draft.copy(advanced = draft.advanced.with(tab, id, value))
    }

    fun setFileFlag(id: String, on: Boolean) = core.updateSettings { it.copy(fileFlags = it.fileFlags.with(id, on)) }

    fun setPlaylist(fn: (PlaylistOptions) -> PlaylistOptions) {
        draft = draft.copy(playlist = fn(draft.playlist))
    }

    // Advanced sheet: edits the draft live; Cancel puts back what was there when it opened.
    private var advSnapshot: AdvancedState? = null
    private var flagsSnapshot: io.github.iliank.ytdlpgui.core.FileFlags? = null
    var advOpen by mutableStateOf(false)
        private set

    fun openAdv() {
        advSnapshot = draft.advanced
        flagsSnapshot = data.value.settings.fileFlags
        advOpen = true
    }

    fun cancelAdv() {
        advSnapshot?.let { draft = draft.copy(advanced = it) }
        flagsSnapshot?.let { f -> if (f != data.value.settings.fileFlags) core.updateSettings { it.copy(fileFlags = f) } }
        advOpen = false
    }

    fun applyAdv() {
        advOpen = false
    }

    fun saveAdvToPreset() {
        val adv = draft.advanced
        val extras = draft.extras
        core.updatePresets { list -> list.map { if (it.key == draft.presetKey) it.copy(advanced = adv, extras = extras) else it } }
        advOpen = false
        toast("Saved to the preset")
    }

    fun enqueue(force: Boolean = false) {
        val r = resolved ?: return
        val d = data.value
        if (!force && r is ResolvedSingle && r.alreadyInArchive && d.settings.fileFlags.archive) {
            confirm = ConfirmRequest(
                "\"${r.title}\" is already in your download archive, so with \"Remember what I already have\" on, yt-dlp will skip it rather than download it again.\n\nAdd it to the queue anyway?",
                "Queue it anyway",
            ) { enqueue(force = true) }
            return
        }
        val preset = d.presets.firstOrNull { it.key == draft.presetKey } ?: d.presets.first()
        val rule = activeRule()
        val isPlaylist = r is ResolvedPlaylist
        val spec = DownloadSpec(
            url = r.url, isPlaylist = isPlaylist, presetKey = draft.presetKey, ruleKey = rule.key, tokens = rule.tokens,
            extras = draft.extras, advanced = draft.advanced, fileFlags = d.settings.fileFlags, libraryRoot = d.settings.libraryRoot,
            playlist = if (isPlaylist) draft.playlist else null, videoId = (r as? ResolvedSingle)?.videoId,
        )
        try {
            core.startDownload(spec, r.title, if (isPlaylist) "ph-queue" else preset.icon, preset.label)
            // Chips, format and Advanced were for this download only; the next starts from the preset again.
            changeUrl("")
            draft = draftFromPreset(preset)
            activeRuleKey = preset.ruleKey
            screen = Screen.Queue
        } catch (e: Exception) {
            toast("Couldn't add that to the queue: ${e.message}")
        }
    }

    fun watchPlaylist() {
        setPlaylist { it.copy(mode = "watch") }
        enqueue()
    }

    // ── Import a list ───────────────────────────────────────────────────
    var importOpen by mutableStateOf(false)
    var batchText by mutableStateOf("")
    var batchPresetKey by mutableStateOf(data.value.settings.activePreset)
    var batchStart by mutableStateOf(START_NOW)

    fun submitImport() {
        val urls = batchText.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        if (urls.isEmpty()) return
        val d = data.value
        val preset = d.presets.firstOrNull { it.key == batchPresetKey } ?: d.presets.first()
        val rule = d.rules.firstOrNull { it.key == preset.ruleKey } ?: d.rules.first()
        try {
            val n = core.importBatch(urls, preset, rule, batchStart)
            importOpen = false
            batchText = ""
            screen = Screen.Queue
            toast("$n link${if (n == 1) "" else "s"} added to the queue")
        } catch (e: Exception) {
            toast(e.message ?: "Couldn't import that list")
        }
    }

    // ── Presets ──────────────────────────────────────────────────────────

    fun duplicatePreset(key: String): String? {
        val src = data.value.presets.firstOrNull { it.key == key } ?: return null
        val copy = src.copy(key = newKey("preset"), label = src.label + " copy")
        core.updatePresets { list ->
            val i = list.indexOfFirst { it.key == key }
            list.toMutableList().apply { add(i + 1, copy) }
        }
        return copy.key
    }

    fun renamePreset(key: String, label: String) {
        val l = label.trim()
        if (l.isEmpty()) return
        core.updatePresets { list -> list.map { if (it.key == key) it.copy(label = l) else it } }
    }

    fun editPresetBody(key: String, body: String) =
        core.updatePresets { list -> list.map { if (it.key == key) it.copy(body = body.trim()) else it } }

    fun setPresetRule(key: String, ruleKey: String) {
        core.updatePresets { list -> list.map { if (it.key == key) it.copy(ruleKey = ruleKey) else it } }
        if (draft.presetKey == key) activeRuleKey = ruleKey
    }

    fun editPreset(key: String) {
        pickPreset(key)
        screen = Screen.Download
        openAdv()
    }

    fun usePreset(key: String) {
        pickPreset(key)
        screen = Screen.Download
    }

    fun deletePreset(key: String) {
        val d = data.value
        val target = d.presets.firstOrNull { it.key == key } ?: return
        if (d.presets.size <= 1) {
            toast("At least one preset has to stick around.")
            return
        }
        val builtin = key in BUILTIN_PRESET_KEYS
        confirm = ConfirmRequest(
            if (builtin) "Delete \"${target.label}\"? It's one of yt-dlp-gui's built-in presets — \"Restore built-in presets\" brings it back."
            else "Delete \"${target.label}\"? This can't be undone.",
            "Delete",
        ) {
            core.updatePresets { list -> list.filter { it.key != key } }
            if (data.value.settings.activePreset == key || draft.presetKey == key) pickPreset(data.value.presets.first().key)
        }
    }

    fun resetPreset(key: String) {
        val def = builtinPresets().firstOrNull { it.key == key } ?: return
        confirm = ConfirmRequest(
            "Reset \"${def.label}\" back to yt-dlp-gui's own default? This replaces its format/extras/library rule — a custom name you've given it is kept.",
            "Reset",
        ) {
            core.updatePresets { list ->
                list.map { if (it.key == key) it.copy(ruleKey = def.ruleKey, body = def.body, icon = def.icon, extras = def.extras, advanced = def.advanced) else it }
            }
            if (draft.presetKey == key) data.value.presets.firstOrNull { it.key == key }?.let {
                draft = draftFromPreset(it)
                activeRuleKey = it.ruleKey
            }
        }
    }

    fun restoreBuiltinPresets() {
        val have = data.value.presets.map { it.key }.toSet()
        val missing = builtinPresets().filter { it.key !in have }
        if (missing.isEmpty()) return
        core.updatePresets { it + missing }
        toast("Restored ${missing.joinToString(", ") { it.label }}")
    }

    fun addPreset(name: String, ruleKey: String, body: String) {
        val n = name.trim()
        if (n.isEmpty()) return
        val rules = data.value.rules
        val rk = rules.firstOrNull { it.key == ruleKey }?.key ?: rules.first().key
        val preset = Preset(
            key = newKey("preset"), label = n, icon = "ph-star", ruleKey = rk,
            body = body.trim().ifEmpty { "Custom preset — open Advanced to configure it, or Save to preset once it looks right." },
            extras = listOf("cover", "tags", "chapters", "lyrics", "dupe", "m3u", "sponsor", "sub").associateWith { it == "dupe" },
            advanced = defaultAdvancedState(),
        )
        core.updatePresets { it + preset }
        editPreset(preset.key)
    }

    // ── Library rules ───────────────────────────────────────────────────

    private fun updateActiveRule(fn: (LibraryRule) -> LibraryRule) =
        core.updateRules { list -> list.map { if (it.key == activeRuleKey) fn(it) else it } }

    /** Adds a folder or pattern to the active rule, kept inside the library folder ("../x" or "/abs/path" lose those parts). */
    fun addToken(t: String): Boolean {
        val token = io.github.iliank.ytdlpgui.core.safeToken(t)
        if (token.isEmpty()) {
            if (t.isNotBlank()) toast("A folder name can't point outside the library folder — use a plain name like Documentaries.")
            return false
        }
        updateActiveRule { it.copy(tokens = it.tokens + token) }
        return true
    }

    fun removeToken(i: Int) = updateActiveRule { r -> r.copy(tokens = r.tokens.filterIndexed { j, _ -> j != i }) }

    fun moveToken(from: Int, to: Int) = updateActiveRule { r ->
        if (to !in r.tokens.indices || from == to) r
        else r.copy(tokens = r.tokens.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun addCategory(name: String) {
        val n = name.trim()
        if (n.isEmpty()) return
        val key = "cat_" + n.lowercase().replace(Regex("[^a-z0-9]+"), "_") + "_" + System.currentTimeMillis().toString(36)
        core.updateRules { it + LibraryRule(key, n, "ph-folder", listOf(n, "%(uploader)s", "%(title)s [%(id)s]"), true) }
        activeRuleKey = key
    }

    fun removeRule(key: String) {
        val d = data.value
        val rule = d.rules.firstOrNull { it.key == key } ?: return
        if (!rule.removable) return
        if (d.rules.size <= 1) {
            toast("At least one library rule has to stick around.")
            return
        }
        val fallback = d.rules.first { it.key != key }
        val affected = d.presets.filter { it.ruleKey == key }
        val msg = if (affected.isNotEmpty()) {
            "Delete \"${rule.label}\"? ${affected.size} preset${if (affected.size == 1) "" else "s"} (${affected.joinToString(", ") { it.label }}) use${if (affected.size == 1) "s" else ""} it and will switch to \"${fallback.label}\" instead."
        } else "Delete \"${rule.label}\"?"
        confirm = ConfirmRequest(msg, "Delete") {
            core.updateRules { list -> list.filter { it.key != key } }
            core.updatePresets { list -> list.map { if (it.ruleKey == key) it.copy(ruleKey = fallback.key) else it } }
            if (activeRuleKey == key) activeRuleKey = fallback.key
        }
    }

    // ── History & archive ───────────────────────────────────────────────

    fun downloadAgain(id: String) {
        try {
            core.downloadAgain(id)
            screen = Screen.Queue
        } catch (e: Exception) {
            toast("Couldn't start that download again: ${e.message}")
        }
    }

    fun removeArchiveIds(ids: Collection<String>) = viewModelScope.launch { core.removeArchiveIds(ids) }

    fun clearArchive() {
        confirm = ConfirmRequest(
            "Clear archive.txt? yt-dlp will no longer know what you already have, so everything is downloaded again next time.",
            "Clear archive",
        ) { viewModelScope.launch { core.clearArchive() } }
    }

    fun refreshArchive() = viewModelScope.launch { core.refreshArchive() }

    // ── Engine ──────────────────────────────────────────────────────────

    fun checkForUpdate() = viewModelScope.launch {
        val latest = Engine.checkLatest(data.value.settings.updateChannel)
        toast(if (latest == null) "Couldn't reach GitHub to check for updates." else "Latest yt-dlp on this channel: $latest")
    }

    fun updateYtDlp() = viewModelScope.launch {
        toast(core.updateEngine())
    }

    init {
        core.onUiLaunch()
    }
}
