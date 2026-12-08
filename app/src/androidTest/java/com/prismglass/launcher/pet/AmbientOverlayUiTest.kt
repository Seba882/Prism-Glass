package com.prismglass.launcher.pet

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.ui.test.junit4.v2.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsOn
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.core.app.ApplicationProvider
import com.prismglass.launcher.MainActivity
import com.prismglass.launcher.openDesktopOptions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AmbientOverlayUiTest {
    @get:Rule val compose = AndroidComposeTestRule(
        activityRule = ActivityScenarioRule<MainActivity>(Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)),
        activityProvider = { rule ->
            var activity: MainActivity? = null
            rule.scenario.onActivity { activity = it }
            requireNotNull(activity)
        },
    )

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun ambientOverlaySwitchesBetweenEffectsAndLetsTouchesThrough() {
        check(Build.FINGERPRINT.contains("generic") || Build.MODEL.contains("sdk")) { "Ambient overlay fixture must run on an emulator" }
        val context = instrumentation.targetContext
        val pkg = context.packageName
        val hadOverlay = Settings.canDrawOverlays(context)
        val wasEnabled = AmbientOverlay.isEnabled(context)
        val notifications = context.getSystemService(NotificationManager::class.java)
        val hadNotifications = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val store = PetRepository(context.petDataStore)
        val previous = runBlocking { store.settings.first() }
        try {
            shell("appops set $pkg SYSTEM_ALERT_WINDOW allow")
            if (Build.VERSION.SDK_INT >= 33 && !hadNotifications) shell("pm grant $pkg android.permission.POST_NOTIFICATIONS")
            compose.mainClock.autoAdvance = false
            runBlocking { store.update { it.copy(wallpaperEnabled = true, weather = PetWeather.SNOW) } }
            waitFor("Launcher layout is loaded") {
                compose.mainClock.advanceTimeByFrame()
                runCatching { compose.onNodeWithTag("desktopPager").assertExists(); true }.getOrDefault(false)
            }
            compose.openDesktopOptions()
            compose.mainClock.advanceTimeBy(240)
            compose.onNodeWithTag("desktopSettings").performClick()
            compose.mainClock.advanceTimeBy(240)
            compose.onNodeWithTag("section:WALLPAPER").performScrollTo().performClick()
            compose.mainClock.advanceTimeBy(240)
            val toggle = compose.onNodeWithTag("ambientOverlayEnabled")
            if (!wasEnabled) toggle.performClick()
            compose.mainClock.advanceTimeBy(240)
            toggle.assertIsOn()
            waitFor("Ambient service notification") {
                notifications.activeNotifications.any { it.notification.channelId == AMBIENT_OVERLAY_CHANNEL }
            }
            assertFalse(shell("dumpsys window windows").contains("PrismAmbientOverlay"))

            val marker = SystemClock.uptimeMillis()
            val display = compose.activity.resources.displayMetrics
            val launched = shell("am start -W -n $pkg.test/com.prismglass.launcher.fixtures.TestLaunchActivity --ez snowOverlayTouch true --es touchMarker $marker")
            assertTrue(launched, launched.contains("Status: ok"))
            waitFor("Effect window visible over the test app") { shell("dumpsys window windows").contains("PrismAmbientOverlay") }
            waitFor("The target window has focus") {
                shell("dumpsys window displays").lineSequence().any { it.contains("mCurrentFocus") && it.contains("TestLaunchActivity") }
            }
            waitFor("Tap through the overlay") {
                if (shell("logcat -d -s PrismSnowTouch:I").contains("Touch received $marker")) true
                else {
                    shell("input tap ${display.widthPixels / 2} ${display.heightPixels / 2}")
                    false
                }
            }

            for (effect in listOf(PetWeather.RAIN, PetWeather.FIREFLIES, PetWeather.SPARKLES)) {
                runBlocking { store.update { it.copy(weather = effect) } }
                waitFor("${effect.name} rendered over the test app") { overlayEffect() == effect.name }
            }
            val notification = notifications.activeNotifications.single { it.notification.channelId == AMBIENT_OVERLAY_CHANNEL }.notification
            notification.actions.single().actionIntent.send()
            waitFor("Overlay is removed") { !shell("dumpsys window windows").contains("PrismAmbientOverlay") }
            assertFalse(AmbientOverlay.isEnabled(context))
        } finally {
            shell("input keyevent KEYCODE_BACK")
            runBlocking { store.update { previous } }
            repeat(6) { compose.mainClock.advanceTimeByFrame() }
            compose.mainClock.autoAdvance = true
            instrumentation.runOnMainSync { AmbientOverlay.setEnabled(context, wasEnabled) }
            if (!hadOverlay) shell("appops set $pkg SYSTEM_ALERT_WINDOW default")
            // Android kills the instrumented process when the permission is revoked.
            // Restore it from the test host after the runner exits.
        }
    }

    private fun overlayEffect(): String? {
        val windows = shell("dumpsys window windows")
        return Regex("""PrismAmbientOverlay:([A-Z]+)""").find(windows)?.groupValues?.get(1)
    }

    private fun waitFor(label: String, predicate: () -> Boolean) {
        val until = SystemClock.uptimeMillis() + 12_000
        while (SystemClock.uptimeMillis() < until) {
            if (predicate()) return
            SystemClock.sleep(75)
        }
        assertTrue(label, predicate())
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }
}
