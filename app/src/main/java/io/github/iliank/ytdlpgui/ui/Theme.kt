// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// The desktop app's "nocturne" palette (src/styles/nocturne.css) as a Compose theme.
package io.github.iliank.ytdlpgui.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.iliank.ytdlpgui.R

object Noc {
    val bg = Color(0xFF161826)
    val surface = Color(0xFF232532)
    val text = Color(0xFFE9E9ED)
    val accent = Color(0xFF9184D9)
    val accent2 = Color(0xFFA7A1DB)
    val divider = text.copy(alpha = 0.16f)
    val muted = text.copy(alpha = 0.55f)
    val faint = text.copy(alpha = 0.40f)
    val drawer = Color(0xFF14161F)
    val section = Color(0xFF262A60)
    val glow = Color(0xFF353B80)
    val ghost = Color(0xFF4C5397)
    val accentSoft = accent.copy(alpha = 0.16f)

    val n100 = Color(0xFFF3F5FE)
    val n200 = Color(0xFFE4E7F5)
    val n300 = Color(0xFFCFD3E5)
    val n400 = Color(0xFFB2B6CA)
    val n500 = Color(0xFF9397AB)
    val n600 = Color(0xFF75798C)
    val n700 = Color(0xFF595D6C)
    val n800 = Color(0xFF3F424D)
    val n900 = Color(0xFF292B31)

    val a100 = Color(0xFFF5F4FF)
    val a200 = Color(0xFFE7E5FE)
    val a300 = Color(0xFFD2CEFD)
    val a400 = Color(0xFFB5ABFC)
    val a500 = Color(0xFF968AE0)
    val a600 = Color(0xFF796CBF)
    val a700 = Color(0xFF5D5294)
    val a800 = Color(0xFF423A6A)
    val a900 = Color(0xFF2B2741)

    val b300 = Color(0xFFD2CEFD)
    val b400 = Color(0xFFB5AFE8)
    val b500 = Color(0xFF9690C9)
    val b600 = Color(0xFF7972A9)
    val b700 = Color(0xFF5C5783)
    val b800 = Color(0xFF423E5D)
    val b900 = Color(0xFF2B293A)

    val hairline = n800
}

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private val base = TextStyle(fontFamily = Inter, color = Noc.text)

private val typography = Typography(
    headlineSmall = base.copy(fontSize = 22.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.2).sp),
    titleLarge = base.copy(fontSize = 20.sp, fontWeight = FontWeight.Medium),
    titleMedium = base.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium),
    titleSmall = base.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
    bodyLarge = base.copy(fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = base.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = base.copy(fontSize = 12.5.sp, lineHeight = 17.sp, color = Noc.muted),
    labelLarge = base.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
    labelMedium = base.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
    labelSmall = base.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
)

private val scheme = darkColorScheme(
    primary = Noc.accent,
    onPrimary = Noc.bg,
    primaryContainer = Noc.a800,
    onPrimaryContainer = Noc.a100,
    secondary = Noc.accent2,
    onSecondary = Noc.bg,
    secondaryContainer = Noc.accentSoft,
    onSecondaryContainer = Noc.a300,
    tertiary = Noc.b400,
    background = Noc.bg,
    onBackground = Noc.text,
    surface = Noc.bg,
    onSurface = Noc.text,
    surfaceVariant = Noc.surface,
    onSurfaceVariant = Noc.muted,
    surfaceContainerLowest = Noc.bg,
    surfaceContainerLow = Noc.surface,
    surfaceContainer = Noc.surface,
    surfaceContainerHigh = Color(0xFF2A2C3A),
    surfaceContainerHighest = Color(0xFF30323F),
    outline = Noc.divider,
    outlineVariant = Noc.hairline,
    error = Noc.b400,
    onError = Noc.bg,
    errorContainer = Noc.b800,
    onErrorContainer = Noc.a100,
    inverseSurface = Noc.text,
    inverseOnSurface = Noc.bg,
    scrim = Color(0xCC0B0C14),
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(18.dp),
)

@Composable
fun NocturneTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes, content = content)
}
