package com.prismglass.launcher.settings

import androidx.datastore.preferences.core.*
import com.prismglass.launcher.icons.IconChoice
import com.prismglass.launcher.icons.encodeIconChoice
import org.junit.Assert.*
import org.junit.Test

class PreferencesTest {
    @Test fun updatedLaunchActivityKeepsAppPreferences() {
        val old = "0:com.example.app/.Old"
        val new = "0:com.example.app/.New"
        val choice = IconChoice("com.example.icons", "example_icon")
        val prefs = LauncherPreferences(
            hiddenApps = setOf(old),
            shelf = ShelfSettings(apps = listOf(old, new, "other")),
            haLaunchApps = setOf(old),
            drawerCategories = mapOf("Moje" to setOf(old)),
            gestures = mapOf(DesktopGesture.DOUBLE_TAP to GestureBinding(GestureAction.APP, old)),
            iconOverrides = setOf(encodeIconChoice(old, choice)),
        )
        assertTrue(old in prefs.savedAppKeys())
        val updated = prefs.relinkAppKeys(mapOf(old to new))
        assertEquals(setOf(new), updated.hiddenApps)
        assertEquals(listOf(new, "other"), updated.shelf.apps)
        assertEquals(setOf(new), updated.haLaunchApps)
        assertEquals(mapOf("Moje" to setOf(new)), updated.drawerCategories)
        assertEquals(new, updated.gestures.getValue(DesktopGesture.DOUBLE_TAP).appKey)
        assertEquals(setOf(encodeIconChoice(new, choice)), updated.iconOverrides)
    }

    @Test fun defaultsLeaveLayoutUnlockedAndDeviceAdminUnused() {
        val value = PreferencesRepository.decode(emptyPreferences())
        assertFalse(value.locked)
        assertFalse(value.autoRotate)
        assertTrue(value.gestures.values.none { it.action == GestureAction.LOCK })
        assertEquals(GestureAction.APPS, value.gestures.getValue(DesktopGesture.SWIPE_UP).action)
    }
    @Test fun malformedValuesAreClampedAndUnknownEnumsUseSafeDefaults() {
        val p = mutablePreferencesOf(intPreferencesKey("icon_size") to 1000,
            intPreferencesKey("drawer_columns") to -50, stringPreferencesKey("theme") to "BROKEN")
        val value = PreferencesRepository.decode(p)
        assertEquals(72, value.iconSize)
        assertEquals(3, value.drawerColumns)
        assertEquals(ThemeMode.SYSTEM, value.theme)
    }
    @Test fun gestureTargetAndHiddenAppsAreIndependent() {
        val p = mutablePreferencesOf(stringPreferencesKey("gesture_DOUBLE_TAP_action") to "SHORTCUT",
            stringPreferencesKey("gesture_DOUBLE_TAP_app") to "0:package/Class",
            stringPreferencesKey("gesture_DOUBLE_TAP_shortcut") to "route", stringSetPreferencesKey("hidden_apps") to setOf("hidden"))
        val value = PreferencesRepository.decode(p)
        assertEquals("route", value.gestures.getValue(DesktopGesture.DOUBLE_TAP).shortcutId)
        assertEquals(setOf("hidden"), value.hiddenApps)
        assertEquals(GestureAction.SETTINGS, value.gestures.getValue(DesktopGesture.LONG_PRESS).action)
    }
    @Test fun homeAssistantLaunchEventsAreOptInAndStayOnThisDevice() {
        val selected = setOf("0:com.example.app/.Main")
        val value = LauncherPreferences(haLaunchApps = selected)
        assertTrue(PreferencesRepository.decode(emptyPreferences()).haLaunchApps.isEmpty())
        assertEquals(selected, PreferencesRepository.decode(PreferencesRepository.snapshot(value)).haLaunchApps)
        val backup = com.prismglass.launcher.backup.BackupCodec.settings(value)
        assertNull(backup[stringSetPreferencesKey("ha_launch_apps")])
    }

    @Test fun drawerRowsAndFolderAppearancePersistIndependently() {
        val initial = PreferencesRepository.decode(emptyPreferences())
        assertEquals(0, initial.drawerRows)
        assertTrue(initial.folderAppearances.isEmpty())
        val appearances = mapOf("transport" to FolderAppearance(0xFF3F51B5.toInt(), 75), "work" to FolderAppearance(transparency = 100))
        val settings = LauncherPreferences(drawerColumns = 6, drawerRows = 4, folderAppearances = appearances)
        val stored = PreferencesRepository.snapshot(settings)
        assertEquals(settings, PreferencesRepository.decode(stored))
        val backup = com.prismglass.launcher.backup.BackupCodec.settings(settings)
        assertEquals(appearances, com.prismglass.launcher.backup.BackupCodec.merge(backup, initial).folderAppearances)
    }
}
