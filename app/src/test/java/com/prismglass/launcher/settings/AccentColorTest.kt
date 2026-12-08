package com.prismglass.launcher.settings

import androidx.datastore.preferences.core.*
import org.junit.Assert.*
import org.junit.Test

class AccentColorTest {
    @Test fun defaultIsUpstreamViolet() {
        assertEquals(AccentPalette.VIOLET, PreferencesRepository.decode(emptyPreferences()).accentColor)
        assertEquals(0xFF7041A6.toInt(), AccentPalette.light(AccentPalette.DEFAULT).primary)
        assertEquals(0xFF171121.toInt(), AccentPalette.dark(AccentPalette.DEFAULT).background)
    }
    @Test fun accentRoundTripsAndIsForcedOpaque() {
        val stored = PreferencesRepository.snapshot(LauncherPreferences(accentColor = 0x001565C0))
        assertEquals(0xFF1565C0.toInt(), PreferencesRepository.decode(stored).accentColor)
        val raw = mutablePreferencesOf(intPreferencesKey("accent_color") to 0x0000838F)
        assertEquals(0xFF00838F.toInt(), PreferencesRepository.decode(raw).accentColor)
    }
    @Test fun presetsAreDistinctAndReadable() {
        assertEquals(8, AccentPalette.presets.distinct().size)
        AccentPalette.presets.forEach { accent ->
            val light = AccentPalette.light(accent); val dark = AccentPalette.dark(accent)
            assertTrue("light primary $accent", AccentPalette.contrast(light.primary, light.background) >= 3.0)
            assertTrue("dark primary $accent", AccentPalette.contrast(dark.primary, dark.background) >= 3.0)
            assertTrue(AccentPalette.luminance(dark.background) < .05)
            assertTrue(AccentPalette.luminance(light.background) > .85)
        }
    }
    @Test fun mixIsClampedAtEnds() {
        assertEquals(0xFF000000.toInt(), AccentPalette.mix(0xFF000000.toInt(), -1, -2f))
        assertEquals(-1, AccentPalette.mix(0xFF000000.toInt(), -1, 5f))
    }
    @Test fun colorThemesKeepTextReadableInBothDisplayModes() {
        assertEquals(0xFF06161F.toInt(), ColorTheme.DEEP_SEA.scheme(true).background)
        assertEquals(0xFFFFB454.toInt(), ColorTheme.SUNBURN.highlight)
        for (theme in ColorTheme.entries) for (dark in listOf(false, true)) {
            val scheme = theme.scheme(dark)
            for (surface in listOf(scheme.background, scheme.surface, scheme.surfaceContainer, theme.glassTint(dark))) {
                assertTrue("$theme dark=$dark", AccentPalette.contrast(scheme.primary, surface) >= 4.5)
            }
        }
    }
    @Test fun darkPresetsKeepDeepSurfacesEvenInLightDisplayMode() {
        val darkThemes = ColorTheme.entries.filter(ColorTheme::alwaysDark)
        assertEquals(listOf(ColorTheme.MATRIX, ColorTheme.GRAPHITE, ColorTheme.MIDNIGHT_INK), darkThemes)
        for (theme in darkThemes) {
            assertEquals(theme.scheme(true), theme.scheme(false))
            assertEquals(theme.glassTint(true), theme.glassTint(false))
            assertTrue("background of $theme", AccentPalette.luminance(theme.scheme(true).background) < .01)
        }
    }
    @Test fun switchingNamedPalettesPreservesTheOriginalPrismAccentAndDisplayMode() {
        val custom = LauncherPreferences(theme = ThemeMode.LIGHT, accentColor = AccentPalette.presets[3])
        assertNull(PreferencesRepository.decode(emptyPreferences()).colorTheme)
        for (theme in ColorTheme.entries) {
            val saved = PreferencesRepository.snapshot(custom.copy(colorTheme = theme))
            val loaded = PreferencesRepository.decode(saved)
            assertEquals(theme, loaded.colorTheme)
            assertEquals(custom, loaded.copy(colorTheme = null))
        }
    }
}
