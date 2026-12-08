package com.prismglass.launcher.ui

import android.appwidget.AppWidgetProviderInfo
import android.appwidget.AppWidgetHostView
import android.graphics.Rect
import android.util.SizeF
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.viewinterop.AndroidView
import com.prismglass.launcher.R
import com.prismglass.launcher.widgets.WidgetController
import com.prismglass.launcher.workspace.*
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

val LocalWidgetController = staticCompositionLocalOf<WidgetController?> { null }

internal fun canResizeWidget(item: LayoutItem, info: AppWidgetProviderInfo?): Boolean =
    PetWidgetKind.fromProvider(item.provider) != null || info != null && info.resizeMode != AppWidgetProviderInfo.RESIZE_NONE

@Composable
fun HostedWidget(item: LayoutItem, registry: DragRegistry, revision: Long, onMenu: (ItemPayload) -> Unit, modifier: Modifier, pet: com.prismglass.launcher.pet.PetViewModel? = null) {
    val controller = LocalWidgetController.current
    val info = remember(controller, item.widgetId, revision) { runCatching { item.widgetId?.let { controller?.manager?.getAppWidgetInfo(it) } }.getOrNull() }
    val payload = ItemPayload(item.id, title = item.title)
    val label = stringResource(R.string.item_options)
    val density = LocalDensity.current
    var size by remember(item.widgetId) { mutableStateOf(SizeF(0f, 0f)) }
    Box(modifier.then(Modifier.sourceBounds(registry, "item:${item.id}", payload))
        .testTag("widget:${item.id}").semantics { onLongClick(label) { onMenu(payload); true } }) {
        val builtIn = PetWidgetKind.fromProvider(item.provider)
        if (builtIn != null && item.widgetId == null) {
            PetCareWidget(builtIn, pet, item.id)
        } else if (controller != null && info != null) {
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
    val builtIn = PetWidgetKind.fromProvider(item.provider)
    GlassAlertDialog(onDismissRequest = onDismiss, title = { Text(item.title) }, text = {
        Column {
            Text(stringResource(R.string.widget_span, item.spanX, item.spanY))
            if (builtIn == null && info != null && info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL == 0) {
                Text(stringResource(R.string.widget_fixed_height), style = MaterialTheme.typography.bodySmall)
            }
            if (locked) Text(stringResource(R.string.layout_locked), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { onResize(); onDismiss() }, enabled = !locked && canResizeWidget(item, info), modifier = Modifier.testTag("resizeWidget")) { Text(stringResource(R.string.widget_resize)) }
            TextButton(onClick = { onMove(); onDismiss() }, enabled = !locked, modifier = Modifier.testTag("moveWidget")) { Text(stringResource(R.string.move_item)) }
            if (info?.configure != null && info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0)
                TextButton(onClick = { controller?.configure(item); onDismiss() }) { Text(stringResource(R.string.widget_configure)) }
            if (info == null && builtIn == null) TextButton(onClick = { controller?.rebind(item); onDismiss() }) { Text(stringResource(R.string.widget_rebind)) }
            TextButton(onClick = { onRemove(); onDismiss() }, enabled = !locked, modifier = Modifier.testTag("removeWidget")) { Text(stringResource(R.string.widget_remove)) }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } })
}

/** Number of cells available on one provider-supported axis. All dimensions are in pixels. */
internal fun widgetSpanRange(defaultSize: Int, minResize: Int, maxResize: Int, padding: Float,
    cell: Float, cells: Int, current: Int): IntRange {
    val minContent = if (minResize in 1..defaultSize) minResize else defaultSize
    val minimum = ceil((minContent + padding) / cell).toInt().coerceIn(1, cells)
    val maximum = if (maxResize > 0 && maxResize >= defaultSize) {
        floor((maxResize + padding) / cell).toInt().coerceIn(minimum, cells)
    } else cells
    // A saved widget may predate a change in screen size or provider constraints.
    return minOf(current, minimum)..maxOf(current, maximum)
}

private enum class Edge(val alignment: Alignment, val label: Int, val horizontal: Boolean, val leading: Boolean) {
    LEFT(Alignment.CenterStart, R.string.widget_resize_start, true, true),
    RIGHT(Alignment.CenterEnd, R.string.widget_resize_end, true, false),
    TOP(Alignment.TopCenter, R.string.widget_resize_top, false, true),
    BOTTOM(Alignment.BottomCenter, R.string.widget_resize_bottom, false, false);

    fun resize(start: LayoutItem, delta: Int, range: IntRange, layout: LayoutState): LayoutItem {
        val columns = layout.config.columns
        val origin = if (horizontal) start.position % columns else start.position / columns
        val span = if (horizontal) start.spanX else start.spanY
        val pageLimit = if (leading) origin + span else (if (horizontal) columns else layout.config.rows) - origin
        val target = (span + if (leading) -delta else delta).coerceIn(range.first, minOf(pageLimit, range.last))
        // Fast drags may cross several cells in one event. Stop at the nearest obstruction.
        val candidates = if (target >= span) target downTo span else target..span
        for (size in candidates) {
            val shift = if (leading) span - size else 0
            val candidate = if (horizontal) start.copy(position = start.position + shift, spanX = size)
                else start.copy(position = start.position + shift * columns, spanY = size)
            if (LayoutEngine.fits(layout, candidate)) return candidate
        }
        return start
    }
}

@Composable
internal fun WidgetResizeFrame(
    item: LayoutItem, layout: LayoutState, cellWidth: Dp, cellHeight: Dp,
    onPreview: (LayoutItem?) -> Unit, onCommit: (LayoutItem) -> Unit,
) {
    val controller = LocalWidgetController.current
    val info = remember(controller, item.widgetId) {
        runCatching { item.widgetId?.let { controller?.manager?.getAppWidgetInfo(it) } }.getOrNull()
    }
    val context = LocalContext.current
    val padding = remember(context, info, LocalDensity.current.density) {
        info?.let { AppWidgetHostView.getDefaultPaddingForWidget(context, it.provider, null) } ?: Rect()
    }
    val gap = LocalLauncherPreferences.current.gap.dp * 2
    val density = LocalDensity.current
    val builtIn = PetWidgetKind.fromProvider(item.provider)
    val xRange = with(density) {
        when {
            builtIn != null -> minOf(builtIn.minimumColumns, item.spanX)..layout.config.columns
            info != null && info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0 ->
                widgetSpanRange(info.minWidth, info.minResizeWidth, info.maxResizeWidth,
                    padding.left + padding.right + gap.toPx(), cellWidth.toPx(), layout.config.columns, item.spanX)
            else -> item.spanX..item.spanX
        }
    }
    val yRange = with(density) {
        when {
            builtIn != null -> 1..layout.config.rows
            info != null && info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0 ->
                widgetSpanRange(info.minHeight, info.minResizeHeight, info.maxResizeHeight,
                    padding.top + padding.bottom + gap.toPx(), cellHeight.toPx(), layout.config.rows, item.spanY)
            else -> item.spanY..item.spanY
        }
    }
    var current by remember(item) { mutableStateOf(item) }
    val columns = layout.config.columns
    val primary = MaterialTheme.colorScheme.primary
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(Modifier.offset(cellWidth * (current.position % columns), cellHeight * (current.position / columns))
        .size(cellWidth * current.spanX, cellHeight * current.spanY)
        .border(2.dp, primary, RoundedCornerShape(12.dp)).testTag("widgetResizeFrame")) {
        Edge.entries.forEach { edge ->
            val range = if (edge.horizontal) xRange else yRange
            if (range.first == range.last) return@forEach
            val label = stringResource(edge.label)
            val hitWidth = minOf(48.dp, cellWidth * current.spanX / 2)
            val hitHeight = minOf(48.dp, cellHeight * current.spanY / 2)
            Box(Modifier.align(edge.alignment).size(hitWidth, hitHeight).testTag("resizeHandle:${edge.name}")
                .semantics { contentDescription = label }
                .pointerInput(edge, layout, range, cellWidth, cellHeight, rtl) {
                    // This surface is exclusively a resize handle. Claim the drag on down, before
                    // a scrollable desktop or its horizontal pager can consume the gesture.
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val start = current
                        var distance = 0f
                        val cell = if (edge.horizontal) cellWidth.toPx() else cellHeight.toPx()
                        try {
                            do {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (change.isConsumed || event.changes.count { it.pressed } > 1) break
                                val delta = change.positionChange()
                                distance += if (edge.horizontal) (if (rtl) -delta.x else delta.x) else delta.y
                                change.consume()
                                val next = edge.resize(start, (distance / cell).roundToInt(), range, layout)
                                if (next != current) {
                                    current = next
                                    onPreview(next)
                                }
                                if (!change.pressed) {
                                    if (current != start) onCommit(current)
                                    break
                                }
                            } while (true)
                        } finally {
                            current = start
                            onPreview(null)
                        }
                    }
                }, contentAlignment = edge.alignment) {
                Box(Modifier.size(if (edge.horizontal) 8.dp else 28.dp, if (edge.horizontal) 28.dp else 8.dp)
                    .background(primary, RoundedCornerShape(4.dp)))
            }
        }
    }
}

@Composable
internal fun WidgetResizeControls(item: LayoutItem, onDone: () -> Unit, onOptions: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = .9f),
            contentColor = MaterialTheme.colorScheme.onSurface) {
            Text(stringResource(R.string.widget_span, item.spanX, item.spanY), Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium)
        }
        FilledTonalButton(onClick = onOptions, contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.testTag("widgetResizeOptions")) {
            Text(stringResource(R.string.widget_options))
        }
        Button(onClick = onDone, contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.testTag("widgetResizeDone")) {
            Text(stringResource(R.string.widget_resize_done))
        }
    }
}
