package com.prismglass.launcher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.prismglass.launcher.R
import com.prismglass.launcher.apps.AppsRepository
import com.prismglass.launcher.apps.LauncherApp
import com.prismglass.launcher.workspace.ItemPayload
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val shelfRowPadding = 16.dp

private fun revealedShelfHeight(expansion: AnchoredDraggableState<Boolean>, isCurrentPage: Boolean): Float {
    val offset = if (isCurrentPage) expansion.offset else expansion.anchors.positionOf(expansion.settledValue)
    val limit = -expansion.anchors.positionOf(true)
    if (offset.isNaN() || limit.isNaN()) return 0f
    return (-offset).coerceIn(0f, limit)
}

/** The desktop reserves only the collapsed height. The expanding row is measured and placed above it. */
@Composable
internal fun DesktopShelfLayout(
    expansion: AnchoredDraggableState<Boolean>,
    expandable: Boolean,
    isCurrentPage: Boolean,
    modifier: Modifier,
    desktop: @Composable ColumnScope.() -> Unit,
    shelf: @Composable () -> Unit,
) {
    val desktopColumn: @Composable () -> Unit = { Column(content = desktop) }
    Layout(contents = listOf(desktopColumn, shelf), modifier = modifier.clipToBounds()) { (desktopNodes, shelfNodes), constraints ->
        val shelfPlaceable = shelfNodes.singleOrNull()?.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        // The exposed height is measured by the same function as the second row.
        val revealed = if (shelfPlaceable != null && expandable) {
            revealedShelfHeight(expansion, isCurrentPage).roundToInt()
        } else 0
        val collapsedHeight = ((shelfPlaceable?.height ?: 0) - revealed).coerceIn(0, constraints.maxHeight)
        val desktopPlaceable = desktopNodes.single().measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight - collapsedHeight))
        layout(constraints.maxWidth, constraints.maxHeight) {
            desktopPlaceable.placeRelative(0, 0)
            shelfPlaceable?.placeRelative(0, constraints.maxHeight - shelfPlaceable.height)
        }
    }
}

@Composable
internal fun rememberShelfExpansion(iconSize: Dp): AnchoredDraggableState<Boolean> {
    val rowHeight = with(LocalDensity.current) { (iconSize + shelfRowPadding).roundToPx().toFloat() }
    val anchors = remember(rowHeight) {
        DraggableAnchors {
            false at 0f
            true at -rowHeight
        }
    }
    val expansion = rememberSaveable(saver = AnchoredDraggableState.Saver()) {
        AnchoredDraggableState(false, anchors)
    }
    SideEffect { expansion.updateAnchors(anchors) }
    return expansion
}

/**
 * User-chosen apps at the very bottom of the home screen (Microsoft Launcher style).
 * Row 1 is always visible; with two rows, a swipe up or a tap on the handle moves it up and reveals row 2 below.
 */
@Composable
internal fun AppShelf(
    apps: List<LauncherApp>, repository: AppsRepository, revision: Long,
    expansion: AnchoredDraggableState<Boolean>, onLaunch: (LauncherApp) -> Unit,
    rows: Int, columns: Int, handleColor: Color,
    registry: DragRegistry,
    onMenu: (ItemPayload) -> Unit,
    modifier: Modifier = Modifier,
    isCurrentPage: Boolean = true,
    dropActive: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val settings = LocalLauncherPreferences.current.shelf
    val icon = settings.iconSize.dp
    val handleLabel = stringResource(R.string.shelf_handle)
    val optionsLabel = stringResource(R.string.item_options)
    val state = stringResource(if (expansion.settledValue) R.string.shelf_expanded else R.string.shelf_collapsed)
    val expandable = rows > 1
    fun revealedHeight() = revealedShelfHeight(expansion, isCurrentPage)
    fun progress() = (revealedHeight() / -expansion.anchors.positionOf(true)).takeUnless(Float::isNaN)
        ?.coerceIn(0f, 1f) ?: 0f
    Column(modifier.fillMaxWidth()
        .anchoredDraggable(expansion, Orientation.Vertical, enabled = expandable && isCurrentPage)) {
        if (expandable) {
            val color = if (dropActive) MaterialTheme.colorScheme.primary else handleColor.copy(alpha = .75f)
            Box(Modifier.fillMaxWidth().height(24.dp).testTag("shelfHandle")
                .semantics { contentDescription = handleLabel; stateDescription = state }
                .clickable(onClickLabel = handleLabel) {
                    scope.launch { expansion.animateTo(!expansion.targetValue) }
                }
                .drawBehind {
                    val width = (40.dp - 12.dp * progress()).toPx()
                    val height = 4.dp.toPx()
                    drawRoundRect(color, Offset((size.width - width) / 2, (size.height - height) / 2),
                        Size(width, height), CornerRadius(height / 2))
                })
        }
        Column(Modifier.fillMaxWidth().drawBehind {
            if (expandable && settings.darkBackground) drawRect(Color.Black, alpha = .55f * progress())
        }.padding(bottom = 4.dp).testTag("appShelf").padding(vertical = 6.dp, horizontal = 4.dp)) {
            if (apps.isEmpty()) {
                Text(stringResource(R.string.shelf_empty), Modifier.fillMaxWidth().padding(12.dp, 10.dp),
                    style = MaterialTheme.typography.bodySmall.copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 6f)),
                    color = Color.White, textAlign = TextAlign.Center)
            } else {
                ShelfRow(apps.take(columns), columns, icon, repository, revision, registry, optionsLabel, onLaunch, onMenu)
            }
            if (expandable) {
                // Keep the row measured at full height so the gesture only changes how much is visible.
                Box(Modifier.clipToBounds().layout { measurable, constraints ->
                    val row = measurable.measure(constraints.copy(maxHeight = Constraints.Infinity))
                    val height = revealedHeight().roundToInt().coerceIn(0, row.height)
                    layout(row.width, height.coerceAtMost(constraints.maxHeight)) { row.placeRelative(0, 0) }
                }) {
                    ShelfRow(apps.drop(columns).take(columns), columns, icon, repository, revision, registry,
                        optionsLabel, onLaunch, onMenu)
                }
            }
        }
    }
}

@Composable
private fun ShelfRow(
    apps: List<LauncherApp>, columns: Int, icon: Dp, repository: AppsRepository, revision: Long,
    registry: DragRegistry, optionsLabel: String, onLaunch: (LauncherApp) -> Unit, onMenu: (ItemPayload) -> Unit,
) {
    // Fixed height, so an empty second row still opens as visible space (and a drop target).
    Row(Modifier.fillMaxWidth().height(icon + shelfRowPadding).padding(vertical = 2.dp)) {
        repeat(columns) { column ->
            val app = apps.getOrNull(column)
            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                // Small icons without labels, like the Microsoft Launcher dock.
                if (app != null) {
                    val payload = ItemPayload(appKey = app.key, title = app.label, fromShelf = true)
                    Box(Modifier.fillMaxSize().sourceBounds(registry, "shelf:${app.key}", payload)
                        .clickable { onLaunch(app) }.testTag("shelf:${app.key}")
                        .semantics {
                            contentDescription = app.label
                            onLongClick(optionsLabel) { onMenu(payload); true }
                        }, contentAlignment = Alignment.Center) {
                        AppIcon(app, app.label, repository, revision, icon)
                    }
                }
            }
        }
    }
}
