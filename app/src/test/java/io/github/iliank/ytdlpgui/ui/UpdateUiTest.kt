// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.iliank.ytdlpgui.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.iliank.ytdlpgui.engine.Engine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class UpdateUiTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun versionComparison() {
        assertTrue(Engine.isNewer("2026.12.01", "2025.11.12"))
        assertTrue(Engine.isNewer("2025.11.12.232811", "2025.11.12"))
        assertFalse(Engine.isNewer("2025.11.12", "2025.11.12"))
        assertFalse(Engine.isNewer("2025.10.22", "2025.11.12"))
        assertFalse(Engine.isNewer(null, "2025.11.12"))
        assertFalse(Engine.isNewer("2026.01.01", null))
    }

    @Test
    fun forbiddenDetection() {
        assertTrue(isForbidden("unable to download video data: HTTP Error 403: Forbidden"))
        assertFalse(isForbidden("unable to download video data: HTTP Error 404: Not Found"))
        assertFalse(isForbidden("sign-in required"))
        assertFalse(isForbidden(null))
    }

    @Test
    fun updateCardOffersTheUpdate() {
        var clicked = 0
        rule.setContent {
            NocturneTheme {
                Column(Modifier.padding(16.dp)) { UpdateCard("2025.11.12", "2026.12.01", updating = false) { clicked++ } }
            }
        }
        rule.onNodeWithText("A newer yt-dlp is out: 2025.11.12 → 2026.12.01").assertExists()
        rule.onNodeWithText("Update now").performClick()
        assertEquals(1, clicked)
        rule.onRoot().captureRoboImage("build/screens/13-update-card.png")
    }
}
