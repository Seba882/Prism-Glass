package com.prismglass.launcher.ui

import android.graphics.RenderEffect
import android.graphics.Shader
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.prismglass.launcher.settings.*
import java.util.function.Consumer
import kotlin.math.roundToInt

/** A display list, never a CPU bitmap or a screenshot of another app. */
class GlassBackdrop(val layer: GraphicsLayer) {
    var position by mutableStateOf(Offset.Unspecified)
}
val LocalSceneBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }
val LocalWorkspaceBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }
val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }
val GlassActiveKey = SemanticsPropertyKey<Boolean>("PrismGlassActive")
val GlassBlurKey = SemanticsPropertyKey<Float>("PrismGlassBlurDp")
val GlassModeKey = SemanticsPropertyKey<String>("PrismGlassMode")
val GlassTargetKey = SemanticsPropertyKey<String>("PrismGlassTarget")

fun Modifier.recordGlassBackdrop(source: GlassBackdrop?): Modifier = if (source == null) this else
    onGloballyPositioned { source.position = it.localToScreen(Offset.Zero) }.drawWithContent {
        source.layer.record { this@drawWithContent.drawContent() }
        drawLayer(source.layer)
    }

@Composable
fun GlassHost(content: @Composable () -> Unit) {
    val settings = LocalLauncherPreferences.current.glass
    val wallpaper = LocalLauncherPreferences.current.systemWallpaper
    val environment = rememberGlassEnvironment()
    val policy = resolveGlass(settings, environment)
    val wallpaperColors = if (wallpaper) rememberSystemWallpaperColors() else null
    // Off, Lite and zero blur allocate no backdrop display lists.
    val scene = if (policy.blurDp > 0 && !wallpaper) rememberGraphicsLayer().let { layer -> remember(layer) { GlassBackdrop(layer) } } else null
    val workspace = if (policy.blurDp > 0) rememberGraphicsLayer().let { layer -> remember(layer) { GlassBackdrop(layer) } } else null
    CompositionLocalProvider(LocalGlassEnvironment provides environment, LocalGlassPolicy provides policy, LocalSystemWallpaperColors provides wallpaperColors,
        LocalSceneBackdrop provides scene, LocalWorkspaceBackdrop provides workspace, LocalGlassBackdrop provides scene) {
        Box(Modifier.fillMaxSize()) {
            if (!wallpaper) PurpleBackground(Modifier.matchParentSize().recordGlassBackdrop(scene))
            content()
        }
    }
}

@Composable
private fun PurpleBackground(modifier: Modifier) {
    val policy = LocalGlassPolicy.current
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .5f
    val prefs = LocalLauncherPreferences.current
    val design = prefs.colorTheme
    val accent = design?.fill ?: prefs.accentColor
    val isViolet = design == null && AccentPalette.opaque(accent) == AccentPalette.VIOLET
    fun tone(upstream: Long, amount: Float, toward: Int) = if (isViolet) Color(upstream) else Color(AccentPalette.mix(accent, toward, amount))
    val gradientStart = if (design != null) colors.surfaceContainer else if (dark) tone(0xFF291746, .65f, 0xFF000000.toInt()) else tone(0xFFECE0FC, .82f, -1)
    val gradientEnd = if (design != null) colors.surface else if (dark) Color(0xFF141E36) else Color(0xFFE1EBFF)
    val glow = tone(0xFF9563DB, .2f, -1)
    val ribbonColor = design?.let { Color(it.highlight) } ?: tone(0xFFBFA2F4, .5f, -1)
    Canvas(modifier) {
        drawRect(colors.background)
        if (policy.enabled) {
            drawRect(Brush.linearGradient(listOf(
                gradientStart,
                colors.background, gradientEnd),
                start = Offset.Zero, end = Offset(size.width, size.height)))
            if (policy.mode != GlassMode.LITE) {
                drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = if (dark) .30f else .20f), Color.Transparent),
                    center = Offset(size.width * .15f, size.height * .25f), radius = size.width * .8f),
                    radius = size.width * .8f, center = Offset(size.width * .15f, size.height * .25f))
                // Fixed sculpted ribbons create depth without an idle animation/render loop.
                val ribbon = Path().apply {
                    moveTo(-size.width * .1f, size.height * .68f)
                    cubicTo(size.width * .5f, size.height * .35f, size.width * .4f, size.height * .9f, size.width * 1.1f, size.height * .55f)
                }
                drawPath(ribbon, ribbonColor.copy(alpha = if (dark) .14f else .23f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = size.width * .16f))
                drawPath(ribbon, Color.White.copy(alpha = if (dark) .07f else .22f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx()))
            }
        }
    }
}

