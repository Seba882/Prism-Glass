package com.prismglass.launcher.apps

import org.junit.Assert.*
import org.junit.Test

class DrawerIndexTest {
    @Test fun lettersIgnorePolishDiacriticsAndGroupSymbols() {
        assertEquals('L', DrawerIndex.letter("Łódź Bus"))
        assertEquals('S', DrawerIndex.letter("Środa"))
        assertEquals('Z', DrawerIndex.letter("żabka"))
        assertEquals('#', DrawerIndex.letter("7-Zip"))
        assertEquals('#', DrawerIndex.letter("  "))
    }
    @Test fun positionsPointAtFirstAppOfEachLetter() {
        val labels = listOf("Anatomy", "APCOA", "Bambu", "Claude", "Calc", "DJI Fly")
        assertEquals(listOf('A' to 0, 'B' to 2, 'C' to 3, 'D' to 5), DrawerIndex.positions(labels))
    }
    @Test fun recentListMovesToFrontAndIsBounded() {
        var recent = emptyList<String>()
        (1..15).forEach { recent = RecentApps.record(recent, "k$it") }
        recent = RecentApps.record(recent, "k10")
        assertEquals("k10", recent.first())
        assertEquals(RecentApps.MAX, recent.size)
        assertEquals(1, recent.count { it == "k10" })
    }
}
