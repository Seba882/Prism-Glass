package com.prismglass.launcher.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.prismglass.launcher.settings.AccentPalette
import com.prismglass.launcher.settings.ColorTheme
import com.prismglass.launcher.settings.ThemeMode
import com.prismglass.launcher.settings.contrastingInk
import com.prismglass.launcher.settings.readableOn

@Composable
fun PrismTheme(mode: ThemeMode = ThemeMode.SYSTEM, accent: Int = AccentPalette.DEFAULT, colorTheme: ColorTheme? = null, content: @Composable () -> Unit) {
    val dark = colorTheme?.alwaysDark == true || mode == ThemeMode.DARK || (mode == ThemeMode.SYSTEM && isSystemInDarkTheme())
    val colors = remember(dark, accent, colorTheme) {
        val palette = colorTheme?.scheme(dark) ?: if (dark) AccentPalette.dark(accent) else AccentPalette.light(accent)
        val base = (if (dark) darkColorScheme() else lightColorScheme()).copy(
            primary = Color(palette.primary), surfaceTint = Color(palette.primary), background = Color(palette.background),
            surface = Color(palette.surface), surfaceContainer = Color(palette.surfaceContainer),
        )
        if (colorTheme == null) return@remember base

        val primaryContainer = AccentPalette.mix(palette.surfaceContainer, colorTheme.fill, if (dark) .30f else .16f)
        val secondaryContainer = AccentPalette.mix(palette.surfaceContainer, colorTheme.highlight, if (dark) .18f else .26f)
        val secondary = readableOn(if (dark) colorTheme.fill else colorTheme.highlight, palette.surfaceContainer)
        val foreground = when {
            colorTheme.alwaysDark -> Color(AccentPalette.mix(0xFFF4F4F6.toInt(), colorTheme.highlight, .14f))
            dark -> Color(0xFFF4F4F6)
            else -> Color(0xFF141519)
        }
        base.copy(
            onPrimary = Color(contrastingInk(palette.primary)), primaryContainer = Color(primaryContainer),
            onPrimaryContainer = Color(contrastingInk(primaryContainer)),
            secondary = Color(secondary), onSecondary = Color(contrastingInk(secondary)),
            secondaryContainer = Color(secondaryContainer), onSecondaryContainer = Color(contrastingInk(secondaryContainer)),
            surfaceTint = base.primary, onSurface = foreground, onBackground = foreground,
            surfaceContainerLowest = base.background, surfaceContainerLow = base.surface,
            surfaceContainerHigh = lerp(base.surfaceContainer, foreground, .04f),
            surfaceContainerHighest = lerp(base.surfaceContainer, foreground, .08f),
            surfaceVariant = base.surfaceContainer, onSurfaceVariant = lerp(foreground, base.surfaceContainer, .18f),
            outline = lerp(base.surfaceContainer, foreground, .50f), outlineVariant = lerp(base.surfaceContainer, foreground, .24f),
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}
