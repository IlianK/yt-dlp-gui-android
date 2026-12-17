// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// AppData as one JSON file in the app's private storage, written atomically and debounced.
package io.github.iliank.ytdlpgui.data

import android.util.Log
import io.github.iliank.ytdlpgui.core.ACCESS_FIELDS
import io.github.iliank.ytdlpgui.core.ADV_FIELDS
import io.github.iliank.ytdlpgui.core.ADV_TABS
import io.github.iliank.ytdlpgui.core.AdvancedState
import io.github.iliank.ytdlpgui.core.AppData
import io.github.iliank.ytdlpgui.core.MAX_PARALLEL_SLOTS
import io.github.iliank.ytdlpgui.core.builtinBehaviour
import io.github.iliank.ytdlpgui.core.defaultAppData
import io.github.iliank.ytdlpgui.core.defaultValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File

val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
    prettyPrint = false
}

class Store(private val file: File, private val defaultRoot: String, private val scope: CoroutineScope) {
    private val lock = Any()
    private val _data = MutableStateFlow(load())
    val data: StateFlow<AppData> = _data.asStateFlow()
    private var saveJob: Job? = null

    val value: AppData get() = _data.value

    fun update(fn: (AppData) -> AppData): AppData {
        val next = synchronized(lock) {
            val n = fn(_data.value)
            _data.value = n
            n
        }
        scheduleSave()
        return next
    }

    private fun scheduleSave() {
        synchronized(lock) {
            saveJob?.cancel()
            saveJob = scope.launch(Dispatchers.IO) {
                delay(400)
                writeNow()
            }
        }
    }

    /** Writes at once; used when the process may be about to go away. */
    fun flush() {
        synchronized(lock) { saveJob?.cancel() }
        writeNow()
    }

    private fun writeNow() {
        val text = AppJson.encodeToString(AppData.serializer(), _data.value)
        synchronized(file) {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }

    private fun load(): AppData {
        if (!file.exists()) return defaultAppData(defaultRoot)
        return try {
            normalize(AppJson.decodeFromString(AppData.serializer(), file.readText()))
        } catch (e: Exception) {
            // Keep the unreadable file for inspection rather than silently overwriting it.
            Log.e("Store", "data.json unreadable", e)
            file.copyTo(File(file.parentFile, "data.json.broken"), overwrite = true)
            defaultAppData(defaultRoot)
        }
    }

    companion object {
        /** Fills in fields a newer version added, so older saves and imported backups keep working. */
        fun normalizeAdvanced(adv: AdvancedState): AdvancedState = ADV_TABS.associateWith { tab ->
            val have = adv[tab] ?: emptyMap()
            ADV_FIELDS.getValue(tab).associate { def -> def.id to (have[def.id] ?: defaultValue(def)) }
        }

        fun normalize(d: AppData): AppData {
            val access = ACCESS_FIELDS.associate { def -> def.id to (d.settings.access[def.id] ?: defaultValue(def)) }
            val behaviour = builtinBehaviour().map { b -> d.settings.behaviour.firstOrNull { it.key == b.key }?.let { b.copy(on = it.on) } ?: b }
            return d.copy(
                settings = d.settings.copy(
                    access = access,
                    behaviour = behaviour,
                    parallelSlots = d.settings.parallelSlots.coerceIn(1, MAX_PARALLEL_SLOTS),
                ),
                presets = d.presets.map { it.copy(advanced = normalizeAdvanced(it.advanced)) },
            )
        }
    }
}
