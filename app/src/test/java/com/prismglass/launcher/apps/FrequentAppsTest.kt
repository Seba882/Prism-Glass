package com.prismglass.launcher.apps

import androidx.datastore.preferences.core.*
import org.junit.Assert.*
import org.junit.Test
import com.prismglass.launcher.settings.FrequentBarSettings
import com.prismglass.launcher.settings.LauncherPreferences
import com.prismglass.launcher.settings.PreferencesRepository

class FrequentAppsTest {
    private val day = 24L * 60 * 60 * 1000
    private fun launches(vararg events: Pair<String, Long>) =
        events.fold(emptyMap<String, AppUsage>()) { acc, (key, time) -> FrequentApps.record(acc, key, time) }

    @Test fun mostLaunchedFirst() {
        val usage = launches("a" to 0, "b" to 0, "b" to 1, "c" to 2, "c" to 3, "c" to 4)
        assertEquals(listOf("c", "b", "a"), FrequentApps.top(usage, 5, 5, setOf("a", "b", "c")))
    }
    @Test fun oldHabitsDecay() {
        val usage = launches("old" to 0, "old" to 1, "old" to 2, "new" to 30 * day)
        assertEquals("new", FrequentApps.top(usage, 30 * day, 1, setOf("old", "new")).single())
        assertEquals(.5, FrequentApps.decayed(AppUsage(1.0, 0), FrequentApps.HALF_LIFE_MS), 1e-9)
    }
    @Test fun pinnedFirstExcludedAndUninstalledSkipped() {
        val usage = launches("a" to 0, "a" to 1, "b" to 2, "gone" to 3, "gone" to 4, "gone" to 5)
        val top = FrequentApps.top(usage, 6, 3, available = setOf("a", "b", "p", "x"), pinned = setOf("p"), excluded = setOf("b"))
        assertEquals(listOf("p", "a"), top)
    }
    @Test fun countLimitsResult() {
        val usage = launches(*(1..10).map { "app$it" to it.toLong() }.toTypedArray())
        assertEquals(4, FrequentApps.top(usage, 11, 4, usage.keys).size)
        assertTrue(FrequentApps.top(usage, 11, -1, usage.keys).isEmpty())
    }
    @Test fun historyIsBounded() {
        var usage = emptyMap<String, AppUsage>()
        repeat(FrequentApps.MAX_ENTRIES + 20) { usage = FrequentApps.record(usage, "k$it", it.toLong()) }
        assertEquals(FrequentApps.MAX_ENTRIES, usage.size)
        assertFalse("k0" in usage)
    }
    @Test fun encodingRoundTripsAndRejectsGarbage() {
        val usage = mapOf("0:pkg/.Main|odd" to AppUsage(2.5, 42))
        assertEquals(usage, FrequentApps.decode(FrequentApps.encode(usage)))
        assertTrue(FrequentApps.decode(setOf("x", "NaN|1|k", "-1|1|k", "1|-5|k", "1|1|")).isEmpty())
    }
    @Test fun barSettingsPersistAndClamp() {
        val value = LauncherPreferences(frequentBar = FrequentBarSettings(false, 99, setOf("p"), setOf("e")))
        val decoded = PreferencesRepository.decode(PreferencesRepository.snapshot(value)).frequentBar
        assertEquals(FrequentBarSettings(false, 8, setOf("p"), setOf("e")), decoded)
        assertTrue(PreferencesRepository.decode(emptyPreferences()).frequentBar.enabled)
    }
}
