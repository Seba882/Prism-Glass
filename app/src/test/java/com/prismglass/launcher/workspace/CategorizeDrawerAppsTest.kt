package com.prismglass.launcher.workspace

import org.junit.Assert.*
import org.junit.Test

class CategorizeDrawerAppsTest {
    @Test fun legacyPaymentCorrectionPreservesIdentityShortcutsCustomFoldersAndLaterManualDecisions() {
        val payments = LayoutItem("payments", title = "Płatności", container = DRAWER, position = 0)
        val fallback = LayoutItem("misc", title = "Różne", container = DRAWER, position = 1)
        val custom = LayoutItem("custom", title = "Moje", container = DRAWER, position = 2)
        val velo = LayoutItem("velo", title = "VeloBank", appKey = "0:com.getingroup.mobilebanking/.App",
            container = folderContainer(fallback.id), position = 0)
        val desktop = velo.copy(id = "home", container = pageContainer(0))
        val peopay = velo.copy(id = "peopay", appKey = "0:softax.pekao.powerpay/.App", title = "PeoPay", container = folderContainer(custom.id))
        val state = LayoutState(items = listOf(payments, fallback, custom, velo, desktop, peopay))
        val corrections = mapOf(velo.appKey!! to (fallback.title to payments.title), peopay.appKey!! to (fallback.title to payments.title))
        val fixed = LayoutEngine.correctDrawerCategories(state, 2, corrections)
        assertEquals(velo.copy(container = folderContainer(payments.id)), fixed.children(payments.id).single())
        assertEquals(listOf(peopay), fixed.children(custom.id))
        assertEquals(desktop, fixed.at(pageContainer(0), 0))
        val manual = LayoutEngine.addToFolder(fixed, payload(velo.appKey), fallback.id)
        assertEquals(velo.id, manual.children(fallback.id).single().id)
        assertSame(manual, LayoutEngine.correctDrawerCategories(manual, 2, corrections))
    }

    @Test fun appliesNewRulesToAnExistingLayoutWithThePaymentsFix() {
        val misc = LayoutItem("misc", title = "Różne", container = DRAWER, position = 0)
        val target = LayoutItem("stores", title = "Sklepy stacjonarne", container = DRAWER, position = 1)
        val food = LayoutItem("food", title = "Jedzenie", container = DRAWER, position = 2)
        val zappka = LayoutItem("zappka", title = "Żappka", appKey = "zappka", container = folderContainer(misc.id), position = 0)
        val kfc = LayoutItem("kfc", title = "KFC", appKey = "kfc", container = folderContainer(misc.id), position = 1)
        val existing = LayoutItem("mcd", title = "McDonald’s", appKey = "mcd", container = folderContainer(food.id), position = 0)
        val layout = LayoutState(config = LayoutConfig(drawerCategoryRevision = 1), items = listOf(misc, target, food, zappka, kfc, existing))
        val corrected = LayoutEngine.correctDrawerCategories(layout, 2, mapOf(
            "zappka" to (misc.title to target.title), "kfc" to (misc.title to food.title),
        ))
        assertEquals(2, corrected.config.drawerCategoryRevision)
        assertTrue(corrected.children(misc.id).isEmpty())
        assertEquals(listOf("zappka"), corrected.children(target.id).map { it.id })
        assertEquals(listOf(existing.id, kfc.id), corrected.children(food.id).map { it.id })
    }

    @Test fun fillsExistingAndFutureAppsWhilePreservingManualPlacement() {
        val custom = LayoutItem("manual", title = "Moje", container = DRAWER, position = 0)
        val assigned = LayoutItem("selected", title = "Wybrane", appKey = "assigned", container = folderContainer(custom.id), position = 0)
        val desktop = LayoutItem("pinned", title = "Dom", appKey = "pinned", container = pageContainer(0), position = 0)
        val state = LayoutState(items = listOf(custom, assigned, desktop))
        val titles = listOf("Dom", "Różne")
        val current = mapOf("Dom" to listOf(payload("pinned"), payload("assigned")))
        val first = LayoutEngine.categorizeDrawerApps(state, titles, current)
        val home = first.items.single { it.container == DRAWER && it.title == "Dom" }
        assertEquals(listOf("pinned"), first.children(home.id).map { it.appKey })
        assertEquals(listOf(assigned), first.children(custom.id))
        assertEquals(desktop, first.at(pageContainer(0), 0))
        assertSame(first, LayoutEngine.categorizeDrawerApps(first, titles, current))

        val updated = LayoutEngine.categorizeDrawerApps(first, titles, current + ("Różne" to listOf(payload("just-installed"))))
        val fallback = updated.items.single { it.container == DRAWER && it.title == "Różne" }
        assertEquals(listOf("just-installed"), updated.children(fallback.id).map { it.appKey })
        assertEquals(home, updated.items.single { it.id == home.id })
    }

    @Test fun aDrawerFolderCanHoldMoreThanSixtyFourApps() {
        val apps = (1..80).map { payload("app-$it") }
        val state = LayoutEngine.categorizeDrawerApps(LayoutState(), listOf("Różne"), mapOf("Różne" to apps))
        val folder = state.items.single { it.container == DRAWER }
        assertEquals(apps.map { it.appKey }, state.children(folder.id).map { it.appKey })
    }

    @Test fun renamingAnExistingDrawerCategoryKeepsItsIdAndApps() {
        val former = LayoutItem("transport", title = "Komunikacja", container = DRAWER, position = 0)
        val child = LayoutItem("uber", title = "Uber", appKey = "uber", container = folderContainer(former.id), position = 0)
        val state = LayoutState(items = listOf(former, child))
        val updated = LayoutEngine.categorizeDrawerApps(state, listOf("Transport"), mapOf("Transport" to listOf(payload("train"))),
            mapOf("Komunikacja" to "Transport"))
        assertEquals(former.copy(title = "Transport"), updated.items.single { it.container == DRAWER })
        assertEquals(child, updated.children(former.id).first())
        assertEquals(listOf("uber", "train"), updated.children(former.id).map { it.appKey })
    }

    @Test fun reassigningAnAppInTheDrawerKeepsItsPinnedDesktopShortcut() {
        val former = LayoutItem("misc", title = "Różne", container = DRAWER, position = 0)
        val target = LayoutItem("tools", title = "IT i sieci", container = DRAWER, position = 1)
        val categorized = LayoutItem("categorized", title = "VPN", appKey = "vpn", container = folderContainer(former.id), position = 0)
        val pinned = categorized.copy(id = "pinned", container = pageContainer(0))
        val state = LayoutState(items = listOf(former, target, categorized, pinned))
        val updated = LayoutEngine.addToFolder(state, payload("vpn"), target.id)
        assertTrue(updated.children(former.id).isEmpty())
        assertEquals(categorized.copy(container = folderContainer(target.id)), updated.children(target.id).single())
        assertEquals(pinned, updated.at(pageContainer(0), 0))
    }

    private fun payload(key: String) = ItemPayload(appKey = key, title = key)
}
