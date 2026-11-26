package com.prismglass.launcher.ui

import android.appwidget.AppWidgetProviderInfo
import android.os.Bundle
import android.util.SizeF
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.prismglass.launcher.R
import com.prismglass.launcher.settings.GlassTarget
import com.prismglass.launcher.widgets.WidgetController
import com.prismglass.launcher.workspace.*

val LocalWidgetController = staticCompositionLocalOf<WidgetController?> { null }

@Composable
fun HostedWidget(item: LayoutItem, registry: DragRegistry, revision: Long, onMenu: (ItemPayload) -> Unit, modifier: Modifier) {
    val controller = LocalWidgetController.current
    val info = remember(controller, item.widgetId, revision) { runCatching { item.widgetId?.let { controller?.manager?.getAppWidgetInfo(it) } }.getOrNull() }
    val payload = ItemPayload(item.id, title = item.title)
    val label = stringResource(R.string.item_options)
    val density = LocalDensity.current
    var size by remember(item.widgetId) { mutableStateOf(SizeF(0f, 0f)) }
    Box(modifier.then(Modifier.sourceBounds(registry, "item:${item.id}", payload))
        .testTag("widget:${item.id}").semantics { onLongClick(label) { onMenu(payload); true } }) {
        if (controller != null && info != null) {
            key(item.widgetId, info.provider) {
                AndroidView(factory = { context -> controller.host.createView(context, item.widgetId!!, info) },
                    modifier = Modifier.fillMaxSize().onSizeChanged { pixels ->
                        val next = SizeF(pixels.width / density.density, pixels.height / density.density)
                        if (next != size) size = next
                    },
                    update = { view ->
                        (view as? com.prismglass.launcher.widgets.SafeWidgetView)?.reportSize(size)
                    })
            }
        } else Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.Center) {
                Text(item.title, style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.widget_provider_missing), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { controller?.rebind(item) }) { Text(stringResource(R.string.widget_rebind)) }
            }
        }
    }
}

@Composable
fun WidgetMenu(item: LayoutItem, locked: Boolean, onDismiss: () -> Unit, onMove: () -> Unit, onResize: () -> Unit, onRemove: () -> Unit) {
    val controller = LocalWidgetController.current
    val info = remember(item.widgetId) { item.widgetId?.let { controller?.manager?.getAppWidgetInfo(it) } }
    GlassAlertDialog(onDismissRequest = onDismiss, title = { Text(item.title) }, text = {
        Column {
            Text(stringResource(R.string.widget_span, item.spanX, item.spanY))
            if (locked) Text(stringResource(R.string.layout_locked), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { onMove(); onDismiss() }, enabled = !locked, modifier = Modifier.testTag("moveWidget")) { Text(stringResource(R.string.move_item)) }
            TextButton(onClick = { onResize(); onDismiss() }, enabled = !locked && info != null && info.resizeMode != AppWidgetProviderInfo.RESIZE_NONE, modifier = Modifier.testTag("resizeWidget")) { Text(stringResource(R.string.widget_resize)) }
            if (info?.configure != null && info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0)
                TextButton(onClick = { controller?.configure(item); onDismiss() }) { Text(stringResource(R.string.widget_configure)) }
            if (info == null) TextButton(onClick = { controller?.rebind(item); onDismiss() }) { Text(stringResource(R.string.widget_rebind)) }
            TextButton(onClick = { onRemove(); onDismiss() }, enabled = !locked, modifier = Modifier.testTag("removeWidget")) { Text(stringResource(R.string.widget_remove)) }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } })
}

/** Span range a widget may take, from its provider's resize mode and min/max sizes (in cells). */
data class WidgetSpanLimits(val horizontal: Boolean, val vertical: Boolean, val x: IntRange, val y: IntRange)

fun widgetSpanLimits(item: LayoutItem, config: LayoutConfig, info: AppWidgetProviderInfo?, density: Float, cellWidth: Float, cellHeight: Float): WidgetSpanLimits {
    val horizontal = info != null && info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0
    val vertical = info != null && info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0
    fun range(enabled: Boolean, min: Int, max: Int, cell: Float, cells: Int, current: Int): IntRange {
        if (!enabled || info == null) return current..current
        val low = kotlin.math.ceil((min / density + 16f) / cell).toInt().coerceIn(1, cells)
        val high = if (max > 0) kotlin.math.floor(max / density / cell).toInt().coerceIn(low, cells) else cells
        return minOf(low, current)..maxOf(high, current)
    }
    return WidgetSpanLimits(horizontal, vertical,
        range(horizontal, info?.minResizeWidth ?: 0, info?.maxResizeWidth ?: 0, cellWidth, config.columns, item.spanX),
        range(vertical, info?.minResizeHeight ?: 0, info?.maxResizeHeight ?: 0, cellHeight, config.rows, item.spanY))
}

