package com.prismglass.launcher.settings

import org.junit.Assert.*
import org.junit.Test

class WorkModeTest {
    private val office = WorkModeSettings(enabled = true, folders = setOf("spyro"))
    @Test fun foldersVisibleOnlyDuringOfficeHours() {
        assertTrue(WorkMode.hiddenFolders(office, 1, 9 * 60).isEmpty())          // Monday 9:00
        assertEquals(setOf("spyro"), WorkMode.hiddenFolders(office, 1, 17 * 60)) // Monday 17:00
        assertEquals(setOf("spyro"), WorkMode.hiddenFolders(office, 6, 10 * 60)) // Saturday
        assertTrue(WorkMode.hiddenFolders(office.copy(enabled = false), 6, 10 * 60).isEmpty())
    }
    @Test fun overnightShiftBelongsToPreviousDay() {
        val night = office.copy(days = setOf(5), start = 22 * 60, end = 6 * 60) // Friday 22:00 – Saturday 6:00
        assertTrue(WorkMode.isWorkTime(night, 5, 23 * 60))
        assertTrue(WorkMode.isWorkTime(night, 6, 5 * 60))
        assertFalse(WorkMode.isWorkTime(night, 6, 23 * 60))
        assertFalse(WorkMode.isWorkTime(night, 5, 5 * 60))
        assertTrue(WorkMode.isWorkTime(office.copy(days = setOf(7), start = 23 * 60, end = 1 * 60), 1, 30)) // Sunday shift into Monday
    }
    @Test fun settingsPersistAndClamp() {
        val value = WorkModeSettings(true, setOf("a"), setOf(1, 3), 7 * 60, 15 * 60)
        assertEquals(value, PreferencesRepository.decode(PreferencesRepository.snapshot(LauncherPreferences(workMode = value))).workMode)
        assertEquals(WorkModeSettings(), PreferencesRepository.decode(androidx.datastore.preferences.core.emptyPreferences()).workMode)
    }
}
