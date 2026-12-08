package com.prismglass.launcher.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prismglass.launcher.settings.LabelColor
import com.prismglass.launcher.settings.GlassTarget
import com.prismglass.launcher.settings.LauncherPreferences
import com.prismglass.launcher.R
import com.prismglass.launcher.apps.*
import com.prismglass.launcher.workspace.*
import com.prismglass.launcher.pet.registerPlatformSurface
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.sqrt

internal enum class WorkspaceLabelBackdrop { SURFACE, PHOTO, DARK }
internal val LocalWorkspaceLabelBackdrop = compositionLocalOf { WorkspaceLabelBackdrop.SURFACE }

@Composable
private fun workspaceLabelStyle(prefs: LauncherPreferences) = MaterialTheme.typography.bodyLarge.copy(
    fontSize = prefs.labelSize.sp,
    lineHeight = (prefs.labelSize * 1.35f).sp,
    platformStyle = PlatformTextStyle(includeFontPadding = true),
)

@Composable
internal fun workspaceLabelHeight(prefs: LauncherPreferences): androidx.compose.ui.unit.Dp {
    if(!prefs.labels) return 0.dp
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = workspaceLabelStyle(prefs)
    return remember(measurer, style, density) {
        with(density) { measurer.measure("ĄgÉy", style = style, maxLines = 1).size.height.toDp() } + 2.dp
    }
}

internal fun workspaceCellMinimumHeight(prefs: LauncherPreferences, width: androidx.compose.ui.unit.Dp,
    labelHeight: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp {
    val padding = (prefs.gap * 2 + 6).dp
    val icon = minOf(prefs.iconSize.dp, (width - padding).coerceAtLeast(1.dp))
    return maxOf(48.dp, icon + (if(prefs.labels) labelHeight + 3.dp else 0.dp) + padding)
}

@Composable
fun WorkspaceGrid(
    layout: LayoutState, page: Int, apps: Map<String, LauncherApp>, repository: AppsRepository,
    revision: Long, registry: DragRegistry, selected: Slot?, placing: Boolean,
    onSlot: (Slot) -> Unit, onLaunch: (LayoutItem) -> Unit, onMenu: (ItemPayload) -> Unit,
    modifier: Modifier = Modifier,
    resizingId: String? = null,
    onResizeWidget: (LayoutItem) -> Unit = {},
    onResizeDone: () -> Unit = {},
    onResizeOptions: (LayoutItem) -> Unit = {},
    pet: com.prismglass.launcher.pet.PetViewModel? = null,
) {
    val prefs = LocalLauncherPreferences.current
    // Size shown while a resize handle is dragged; the layout is saved only when the finger is lifted.
    var resizePreview by remember(resizingId) { mutableStateOf<LayoutItem?>(null) }
    val resizingWidget = resizingId?.let { id ->
        layout.items.find { it.id == id && it.isWidget && it.container == pageContainer(page) }
    }
    Column(modifier) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val cellWidth = maxWidth / layout.config.columns
            val labelHeight = workspaceLabelHeight(prefs)
            val gridHeight = maxOf(maxHeight, workspaceCellMinimumHeight(prefs, cellWidth, labelHeight) * layout.config.rows)
            val cellHeight = gridHeight / layout.config.rows
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Box(Modifier.fillMaxWidth().height(gridHeight)) {
                    repeat(layout.config.capacity) { position ->
                        val slot = Slot(pageContainer(page), position)
                        val occupant = layout.at(slot.container, position)
                        val item = occupant?.takeIf { !it.occupiesRectangle && it.position == position }
                        WorkspaceCell(item, slot, layout, apps, repository, revision, registry,
                            selected == slot, placing, onSlot, onLaunch, onMenu,
                            Modifier.offset(cellWidth * (position % layout.config.columns), cellHeight * (position / layout.config.columns))
                                .size(cellWidth, cellHeight))
                    }
                    layout.items.filter { it.isWidget && it.container == pageContainer(page) }.forEach { stored ->
                        val widget = resizePreview?.takeIf { it.id == stored.id } ?: stored
                        key(widget.id, widget.widgetId) {
                            HostedWidget(widget, registry, revision, onMenu,
                                Modifier.offset(cellWidth * (widget.position % layout.config.columns), cellHeight * (widget.position / layout.config.columns))
                                    .size(cellWidth * widget.spanX, cellHeight * widget.spanY).padding(prefs.gap.dp)
                                    .then(if(widget.widgetId == null && PetWidgetKind.fromProvider(widget.provider) == null) Modifier else Modifier.registerPlatformSurface(
                                        if(widget.provider?.contains("search", ignoreCase = true) == true) "search:${widget.id}" else "widget:${widget.id}")), pet = pet)
                        }
                    }
                    layout.items.filter { it.isExpandedFolder && it.container == pageContainer(page) }.forEach { folder ->
                        key(folder.id) {
                            ItemTile(folder, layout, apps, repository, revision, registry,
                                onClick = { if (placing) onSlot(Slot(folder.container, folder.position)) else onLaunch(folder) },
                                onMenu = onMenu,
                                modifier = Modifier.offset(cellWidth * (folder.position % layout.config.columns), cellHeight * (folder.position / layout.config.columns))
                                    .size(cellWidth * folder.spanX, cellHeight * folder.spanY).padding(prefs.gap.dp),
                                onPreviewApp = if (placing) null else onLaunch)
                        }
                    }
                    if (resizingWidget != null) {
                        WidgetResizeFrame(resizingWidget, layout, cellWidth, cellHeight, onPreview = { resizePreview = it },
                            onCommit = onResizeWidget)
                    }
                }
            }
        }
        if (resizingWidget != null) {
            WidgetResizeControls(resizePreview ?: resizingWidget, onDone = onResizeDone, onOptions = { onResizeOptions(resizingWidget) })
        }
    }
}

