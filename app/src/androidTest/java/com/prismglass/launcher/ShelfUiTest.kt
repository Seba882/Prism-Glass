package com.prismglass.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.prismglass.launcher.home.LauncherViewModel
import com.prismglass.launcher.pet.PetRepository
import com.prismglass.launcher.pet.PetSettings
import com.prismglass.launcher.pet.petDataStore
import com.prismglass.launcher.settings.LauncherPreferences
import com.prismglass.launcher.settings.ShelfSettings
import com.prismglass.launcher.ui.PetWidgetKind
import com.prismglass.launcher.workspace.LayoutItem
import com.prismglass.launcher.workspace.LayoutState
import com.prismglass.launcher.workspace.pageContainer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShelfUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val petRepository get() = PetRepository(InstrumentationRegistry.getInstrumentation().targetContext.petDataStore)
    private lateinit var originalPet: PetSettings

    @Before fun disableAmbientAnimation() {
        runBlocking {
            originalPet = petRepository.settings.first()
            petRepository.update { PetSettings() }
        }
    }

    @After fun restoreAmbientSettings() {
        if (::originalPet.isInitialized) runBlocking { petRepository.update { originalPet } }
    }

    @Test fun shelfMovesBeforeReleaseAndCanBeClosedFromItsSecondRow() {
        val model = ViewModelProvider(compose.activity)[LauncherViewModel::class.java]
        val original = runBlocking { model.preferencesRepository.data.first() }
        val originalLayout = runBlocking { model.layoutRepository.state.first { it != null }!! }
        compose.waitUntil(15_000) { model.state.value.apps.count { it.key !in original.hiddenApps } >= 4 }
        val keys = model.state.value.apps.filter { it.key !in original.hiddenApps }.take(4).map { it.key }
        val shelf = ShelfSettings(rows = 2, columns = 3, apps = keys)
        val widget = LayoutItem("shelf-widget", title = "Widget", container = pageContainer(0),
            position = 12, provider = PetWidgetKind.CARD.provider, spanX = 3, spanY = 2)
        val shortcut = LayoutItem("shelf-shortcut", title = "App", appKey = keys.last(), container = pageContainer(0), position = 15)
        try {
            runBlocking {
                model.layoutRepository.edit { LayoutState(items = listOf(widget, shortcut)) }
                model.preferencesRepository.update { LauncherPreferences(dockVisible = false, shelf = shelf) }
            }
            compose.waitUntil(10_000) {
                model.preferences.value.shelf == shelf && model.workspace.value.layout?.items?.contains(widget) == true
            }
            checkShelfMotion(keys.first(), keys.last(), listOf("widget:${widget.id}", "item:${shortcut.id}", "desktopPager"))
        } finally {
            runBlocking {
                model.layoutRepository.edit { originalLayout }
                model.preferencesRepository.update { original }
            }
        }
    }

    @Test fun dragReordersAcrossRowsAndMovesBetweenShelfAndDesktop() {
        val model = ViewModelProvider(compose.activity)[LauncherViewModel::class.java]
        val original = runBlocking { model.preferencesRepository.data.first() }
        val originalLayout = runBlocking { model.layoutRepository.state.first { it != null }!! }
        compose.waitUntil(15_000) { model.state.value.apps.size >= 4 }
        val keys = model.state.value.apps.take(4).map { it.key }
        val shelf = ShelfSettings(rows = 2, columns = 3, apps = keys)
        try {
            runBlocking {
                model.layoutRepository.edit { LayoutState() }
                model.preferencesRepository.update { it.copy(shelf = shelf, hiddenApps = emptySet(), locked = false) }
            }
            compose.waitUntil(10_000) { model.preferences.value.shelf == shelf && desktopIsEmpty(model) }
            compose.onNodeWithTag("shelfHandle").performClick()
            val first = compose.onNodeWithTag("shelf:${keys.first()}")
            val last = compose.onNodeWithTag("shelf:${keys.last()}")
            val destination = last.fetchSemanticsNode().boundsInRoot
            drag(first.fetchSemanticsNode().boundsInRoot.center, Offset(destination.center.x + destination.width / 4, destination.center.y))
            compose.waitUntil(10_000) { model.preferences.value.shelf.apps == keys.drop(1) + keys.first() }

            val slot = compose.onNodeWithTag("slot:page:0:0")
            drag(first.fetchSemanticsNode().boundsInRoot.center, slot.fetchSemanticsNode().boundsInRoot.center)
            compose.waitUntil(10_000) {
                model.preferences.value.shelf.apps == keys.drop(1) &&
                    model.workspace.value.layout?.at(pageContainer(0), 0)?.appKey == keys.first()
            }
            val shortcut = model.workspace.value.layout!!.at(pageContainer(0), 0)!!
            val from = compose.onNodeWithTag("item:${shortcut.id}").fetchSemanticsNode().boundsInRoot.center
            val front = compose.onNodeWithTag("shelf:${keys[1]}").fetchSemanticsNode().boundsInRoot
            drag(from, Offset(front.center.x - front.width / 4, front.center.y))
            compose.waitUntil(10_000) { model.preferences.value.shelf.apps == keys && desktopIsEmpty(model) }
        } finally {
            runBlocking {
                model.layoutRepository.edit { originalLayout }
                model.preferencesRepository.update { original }
            }
        }
    }

    private fun desktopIsEmpty(model: LauncherViewModel): Boolean =
        model.workspace.value.layout?.items?.none { it.container == pageContainer(0) } == true

    private fun drag(from: Offset, to: Offset) {
        compose.onNodeWithTag("launcherRoot").performTouchInput {
            down(from)
            advanceEventTime(800)
            moveTo(to, delayMillis = 800)
            up()
        }
    }

    private fun checkShelfMotion(firstKey: String, secondKey: String, stationaryTags: List<String>) {
        val handle = compose.onNodeWithTag("shelfHandle")
        val first = compose.onNodeWithTag("shelf:$firstKey")
        val second = compose.onNodeWithTag("shelf:$secondKey")
        val root = compose.onNodeWithTag("launcherRoot")
        val collapsedTop = first.fetchSemanticsNode().boundsInRoot.top
        val handleBounds = handle.fetchSemanticsNode().boundsInRoot
        fun geometry(): List<Rect> = stationaryTags.map { compose.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }
        val desktop = geometry()
        second.assertIsNotDisplayed()

        root.performTouchInput {
            down(handleBounds.center)
            moveBy(Offset(0f, -handleBounds.height * 2), delayMillis = 90)
        }
        assertTrue(first.fetchSemanticsNode().boundsInRoot.top < collapsedTop)
        assertEquals(desktop, geometry())
        root.performTouchInput { up() }
        second.assertIsDisplayed()
        assertEquals(desktop, geometry())
        val firstRow = first.fetchSemanticsNode().boundsInRoot
        val secondRow = second.fetchSemanticsNode().boundsInRoot
        assertTrue(secondRow.top > firstRow.top)

        root.performTouchInput {
            down(Offset(secondRow.center.x, secondRow.top + secondRow.height / 4))
            moveBy(Offset(0f, firstRow.height * .85f), delayMillis = 90)
        }
        assertTrue(first.fetchSemanticsNode().boundsInRoot.top > firstRow.top)
        root.performTouchInput { up() }
        second.assertIsNotDisplayed()
        assertEquals(desktop, geometry())
        assertEquals(collapsedTop, first.fetchSemanticsNode().boundsInRoot.top, 1f)

        handle.performClick()
        second.assertIsDisplayed()
        val emptyCell = compose.onNodeWithTag("slot:page:0:0").fetchSemanticsNode().boundsInRoot.center
        root.performTouchInput { click(emptyCell) }
        second.assertIsNotDisplayed()
    }
}
