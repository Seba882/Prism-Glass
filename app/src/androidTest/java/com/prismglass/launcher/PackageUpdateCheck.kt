package com.prismglass.launcher

import android.os.ParcelFileDescriptor
import android.os.Process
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
import com.prismglass.launcher.workspace.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PackageUpdateCheck {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
        .bufferedReader().use { it.readText() }

    @Test fun updatesInstalledApkTwiceAndLaunchesFromTheSameCustomFolder() {
        // Push APKs of com.prismglass.updatefixture signed with the same key and version codes 1–3.
        // Use .OldActivity for versions 1 and 2 and .NewActivity for version 3.
        assumeTrue("Requires the local APK update fixtures", InstrumentationRegistry.getArguments().getString("packageUpdateFixtures") == "true")
        val model = ViewModelProvider(compose.activity)[LauncherViewModel::class.java]
        val pkg = "com.prismglass.updatefixture"
        val expectedOld = "${Process.myUserHandle().hashCode()}:$pkg/$pkg.OldActivity"
        val expectedNew = "${Process.myUserHandle().hashCode()}:$pkg/$pkg.NewActivity"
        val pet = PetRepository(instrumentation.targetContext.petDataStore)
        val oldPet = runBlocking { pet.settings.first() }
        val oldPrefs = runBlocking { model.preferencesRepository.data.first() }
        val oldLayout = runBlocking { model.layoutRepository.state.first { it != null }!! }
        fun install(version: Int) {
            val previousRevision = model.state.value.revision
            val result = shell("pm install -r /data/local/tmp/prism-package-update-$version.apk")
            assertTrue(result, result.contains("Success"))
            compose.waitUntil(15_000) { model.state.value.revision > previousRevision }
        }
        fun assertAssignment(appKey: String) {
            compose.waitUntil(15_000) {
                model.state.value.apps.any { it.key == appKey } &&
                    model.workspace.value.layout?.children("update-check")?.singleOrNull()?.appKey == appKey
            }
            val actual = model.workspace.value.layout!!
            assertEquals("fixed-entry", actual.children("update-check").single().id)
            assertEquals(1, actual.items.count { it.appKey?.contains(pkg) == true })
            assertTrue(actual.items.none { it.container.startsWith("page:") })
        }
        try {
            runBlocking {
                pet.update { PetSettings() }
                model.preferencesRepository.update { LauncherPreferences() }
            }
            install(1)
            compose.waitUntil(15_000) { model.state.value.apps.any { it.key == expectedOld } }
            model.setAutoAddNewApps(true)
            compose.waitUntil(15_000) { model.preferences.value.autoAddNewApps }
            val folder = LayoutItem("update-check", title = "Aktualizacje", container = DRAWER, position = 0)
            runBlocking {
                model.layoutRepository.edit {
                    it.copy(items = listOf(folder, LayoutItem("fixed-entry", title = "Prism Update Test", appKey = expectedOld,
                        container = folderContainer(folder.id), position = 0)))
                }
                model.preferencesRepository.update { it.copy(automaticDrawerFolders = true) }
            }
            model.refresh()
            compose.waitUntil(15_000) { model.workspace.value.layout?.items?.count { it.isFolder } == 23 }
            install(2)
            assertAssignment(expectedOld)
            install(3)
            assertAssignment(expectedNew)
            compose.openDrawer()
            compose.onNodeWithTag("drawerFolder:update-check").performClick()
            compose.onNodeWithTag("item:fixed-entry").performClick()
            compose.waitUntil(8_000) {
                shell("dumpsys activity activities").lineSequence().any { "topResumedActivity" in it && "$pkg/.NewActivity" in it }
            }
        } finally {
            runBlocking {
                model.preferencesRepository.update { oldPrefs }
                model.layoutRepository.edit { oldLayout }
                pet.update { oldPet }
            }
            shell("pm uninstall $pkg")
        }
    }
}
