package com.prismglass.launcher.apps

import com.prismglass.launcher.ai.CATEGORY_GAME
import com.prismglass.launcher.ai.CATEGORY_PRODUCTIVITY
import com.prismglass.launcher.ai.CATEGORY_UNDEFINED
import com.prismglass.launcher.apps.DrawerFolderCategory.*
import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerFolderCategoryTest {
    @Test fun polishBanksMatchOfficialPackagesAndLauncherNamesWithoutMatchingPartialWords() {
        assertEquals(PAYMENTS, classify("Mobilny", "com.getingroup.mobilebanking"))
        assertEquals(PAYMENTS, classify("Mobilny", "softax.pekao.powerpay"))
        assertEquals(PAYMENTS, classify("Mobilny", "pl.pkobp.iko"))
        for (label in listOf("VeloBank", "Velo Bank", "PeoPay", "IKO", "mBank", "Moje ING")) {
            assertEquals(label, PAYMENTS, classify(label, "pl.example.mobile"))
        }
        assertEquals(OTHER, classify("Ikona", "com.getingroup.mobilebankingexample"))
        assertEquals(OTHER.title, DrawerFolderCategory.previousFolder("VeloBank", "com.getingroup.mobilebanking", CATEGORY_UNDEFINED, false, 0, PAYMENTS))
        assertEquals(TOOLS.title, DrawerFolderCategory.previousFolder("VeloBank", "com.getingroup.mobilebanking", CATEGORY_PRODUCTIVITY, false, 0, PAYMENTS))
        assertEquals(null, DrawerFolderCategory.previousFolder("VeloBank", "com.getingroup.mobilebanking", CATEGORY_UNDEFINED, true, 0, WORK))
        assertEquals(null, DrawerFolderCategory.previousFolder("Revolut", "com.revolut", CATEGORY_UNDEFINED, false, 0, PAYMENTS))
    }

    @Test fun recognizesRequestedAppsAndSeparatesProductsFromTheSameBrand() {
        val expected = mapOf(
            "Radio UK" to PLAYERS, "Radio FM UK" to PLAYERS,
            "IKEA" to STORES, "Żappka" to STORES, "IKEA Home smart" to HOME,
            "Verify" to MFA, "Okta Verify" to MFA,
            "KFC Polska" to FOOD, "McDonald's" to FOOD, "McDonalds" to FOOD,
            "BP" to TRANSPORT, "ORLEN" to TRANSPORT, "Shell" to TRANSPORT, "MOL" to TRANSPORT,
            "bpme" to TRANSPORT, "ORLEN VITAY" to TRANSPORT, "MOL Move" to TRANSPORT, "ORLEN Paczka" to SERVICES,
            "Termux shell" to IT,
        )
        for ((label, category) in expected) {
            val pkg = if (label == "Termux shell") "com.termux" else "pl.example.application"
            assertEquals(label, category, classify(label, pkg, CATEGORY_PRODUCTIVITY))
        }
        assertEquals(STORES, classify("Zakupy", "pl.zabka.apb2c"))
        assertEquals(HOME, classify("IKEA", "com.ikea.inter.homesmart.system2"))
        assertEquals(MFA, classify("Verify", "com.google.android.apps.authenticator2"))
        assertEquals(MFA, DrawerFolderCategory.classify("Verify", "com.okta.android.auth", CATEGORY_UNDEFINED, isWork = true))
        assertEquals(GAMES, classify("Shell Game Tools", "com.example.shellgame"))
        assertEquals(OTHER.title, DrawerFolderCategory.previousFolder("Żappka", "com.example.zappka", CATEGORY_UNDEFINED, false, 1, STORES))
        assertEquals(null, DrawerFolderCategory.previousFolder("KFC", "com.example.kfc", CATEGORY_UNDEFINED, false, 2, FOOD))
    }

    @Test fun matchesVendorsAndDistinguishesSimilarCategories() {
        assertEquals(MICROSOFT, classify("Teams", "com.microsoft.teams"))
        assertEquals(GOOGLE, classify("Gmail", "com.google.android.gm"))
        assertEquals(TRANSPORT, classify("Uber", "com.ubercab"))
        assertEquals(FOOD, classify("Uber Eats", "com.ubercab.eats"))
        assertEquals(CHAT, classify("Signal", "org.thoughtcrime.securesms"))
        assertEquals(STORES, classify("Lidl Plus", "com.example.loyalty"))
        assertEquals(ONLINE_SHOPS, classify("Allegro", "pl.allegro"))
    }

    @Test fun usesAndroidCategoryAndWorkProfileBeforeTheFallback() {
        assertEquals(22, DrawerFolderCategory.entries.size)
        assertEquals(GAMES, classify("Sudoku", "com.example.sudoku", CATEGORY_GAME))
        assertEquals(WORK, DrawerFolderCategory.classify("Portal", "com.example.portal", CATEGORY_UNDEFINED, isWork = true))
        assertEquals(OTHER, classify("Acme", "com.googlelooking.app"))
    }

    private fun classify(label: String, pkg: String, category: Int = CATEGORY_UNDEFINED) =
        DrawerFolderCategory.classify(label, pkg, category, isWork = false)
}
