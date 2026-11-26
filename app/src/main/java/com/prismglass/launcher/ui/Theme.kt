package com.prismglass.launcher.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.prismglass.launcher.settings.AccentPalette
import com.prismglass.launcher.settings.ThemeMode

@Composable
fun PrismTheme(mode: ThemeMode = ThemeMode.SYSTEM, accent: Int = AccentPalette.DEFAULT, content: @Composable () -> Unit) {
    val dark = mode == ThemeMode.DARK || (mode == ThemeMode.SYSTEM && isSystemInDarkTheme())
    val colors = if (dark) AccentPalette.dark(accent).let { s -> darkColorScheme(
        primary = Color(s.primary), background = Color(s.background),
        surface = Color(s.surface), surfaceContainer = Color(s.surfaceContainer),
    ) } else AccentPalette.light(accent).let { s -> lightColorScheme(
        primary = Color(s.primary), background = Color(s.background),
        surface = Color(s.surface), surfaceContainer = Color(s.surfaceContainer),
    ) }
    MaterialTheme(colorScheme = colors, content = content)
}
