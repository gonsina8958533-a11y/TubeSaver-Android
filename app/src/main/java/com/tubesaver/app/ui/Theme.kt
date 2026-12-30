package com.tubesaver.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object TubeColors {
    val Background = Color(0xFF080A0F)
    val Surface = Color(0xFF131722)
    val SurfaceElevated = Color(0xFF1B2130)
    val Border = Color(0x18FFFFFF)
    val BorderStrong = Color(0x2AFFFFFF)
    val TextPrimary = Color(0xFFF3F5FA)
    val TextMuted = Color(0xFF98A2B8)
    val TextDim = Color(0xFF6C768E)
    val Accent = Color(0xFFFF3B5C)
    val AccentAlt = Color(0xFFFF6B4A)
    val Success = Color(0xFF22C55E)
    val Info = Color(0xFF5B7CFA)
    val Warning = Color(0xFFF59E0B)
    val Danger = Color(0xFFEF4444)
}

private val TubeDarkScheme = darkColorScheme(
    primary = TubeColors.Accent,
    secondary = TubeColors.AccentAlt,
    background = TubeColors.Background,
    surface = TubeColors.Surface,
    surfaceVariant = TubeColors.SurfaceElevated,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = TubeColors.TextPrimary,
    onSurface = TubeColors.TextPrimary,
    onSurfaceVariant = TubeColors.TextMuted,
    outline = TubeColors.BorderStrong
)

@Composable
fun TubeSaverTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TubeDarkScheme,
        content = content
    )
}