/** Effects are on an isolated background child. Foreground text, icons and native widgets stay sharp. */
@Composable
fun GlassSurface(
    target: GlassTarget,
    modifier: Modifier = Modifier,
    backdrop: GlassBackdrop? = LocalGlassBackdrop.current,
    proportionalCorners: Boolean = false,
    folderAppearance: com.prismglass.launcher.settings.FolderAppearance? = null,
    systemWallpaperBehind: Boolean = false,
    content: @Composable () -> Unit,
) {
    val settings = LocalLauncherPreferences.current.glass
    val policy = LocalGlassPolicy.current
    val active = policy.enabled && target !in settings.disabledTargets
    val customOpacity = folderAppearance?.transparency?.let { 1f - it / 100f }
    val blur = if (active) policy.blurDp * (customOpacity ?: 1f) else 0f
    val corner = if (active) settings.corners else 26
    // Folder tiles use the same fraction of their side at every size.
    val shape = if (proportionalCorners) RoundedCornerShape(percent = corner.coerceIn(0, 48) / 2)
        else RoundedCornerShape(corner.dp)
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val progress by animateFloatAsState(if (entered) 1f else 0f, tween(if (active) policy.durationMillis else 0), label = "glassEntrance")
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .5f
    val prefs = LocalLauncherPreferences.current
    val tint = Color(prefs.colorTheme?.glassTint(dark) ?: AccentPalette.glassTint(prefs.accentColor, dark, compact = false))
    val reflectionTint = prefs.colorTheme?.let { Color(it.highlight) } ?: Color(0xFFBF91FF)
    val glassTint = if (target == GlassTarget.SEARCH) lerp(tint, colors.onSurface, .09f) else tint
    val density = LocalDensity.current
    val radius = with(density) { blur.dp.toPx() }
    val systemBlur = systemWallpaperBehind && backdrop == null && radius > 0f
    val needsWallpaperWash = systemBlur && !applySystemWallpaperBlur(radius.roundToInt().coerceAtLeast(1))
    val hasBackdrop = backdrop != null
    val effect = remember(radius, hasBackdrop) { if (radius > 0 && hasBackdrop) RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP).asComposeRenderEffect() else null }
    var position by remember { mutableStateOf(Offset.Unspecified) }
    val opacity = 1f - settings.transparency.coerceIn(0, 100) / 100f
    // Keep editable text legible even over the brightest and darkest wallpaper.
    val tintAlpha = customOpacity ?: when {
        !active -> 1f
        target == GlassTarget.SEARCH -> .82f + .18f * opacity
        else -> opacity
    }
    val color = folderAppearance?.color?.let { Color(it) } ?: if (active) glassTint else colors.surfaceContainer
    val reflection = policy.reflection * (customOpacity ?: 1f)
    Box(modifier.semantics { this[GlassActiveKey] = active; this[GlassBlurKey] = blur; this[GlassModeKey] = policy.mode.name; this[GlassTargetKey] = target.name }
        .then(if (active && policy.durationMillis > 0) Modifier.graphicsLayer {
            alpha = progress; scaleX = .985f + .015f * progress; scaleY = scaleX
        } else Modifier)
        .clip(shape).then(if (effect != null) Modifier.onGloballyPositioned { position = it.localToScreen(Offset.Zero) } else Modifier)) {
        if (needsWallpaperWash) {
            val palette = LocalSystemWallpaperColors.current
            val primary = palette?.primaryColor?.toArgb()?.let { Color(it) } ?: colors.background
            val secondary = palette?.secondaryColor?.toArgb()?.let { Color(it) } ?: primary
            val tertiary = palette?.tertiaryColor?.toArgb()?.let { Color(it) } ?: secondary
            Box(Modifier.matchParentSize().testTag("drawerWallpaperWash").background(
                brush = Brush.linearGradient(listOf(primary, secondary, tertiary)), alpha = settings.blur / 100f))
        } else if (effect != null && backdrop != null) {
            Box(Modifier.matchParentSize().graphicsLayer { renderEffect = effect; compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    if (position.isSpecified && backdrop.position.isSpecified) {
                        val delta = backdrop.position - position
                        translate(delta.x, delta.y) { drawLayer(backdrop.layer) }
                    }
                })
        }
        Box(Modifier.matchParentSize().background(color.copy(alpha = tintAlpha)))
        if (active && reflection > 0) {
            Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(
                Color.White.copy(alpha = .26f * reflection), reflectionTint.copy(alpha = .08f * reflection),
                Color.Transparent, Color.White.copy(alpha = .08f * reflection)))))
        }
        if (target == GlassTarget.SETTINGS || target == GlassTarget.MENUS || target == GlassTarget.PANELS) {
            com.prismglass.launcher.pet.DialogParticles(Modifier.matchParentSize(), if (effect != null) 1f else tintAlpha)
        }
        CompositionLocalProvider(LocalContentColor provides colors.onSurface) { content() }
    }
}

/** The system wallpaper is a separate surface. Android's compositor can blur it without reading its bitmap. */
@Composable
private fun applySystemWallpaperBlur(radius: Int): Boolean {
    val activity = LocalActivity.current ?: return false
    val manager = activity.windowManager
    val window = activity.window
    var supported by remember(manager) { mutableStateOf(manager.isCrossWindowBlurEnabled) }
    DisposableEffect(manager) {
        val listener = Consumer<Boolean> { supported = it }
        manager.addCrossWindowBlurEnabledListener(listener)
        onDispose { manager.removeCrossWindowBlurEnabledListener(listener) }
    }
    if (supported) DisposableEffect(window, radius) {
        val flag = WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        val oldFlag = window.attributes.flags and flag
        val oldRadius = window.attributes.blurBehindRadius
        window.attributes = window.attributes.apply { flags = flags or flag; blurBehindRadius = radius }
        onDispose {
            window.attributes = window.attributes.apply { flags = (flags and flag.inv()) or oldFlag; blurBehindRadius = oldRadius }
        }
    }
    return supported
}

@Composable
fun GlassAlertDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    target: GlassTarget = GlassTarget.MENUS,
) {
    Dialog(onDismissRequest = onDismissRequest) {
        GlassSurface(target, Modifier.widthIn(max = 560.dp).fillMaxWidth(), backdrop = LocalWorkspaceBackdrop.current) {
            Column(Modifier.padding(24.dp)) {
                ProvideTextStyle(MaterialTheme.typography.headlineSmall) { title() }
                Spacer(Modifier.height(16.dp))
                Box(Modifier.weight(1f, fill = false)) { ProvideTextStyle(MaterialTheme.typography.bodyMedium) { text() } }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { dismissButton?.invoke(); confirmButton() }
            }
        }
    }
}
