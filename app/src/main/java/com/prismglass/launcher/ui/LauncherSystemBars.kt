package com.prismglass.launcher.ui

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import com.prismglass.launcher.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal val LocalSystemWallpaperColors = compositionLocalOf<WallpaperColors?> { null }

/** Policy follows the visible background, independent of pet animation, drag and modal state. */
@Composable
internal fun LauncherSystemBars(darkBackground: Boolean, systemWallpaper: Boolean, photo: ImageBitmap?) {
    val activity = LocalActivity.current as? MainActivity ?: return
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < .5f
    val lightStatusIcons = when {
        darkBackground -> true
        photo != null -> !photoSupportsDarkStatusIcons(photo)
        systemWallpaper -> !LocalSystemWallpaperColors.current.supportsDarkIcons()
        else -> darkTheme
    }
    val lightNavigationIcons = darkTheme || darkBackground || photo != null || systemWallpaper
    val configuration = LocalConfiguration.current
    LaunchedEffect(activity, lightStatusIcons, lightNavigationIcons, configuration.orientation, configuration.uiMode) {
        activity.setSystemBarIcons(lightStatusIcons, lightNavigationIcons)
    }
}

@Composable
internal fun rememberSystemWallpaperColors(): WallpaperColors? {
    val context = androidx.compose.ui.platform.LocalContext.current
    val manager = remember(context) { WallpaperManager.getInstance(context) }
    var palette by remember(manager) { mutableStateOf<WallpaperColors?>(null) }
    DisposableEffect(manager) {
        val listener = WallpaperManager.OnColorsChangedListener { colors, which ->
            if (which and WallpaperManager.FLAG_SYSTEM != 0) palette = colors
        }
        manager.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper()))
        palette = manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
        onDispose { manager.removeOnColorsChangedListener(listener) }
    }
    return palette
}

@Composable
private fun photoSupportsDarkStatusIcons(photo: ImageBitmap): Boolean {
    val window = LocalWindowInfo.current.containerSize
    val barHeight = WindowInsets.statusBars.getTop(LocalDensity.current)
    val darkIcons by produceState(false, photo, window, barHeight) {
        if (window != IntSize.Zero && barHeight > 0) value = withContext(Dispatchers.Default) {
            // Match the centered crop used to draw the photo, then sample its status-bar area.
            val bitmap = photo.asAndroidBitmap()
            val scale = maxOf(window.width.toFloat() / bitmap.width, window.height.toFloat() / bitmap.height) * 1.08f
            val width = (window.width / scale).roundToInt().coerceIn(1, bitmap.width)
            val height = (barHeight / scale).roundToInt().coerceIn(1, bitmap.height)
            val top = ((bitmap.height - window.height / scale) / 2).roundToInt().coerceIn(0, bitmap.height - height)
            WallpaperColors.fromBitmap(Bitmap.createBitmap(bitmap, (bitmap.width - width) / 2, top, width, height))
                .supportsDarkIcons()
        }
    }
    return darkIcons
}

private fun WallpaperColors?.supportsDarkIcons() =
    this != null && colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
