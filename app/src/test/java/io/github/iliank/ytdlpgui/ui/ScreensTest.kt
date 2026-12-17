// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// Launches the real activity under Robolectric, walks every screen and sheet, and saves screenshots to
// app/build/screens/. Catches crashes in startup and composition without a device.
package io.github.iliank.ytdlpgui.ui

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.iliank.ytdlpgui.App
import io.github.iliank.ytdlpgui.MainActivity
import io.github.iliank.ytdlpgui.core.FormatRow
import io.github.iliank.ytdlpgui.core.HistoryEntry
import io.github.iliank.ytdlpgui.core.PersistedQueueJob
import io.github.iliank.ytdlpgui.core.QueueJob
import io.github.iliank.ytdlpgui.core.ResolvedPlaylist
import io.github.iliank.ytdlpgui.core.ResolvedSingle
import io.github.iliank.ytdlpgui.core.SearchHit
import io.github.iliank.ytdlpgui.core.songQueryFrom
import io.github.iliank.ytdlpgui.core.toPreliminaryMeta
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import io.github.iliank.ytdlpgui.core.Status
import io.github.iliank.ytdlpgui.core.WatchedPlaylist
import io.github.iliank.ytdlpgui.core.builtinPresets
import io.github.iliank.ytdlpgui.core.builtinRules
import io.github.iliank.ytdlpgui.core.DownloadSpec
import io.github.iliank.ytdlpgui.core.FileFlags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class ScreensTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screens/$name.png")
    }

    private fun nav(label: String) {
        rule.onAllNodes(hasText(label) and hasClickAction()).onFirst().performClick()
        rule.waitForIdle()
    }

    private fun spec(url: String) = DownloadSpec(
        url = url, isPlaylist = false, presetKey = "music", ruleKey = "music", tokens = builtinRules()[0].tokens,
        extras = builtinPresets()[0].extras, advanced = builtinPresets()[0].advanced, fileFlags = FileFlags(), libraryRoot = "/storage/emulated/0/yt-dlp-gui",
    )

    private fun seed() {
        val core = App.core
        val now = System.currentTimeMillis()
        val dest = "/storage/emulated/0/yt-dlp-gui/Music/Some Artist/Singles/"
        core.queue.restore(
            listOf(
                PersistedQueueJob(QueueJob("j1", "https://youtu.be/a", "Night Drive (Official Audio)", "ph-vinyl-record", Status.PAUSED, pct = 42.0, dest = dest, stage = "paused", presetLabel = "Music", createdAt = now), spec("https://youtu.be/a")),
                PersistedQueueJob(QueueJob("j2", "https://youtu.be/b", "Live at the Hall", "ph-film-slate", Status.ERR, pct = 12.0, dest = dest, stage = "", error = "sign-in required — import a cookies.txt in Settings → Access & network", errorIsCookies = true, presetLabel = "Video 1080p", createdAt = now), spec("https://youtu.be/b")),
                PersistedQueueJob(QueueJob("j4", "https://youtu.be/e", "Family Affair (Extended Mix)", "ph-vinyl-record", Status.ERR, pct = 0.0, dest = dest, stage = "", error = "unable to download video data: HTTP Error 403: Forbidden", presetLabel = "Music", createdAt = now), spec("https://youtu.be/e")),
                PersistedQueueJob(QueueJob("j3", "https://youtu.be/c", "Episode 112 — On Rivers", "ph-microphone", Status.DONE, pct = 100.0, dest = dest, stage = "in your library", presetLabel = "Podcast", createdAt = now), spec("https://youtu.be/c")),
            ),
        )
        core.store.update { d ->
            d.copy(
                history = listOf(
                    HistoryEntry("h1", now - 3_600_000, "Night Drive (Official Audio)", "Audio", dest, sourceUrl = "https://youtu.be/a", videoId = "aaaaaaaaaaa"),
                    HistoryEntry("h2", now - 86_400_000 * 2, "Episode 111 — On Lakes", "Podcast", "/storage/emulated/0/yt-dlp-gui/Podcasts/Show/", sourceUrl = "https://youtu.be/d"),
                ),
                watchedPlaylists = listOf(WatchedPlaylist("w1", "https://youtube.com/playlist?list=PL1", "Synthwave Essentials", "ph-queue", "Music", dest, spec("https://youtube.com/playlist?list=PL1"), now, now - 7_200_000)),
            )
        }
    }

    @Test
    fun everyScreenRenders() {
        seed()
        val vm = ViewModelProvider(rule.activity)[MainViewModel::class.java]
        shot("1-download-empty")

        rule.runOnUiThread {
            vm.showResolvedForTest(
                ResolvedSingle(
                    url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ", title = "Night Drive (Official Audio)", uploader = "Some Artist", site = "Youtube",
                    thumbnail = null, date = "Aug 2026", views = "1.2M views", duration = "4:12", notes = listOf("opus 160k available", "chapters: none", "cover art 1280×720"),
                    alreadyInArchive = false, videoId = "dQw4w9WgXcQ",
                    formats = listOf(
                        FormatRow("Best audio only", "251 · opus", "4.1 MB"),
                        FormatRow("Best audio, converted", "-x --audio-format opus", "4.1 MB"),
                        FormatRow("Best video + audio", "137+251 · 1080p", "61.0 MB"),
                    ),
                ),
            )
        }
        shot("2-download-video")
        rule.onAllNodes(hasText("Advanced") and hasClickAction()).onFirst().performClick()
        shot("3-advanced")
        rule.runOnUiThread { vm.cancelAdv() }
        rule.onAllNodes(hasText("Command") and hasClickAction()).onFirst().performClick()
        shot("4-command")
        rule.runOnUiThread {
            vm.showResolvedForTest(ResolvedPlaylist("https://www.youtube.com/playlist?list=PL1", "Synthwave Essentials", "Some Curator", "YoutubeTab", null, 48, "48 items · 3:21:07", 12067.0, 31))
        }
        rule.activity.onBackPressedDispatcher.let { rule.runOnUiThread { it.onBackPressed() } }
        shot("5-download-playlist")
        rule.runOnUiThread { vm.importOpen = true }
        shot("6-import")
        rule.runOnUiThread { vm.importOpen = false }

        // A song shared from Shazam: matches found, the best one fetched, the other matches opened.
        val song = songQueryFrom("Red Right Hand (Single Version) [1998 Remaster] by Nick Cave & The Bad Seeds https://www.shazam.com/track/6005533/red-right-hand?referrer=share")!!
        val hits = listOf(
            SearchHit("zZI9j4oZen0", "https://www.youtube.com/watch?v=zZI9j4oZen0", "Red Right Hand (Single Version) (1998 Remaster)", "Nick Cave & The Bad Seeds", "4:49", "571K views", null),
            SearchHit("RrxePKps87k", "https://www.youtube.com/watch?v=RrxePKps87k", "Nick Cave & The Bad Seeds - Red Right Hand (Official Video)", "Nick Cave & The Bad Seeds", "4:46", "37M views", null),
            SearchHit("YUNFgN-Lh6c", "https://www.youtube.com/watch?v=YUNFgN-Lh6c", "Nick Cave & The Bad Seeds - Red Right Hand (Official Audio)", "Nick Cave & The Bad Seeds", "6:11", "375K views", null),
        )
        // Straight after the search: the best match's card from the search result, Download usable, details loading.
        rule.runOnUiThread {
            vm.showSongSearchForTest(SongSearch(song, searching = false, hits = hits, pickedId = hits[0].id), hits[0].toPreliminaryMeta(), loadingDetails = true)
        }
        shot("6b-shazam-instant")
        // The Download button is there while details load (enabled on a phone; here yt-dlp can't start, which disables it).
        rule.onNode(hasText("Download") and hasClickAction() and hasAnyAncestor(hasScrollAction())).assertExists()
        rule.runOnUiThread {
            vm.showSongSearchForTest(
                SongSearch(song, searching = false, hits = hits, pickedId = hits[0].id),
                ResolvedSingle(
                    url = hits[0].url, title = hits[0].title, uploader = hits[0].channel, site = "Youtube", thumbnail = null, date = "Nov 2014",
                    views = "571K views", duration = "4:49", notes = listOf("opus 135k available", "chapters: none"), alreadyInArchive = false, videoId = hits[0].id,
                    formats = listOf(
                        FormatRow("Best audio only", "251 · opus", "4.7 MB"),
                        FormatRow("Best audio, converted", "-x --audio-format opus", "4.7 MB"),
                        FormatRow("Best video + audio", "137+251 · 1080p", "58.2 MB"),
                    ),
                ),
            )
        }
        shot("6c-shazam-fetched")
        rule.onAllNodes(hasText("Not it? 2 other matches ▾") and hasClickAction()).onFirst().performClick()
        shot("6d-shazam-matches")
        rule.runOnUiThread { vm.changeUrl("") }

        nav("Queue"); shot("7-queue")
        nav("Library"); shot("8-presets")
        rule.onAllNodes(hasText("Library rules") and hasClickAction()).onFirst().performClick(); shot("9-rules")
        nav("History"); shot("10-history")
        rule.onAllNodes(hasText("Watched") and hasClickAction()).onFirst().performClick(); shot("11-watched")
        nav("Settings"); shot("12-settings")

        rule.onAllNodes(hasText("Open-source licenses") and hasClickAction()).onFirst().performScrollTo().performClick()
        dialogShot("13-licenses")
        rule.onAllNodes(hasText("GPL-3.0") and hasClickAction()).onFirst().performClick()
        dialogShot("13b-license-text")
        rule.onNode(hasText("GNU GENERAL PUBLIC LICENSE", substring = true)).assertExists()
    }

    /** Dialogs get their own window; capture the newest root. */
    private fun dialogShot(name: String) {
        rule.waitForIdle()
        rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/screens/$name.png")
    }
}
