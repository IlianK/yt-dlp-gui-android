// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// Checks the Kotlin port against the desktop app: the fixtures in src/test/resources were produced by
// running the desktop's TypeScript (shared/commandBuilder.ts, electron/ytdlpBin.ts, …) on the same inputs.
package io.github.iliank.ytdlpgui.core

import io.github.iliank.ytdlpgui.data.AppJson
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParityTest {
    private fun resource(name: String): JsonElement =
        AppJson.parseToJsonElement(javaClass.classLoader!!.getResource(name).readText())

    private fun JsonElement?.s(): String? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content

    @Test
    fun commandBuilderMatchesDesktop() {
        val cases = resource("command_fixtures.json").jsonArray
        assertTrue(cases.size > 300)
        val failures = mutableListOf<String>()
        for (c in cases) {
            val o = c.jsonObject
            val name = o["name"].s()!!
            val spec = AppJson.decodeFromJsonElement(DownloadSpec.serializer(), o["spec"]!!)
            val access: FieldState = o["access"]!!.jsonObject.mapValues { it.value.jsonPrimitive }
            val built = buildDownloadCommand(spec, access)
            val want = o["argv"]!!.jsonArray.map { it.jsonPrimitive.content }
            if (built.argv != want) failures.add("$name\n  want ${want.joinToString(" ")}\n  got  ${built.argv.joinToString(" ")}")
            val wantDest = o["dest"].s()
            if (destFolder(spec) != wantDest) failures.add("$name dest: want $wantDest got ${destFolder(spec)}")
            val wantNotes = o["notes"]!!.jsonArray.map { it.jsonObject["flag"].s() to it.jsonObject["note"].s() }
            val gotNotes = built.notes.map { it.flag to it.note }
            if (gotNotes != wantNotes) failures.add("$name notes:\n  want $wantNotes\n  got  $gotNotes")
        }
        assertTrue("${failures.size} of ${cases.size} differ:\n" + failures.take(8).joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun progressParserMatchesDesktop() {
        val cases = resource("helper_fixtures.json").jsonObject["progress"]!!.jsonArray
        for (c in cases) {
            val line = c.jsonObject["line"].s()!!
            val want = c.jsonObject["out"]
            val got = parseProgressLine(line)
            if (want == null || want is JsonNull) {
                assertEquals("line: $line", null, got)
                continue
            }
            val w = want.jsonObject
            assertNotNull("line: $line", got)
            got!!
            assertEquals("pct: $line", w["pct"]?.jsonPrimitive?.doubleOrNull, got.pct)
            assertEquals("speed: $line", w["speedMBs"]?.jsonPrimitive?.doubleOrNull, got.speedMBs)
            assertEquals("eta: $line", w["etaSeconds"]?.jsonPrimitive?.long, got.etaSeconds)
            assertEquals("stage: $line", w["stage"].s(), got.stage)
            assertEquals("fragments: $line", w["fragments"].s(), got.fragments)
            assertEquals("destination: $line", w["destination"].s(), got.destination)
            assertEquals("item: $line", w["itemIndex"]?.jsonPrimitive?.long?.toInt(), got.itemIndex)
            assertEquals("items: $line", w["itemCount"]?.jsonPrimitive?.long?.toInt(), got.itemCount)
            val archived = w["archivedEntry"]?.jsonObject?.let { it["extractor"].s() to it["id"].s() }
            assertEquals("archived: $line", archived, got.archived)
            val wantErr = w["error"].s()
            assertEquals("has error: $line", wantErr != null, got.error != null)
            assertEquals("cookies: $line", w["isCookiesError"]?.jsonPrimitive?.booleanOrNull ?: false, got.isCookiesError)
            // Android words the sign-in and ffmpeg-write messages for the phone; everything else matches.
            val reworded = got.isCookiesError || w["isFfmpegWriteError"]?.jsonPrimitive?.booleanOrNull == true
            if (wantErr != null && !reworded) assertEquals("error: $line", wantErr, got.error)
        }
    }

    @Test
    fun titlesUrlsAndFormattingMatchDesktop() {
        val f = resource("helper_fixtures.json").jsonObject
        for (t in f["titles"]!!.jsonArray) {
            assertEquals(t.jsonObject["out"].s(), titleFromPath(t.jsonObject["path"].s()!!))
        }
        for (u in f["url"]!!.jsonArray) {
            val o = u.jsonObject
            val url = o["url"].s()!!
            assertEquals("playlist: $url", o["playlist"]!!.jsonPrimitive.boolean, isPlaylistUrl(url))
            assertEquals("mix: $url", o["mix"]!!.jsonPrimitive.boolean, isMixRadioUrl(url))
            assertEquals("strip: $url", o["stripped"].s(), stripPlaylistParams(url))
        }
        for (n in f["fmt"]!!.jsonArray) {
            val o = n.jsonObject
            val v = o["n"]!!.jsonPrimitive.double
            assertEquals("bytes $v", o["bytes"].s(), formatBytes(v))
            assertEquals("dur $v", o["dur"].s(), formatDuration(v))
            assertEquals("count $v", o["count"].s(), formatCount(v))
        }
        for (d in f["dates"]!!.jsonArray) assertEquals(d.jsonObject["out"].s(), formatUploadDate(d.jsonObject["s"].s()))
        for (r in f["rates"]!!.jsonArray) assertEquals(r.jsonObject["out"]!!.jsonPrimitive.double, parseHumanRate(r.jsonObject["s"].s()), 1e-9)
        for (e in f["etas"]!!.jsonArray) assertEquals(e.jsonObject["out"]!!.jsonPrimitive.long, parseEtaSeconds(e.jsonObject["s"].s()))
    }

    @Test
    fun backupFromDesktopImports() {
        // The desktop exports {rules, presets}; extra keys and missing fields must not break the import.
        val text = """{"rules":[{"key":"music","label":"Music","icon":"ph-vinyl-record","tokens":["Music","%(title)s"],"removable":false}],
            "presets":[{"key":"music","label":"Music","icon":"ph-vinyl-record","body":"b","ruleKey":"music",
            "extras":{"cover":true},"advanced":{"Audio":{"extract":true},"Files":{"template":"This download's library rule"}}}]}"""
        val b = AppJson.decodeFromString(Backup.serializer(), text)
        assertEquals(1, b.presets.size)
        val adv = io.github.iliank.ytdlpgui.data.Store.normalizeAdvanced(b.presets[0].advanced)
        assertEquals(true, adv.tab("Audio").bool("extract"))
        assertEquals("120 characters", adv.tab("Files").str("trim"))
        assertTrue(ADV_TABS.all { it in adv })
    }
}