@Composable
fun WorkspaceDock(
    layout: LayoutState, apps: Map<String, LauncherApp>, repository: AppsRepository, revision: Long,
    registry: DragRegistry, selected: Slot?, placing: Boolean, onSlot: (Slot) -> Unit,
    onLaunch: (LayoutItem) -> Unit, onMenu: (ItemPayload) -> Unit, compact: Boolean = false,
) {
    val prefs = LocalLauncherPreferences.current
    val dockLabel = stringResource(R.string.dock_label)
    val labelHeight = workspaceLabelHeight(prefs)
    // Compact mode may shrink the icon, but must still reserve a complete label
    // line at the current system font scale instead of imposing a 68 dp ceiling.
    val minimumIcon = (if(compact) minOf(prefs.iconSize, 32) else prefs.iconSize).dp
    val minimumHeight = minimumIcon + (if(prefs.labels) labelHeight + 3.dp else 0.dp) + (prefs.gap * 2 + 6).dp
    val dockContent: @Composable () -> Unit = {
        val preferredHeight = (if(compact) minOf(prefs.dockHeight, 68) else prefs.dockHeight).dp
        Row(Modifier.fillMaxWidth().height(maxOf(preferredHeight, minimumHeight)).padding(horizontal = 4.dp)) {
            repeat(layout.config.dockSlots) { position ->
                val slot = Slot(DOCK, position)
                WorkspaceCell(layout.at(DOCK, position), slot, layout, apps, repository, revision,
                    registry, selected == slot, placing, onSlot, onLaunch, onMenu,
                    Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
    if (prefs.dockBackground) GlassSurface(GlassTarget.DOCK, Modifier.semantics { contentDescription = dockLabel }.registerPlatformSurface("dock:bottom"), proportionalCorners = true, content = dockContent)
    else Box(Modifier.semantics { contentDescription = dockLabel }.registerPlatformSurface("dock:bottom")) { dockContent() }
}

@Composable
fun WorkspaceSideDock(
    layout: LayoutState, apps: Map<String, LauncherApp>, repository: AppsRepository, revision: Long,
    registry: DragRegistry, selected: Slot?, placing: Boolean, onSlot: (Slot) -> Unit,
    onLaunch: (LayoutItem) -> Unit, onMenu: (ItemPayload) -> Unit,
) {
    val prefs = LocalLauncherPreferences.current
    val columns = if (layout.config.dockSlots > 4) 2 else 1
    val rows = (layout.config.dockSlots + columns - 1) / columns
    val dockLabel = stringResource(R.string.dock_label)
    val minimumRow = maxOf(48.dp, 32.dp + (prefs.gap * 2 + 6).dp +
        if(prefs.labels) workspaceLabelHeight(prefs) + 3.dp else 0.dp)
    val content: @Composable () -> Unit = {
        BoxWithConstraints(Modifier.width(if (columns == 2) 152.dp else 84.dp).fillMaxHeight().testTag("landscapeDock")) {
            val scrollable = minimumRow * rows > maxHeight
            val scroll = if(scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier
            Column(Modifier.fillMaxSize().then(scroll)) {
                repeat(rows) { row ->
                    val rowModifier = if(scrollable) Modifier.height(minimumRow) else Modifier.weight(1f)
                    Row(rowModifier.fillMaxWidth()) {
                        repeat(columns) { column ->
                            val position = row * columns + column
                            if (position < layout.config.dockSlots) {
                                val slot = Slot(DOCK, position)
                                WorkspaceCell(layout.at(DOCK, position), slot, layout, apps, repository, revision,
                                    registry, selected == slot, placing, onSlot, onLaunch, onMenu,
                                    Modifier.weight(1f).fillMaxHeight().registerPlatformSurface("dock:slot:$position"))
                            } else Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
    if (prefs.dockBackground) GlassSurface(GlassTarget.DOCK, Modifier.semantics { contentDescription = dockLabel }, proportionalCorners = true, content = content)
    else Box(Modifier.semantics { contentDescription = dockLabel }) { content() }
}

@Composable
private fun WorkspaceCell(
    item: LayoutItem?, slot: Slot, layout: LayoutState, apps: Map<String, LauncherApp>,
    repository: AppsRepository, revision: Long, registry: DragRegistry, highlighted: Boolean,
    placing: Boolean, onSlot: (Slot) -> Unit, onLaunch: (LayoutItem) -> Unit,
    onMenu: (ItemPayload) -> Unit, modifier: Modifier,
) {
    val label = stringResource(R.string.slot_label, slot.position + 1)
    Box(
        modifier.padding(LocalLauncherPreferences.current.gap.dp).then(Modifier.targetBounds(registry, slot))
            .border(if (highlighted || placing) 1.dp else 0.dp,
                if (highlighted) MaterialTheme.colorScheme.primary else if (placing) MaterialTheme.colorScheme.outline else Color.Transparent,
                RoundedCornerShape(18.dp))
            .testTag("slot:${slot.container}:${slot.position}")
            .then(if (placing || item == null) Modifier.clickable(enabled = placing) { onSlot(slot) }
                .semantics { contentDescription = label } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (item != null) ItemTile(item, layout, apps, repository, revision, registry,
            onClick = { if (placing) onSlot(slot) else onLaunch(item) }, onMenu = onMenu,
            modifier = Modifier.fillMaxSize())
        else if (placing) Text("·", color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
fun ItemTile(
    item: LayoutItem, layout: LayoutState, apps: Map<String, LauncherApp>, repository: AppsRepository,
    revision: Long, registry: DragRegistry, onClick: () -> Unit, onMenu: (ItemPayload) -> Unit,
    modifier: Modifier = Modifier,
    onPreviewApp: ((LayoutItem) -> Unit)? = null,
) {
    val prefs = LocalLauncherPreferences.current
    val payload = ItemPayload(item.id, item.appKey, item.title)
    val platform = if(item.container.startsWith("page:")) Modifier.registerPlatformSurface("icon:${item.id}") else Modifier
    val options = stringResource(R.string.item_options)
    val overWallpaper = item.container.startsWith("page:") || item.container == DOCK && !prefs.dockBackground
    val backdrop = if(overWallpaper) LocalWorkspaceLabelBackdrop.current else WorkspaceLabelBackdrop.SURFACE
    val photoScrim = backdrop == WorkspaceLabelBackdrop.PHOTO && prefs.labelColor == LabelColor.AUTO
    Layout(
        modifier = modifier.then(Modifier.sourceBounds(registry, "item:${item.id}", payload))
            .testTag("item:${item.id}").clickable(onClick = onClick)
            .semantics { contentDescription = item.title; onLongClick(options) { onMenu(payload); true } }
            .padding(3.dp),
        content = {
            BoxWithConstraints(contentAlignment = Alignment.Center) {
                val maxIconSize = if (item.isExpandedFolder) maxWidth else prefs.iconSize.dp
                val iconSize = minOf(maxIconSize, maxWidth, maxHeight)
                if(iconSize > 0.dp) {
                    if(item.isFolder) {
                        val columns = if (item.isExpandedFolder) 3 else 2
                        val previewSize = if (item.isExpandedFolder) 8 else 4
                        val children = layout.children(item.id).take(previewSize)
                        val counts = LocalBadgeCounts.current
                        val count = layout.children(item.id).mapNotNull { apps[it.appKey]?.component?.packageName }
                            .distinct().sumOf { counts[it] ?: 0 }
                        WithNotificationBadge(count, Modifier.size(iconSize).then(platform)) {
                            GlassSurface(GlassTarget.FOLDERS, modifier = Modifier.size(iconSize), proportionalCorners = true,
                                folderAppearance = prefs.folderAppearances[item.id]) {
                                val glass = prefs.glass
                                val corners = if (LocalGlassPolicy.current.enabled && GlassTarget.FOLDERS !in glass.disabledTargets) glass.corners else 26
                                val inset = maxOf(3.dp, iconSize * (corners.coerceIn(0, 48) / 48f * .09f))
                                Column(Modifier.fillMaxSize().padding(inset)) {
                                    repeat(columns) { row ->
                                        Row(Modifier.weight(1f)) {
                                            repeat(columns) { col ->
                                                val index = row * columns + col
                                                val child = children.getOrNull(index)
                                                val action = if (child != null && onPreviewApp != null) {
                                                    Modifier.clickable { onPreviewApp(child) }.semantics { contentDescription = child.title }
                                                } else Modifier
                                                Box(Modifier.weight(1f).fillMaxHeight().then(action), contentAlignment = Alignment.Center) {
                                                    if(child != null) AppIcon(apps[child.appKey], child.title, repository,
                                                        revision, (iconSize / columns - 5.dp).coerceAtLeast(1.dp), showBadge = false)
                                                    else if (index == 8) Text("⋯", color = MaterialTheme.colorScheme.onSecondaryContainer)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else AppIcon(apps[item.appKey], item.title, repository, revision, iconSize, modifier = platform)
                }
            }
            if(prefs.labels) Text(item.title,
                modifier = Modifier.then(if(photoScrim) Modifier.background(Color.Black.copy(alpha = .64f),
                    RoundedCornerShape(5.dp)).padding(horizontal = 2.dp) else Modifier)
                    .testTag("itemLabel:${item.id}"),
                color = labelTint(prefs.labelColor, backdrop),
                style = workspaceLabelStyle(prefs).copy(shadow = if(backdrop == WorkspaceLabelBackdrop.PHOTO && !photoScrim &&
                    prefs.labelColor != LabelColor.BLACK) Shadow(Color.Black, Offset(1f, 1f), 4f) else null),
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        },
    ) { children, constraints ->
        val available = constraints.copy(minWidth = 0, minHeight = 0)
        // Measure the actual label first, so an oversized icon yields space to the text.
        val label = children.getOrNull(1)?.measure(available)
        val labelSpace = label?.height ?: 0
        val gap = if(label != null) 3.dp.roundToPx().coerceAtMost(available.maxHeight - labelSpace) else 0
        val icon = children.first().measure(available.copy(maxHeight = available.maxHeight - labelSpace - gap))
        val width = constraints.constrainWidth(maxOf(icon.width, label?.width ?: 0))
        val height = constraints.constrainHeight(icon.height + gap + labelSpace)
        val top = (height - icon.height - gap - labelSpace) / 2
        layout(width, height) {
            icon.placeRelative((width - icon.width) / 2, top)
            label?.placeRelative((width - label.width) / 2, top + icon.height + gap)
        }
    }
}

@Composable
internal fun DrawerAppLabel(name: String, modifier: Modifier, style: TextStyle, outlined: Boolean,
    maxLines: Int, singleWordSize: TextAutoSize?) {
    var layout by remember(name) { mutableStateOf<TextLayoutResult?>(null) }
    val wraps = name.trim().any { it.isWhitespace() }
    BasicText(name, modifier.drawBehind {
        if (outlined) layout?.let {
            drawText(it, color = Color(0xFF17131B), drawStyle = Stroke(width = 1.8.dp.toPx(), join = StrokeJoin.Round))
        }
    }, style = style, onTextLayout = { layout = it }, softWrap = wraps,
        maxLines = if (wraps) maxLines else 1, overflow = TextOverflow.Ellipsis,
        autoSize = if (wraps) null else singleWordSize)
}
@Composable
internal fun drawerLabelsOutlined(prefs: LauncherPreferences) = LocalGlassPolicy.current.enabled && GlassTarget.DRAWER !in prefs.glass.disabledTargets &&
        prefs.glass.transparency > 0

@Composable
internal fun drawerLabelStyle(prefs: LauncherPreferences, outlined: Boolean) = workspaceLabelStyle(prefs).copy(lineBreak = LineBreak.Heading,
        color = if (outlined) Color.White else LocalContentColor.current, fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center)

@Composable
fun AppDrawer(
    apps: List<LauncherApp>, repository: AppsRepository, revision: Long, registry: DragRegistry,
    onLaunch: (LauncherApp) -> Unit, onMenu: (ItemPayload) -> Unit, modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    folders: List<LayoutItem> = emptyList(), layout: LayoutState? = null, appsByKey: Map<String, LauncherApp> = emptyMap(),
    onOpenFolder: (LayoutItem) -> Unit = {},
    recent: List<LauncherApp> = emptyList(), showIndex: Boolean = false,
    footer: (@Composable () -> Unit)? = null,
    selectedFolder: Slot? = null,
    topRowLabel: Int = R.string.drawer_recent,
) {
    val options = stringResource(R.string.item_options)
    val scope = rememberCoroutineScope()
    val prefs = LocalLauncherPreferences.current
    val locale = LocalConfiguration.current.locales[0] ?: Locale.ROOT
    val outlined = drawerLabelsOutlined(prefs)
    val labelStyle = drawerLabelStyle(prefs, outlined)
    val singleWordSize = remember(prefs.labelSize) {
        if (prefs.labelSize > 10) TextAutoSize.StepBased((prefs.labelSize - 2).coerceAtLeast(10).sp, prefs.labelSize.sp, .5.sp)
        else null
    }
    Row(modifier) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            if (recent.isNotEmpty()) {
                Text(stringResource(topRowLabel), style = MaterialTheme.typography.labelMedium)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val iconSize = minOf(prefs.iconSize.dp, (maxWidth / prefs.drawerColumns - 4.dp).coerceAtLeast(1.dp))
                    Row(Modifier.fillMaxWidth().testTag("recentRow")) {
                        repeat(prefs.drawerColumns) { index ->
                            val app = recent.getOrNull(index)
                            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                                if (app != null) Column(Modifier.fillMaxWidth()
                                    // Registered as a drag source like the main list, so recent apps can be dragged too.
                                    .sourceBounds(registry, "recent:${app.key}", ItemPayload(appKey = app.key, title = app.label))
                                    .testTag("topRow:${app.key}")
                                    .clickable { onLaunch(app) }
                                    .semantics { onLongClick(options) { onMenu(ItemPayload(appKey = app.key, title = app.label)); true } }
                                    .padding(vertical = 6.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    AppIcon(app, app.label, repository, revision, iconSize)
                                    Spacer(Modifier.height(5.dp))
                                    DrawerAppLabel(app.label, Modifier.fillMaxWidth(), labelStyle, outlined, 1, singleWordSize)
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = Color.White.copy(alpha = .35f))
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val labelWidth = (maxWidth / prefs.drawerColumns - 4.dp).coerceAtLeast(1.dp)
                val spacing = 8.dp
                val bottomPadding = 16.dp
                val lineHeight = with(LocalDensity.current) { labelStyle.lineHeight.toDp() }
                val rowHeight = prefs.drawerRows.takeIf { it > 0 }?.let { rows ->
                    ((maxHeight - bottomPadding - spacing * (rows - 1)) / rows).coerceAtLeast(lineHeight + 27.dp)
                }
                val maxLines = when {
                    rowHeight != null && rowHeight < lineHeight * 2 + 40.dp -> 1
                    rowHeight != null || labelWidth >= 60.dp -> 2
                    else -> 3
                }
                val iconSize = minOf(prefs.iconSize.dp, labelWidth, rowHeight?.let { (it - lineHeight * maxLines - 11.dp).coerceAtLeast(16.dp) } ?: prefs.iconSize.dp)
                val tileHeight = rowHeight?.let { Modifier.height(it) } ?: Modifier
                val verticalPadding = if (rowHeight == null) 10.dp else 3.dp
                LazyVerticalGrid(columns = GridCells.Fixed(prefs.drawerColumns), state = gridState,
                    modifier = Modifier.fillMaxSize().testTag("appsGrid"), contentPadding = PaddingValues(bottom = bottomPadding),
                    verticalArrangement = Arrangement.spacedBy(spacing)) {
                    if (layout != null) items(folders, key = { "folder:${it.id}" }) { folder ->
                        val payload = ItemPayload(folder.id, title = folder.title)
                        val slot = Slot(DRAWER, folder.position)
                        val highlight = if (selectedFolder == slot) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier
                        val children = remember(layout, folder.id, locale) {
                            AppSearch.alphabetical(layout.children(folder.id), locale, LayoutItem::title, LayoutItem::id)
                        }
                        val appearance = prefs.folderAppearances[folder.id]
                        val folderColor = appearance?.color?.let { Color(it) } ?: Color.Black
                        val folderOpacity = appearance?.transparency?.let { 1f - it / 100f } ?: .35f
                        Column(tileHeight.testTag("drawerFolder:${folder.id}").targetBounds(registry, slot).then(highlight)
                            .combinedClickable(onLongClickLabel = options, onLongClick = { onMenu(payload) }) { onOpenFolder(folder) }
                            .padding(vertical = verticalPadding, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(iconSize).clip(RoundedCornerShape(iconSize * .28f))
                                .background(folderColor.copy(alpha = folderOpacity)).padding(iconSize * .1f)) {
                                Column {
                                    repeat(2) { row ->
                                        Row(Modifier.weight(1f)) {
                                            repeat(2) { col ->
                                                val child = children.getOrNull(row * 2 + col)
                                                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                                    if (child != null) AppIcon(appsByKey[child.appKey], child.title, repository, revision,
                                                        iconSize * .36f, showBadge = false)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            DrawerAppLabel(folder.title, Modifier.fillMaxWidth(), labelStyle, outlined, maxLines, singleWordSize)
                        }
                    }
                    if (folders.isNotEmpty() && apps.isNotEmpty()) item(key = "drawerDivider", span = { GridItemSpan(maxLineSpan) }) {
                        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = Color.White.copy(alpha = .35f))
                    }
                    items(apps, key = { it.key }) { app ->
                        val payload = ItemPayload(appKey = app.key, title = app.label)
                        Column(tileHeight.sourceBounds(registry, "drawer:${app.key}", payload).testTag("app:${app.key}")
                            .clickable { onLaunch(app) }.semantics { onLongClick(options) { onMenu(payload); true } }
                            .padding(vertical = verticalPadding, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            AppIcon(app, app.label, repository, revision, iconSize)
                            Spacer(Modifier.height(5.dp))
                            DrawerAppLabel(app.label, Modifier.fillMaxWidth().testTag("appLabel:${app.key}"),
                                labelStyle, outlined, maxLines, singleWordSize)
                        }
                    }
                    if (footer != null) item(key = "searchFooter", span = { GridItemSpan(maxLineSpan) }) { footer() }
                }
            }
        }
        if (showIndex && apps.size > 12) {
            val offset = (if (layout != null) folders.size else 0) +
                (if (folders.isNotEmpty() && apps.isNotEmpty()) 1 else 0)
            DrawerLetterIndex(remember(apps) { com.prismglass.launcher.apps.DrawerIndex.positions(apps.map { it.label }) }) { position ->
                scope.launch { gridState.scrollToItem(offset + position) }
            }
        }
    }
}

/** Vertical A–Z strip: tap or drag to jump to the first app with that letter. */
@Composable
private fun DrawerLetterIndex(letters: List<Pair<Char, Int>>, onJump: (Int) -> Unit) {
    if (letters.isEmpty()) return
    var active by remember { mutableStateOf<Char?>(null) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    fun select(y: Float, height: Int) {
        val index = ((y / height.coerceAtLeast(1)) * letters.size).toInt().coerceIn(0, letters.lastIndex)
        val (letter, position) = letters[index]
        if (letter != active) { active = letter; onJump(position)
            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) }
    }
    Column(Modifier.width(22.dp).fillMaxHeight().padding(vertical = 8.dp).testTag("letterIndex")
        .pointerInput(letters) {
            detectTapGestures { select(it.y, size.height); active = null }
        }.pointerInput(letters) {
            detectVerticalDragGestures(onDragEnd = { active = null }, onDragCancel = { active = null }) { change, _ ->
                change.consume(); select(change.position.y, size.height)
            }
        }, verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) {
        letters.forEach { (letter, _) ->
            Text(letter.toString(), fontSize = 11.sp, color = if (letter == active) MaterialTheme.colorScheme.primary else Color.White,
                style = LocalTextStyle.current.copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 4f)))
        }
    }
}

/** "Wszystkie / Osobiste / Praca" tabs, shown only when an Android work profile has apps. */
@Composable
fun ProfileTabs(selected: Boolean?, onSelect: (Boolean?) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(null to R.string.profile_all, false to R.string.profile_personal, true to R.string.profile_work).forEach { (value, label) ->
            FilterChip(selected == value, onClick = { onSelect(value) }, label = { Text(stringResource(label)) },
                modifier = Modifier.testTag("profile:${value}"))
        }
    }
}

@Composable
fun FolderOverlay(
    folder: LayoutItem, layout: LayoutState, apps: Map<String, LauncherApp>, repository: AppsRepository,
    revision: Long, registry: DragRegistry, onClose: () -> Unit, onLaunch: (LayoutItem) -> Unit,
    onMenu: (ItemPayload) -> Unit, onBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    onAddApps: (() -> Unit)? = null,
) {
    val prefs = LocalLauncherPreferences.current
    val locale = LocalConfiguration.current.locales[0] ?: Locale.ROOT
    val alphabetized = folder.container == DRAWER
    val container = folderContainer(folder.id)
    val children = remember(layout, folder.id, locale, alphabetized) {
        val items = layout.children(folder.id)
        if (alphabetized) AppSearch.alphabetical(items, locale, LayoutItem::title, LayoutItem::id) else items
    }
    val usedSlots = if (alphabetized) children.size else (children.lastOrNull()?.position ?: -1) + 1
    val largeDrawerFolder = alphabetized && usedSlots > 9
    val closeLabel = stringResource(R.string.close)
    val cardPadding = 14.dp
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .45f))
            .clickable(onClick = onClose).clearAndSetSemantics {})
        BoxWithConstraints(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = if (largeDrawerFolder) 12.dp else 24.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            val availableWidth = minOf(maxWidth, if (largeDrawerFolder) 520.dp else 460.dp)
            val columnsThatFit = ((availableWidth - cardPadding * 2) / 52.dp).toInt().coerceAtLeast(1)
            val columns = minOf(prefs.folderColumns, columnsThatFit, ceil(sqrt(usedSlots.toDouble())).toInt().coerceAtLeast(1))
            val cardWidth = if (largeDrawerFolder) availableWidth else
                (80.dp * columns + cardPadding * 2).coerceIn(minOf(212.dp, availableWidth), availableWidth)
            val cardHeight = if (largeDrawerFolder) maxHeight else minOf(maxHeight, 460.dp, maxOf(240.dp, cardWidth * 1.25f))
            val cellWidth = (cardWidth - cardPadding * 2) / columns
            val labelHeight = workspaceLabelHeight(prefs)
            val preferredRow = maxOf(72.dp, workspaceCellMinimumHeight(prefs, cellWidth, labelHeight))
            GlassSurface(
                GlassTarget.FOLDERS,
                Modifier.width(cardWidth).heightIn(max = cardHeight)
                    .testTag("folderCard").semantics { paneTitle = folder.title }
                    .onGloballyPositioned { onBounds(it.boundsInRoot()) }
                    .pointerInput(Unit) { detectTapGestures {} },
                folderAppearance = prefs.folderAppearances[folder.id],
            ) {
                Column(Modifier.padding(start = cardPadding, end = cardPadding, top = 6.dp, bottom = 10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(folder.title, Modifier.weight(1f).padding(start = 6.dp),
                            style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = onClose, modifier = Modifier.testTag("folderClose")
                            .semantics { contentDescription = closeLabel }) {
                            val color = LocalContentColor.current
                            Canvas(Modifier.size(20.dp)) {
                                val inset = size.width * .26f
                                val far = size.width - inset
                                drawLine(color, Offset(inset, inset), Offset(far, far), 2.dp.toPx(), StrokeCap.Round)
                                drawLine(color, Offset(inset, far), Offset(far, inset), 2.dp.toPx(), StrokeCap.Round)
                            }
                        }
                    }
                    if (children.isEmpty()) {
                        Text(stringResource(if (alphabetized) R.string.drawer_folder_empty else R.string.folder_empty),
                            Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 6.dp),
                            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    } else {
                        val slots = if (alphabetized) usedSlots else
                            (((usedSlots + columns - 1) / columns) * columns).coerceAtMost(LayoutEngine.MAX_DESKTOP_FOLDER_APPS)
                        BoxWithConstraints(Modifier.weight(1f, fill = false).fillMaxWidth()) {
                            val rowHeight = if (largeDrawerFolder) {
                                val rows = (slots + columns - 1) / columns
                                // Round down in pixels so the last row fits when all rows fit on this screen.
                                val fitted = with(LocalDensity.current) { (maxHeight.roundToPx() / rows).toDp() }
                                val compactPrefs = prefs.copy(iconSize = minOf(28, prefs.iconSize))
                                val minimum = maxOf(56.dp, workspaceCellMinimumHeight(compactPrefs, cellWidth, labelHeight))
                                fitted.coerceIn(minimum, preferredRow)
                            } else preferredRow
                            LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxWidth().testTag("folderContents")) {
                                items(slots, key = { index -> if (alphabetized) children[index].id else index }) { index ->
                                    val item = if (alphabetized) children[index] else layout.at(container, index)
                                    val slot = Slot(container, item?.position ?: index)
                                    WorkspaceCell(item, slot, layout, apps, repository, revision, registry,
                                        false, false, {}, onLaunch, onMenu, Modifier.height(rowHeight))
                                }
                            }
                        }
                    }
                    if (onAddApps != null) {
                        TextButton(onClick = onAddApps, enabled = !prefs.locked,
                            modifier = Modifier.align(Alignment.CenterHorizontally).testTag("folderAddApps")) {
                            Text(stringResource(R.string.folder_add_apps))
                        }
                    }
                }
            }
        }
    }
}




@Composable
internal fun labelTint(color: LabelColor, backdrop: WorkspaceLabelBackdrop = WorkspaceLabelBackdrop.SURFACE): Color = when(color) {
    LabelColor.AUTO -> if(backdrop != WorkspaceLabelBackdrop.SURFACE) Color.White else MaterialTheme.colorScheme.onSurface
    LabelColor.WHITE -> Color.White
    LabelColor.BLACK -> Color.Black
    LabelColor.VIOLET -> MaterialTheme.colorScheme.primary
}