private enum class Edge { LEFT, TOP, RIGHT, BOTTOM }

/**
 * Live resize on the desktop: drag the edge handles, the widget snaps to grid cells while dragging
 * and stops at other items. The new size is saved when the finger is lifted; "Gotowe" or Back ends the mode.
 */
@Composable
fun WidgetResizeFrame(
    item: LayoutItem, layout: LayoutState, cellWidth: androidx.compose.ui.unit.Dp, cellHeight: androidx.compose.ui.unit.Dp,
    onPreview: (LayoutItem?) -> Unit, onCommit: (LayoutItem) -> Unit, onDone: () -> Unit,
) {
    val controller = LocalWidgetController.current
    val info = remember(item.widgetId) { runCatching { item.widgetId?.let { controller?.manager?.getAppWidgetInfo(it) } }.getOrNull() }
    val density = LocalDensity.current
    val limits = widgetSpanLimits(item, layout.config, info, density.density, cellWidth.value, cellHeight.value)
    val columns = layout.config.columns
    var current by remember(item) { mutableStateOf(item) }
    val latest by rememberUpdatedState(item)
    val col = current.position % columns; val row = current.position / columns
    val primary = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxSize()) {
    Box(Modifier.offset(cellWidth * col, cellHeight * row).size(cellWidth * current.spanX, cellHeight * current.spanY)
        .border(2.dp, primary, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).testTag("widgetResizeFrame")) {
        Edge.entries.filter { if (it == Edge.LEFT || it == Edge.RIGHT) limits.horizontal else limits.vertical }.forEach { edge ->
            val alignment = when (edge) { Edge.LEFT -> Alignment.CenterStart; Edge.RIGHT -> Alignment.CenterEnd; Edge.TOP -> Alignment.TopCenter; Edge.BOTTOM -> Alignment.BottomCenter }
            val shift = when (edge) { Edge.LEFT -> Modifier.offset(x = (-20).dp); Edge.RIGHT -> Modifier.offset(x = 20.dp); Edge.TOP -> Modifier.offset(y = (-20).dp); Edge.BOTTOM -> Modifier.offset(y = 20.dp) }
            Box(Modifier.align(alignment).then(shift).size(40.dp).testTag("resizeHandle:${edge.name}")
                .pointerInput(edge, layout) {
                    var start = latest; var dx = 0f; var dy = 0f
                    detectDragGestures(
                        onDragStart = { start = latest; current = latest; dx = 0f; dy = 0f },
                        onDragEnd = { val result = current; onPreview(null); if (result != start) onCommit(result) },
                        onDragCancel = { current = start; onPreview(null) },
                    ) { change, amount ->
                        change.consume(); dx += amount.x; dy += amount.y
                        val dc = kotlin.math.round(dx / cellWidth.toPx()).toInt()
                        val dr = kotlin.math.round(dy / cellHeight.toPx()).toInt()
                        val c0 = start.position % columns; val r0 = start.position / columns
                        val candidate = when (edge) {
                            Edge.RIGHT -> start.copy(spanX = (start.spanX + dc).coerceIn(limits.x))
                            Edge.BOTTOM -> start.copy(spanY = (start.spanY + dr).coerceIn(limits.y))
                            Edge.LEFT -> { val span = (start.spanX - dc).coerceIn(limits.x); val c = (c0 + start.spanX - span).coerceAtLeast(0)
                                start.copy(spanX = c0 + start.spanX - c, position = r0 * columns + c) }
                            Edge.TOP -> { val span = (start.spanY - dr).coerceIn(limits.y); val r = (r0 + start.spanY - span).coerceAtLeast(0)
                                start.copy(spanY = r0 + start.spanY - r, position = r * columns + c0) }
                        }
                        // Only sizes that fit the page without covering other items are shown; otherwise the frame stays put.
                        if (candidate != current && LayoutEngine.fits(layout, candidate)) { current = candidate; onPreview(candidate) }
                    }
                }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(if (edge == Edge.LEFT || edge == Edge.RIGHT) 8.dp else 28.dp, if (edge == Edge.LEFT || edge == Edge.RIGHT) 28.dp else 8.dp)
                    .background(primary, androidx.compose.foundation.shape.RoundedCornerShape(4.dp)))
            }
        }
    }
    // Size and "Done" sit in a bar at the bottom of the page, so they never cover a small widget.
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = .9f), contentColor = MaterialTheme.colorScheme.onSurface) {
                Text(stringResource(R.string.widget_span, current.spanX, current.spanY), Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.width(6.dp))
            Button(onClick = onDone, contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.height(32.dp).testTag("widgetResizeDone")) {
                Text(stringResource(R.string.widget_resize_done))
            }
        }
    }
}
