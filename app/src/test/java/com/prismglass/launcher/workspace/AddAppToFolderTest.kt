package com.prismglass.launcher.workspace

import org.junit.Assert.*
import org.junit.Test

class AddAppToFolderTest {
    private val folder = LayoutItem("tools", title = "Narzędzia", container = pageContainer(0), position = 0)
    private val inFolder = LayoutItem("a", title = "Calc", appKey = "0:com.example.calc/.Main", container = folderContainer("tools"), position = 0)
    private val onDesktop = LayoutItem("b", title = "Notes", appKey = "0:com.example.notes/.Main", container = pageContainer(0), position = 1)
    private val state = LayoutState(items = listOf(folder, inFolder, onDesktop))

    @Test fun newAppGoesToNextFreeFolderSlot() {
        val result = LayoutEngine.addAppToFolder(state, "0:com.example.new/.Main", "New", "tools")
        val added = result.children("tools").single { it.appKey == "0:com.example.new/.Main" }
        assertEquals(1, added.position)
    }
    @Test fun alreadyPlacedAppsAreNeverMoved() {
        assertSame(state, LayoutEngine.addAppToFolder(state, "0:com.example.notes/.Main", "Notes", "tools"))
        // Same package, different activity, still counts as placed.
        assertSame(state, LayoutEngine.addAppToFolder(state, "0:com.example.calc/.Other", "Calc 2", "tools"))
    }
    @Test fun missingOrNonFolderTargetIsRejected() {
        assertThrows(LayoutRejected::class.java) { LayoutEngine.addAppToFolder(state, "0:x.y.z/.M", "X", "missing") }
        assertThrows(LayoutRejected::class.java) { LayoutEngine.addAppToFolder(state, "0:x.y.z/.M", "X", "b") }
    }
}
