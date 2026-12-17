// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// The README's screenshots (img/), one per tab, rendered under Robolectric with clean app state and only Creative Commons
// titles (Blender open movies, Kevin MacLeod), like the desktop README. They land in app/build/readme/;
// copy them to img/ when the UI changes:  cp app/build/readme/*.png img/
package io.github.iliank.ytdlpgui.ui

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.iliank.ytdlpgui.App
import io.github.iliank.ytdlpgui.MainActivity
import io.github.iliank.ytdlpgui.core.DownloadSpec
import io.github.iliank.ytdlpgui.core.FileFlags
import io.github.iliank.ytdlpgui.core.FormatRow
import io.github.iliank.ytdlpgui.core.HistoryEntry
import io.github.iliank.ytdlpgui.core.PersistedQueueJob
import io.github.iliank.ytdlpgui.core.QueueJob
import io.github.iliank.ytdlpgui.core.ResolvedSingle
import io.github.iliank.ytdlpgui.core.Status
import io.github.iliank.ytdlpgui.core.builtinPresets
import io.github.iliank.ytdlpgui.core.builtinRules
import io.github.iliank.ytdlpgui.engine.Engine
import io.github.iliank.ytdlpgui.engine.EngineState
import kotlinx.coroutines.flow.MutableStateFlow
import android.app.AppOpsManager
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowEnvironment
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class ReadmeShotsTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val root = "/storage/emulated/0/yt-dlp-gui"
    private val small = RoborazziOptions(recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.45))

    /** Robolectric can't start the real engine (no native libraries), so its state is set to "ready" directly. */
    @Suppress("UNCHECKED_CAST")
    private fun engineReady() {
        val f = Engine::class.java.getDeclaredField("_state").apply { isAccessible = true }
        (f.get(Engine) as MutableStateFlow<EngineState>).value = EngineState(status = "ready", version = "2026.12.06", latest = "2026.12.06")
    }

    private fun shot(name: String) {
        engineReady()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/readme/$name.png", roborazziOptions = small)
    }

    private fun nav(label: String) {
        rule.onAllNodes(hasText(label) and hasClickAction()).onFirst().performClick()
        rule.waitForIdle()
    }

    private fun spec(url: String, preset: Int = 1) = DownloadSpec(
        url = url, isPlaylist = false, presetKey = builtinPresets()[preset].key, ruleKey = builtinRules()[preset].key, tokens = builtinRules()[preset].tokens,
        extras = builtinPresets()[preset].extras, advanced = builtinPresets()[preset].advanced, fileFlags = FileFlags(), libraryRoot = root,
    )

    /** What a phone that has been used for a while looks like: storage granted, engine up, a few downloads behind it. */
    private fun setUp() {
        // The engine finishes failing to start (no native libraries here) before we claim it's ready.
        val deadline = System.currentTimeMillis() + 10_000
        while (Engine.state.value.status == "starting" && System.currentTimeMillis() < deadline) Thread.sleep(20)
        // Robolectric starts without external storage, and the check below crashes on that before reading the app-op.
        ShadowEnvironment.addExternalDir(java.nio.file.Files.createTempDirectory("sdcard").toString())
        // "All files access" is app-op 92 (MANAGE_EXTERNAL_STORAGE), which Environment.isExternalStorageManager() reads.
        val app = rule.activity.application
        shadowOf(app.getSystemService(AppOpsManager::class.java)).setMode(92, app.applicationInfo.uid, app.packageName, AppOpsManager.MODE_ALLOWED)
        check(rule.activity.hasStorageAccess()) { "storage access still reads as denied" }
        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        val core = App.core
        val now = System.currentTimeMillis()
        val video = "$root/Video/Blender/"
        val music = "$root/Music/Kevin MacLeod/Singles/"
        core.updateSettings { it.copy(libraryRoot = root) }
        core.queue.restore(
            listOf(
                PersistedQueueJob(QueueJob("q1", "https://youtu.be/q1", "Sprite Fright - Blender Open Movie", "ph-film-slate", Status.PAUSED, pct = 64.0, dest = video, stage = "paused", presetLabel = "Video 1080p", createdAt = now), spec("https://youtu.be/q1")),
                PersistedQueueJob(QueueJob("q2", "https://youtu.be/q2", "Coffee Run - Blender Open Movie", "ph-film-slate", Status.ERR, dest = video, stage = "", error = "unable to download video data: HTTP Error 403: Forbidden", presetLabel = "Video 1080p", createdAt = now), spec("https://youtu.be/q2")),
                PersistedQueueJob(QueueJob("q3", "https://youtu.be/q3", "Monkeys Spinning Monkeys", "ph-vinyl-record", Status.DONE, pct = 100.0, dest = music, stage = "in your library", presetLabel = "Music", createdAt = now), spec("https://youtu.be/q3", 0)),
                PersistedQueueJob(QueueJob("q4", "https://youtu.be/q4", "20241024 - Blender Conference 2024 - Keynote", "ph-microphone", Status.DONE, pct = 100.0, dest = "$root/Podcasts/Blender/", stage = "in your library", presetLabel = "Podcast", createdAt = now), spec("https://youtu.be/q4", 2)),
            ),
        )
        core.store.update { d ->
            d.copy(
                history = listOf(
                    HistoryEntry("h1", now - 1_800_000, "Monkeys Spinning Monkeys", "Audio", music, "3.1 MB", sourceUrl = "https://youtu.be/q3"),
                    HistoryEntry("h2", now - 3_600_000, "Charge - Blender Open Movie", "Video", video, "212 MB", sourceUrl = "https://youtu.be/h2"),
                    HistoryEntry("h3", now - 86_400_000, "Sneaky Snitch", "Audio", music, "4.2 MB", sourceUrl = "https://youtu.be/h3"),
                    HistoryEntry("h4", now - 86_400_000 * 2, "20241024 - Blender Conference 2024 - Keynote", "Podcast", "$root/Podcasts/Blender/", "96 MB", sourceUrl = "https://youtu.be/q4"),
                    HistoryEntry("h5", now - 86_400_000 * 3, "Spring - Blender Open Movie", "Video", video, "188 MB", sourceUrl = "https://youtu.be/h5"),
                ),
            )
        }
        rule.waitForIdle()
    }

    @Test
    fun readmeScreens() {
        setUp()
        val vm = ViewModelProvider(rule.activity)[MainViewModel::class.java]

        rule.runOnUiThread {
            vm.showResolvedForTest(
                ResolvedSingle(
                    url = "https://www.youtube.com/watch?v=UXqq0ZvbOnk", title = "Charge - Blender Open Movie", uploader = "Blender", site = "Youtube",
                    thumbnail = null, date = "May 2022", views = "4.1M views", duration = "4:01", notes = listOf("1080p available", "chapters: none", "subtitles: en"),
                    alreadyInArchive = false, videoId = "UXqq0ZvbOnk",
                    formats = listOf(
                        FormatRow("Best audio only", "251 · opus", "3.9 MB"),
                        FormatRow("Best audio, converted", "-x --audio-format opus", "3.9 MB"),
                        FormatRow("Best video + audio", "137+251 · 1080p", "212 MB"),
                    ),
                ),
            )
        }
        rule.onAllNodes(hasText("Video 1080p") and hasClickAction()).onFirst().performClick()
        shot("download")

        nav("Queue"); shot("queue")
        nav("Library")
        rule.onAllNodes(hasText("Library rules") and hasClickAction()).onFirst().performClick(); shot("library")
        nav("History"); shot("history")
        nav("Settings"); shot("settings")
    }
}
