package com.prismglass.launcher.settings

import androidx.datastore.preferences.core.*
import org.junit.Assert.*
import org.junit.Test

class ShelfSettingsTest {
    @Test fun orderIsPreservedThroughDataStore() {
        val apps = (1..12).map { "0:com.example.app$it/.Main" }.shuffled(java.util.Random(7))
        val value = LauncherPreferences(shelf = ShelfSettings(rows = 2, columns = 6, apps = apps))
        assertEquals(apps, PreferencesRepository.decode(PreferencesRepository.snapshot(value)).shelf.apps)
    }
    @Test fun toggleAppendsRemovesAndRespectsLimit() {
        var shelf = ShelfSettings()
        shelf = shelf.toggle("a").toggle("b").toggle("c").toggle("b")
        assertEquals(listOf("a", "c"), shelf.apps)
        repeat(30) { shelf = shelf.toggle("x$it") }
        assertEquals(ShelfSettings.MAX_APPS, shelf.apps.size)
        assertTrue("a" in shelf)
    }
    @Test fun defaultsAndClamping() {
        val defaults = PreferencesRepository.decode(emptyPreferences()).shelf
        assertEquals(ShelfSettings(), defaults)
        val raw = mutablePreferencesOf(intPreferencesKey("shelf_rows") to 9, intPreferencesKey("shelf_columns") to 1,
            stringSetPreferencesKey("shelf_apps") to setOf("01|b", "00|a", "junk", "02|", "03|a"))
        val shelf = PreferencesRepository.decode(raw).shelf
        assertEquals(2, shelf.rows); assertEquals(3, shelf.columns)
        assertEquals(listOf("a", "b"), shelf.apps)
    }
    @Test fun dropInsertsBeforeTargetOrMovesWithinShelf() {
        val shelf = ShelfSettings(apps = listOf("a", "b", "c"))
        assertEquals(listOf("a", "x", "b", "c"), shelf.insert("x", anchor = "b").apps)
        assertEquals(listOf("a", "b", "c", "x"), shelf.insert("x").apps)
        assertEquals(listOf("c", "a", "b"), shelf.insert("c", anchor = "a").apps)
        assertEquals(listOf("b", "a", "c"), shelf.insert("a", anchor = "b", after = true).apps)
        assertEquals(listOf("a", "c", "b"), shelf.insert("b", anchor = "c", after = true).apps)
        assertSame(shelf, shelf.insert("b", anchor = "b"))
        val full = ShelfSettings(apps = (1..ShelfSettings.MAX_APPS).map { "k$it" })
        assertSame(full, full.insert("new"))
        assertFalse(full.canAccept("new")); assertTrue(full.canAccept("k1"))
    }
    @Test fun shelfIconSizePersistsAndIsClamped() {
        val big = LauncherPreferences(shelf = ShelfSettings(iconSize = 52))
        assertEquals(52, PreferencesRepository.decode(PreferencesRepository.snapshot(big)).shelf.iconSize)
        val tooBig = LauncherPreferences(shelf = ShelfSettings(iconSize = 200))
        assertEquals(ShelfSettings.ICON_SIZES.last, PreferencesRepository.decode(PreferencesRepository.snapshot(tooBig)).shelf.iconSize)
        assertEquals(40, PreferencesRepository.decode(androidx.datastore.preferences.core.emptyPreferences()).shelf.iconSize)
    }

    @Test fun shelfBackgroundIsTransparentByDefaultAndSavesDarkOptIn() {
        assertFalse(PreferencesRepository.decode(emptyPreferences()).shelf.darkBackground)
        val value = LauncherPreferences(shelf = ShelfSettings(darkBackground = true))
        assertTrue(PreferencesRepository.decode(PreferencesRepository.snapshot(value)).shelf.darkBackground)
    }
}
