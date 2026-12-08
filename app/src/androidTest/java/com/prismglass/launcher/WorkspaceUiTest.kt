package com.prismglass.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.FileOutputStream
import android.graphics.Bitmap
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import com.prismglass.launcher.apps.LauncherApp
import com.prismglass.launcher.home.LauncherViewModel
import com.prismglass.launcher.pet.PetRepository
import com.prismglass.launcher.pet.PetSettings
import com.prismglass.launcher.pet.petDataStore
import com.prismglass.launcher.workspace.*

@RunWith(AndroidJUnit4::class)
class WorkspaceUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private lateinit var model: LauncherViewModel
    private lateinit var original: LayoutState
    private lateinit var apps: List<LauncherApp>
    private lateinit var originalPetSettings: PetSettings
    private val petRepository get() = PetRepository(InstrumentationRegistry.getInstrumentation().targetContext.petDataStore)
    private var originalAutomaticFolders = false

    @Before fun prepare() {
        model = ViewModelProvider(compose.activity)[LauncherViewModel::class.java]
        originalAutomaticFolders = runBlocking { model.preferencesRepository.data.first().automaticDrawerFolders }
        if (originalAutomaticFolders) {
            compose.runOnUiThread { model.updatePreferences { it.copy(automaticDrawerFolders = false) } }
            compose.waitUntil(10_000) { runBlocking { !model.preferencesRepository.data.first().automaticDrawerFolders } }
        }
        runBlocking {
            originalPetSettings = petRepository.settings.first()
            petRepository.update { PetSettings() }
            model.layoutRepository.initialize()
            original = model.layoutRepository.state.first { it != null }!!
            apps = model.repository.load()
            model.layoutRepository.edit { LayoutState() }
        }
        compose.waitUntil(10_000) { model.workspace.value.layout?.items?.isEmpty() == true }
    }
    @After fun restore() {
        runBlocking {
            if (::original.isInitialized) {
                model.layoutRepository.edit { original }
                if (originalAutomaticFolders) model.preferencesRepository.update { it.copy(automaticDrawerFolders = true) }
            }
            if (::originalPetSettings.isInitialized) petRepository.update { originalPetSettings }
        }
    }
    private fun waitLayout(predicate: (LayoutState) -> Boolean) {
        compose.waitUntil(15_000) { model.workspace.value.layout?.let(predicate) == true }
        compose.waitForIdle()
    }
    private fun capture(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val screenshot = instrumentation.uiAutomation.takeScreenshot()
        FileOutputStream(File(instrumentation.targetContext.filesDir, name)).use {
            screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        screenshot.recycle()
    }
    private fun seedTwo() {
        runBlocking { model.layoutRepository.edit { state ->
            val a = LayoutEngine.place(state, ItemPayload(appKey = apps[0].key, title = apps[0].label), Slot(pageContainer(0), 0))
            LayoutEngine.place(a, ItemPayload(appKey = apps[1].key, title = apps[1].label), Slot(pageContainer(0), 1))
        } }
        waitLayout { it.items.size == 2 }
    }
    private fun options(tag: String) {
        compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnLongClick) { it() }
    }

    @Test fun undoRestoresRemovedShortcutAtOriginalPosition() {
        seedTwo()
        val before = model.workspace.value.layout!!
        compose.runOnUiThread { model.removeItem(before.items.first().id) }
        waitLayout { it.items.size == 1 }
        compose.onNodeWithText(compose.activity.getString(R.string.glass_undo)).performClick()
        waitLayout { it.items.toSet() == before.items.toSet() && it.config == before.config }
    }

    @Test fun addFromDrawerToHomeAndDock() {
        compose.openDrawer()
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("app:${apps[0].key}").fetchSemanticsNodes().isNotEmpty() }
        options("app:${apps[0].key}")
        compose.onNodeWithTag("addHome").performClick()
        waitLayout { it.items.size == 1 }
        options("app:${apps[1].key}")
        compose.onNodeWithTag("addDock").performClick()
        waitLayout { it.items.any { item -> item.container == DOCK } }
        compose.onNodeWithTag("homeButton").performClick()
        val state = model.workspace.value.layout!!
        state.items.forEach { compose.onNodeWithTag("item:${it.id}").assertExists() }
    }

    @Test fun moveToSecondPageAndRenameShortcut() {
        seedTwo()
        val id = model.workspace.value.layout!!.at(pageContainer(0), 0)!!.id
        options("item:$id")
        compose.onNodeWithTag("renameItem").performClick()
        compose.onNodeWithTag("nameInput").performTextReplacement("Mój skrót")
        compose.onNodeWithTag("saveName").performClick()
        waitLayout { it.items.any { item -> item.title == "Mój skrót" } }
        compose.addWorkspacePage()
        waitLayout { it.config.pages == 2 }
        compose.onNodeWithTag("page:0").performClick()
        options("item:$id")
        compose.onNodeWithTag("moveItem").performClick()
        compose.onNodeWithTag("page:1").performClick()
        compose.onNodeWithTag("slot:page:1:0").performClick()
        waitLayout { it.at(pageContainer(1), 0)?.id == id }
        compose.activityRule.scenario.recreate()
        waitLayout { it.at(pageContainer(1), 0)?.title == "Mój skrót" }
        assertEquals(2, model.workspace.value.layout!!.items.size)
    }

    @Test fun folderCreationRenameAndExtraction() {
        seedTwo()
        val a = model.workspace.value.layout!!.at(pageContainer(0), 0)!!.id
        options("item:$a")
        compose.onNodeWithTag("moveItem").performClick()
        compose.onNodeWithTag("slot:page:0:1").performClick()
        waitLayout { it.items.any { item -> item.isFolder } }
        val folder = model.workspace.value.layout!!.items.single { it.isFolder }
        options("item:${folder.id}")
        compose.onNodeWithTag("renameItem").performClick()
        compose.onNodeWithTag("nameInput").performTextReplacement("Moje aplikacje")
        compose.onNodeWithTag("saveName").performClick()
        waitLayout { it.items.any { item -> item.title == "Moje aplikacje" } }
        compose.onNodeWithTag("item:${folder.id}").performClick()
        compose.onNodeWithTag("folderContents").assertExists()
        capture("stage2-folder.png")
        options("item:$a")
        compose.onNodeWithTag("moveItem").performClick()
        compose.onNodeWithTag("slot:page:0:3").performClick()
        waitLayout { it.at(pageContainer(0), 3)?.id == a && it.children(folder.id).size == 1 }
        model.add(ItemPayload(appKey = apps[2].key, title = apps[2].label), DOCK)
        waitLayout { it.at(DOCK, 0) != null }
        capture("stage2-desktop.png")
    }

    @Test fun actualDragMovesIconToFreeCell() {
        seedTwo()
        val a = model.workspace.value.layout!!.at(pageContainer(0), 0)!!.id
        val from = compose.onNodeWithTag("item:$a").fetchSemanticsNode().boundsInRoot.center
        val to = compose.onNodeWithTag("slot:page:0:2").fetchSemanticsNode().boundsInRoot.center
        compose.onNodeWithTag("launcherRoot").performTouchInput {
            down(from)
            advanceEventTime(800)
            moveTo(to, delayMillis = 800)
            up()
        }
        waitLayout { it.at(pageContainer(0), 2)?.id == a }
    }

    @Test fun dragFromDrawerAddsShortcutToDesktop() {
        compose.openDrawer()
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("app:${apps[0].key}").fetchSemanticsNodes().isNotEmpty() }
        val from = compose.onNodeWithTag("app:${apps[0].key}").fetchSemanticsNode().boundsInRoot.center
        compose.onNodeWithTag("launcherRoot").performTouchInput { down(from) }
        // Pointer-input long-press timeouts run on the Android UI dispatcher.
        Thread.sleep(800)
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithTag("launcherRoot").performTouchInput { moveBy(Offset(30f, 60f), delayMillis = 100) }
        capture("stage2-drawer-drag.png")
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("slot:page:0:0").fetchSemanticsNodes().isNotEmpty() }
        val to = compose.onNodeWithTag("slot:page:0:0").fetchSemanticsNode().boundsInRoot.center
        compose.onNodeWithTag("launcherRoot").performTouchInput { moveTo(to, delayMillis = 400); up() }
        waitLayout { it.at(pageContainer(0), 0)?.appKey == apps[0].key }
    }

    @Test fun addsAppsDirectlyToADrawerFolderAndByDrag() {
        val folder = LayoutItem("drawer-it", title = "IT i sieci", container = DRAWER, position = 0)
        val previous = runBlocking { model.preferencesRepository.data.first() }
        val available = apps.filterNot { it.key in previous.hiddenApps }.let { if (previous.reverseApps) it.reversed() else it }
        val first = available[0]
        val second = available[1]
        runBlocking { model.layoutRepository.edit { it.copy(items = listOf(folder)) } }
        waitLayout { it.at(DRAWER, 0) == folder }
        compose.openDrawer()
        val target = compose.onNodeWithTag("drawerFolder:${folder.id}")
        target.performClick()
        compose.onNodeWithTag("folderAddApps").performClick()
        compose.onNodeWithTag("appPickerSearch").performTextInput(first.component.packageName)
        compose.onNodeWithTag("pickApp:${first.key}").performClick()
        compose.onNodeWithTag("confirmFolderApps").performClick()
        waitLayout { it.children(folder.id).any { app -> app.appKey == first.key } }
        compose.onNodeWithTag("folderClose").performClick()

        val sourceTag = "app:${second.key}"
        compose.onNodeWithTag("appsGrid").performScrollToNode(hasTestTag(sourceTag))
        val from = compose.onNodeWithTag(sourceTag).fetchSemanticsNode().boundsInRoot.center
        val to = target.fetchSemanticsNode().boundsInRoot.center
        compose.onNodeWithTag("launcherRoot").performTouchInput {
            down(from)
            advanceEventTime(800)
            moveTo(to, delayMillis = 800)
            up()
        }
        waitLayout { it.children(folder.id).any { app -> app.appKey == second.key } }
        compose.onNodeWithTag("appSearch").assertIsDisplayed()

        val destination = LayoutItem("drawer-payments", title = "Płatności", container = DRAWER, position = 1)
        runBlocking { model.layoutRepository.edit { it.copy(items = it.items + destination) } }
        waitLayout { it.at(DRAWER, 1) == destination }
        target.performClick()
        val shortcut = model.workspace.value.layout!!.children(folder.id).first { it.appKey == first.key }
        options("item:${shortcut.id}")
        val moveLabel = compose.activity.getString(R.string.move_to_folder)
        compose.onNodeWithText(moveLabel).performScrollTo().performClick()
        compose.onNodeWithTag("pickFolder:${folder.id}").assertDoesNotExist()
        compose.onNodeWithTag("pickFolder:${destination.id}").performClick()
        waitLayout { it.children(destination.id).singleOrNull()?.id == shortcut.id }
    }

    @Test fun folderCardsGrowWithContentsAndLargeFoldersScroll() {
        val folders = listOf("small", "square", "roomy", "large").mapIndexed { index, id ->
            LayoutItem(id, title = id, container = DRAWER, position = index)
        }
        val children = folders.zip(listOf(1, 9, 24, 96)).flatMap { (folder, count) ->
            List(count) { index ->
                val id = "${folder.id}-$index"
                LayoutItem(id, title = "App ${index.toString().padStart(2, '0')}", appKey = id,
                    container = folderContainer(folder.id), position = index)
            }
        }
        val originalPrefs = runBlocking { model.preferencesRepository.data.first() }
        try {
            runBlocking {
                model.preferencesRepository.update { it.copy(drawerColumns = 4, folderColumns = 4, iconSize = 40,
                    labelSize = 12, labels = true, gap = 3) }
                model.layoutRepository.edit { it.copy(items = folders + children) }
            }
            waitLayout { it.children("large").size == 96 }
            compose.waitUntil(10_000) {
                val prefs = model.preferences.value
                prefs.drawerColumns == 4 && prefs.folderColumns == 4 && prefs.iconSize == 40 &&
                    prefs.labelSize == 12 && prefs.labels && prefs.gap == 3
            }
            compose.openDrawer()
            val card = compose.onNodeWithTag("folderCard")
            val root = compose.onNodeWithTag("launcherRoot")
            val screen = root.fetchSemanticsNode().boundsInRoot

            compose.onNodeWithTag("drawerFolder:small").performClick()
            val small = card.fetchSemanticsNode().boundsInRoot
            assertTrue(small.width < screen.width * .8f)
            assertEquals(screen.center.x, small.center.x, 2f)
            root.performTouchInput { click(Offset(small.left / 2f, small.center.y)) }
            card.assertDoesNotExist()

            compose.onNodeWithTag("drawerFolder:square").performClick()
            val square = card.fetchSemanticsNode().boundsInRoot
            assertTrue(square.width > small.width && square.height > small.height)
            assertTrue(square.width / square.height in .65f..1.40f)
            compose.onNodeWithTag("folderClose").performClick()

            compose.onNodeWithTag("drawerFolder:roomy").performClick()
            assertTrue(card.fetchSemanticsNode().boundsInRoot.height > square.height)
            val first = compose.onNodeWithTag("item:roomy-0").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val last = compose.onNodeWithTag("item:roomy-23").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertEquals(first.height, last.height, 2f)
            compose.onNodeWithTag("folderClose").performClick()

            compose.onNodeWithTag("drawerFolder:large").performClick()
            val large = card.fetchSemanticsNode().boundsInRoot
            assertTrue(large.height > screen.height * .75f && large.height < screen.height)
            compose.onNodeWithTag("item:large-95").assertIsNotDisplayed()
            compose.onNodeWithTag("folderContents").performScrollToIndex(95)
            compose.onNodeWithTag("item:large-95").assertIsDisplayed()
            compose.onNodeWithTag("folderClose").assertIsDisplayed()
            compose.onNodeWithTag("folderAddApps").assertIsDisplayed()
        } finally {
            runBlocking { model.preferencesRepository.update { originalPrefs } }
        }
    }

    @Test fun drawerFolderAppearanceCanBeEditedAndSaved() {
        val folder = LayoutItem("appearance-folder", title = "Transport", container = DRAWER, position = 0)
        val originalStyles = runBlocking { model.preferencesRepository.data.first().folderAppearances }
        runBlocking { model.layoutRepository.edit { it.copy(items = listOf(folder)) } }
        try {
            waitLayout { it.at(DRAWER, 0) == folder }
            compose.openDrawer()
            options("drawerFolder:${folder.id}")
            compose.onNodeWithTag("folderAppearance").performScrollTo().performClick()
            compose.onNodeWithTag("accent:1").performScrollTo().performClick()
            compose.onNodeWithTag("folderTransparency").performScrollTo()
                .performSemanticsAction(SemanticsActions.SetProgress) { it(75f) }
            compose.onNodeWithTag("saveFolderAppearance").performClick()
            compose.waitUntil(10_000) {
                model.preferences.value.folderAppearances[folder.id] == com.prismglass.launcher.settings.FolderAppearance(
                    com.prismglass.launcher.settings.AccentPalette.presets[1], 75)
            }
        } finally {
            runBlocking { model.preferencesRepository.update { it.copy(folderAppearances = originalStyles) } }
        }
    }

    @Test fun draggingAtEdgeMovesBetweenPages() {
        seedTwo()
        compose.addWorkspacePage()
        waitLayout { it.config.pages == 2 }
        compose.onNodeWithTag("page:0").performClick()
        val id = model.workspace.value.layout!!.at(pageContainer(0), 0)!!.id
        val from = compose.onNodeWithTag("item:$id").fetchSemanticsNode().boundsInRoot.center
        val page = compose.onNodeWithTag("desktopPager").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("launcherRoot").performTouchInput { down(from) }
        // Pointer-input long-press timeouts run on the Android UI dispatcher.
        Thread.sleep(800)
        compose.mainClock.advanceTimeBy(900)
        compose.onNodeWithTag("launcherRoot").performTouchInput { moveTo(Offset(page.right - 5f, page.center.y), delayMillis = 400) }
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithTag("page:1").assertIsSelected(); true }.getOrDefault(false)
        }
        val to = compose.onNodeWithTag("slot:page:1:2").fetchSemanticsNode().boundsInRoot.center
        compose.onNodeWithTag("launcherRoot").performTouchInput { moveTo(to, delayMillis = 400); up() }
        waitLayout { it.at(pageContainer(1), 2)?.id == id }
    }
    @Test fun changingGridAndDockSavesConfiguration() {
        seedTwo()
        compose.openLayout()
        compose.onNodeWithTag("columns-plus").performClick()
        compose.onNodeWithTag("rows-minus").performClick()
        compose.onNodeWithTag("dockSlots-minus").performClick()
        compose.onNodeWithTag("saveLayout").performClick()
        waitLayout { it.config.columns == 5 && it.config.rows == 4 && it.config.dockSlots == 4 }
        compose.activityRule.scenario.recreate()
        waitLayout { it.config.columns == 5 && it.items.size == 2 }
    }
}





