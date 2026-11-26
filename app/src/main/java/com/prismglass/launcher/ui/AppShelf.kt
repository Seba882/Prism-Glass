package com.prismglass.launcher.ui

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prismglass.launcher.R
import com.prismglass.launcher.apps.AppsRepository
import com.prismglass.launcher.apps.LauncherApp
import com.prismglass.launcher.settings.GlassTarget

/**
 * User-chosen apps in 1–2 rows at the very bottom of the home screen (Microsoft Launcher style).
 * The handle opens the shelf with a tap or an upward swipe and closes it with a downward swipe.
 */
@Composable
fun AppShelf(
    apps: List<LauncherApp>, repository: AppsRepository, revision: Long,
    expanded: Boolean, onExpandedChange: (Boolean) -> Unit, onLaunch: (LauncherApp) -> Unit,
    rows: Int, columns: Int, handleColor: Color,
    onMenu: (LauncherApp) -> Unit = {},
) {
    val prefs = LocalLauncherPreferences.current
    val handleLabel = stringResource(R.string.shelf_handle)
    val optionsLabel = stringResource(R.string.item_options)
    val state = stringResource(if (expanded) R.string.shelf_expanded else R.string.shelf_collapsed)
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(32.dp).testTag("shelfHandle")
            .semantics { contentDescription = handleLabel; stateDescription = state }
            .pointerInput(expanded) {
                var distance = 0f
                detectVerticalDragGestures(onDragStart = { distance = 0f },
                    onDragEnd = {
                        if (distance < -16.dp.toPx()) onExpandedChange(true)
                        else if (distance > 16.dp.toPx()) onExpandedChange(false)
                    },
                    onVerticalDrag = { change, amount -> change.consume(); distance += amount })
            }
            .clickable(onClickLabel = handleLabel) { onExpandedChange(!expanded) }, contentAlignment = Alignment.Center) {
            Box(Modifier.size(width = if (expanded) 28.dp else 40.dp, height = 4.dp)
                .background(handleColor.copy(alpha = .75f), RoundedCornerShape(2.dp)))
        }
        AnimatedVisibility(expanded, enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()) {
            GlassSurface(GlassTarget.DOCK, Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(bottom = 4.dp).testTag("appShelf")) {
                if (apps.isEmpty()) {
                    Text(stringResource(R.string.shelf_empty), Modifier.fillMaxWidth().padding(16.dp),
                        style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                } else Column(Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 4.dp)) {
                    val visible = apps.take(rows * columns)
                    val usedRows = ((visible.size + columns - 1) / columns).coerceIn(1, rows)
                    repeat(usedRows) { row ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            repeat(columns) { column ->
                                val app = visible.getOrNull(row * columns + column)
                                Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                                    if (app != null) Column(Modifier.fillMaxWidth()
                                        .combinedClickable(onLongClickLabel = optionsLabel, onLongClick = { onMenu(app) }) { onLaunch(app) }
                                        .semantics { if (!prefs.labels) contentDescription = app.label }.testTag("shelf:${app.key}"),
                                        horizontalAlignment = Alignment.CenterHorizontally) {
                                        AppIcon(app, app.label, repository, revision, minOf(prefs.iconSize, 48).dp)
                                        if (prefs.labels) Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            fontSize = minOf(prefs.labelSize, 12).sp, color = LocalContentColor.current,
                                            modifier = Modifier.padding(top = 3.dp, start = 2.dp, end = 2.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
