package com.prismglass.launcher

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.prismglass.launcher.home.LauncherViewModel
import com.prismglass.launcher.pet.AmbientOverlay
import com.prismglass.launcher.ui.LauncherScreen
import com.prismglass.launcher.assist.resumeAssist
import com.prismglass.launcher.ui.PrismTheme
import com.prismglass.launcher.ui.LocalLauncherPreferences
import com.prismglass.launcher.ui.LocalWidgetController
import com.prismglass.launcher.widgets.*
import com.prismglass.launcher.gestures.SystemActions
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.prismglass.launcher.ui.BackupPicker
import com.prismglass.launcher.ui.LocalBackupPicker
import com.prismglass.launcher.ui.BackupProgress
import java.util.Locale

internal enum class LauncherLanguage(val tag: String, val label: Int) {
    POLISH("pl", R.string.language_polish),
    ENGLISH("en", R.string.language_english),
}

private fun Context.languagePreferences() = getSharedPreferences("launcher_language", Context.MODE_PRIVATE)

internal fun Context.withLauncherLanguage(): Context {
    val language = languagePreferences().getString("language", null) ?: LauncherLanguage.POLISH.tag
    val configuration = Configuration(resources.configuration).apply {
        setLocale(Locale.forLanguageTag(language))
    }
    return createConfigurationContext(configuration)
}

class MainActivity : ComponentActivity() {
    internal val launcherLanguage: LauncherLanguage
        get() = LauncherLanguage.entries.firstOrNull {
            it.tag == languagePreferences().getString("language", null)
        } ?: LauncherLanguage.POLISH

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withLauncherLanguage())
    }

    internal fun changeLauncherLanguage(language: LauncherLanguage) {
        if (launcherLanguage == language) return
        languagePreferences().edit().putString("language", language.tag).apply()
        recreate()
    }

    private val model: LauncherViewModel by viewModels()
    lateinit var widgets: WidgetController
        private set
    lateinit var systemActions: SystemActions
        private set
    private val widgetBind = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { widgets.onBindResult(it.resultCode) }
    private var homeEvent by mutableIntStateOf(0)
    private var isDefault by mutableStateOf(false)
    private var lightStatusBarIcons = true
    private var lightNavigationBarIcons = true
    private val homeRole = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { updateRole() }
    private val backupExport = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(model::exportBackup) }
    private val backupImport = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(model::inspectBackup) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!model.hasHostedActivity && intent.hasCategory(Intent.CATEGORY_HOME)) homeEvent = 1
        model.hasHostedActivity = true
        widgets = WidgetController(this, model) { widgetBind.launch(it) }
        systemActions = SystemActions(this)
        widgets.resumeCommitIfNeeded()
        val initialBars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = initialBars, navigationBarStyle = initialBars)
        setContent {
            val preferences by model.preferences.collectAsStateWithLifecycle()
            LaunchedEffect(preferences.autoRotate) {
                val orientation = if (preferences.autoRotate) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                    else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                if (requestedOrientation != orientation) requestedOrientation = orientation
            }
            LaunchedEffect(preferences.systemWallpaper) {
                if (preferences.systemWallpaper) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
                else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
                window.setBackgroundDrawable(android.graphics.Color.TRANSPARENT.toDrawable())
            }
            CompositionLocalProvider(LocalLauncherPreferences provides preferences, LocalWidgetController provides widgets,
                LocalBackupPicker provides BackupPicker(
                    export = { runCatching { backupExport.launch("Prism-Glass-${java.time.LocalDate.now()}.json") }.onFailure { model.notify(R.string.backup_picker_error) } },
                    open = { runCatching { backupImport.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }.onFailure { model.notify(R.string.backup_picker_error) } })) {
                PrismTheme(preferences.theme, preferences.accentColor, preferences.colorTheme) {
                    com.prismglass.launcher.ui.GlassHost {
                    LauncherScreen(model, homeEvent, isDefault, ::requestHome, ::openHomeSettings, systemActions)
                    BackupProgress(model)
                    com.prismglass.launcher.assist.AssistFox()
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        widgets.start()
        AmbientOverlay.setLauncherVisible(true)
    }

    override fun onStop() {
        AmbientOverlay.setLauncherVisible(false)
        widgets.stop()
        super.onStop()
    }
    override fun onDestroy() { widgets.destroy(); super.onDestroy() }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        model.repository.trimMemory(level)
    }

    // AppWidgetHost has no public ActivityResultContract/IntentSender accessor for protected configure activities.
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == WIDGET_CONFIGURE_REQUEST) widgets.onConfigurationResult(resultCode)
        else super.onActivityResult(requestCode, resultCode, data)
    }
    override fun onResume() {
        super.onResume()
        resumeAssist()
        AmbientOverlay.resume(this)
        restoreSystemBars()
        updateRole()
        model.refresh()
        model.reconcilePendingUninstall()
        com.prismglass.launcher.notifications.BadgeStore.refreshAccess(this)
    }

    /** One owner for this Activity window. Never restore a snapshot from a previous screen. */
    internal fun setSystemBarIcons(lightStatus: Boolean, lightNavigation: Boolean) {
        lightStatusBarIcons = lightStatus
        lightNavigationBarIcons = lightNavigation
        restoreSystemBars()
    }

    private fun restoreSystemBars() {
        val view = window.decorView
        if(!view.isAttachedToWindow) return
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !lightStatusBarIcons
            isAppearanceLightNavigationBars = !lightNavigationBarIcons
            show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if(hasFocus) restoreSystemBars()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        window.decorView.post { if(!isDestroyed) restoreSystemBars() }
    }

    public override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homeEvent++
    }

    private fun updateRole() {
        val roles = getSystemService(RoleManager::class.java)
        isDefault = roles.isRoleAvailable(RoleManager.ROLE_HOME) && roles.isRoleHeld(RoleManager.ROLE_HOME)
    }

    private fun requestHome() {
        val roles = getSystemService(RoleManager::class.java)
        if (roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
            try { homeRole.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME)) }
            catch (_: RuntimeException) { openHomeSettings() }
        } else openHomeSettings()
    }

    private fun openHomeSettings() {
        try { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
        catch (_: RuntimeException) {
            try { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
            catch (_: RuntimeException) { Toast.makeText(this, R.string.settings_error, Toast.LENGTH_LONG).show() }
        }
    }
}







