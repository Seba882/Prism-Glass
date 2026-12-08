package com.prismglass.launcher.pet

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.geometry.Rect
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.prismglass.launcher.MainActivity
import com.prismglass.launcher.R
import com.prismglass.launcher.withLauncherLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.random.Random

internal object AmbientOverlay {
    private const val ENABLED = "enabled"
    private val enabledState = MutableStateFlow(false)
    val enabled = enabledState.asStateFlow()
    private val launcherVisible = MutableStateFlow(false)
    val visibleInPrism = launcherVisible.asStateFlow()

    private fun preferences(context: Context) = context.getSharedPreferences("snow_overlay", Context.MODE_PRIVATE)

    fun setLauncherVisible(visible: Boolean) { launcherVisible.value = visible }

    fun isEnabled(context: Context): Boolean =
        Settings.canDrawOverlays(context) && preferences(context).getBoolean(ENABLED, false)

    fun setEnabled(context: Context, enable: Boolean) {
        val granted = enable && Settings.canDrawOverlays(context)
        preferences(context).edit { putBoolean(ENABLED, granted) }
        enabledState.value = granted
        if (!granted) context.stopService(Intent(context, AmbientOverlayService::class.java))
    }

    fun resume(activity: MainActivity) {
        refreshPermission(activity)
        if (!enabledState.value) return
        activity.lifecycleScope.launch {
            val settings = try { PetRepository(activity.applicationContext.petDataStore).settings.first() }
                catch (_: IOException) { return@launch }
            if (enabledState.value && settings.hasAmbientEffect && activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                try {
                    ContextCompat.startForegroundService(activity, Intent(activity, AmbientOverlayService::class.java))
                } catch (_: IllegalStateException) {
                    // If the Activity just went to the background, the next onResume can start it.
                } catch (_: SecurityException) {
                    refreshPermission(activity)
                }
            }
        }
    }

    fun refreshPermission(context: Context) {
        if (!Settings.canDrawOverlays(context)) setEnabled(context, false)
        else enabledState.value = isEnabled(context)
    }
}

// Keep the existing channel so its notification permission and visibility survive an update.
internal const val AMBIENT_OVERLAY_CHANNEL = "snow_overlay"
private const val AMBIENT_OVERLAY_NOTIFICATION = 10701
private const val STOP_EFFECT = "com.prismglass.launcher.STOP_AMBIENT_OVERLAY"

class AmbientOverlayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val screenAwake = MutableStateFlow(false)
    private val overlayAllowed = MutableStateFlow(false)
    private val overlayContext by lazy {
        val display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    }
    private val windows by lazy { overlayContext.getSystemService(WindowManager::class.java) }
    private val appOps by lazy { getSystemService(AppOpsManager::class.java) }
    private var overlay: AmbientEffectView? = null
    private var monitoring = false
    private val permissionChanges = AppOpsManager.OnOpChangedListener { _, _ ->
        scope.launch { overlayAllowed.value = Settings.canDrawOverlays(this@AmbientOverlayService) }
    }
    private val screenChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { updateScreenState() }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP_EFFECT) {
            AmbientOverlay.setEnabled(this, false)
            return START_NOT_STICKY
        }
        if (monitoring) return START_STICKY
        if (!AmbientOverlay.isEnabled(this)) { stopSelf(); return START_NOT_STICKY }
        try {
            val notification = createNotification()
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(AMBIENT_OVERLAY_NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else startForeground(AMBIENT_OVERLAY_NOTIFICATION, notification)
        } catch (_: IllegalStateException) {
            stopSelf()
            return START_NOT_STICKY
        } catch (_: SecurityException) {
            stopSelf()
            return START_NOT_STICKY
        }

        monitoring = true
        overlayAllowed.value = Settings.canDrawOverlays(this)
        updateScreenState()
        ContextCompat.registerReceiver(this, screenChanges, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        appOps.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, permissionChanges)
        scope.launch {
            val settings = PetRepository(applicationContext.petDataStore).settings
                .distinctUntilChanged().catch { if (it is IOException) emit(PetSettings()) else throw it }
            combine(settings, screenAwake, AmbientOverlay.visibleInPrism, overlayAllowed) { pet, awake, inPrism, allowed ->
                if (!allowed || !pet.hasAmbientEffect || !AmbientOverlay.isEnabled(this@AmbientOverlayService)) {
                    if (!allowed) AmbientOverlay.setEnabled(this@AmbientOverlayService, false)
                    stopSelf()
                    return@combine null
                }
                pet.takeIf { awake && !inPrism }
            }.collect { if (it == null) removeOverlay() else showOverlay(it) }
        }
        return START_STICKY
    }

    private fun updateScreenState() {
        screenAwake.value = getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked
    }

    private fun showOverlay(settings: PetSettings) {
        overlay?.let { view ->
            if (view.settings.weather.resolved != settings.weather.resolved) {
                val layout = view.layoutParams as WindowManager.LayoutParams
                layout.title = windowTitle(settings)
                windows.updateViewLayout(view, layout)
            }
            view.settings = settings
            return
        }
        val view = AmbientEffectView(overlayContext).apply { this.settings = settings }
        val touchLimit = getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch
        val layout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            // A higher window alpha can make Android reject touches for the app underneath.
            alpha = (touchLimit - .05f).coerceIn(0f, .75f)
            title = windowTitle(settings)
        }
        try {
            windows.addView(view, layout)
            overlay = view
        } catch (_: WindowManager.BadTokenException) {
            stopSelf()
        } catch (_: SecurityException) {
            AmbientOverlay.refreshPermission(this)
            stopSelf()
        }
    }

    private fun windowTitle(settings: PetSettings) = "PrismAmbientOverlay:${settings.weather.resolved.name}"

    private fun removeOverlay() {
        overlay?.let(windows::removeViewImmediate)
        overlay = null
    }

    private fun createNotification(): Notification {
        val ctx = withLauncherLanguage()
        val channelName = ctx.getString(R.string.ambient_overlay_title)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(AMBIENT_OVERLAY_CHANNEL, channelName, NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 0, Intent(this, AmbientOverlayService::class.java).setAction(STOP_EFFECT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, AMBIENT_OVERLAY_CHANNEL)
            .setSmallIcon(R.drawable.ic_ambient_effect)
            .setContentTitle(channelName)
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .addAction(Notification.Action.Builder(null, ctx.getString(R.string.ambient_overlay_stop), stop).build())
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        if (monitoring) {
            appOps.stopWatchingMode(permissionChanges)
            unregisterReceiver(screenChanges)
        }
        removeOverlay()
        super.onDestroy()
    }
}

private class AmbientEffectView(context: Context) : View(context) {
    private val particles = ParticleField(Random.nextInt())
    private val painter = AmbientParticlePainter()
    private var area = Rect.Zero
    private var lastFrame = 0L
    var settings = PetSettings()
        set(value) {
            val areaChanged = field.effectArea != value.effectArea
            field = value
            if (areaChanged) updateArea(width, height)
        }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        updateArea(width, height)
    }

    private fun updateArea(width: Int, height: Int) {
        val top = if (settings.effectArea == PetEffectArea.LOWER_SCREEN) height * .45f else 0f
        area = Rect(0f, top, width.toFloat(), height.toFloat())
        particles.reset(area)
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        lastFrame = 0L
        if (visibility == VISIBLE) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (!isShown || windowVisibility != VISIBLE || width <= 0 || height <= 0) return
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1000f).coerceAtMost(.1f)
        lastFrame = now
        val density = resources.displayMetrics.density
        particles.step(dt, settings.weather.resolved, emptyList(), area, settings.effectIntensity, settings.effectSpeed, density)
        painter.draw(canvas, particles, settings, density, (now % 100_000) / 1000f)
        postInvalidateDelayed(33)
    }
}
