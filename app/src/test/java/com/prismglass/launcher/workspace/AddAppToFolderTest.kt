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
    @Test fun drawerFoldersAreCreatedInBulkWithoutDuplicates() {
        val once = LayoutEngine.addFolders(LayoutState(), DRAWER, listOf("Dokumenty", " Dom ", "", "dokumenty", "Gry"))
        assertEquals(listOf("Dokumenty", "Dom", "Gry"), once.items.filter { it.container == DRAWER }.map { it.title })
        val twice = LayoutEngine.addFolders(once, DRAWER, listOf("Dom", "Nauka"))
        assertEquals(4, twice.items.count { it.container == DRAWER })
        LayoutEngine.validate(twice)
    }
    @Test fun manualAddToDrawerFolderSkipsDuplicatesAndAiSeesDrawerFolders() {
        val start = LayoutEngine.addFolders(LayoutState(), DRAWER, listOf("Gry"))
        val id = start.items.single().id
        val payload = ItemPayload(appKey = "0:com.example.chess/.Main", title = "Szachy")
        val added = LayoutEngine.addToFolder(start, payload, id)
        assertSame(added, LayoutEngine.addToFolder(added, payload, id))
        assertEquals(1, added.children(id).size)
        assertEquals(listOf("Gry"), com.prismglass.launcher.ai.FolderPlanner.folders(added).map { it.title })
        // The AI may still add new apps to a drawer folder.
        assertEquals(2, LayoutEngine.addAppToFolder(added, "0:com.example.go/.Main", "Go", id).children(id).size)
    }
}
