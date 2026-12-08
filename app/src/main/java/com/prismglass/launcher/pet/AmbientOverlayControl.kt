package com.prismglass.launcher.pet

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prismglass.launcher.MainActivity
import com.prismglass.launcher.R
import com.prismglass.launcher.ui.Toggle

@Composable
internal fun AmbientOverlayControl(effect: PetWeather?) {
    val activity = LocalActivity.current as? MainActivity ?: return
    val enabled by AmbientOverlay.enabled.collectAsStateWithLifecycle()
    val notification = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun enable() {
        AmbientOverlay.setEnabled(activity, true)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            notification.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val overlayPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Settings.canDrawOverlays(activity)) enable()
    }
    LaunchedEffect(enabled, effect) { if (enabled && effect != null) AmbientOverlay.resume(activity) }
    if (effect == null && !enabled) return
    Toggle(stringResource(R.string.ambient_overlay_title), enabled, "ambientOverlayEnabled") { selected ->
        when {
            !selected -> AmbientOverlay.setEnabled(activity, false)
            effect == null -> Unit
            Settings.canDrawOverlays(activity) -> enable()
            else -> {
                val permission = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", activity.packageName, null))
                runCatching { overlayPermission.launch(permission) }
                    .recoverCatching { overlayPermission.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)) }
                    .onFailure {
                        android.widget.Toast.makeText(activity, R.string.settings_error, android.widget.Toast.LENGTH_SHORT).show()
                    }
            }
        }
    }
    Text(stringResource(if (effect == null) R.string.ambient_overlay_inactive else R.string.ambient_overlay_hint),
        style = MaterialTheme.typography.bodySmall)
}
