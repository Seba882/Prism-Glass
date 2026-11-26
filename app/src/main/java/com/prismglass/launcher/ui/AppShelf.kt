package com.prismglass.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.getValue
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.prismglass.launcher.R
import com.prismglass.launcher.apps.AppsRepository
import com.prismglass.launcher.apps.LauncherApp

/**
 * User-chosen apps at the very bottom of the home screen (Microsoft Launcher style).
 * Row 1 is always visible; with two rows, a swipe up or a tap on the handle moves it up and reveals row 2 below.
 */
@Composable
fun AppShelf(
    apps: List<LauncherApp>, repository: AppsRepository, revision: Long,
    expanded: Boolean, onExpandedChange: (Boolean) -> Unit, onLaunch: (LauncherApp) -> Unit,
    rows: Int, columns: Int, handleColor: Color,
    onMenu: (LauncherApp) -> Unit = {},
    modifier: Modifier = Modifier,
    dropActive: Boolean = false,
    onItemBounds: (String, androidx.compose.ui.geometry.Rect) -> Unit = { _, _ -> },
) {
    val handleLabel = stringResource(R.string.shelf_handle)
    val optionsLabel = stringResource(R.string.item_options)
    val state = stringResource(if (expanded) R.string.shelf_expanded else R.string.shelf_collapsed)
    val expandable = rows > 1
    val swipe = Modifier.pointerInput(expandable, expanded) {
        if (!expandable) return@pointerInput
        var distance = 0f
        detectVerticalDragGestures(onDragStart = { distance = 0f },
            onDragEnd = {
                if (distance < -16.dp.toPx()) onExpandedChange(true)
                else if (distance > 16.dp.toPx()) onExpandedChange(false)
            },
            onVerticalDrag = { change, amount -> change.consume(); distance += amount })
    }
    // Microsoft Launcher style: the first row is always visible at the bottom,
    // swiping up (or tapping the handle) reveals the second row above it.
    Column(modifier.fillMaxWidth().then(swipe)) {
        if (expandable) Box(Modifier.fillMaxWidth().height(24.dp).testTag("shelfHandle")
            .semantics { contentDescription = handleLabel; stateDescription = state }
            .clickable(onClickLabel = handleLabel) { onExpandedChange(!expanded) }, contentAlignment = Alignment.Center) {
            Box(Modifier.size(width = if (expanded) 28.dp else 40.dp, height = 4.dp)
                .background(if (dropActive) MaterialTheme.colorScheme.primary else handleColor.copy(alpha = .75f), RoundedCornerShape(2.dp)))
        }
        // Collapsed: icons sit directly on the wallpaper. Expanded: a dark translucent panel behind both rows.
        val panel by animateColorAsState(if (expanded && expandable) Color.Black.copy(alpha = .55f) else Color.Transparent, label = "shelfPanel")
        Box(Modifier.fillMaxWidth().background(panel).padding(bottom = 4.dp).testTag("appShelf")) {
            if (apps.isEmpty()) {
                Text(stringResource(R.string.shelf_empty), Modifier.fillMaxWidth().padding(16.dp),
                    style = MaterialTheme.typography.bodySmall.copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 6f)),
                    color = Color.White, textAlign = TextAlign.Center)
            } else Column(Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 4.dp)) {
                // As in Microsoft Launcher: row 1 stays on top and moves up, row 2 opens below it.
                ShelfRow(apps.take(columns), columns, repository, revision, optionsLabel, onLaunch, onMenu, onItemBounds)
                if (expandable) AnimatedVisibility(expanded, enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                    exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()) {
                    ShelfRow(apps.drop(columns).take(columns), columns, repository, revision, optionsLabel, onLaunch, onMenu, onItemBounds)
                }
            }
        }
    }
}

@Composable
private fun ShelfRow(
    apps: List<LauncherApp>, columns: Int, repository: AppsRepository, revision: Long, optionsLabel: String,
    onLaunch: (LauncherApp) -> Unit, onMenu: (LauncherApp) -> Unit,
    onItemBounds: (String, androidx.compose.ui.geometry.Rect) -> Unit,
) {
    val prefs = LocalLauncherPreferences.current
    // Fixed height, so an empty second row still opens as visible space (and a drop target).
    Row(Modifier.fillMaxWidth().height(SHELF_ICON + 16.dp).padding(vertical = 2.dp)) {
        repeat(columns) { column ->
            val app = apps.getOrNull(column)
            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                // Small icons without labels, like the Microsoft Launcher dock.
                if (app != null) Box(Modifier.fillMaxSize()
                    .combinedClickable(onLongClickLabel = optionsLabel, onLongClick = { onMenu(app) }) { onLaunch(app) }
                    .semantics { contentDescription = app.label }.testTag("shelf:${app.key}")
                    .onGloballyPositioned { onItemBounds(app.key, it.boundsInRoot()) }, contentAlignment = Alignment.Center) {
                    AppIcon(app, app.label, repository, revision, minOf(prefs.iconSize.dp, SHELF_ICON))
                }
            }
        }
    }
}

private val SHELF_ICON = 40.dp
