package com.prismglass.launcher.ui

import com.prismglass.launcher.assist.configurePetAssist
import com.prismglass.launcher.assist.rememberAssistPetAction

import androidx.compose.ui.graphics.Color

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.prismglass.launcher.settings.*
import com.prismglass.launcher.gestures.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.LocalActivity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.prismglass.launcher.R
import com.prismglass.launcher.apps.AppSearch
import com.prismglass.launcher.apps.FrequentApps
import com.prismglass.launcher.apps.LauncherApp
import com.prismglass.launcher.home.LauncherViewModel
import com.prismglass.launcher.workspace.*
import com.prismglass.launcher.pet.*
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.math.roundToInt

private data class IconDrag(val payload: ItemPayload, val start: Offset, val point: Offset, val moved: Boolean = false, val grabOffset: Offset? = null)

@Composable
fun LauncherScreen(model: LauncherViewModel, homeEvent: Int, isDefault: Boolean, requestDefault: () -> Unit, homeSettings: () -> Unit, systemActions: SystemActions) {
    val counts by com.prismglass.launcher.notifications.BadgeStore.counts.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalBadgeCounts provides counts) {
        LauncherContent(model, homeEvent, isDefault, requestDefault, homeSettings, systemActions)
    }
}

@Composable
private fun LauncherContent(model: LauncherViewModel, homeEvent: Int, isDefault: Boolean, requestDefault: () -> Unit, homeSettings: () -> Unit, systemActions: SystemActions) {
    val pet: PetViewModel = viewModel()
    val petSettings by pet.settings.collectAsStateWithLifecycle()
    val petPhoto by pet.photo.collectAsStateWithLifecycle()
    val petTracker = remember { GridSurfaceTracker() }
    val storedPreferences = LocalLauncherPreferences.current
    val prefs = if (com.prismglass.launcher.BuildConfig.DISCOVER_AVAILABLE) storedPreferences
        else storedPreferences.copy(discover = storedPreferences.discover.copy(enabled = false))
    val assistContext = androidx.compose.ui.platform.LocalContext.current
    val talkToPet = rememberAssistPetAction(prefs.ha)
    val petTap by rememberUpdatedState(if (petSettings.talkMode) talkToPet else pet::tapPet)
    LaunchedEffect(assistContext, prefs.ha.localUrl, petSettings.talkMode) {
        assistContext.configurePetAssist(prefs.ha, petSettings.talkMode)
    }
    val widgetController = LocalWidgetController.current
    var personalization by rememberSaveable { mutableStateOf(false) }
    var settingsSection by rememberSaveable { mutableStateOf<String?>(null) }
    var preview by rememberSaveable { mutableStateOf(false) }
    val closePreview = {
        preview = false
        settingsSection = "GLASS"
        personalization = true
    }
    var desktopOptions by remember { mutableStateOf(false) }
    var assistantOpen by rememberSaveable { mutableStateOf(false) }
    var folderArea by remember { mutableStateOf(Rect.Zero) }
    var widgetPicker by remember { mutableStateOf(false) }
    var resizingWidget by remember { mutableStateOf<LayoutItem?>(null) }
    var searchRequested by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val resourceValues by rememberUpdatedState(LocalResources.current)
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(prefs.automaticDrawerFolders, prefs.locked, prefs.hiddenApps) {
        if (prefs.automaticDrawerFolders && !prefs.locked) model.refresh()
    }
    val workspace by model.workspace.collectAsStateWithLifecycle()
    val layout = workspace.layout
    var showApps by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var drawerCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var editDrawerCategories by rememberSaveable { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val closeDrawer = {
        keyboard?.hide()
        showApps = false
        query = ""
        drawerCategory = null
    }
    var folderId by rememberSaveable { mutableStateOf<String?>(null) }
    var layoutDialog by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<ItemPayload?>(null) }
    var editingIcon by remember { mutableStateOf<ItemPayload?>(null) }
    var rename by remember { mutableStateOf<LayoutItem?>(null) }
    var editingFolderAppearance by remember { mutableStateOf<LayoutItem?>(null) }
    var newFolder by remember { mutableStateOf(false) }
    var removeFolder by remember { mutableStateOf<LayoutItem?>(null) }
    var placement by remember { mutableStateOf<ItemPayload?>(null) }
    var drag by remember { mutableStateOf<IconDrag?>(null) }
    var pageArea by remember { mutableStateOf(Rect.Zero) }
    var desktopArea by remember { mutableStateOf(Rect.Zero) }
    var drawerArea by remember { mutableStateOf(Rect.Zero) }
    var pendingPage by remember { mutableStateOf<Int?>(null) }
    val registry = remember { DragRegistry() }
    val pages = remember(prefs.ha.enabled, prefs.discover.enabled, layout?.config?.pages, prefs.petGameEnabled) {
        LauncherPages(prefs.ha.enabled, prefs.discover.enabled, layout?.config?.pages ?: 1, prefs.petGameEnabled)
    }
    val pager = rememberPagerState(initialPage = pages.firstDesktop) { pages.count }
    if (com.prismglass.launcher.BuildConfig.DEBUG) LaunchedEffect(pager) {
        snapshotFlow { "page=${pager.currentPage} offset=${pager.currentPageOffsetFraction} target=${pager.targetPage} scrolling=${pager.isScrollInProgress}" }
            .collect { android.util.Log.d("PrismMotion", it) }
    }
    val activity = LocalActivity.current!!
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val discoverFactory = LocalDiscoverFactory.current
    val discoverConnection = remember(activity, discoverFactory) { discoverFactory(activity) }
    val floatingHa = prefs.ha.enabled && prefs.discover.enabled
    var overlayLayer by remember { mutableIntStateOf(0) }
    var panelDragging by remember { mutableStateOf(false) }
    DisposableEffect(discoverConnection) {
        discoverConnection.windowLayer { overlayLayer++ }
        onDispose { discoverConnection.windowLayer(null) }
    }
    SideEffect { discoverConnection.coveredByHa(floatingHa && pager.currentPage + pager.currentPageOffsetFraction < .999f) }
    val discoverRefresh by model.discoverRefresh.collectAsStateWithLifecycle()
    DisposableEffect(discoverConnection, lifecycle, prefs.discover.enabled, prefs.discover.provider, discoverRefresh) {
        val observer = LifecycleEventObserver { _, event ->
            if(event == Lifecycle.Event.ON_START && prefs.discover.enabled) discoverConnection.start(prefs.discover.provider)
            if(event == Lifecycle.Event.ON_STOP) discoverConnection.pause()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); discoverConnection.stop() }
    }
    val discoverPage = if(prefs.discover.enabled) if(prefs.ha.enabled) 1 else 0 else -1
    LaunchedEffect(discoverConnection, discoverPage, personalization, floatingHa) {
        snapshotFlow {
            if(discoverPage < 0 || personalization) 0f else
                if(floatingHa && pager.currentPage + pager.currentPageOffsetFraction <= discoverPage) 1f else
                if(!pager.isScrollInProgress) { if(pager.currentPage == discoverPage) 1f else 0f }
                else (1f - kotlin.math.abs(pager.currentPage - discoverPage + pager.currentPageOffsetFraction)).coerceIn(0f, 1f)
        }.collect { discoverConnection.scroll(it) }
    }
    val desktopPage = pages.desktop(pager.currentPage)
    val showHa = pages.kind(pager.currentPage) == LauncherPage.HOME_ASSISTANT
    val showGame = pages.kind(pager.currentPage) == LauncherPage.PET_GAME
    var gameLocked by remember { mutableStateOf(false) }
    LaunchedEffect(showGame) {
        if (!showGame) {
            gameLocked = false
            pet.gameSession.pause()
        }
    }
    val onDesktop = pages.kind(pager.currentPage) == LauncherPage.DESKTOP
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    DisposableEffect(discoverConnection, prefs.ha.enabled) {
        discoverConnection.leftNavigation(if(prefs.ha.enabled) ({ scope.launch { pager.animateScrollToPage(0) }; Unit }) else null)
        discoverConnection.leftDrag(if(prefs.ha.enabled) ({ fraction, released ->
            panelDragging = !released
            scope.launch {
                if(released) pager.animateScrollToPage(if(fraction >= .25f) 0 else 1)
                else {
                    val position = 1f - fraction
                    val target = position.roundToInt()
                    pager.scrollToPage(target, position - target)
                }
            }; Unit
        }) else null)
        onDispose { discoverConnection.leftNavigation(null); discoverConnection.leftDrag(null) }
    }
    val goHome: () -> Unit = { scope.launch { pager.animateScrollToPage(pages.firstDesktop) } }
    val panelMask = (if(prefs.ha.enabled) 1 else 0) or (if(prefs.discover.enabled) 2 else 0) or (if(prefs.petGameEnabled) 4 else 0)
    var previousPanelMask by rememberSaveable { mutableIntStateOf(panelMask) }
    LaunchedEffect(panelMask) {
        if(previousPanelMask != panelMask) { previousPanelMask = panelMask; pager.scrollToPage(pages.firstDesktop) }
    }
    val haptic = LocalHapticFeedback.current
    val compact = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() < 480.dp }
    val landscape = LocalWindowInfo.current.containerSize.let { it.width > it.height }
    val density = LocalDensity.current
    val edge = with(density) { 32.dp.toPx() }
    val previewHalf = with(density) { 38.dp.toPx() }
    val previousLabel = stringResource(R.string.previous_page)
    val nextLabel = stringResource(R.string.next_page)
    val addPageLabel = stringResource(R.string.add_page)
    val launchError = stringResource(R.string.launch_error)
    val unavailable = stringResource(R.string.app_unavailable)
    val layoutMessages = mapOf(
        null to stringResource(R.string.layout_save_error),
        LayoutRejected.Reason.FULL to stringResource(R.string.layout_full),
        LayoutRejected.Reason.INVALID to stringResource(R.string.layout_invalid),
        LayoutRejected.Reason.PAGE_NOT_EMPTY to stringResource(R.string.page_not_empty),
        LayoutRejected.Reason.LIMIT to stringResource(R.string.page_limit),
        LayoutRejected.Reason.LOCKED to stringResource(R.string.layout_locked),
    )
    val messages by rememberUpdatedState(layoutMessages)
    val apps = remember(state.apps) { state.apps.associateBy { it.key } }
    val selectedCategory = drawerCategory?.takeIf { it in prefs.drawerCategories }
    val drawerGridState = key(showApps, query, selectedCategory, prefs.reverseApps) { rememberLazyGridState() }
    val categoryApps = prefs.drawerCategories[selectedCategory]
    // Microsoft Launcher style drawer: folders on top, then apps that are not in a drawer folder.
    // Searching or filtering by category always shows every matching app.
    // Personal / work profile tabs appear only when a work profile has apps.
    var profileFilter by rememberSaveable { mutableStateOf<Boolean?>(null) } // null = all, false = personal, true = work
    val hasWorkProfile = remember(state.apps) { state.apps.any { it.isWork } }
    val browsingAll = query.isBlank() && categoryApps == null && profileFilter == null
    // Work mode: re-evaluated every 30 s; hidden folders disappear from the drawer and the desktop.
    val clock by produceState(java.time.LocalDateTime.now()) { while (true) { kotlinx.coroutines.delay(30_000); value = java.time.LocalDateTime.now() } }
    val hiddenWorkFolders = com.prismglass.launcher.settings.WorkMode.hiddenFolders(prefs.workMode, clock.dayOfWeek.value, clock.hour * 60 + clock.minute)
    val visibleLayout = remember(layout, hiddenWorkFolders) {
        if (hiddenWorkFolders.isEmpty()) layout else layout?.let { l -> l.copy(items = l.items.filterNot { it.id in hiddenWorkFolders || it.container.removePrefix("folder:") in hiddenWorkFolders && it.container.startsWith("folder:") }) }
    }
    val drawerLocale = LocalConfiguration.current.locales[0] ?: java.util.Locale.ROOT
    val drawerFolders = remember(layout, hiddenWorkFolders, drawerLocale) {
        val folders = layout?.items.orEmpty().filter { it.isFolder && it.container == DRAWER && it.id !in hiddenWorkFolders }
        AppSearch.alphabetical(folders, drawerLocale, LayoutItem::title, LayoutItem::id)
    }
    val drawerLayout = remember(layout, prefs.hiddenApps) {
        if (prefs.hiddenApps.isEmpty()) layout else layout?.let { current ->
            val folderContainers = current.items.filter { it.isFolder && it.container == DRAWER }.mapTo(HashSet()) { folderContainer(it.id) }
            current.copy(items = current.items.filterNot { it.container in folderContainers && it.appKey in prefs.hiddenApps })
        }
    }
    val inDrawerFolders = remember(drawerLayout, drawerFolders) { drawerFolders.flatMapTo(HashSet()) { f -> drawerLayout?.children(f.id).orEmpty().mapNotNull { it.appKey } } }
    val visible = remember(state.apps, query, prefs.hiddenApps, prefs.reverseApps, categoryApps, inDrawerFolders, profileFilter) {
        val matches = AppSearch.matcher(query)
        state.apps.filter { it.key !in prefs.hiddenApps && (categoryApps == null || it.key in categoryApps) &&
            (!browsingAll || it.key !in inDrawerFolders) && (profileFilter == null || it.isWork == profileFilter) &&
            matches(it.label, it.component.packageName) }
            .let { if (prefs.reverseApps) it.reversed() else it }
    }
    val shownDrawerFolders = if (browsingAll) drawerFolders else emptyList()
    val topRow = if (showApps && browsingAll && prefs.drawerRecentRow) {
        val recentKeys by model.recentApps.collectAsStateWithLifecycle()
        val keys = if (prefs.drawerTopRow == DrawerTopRow.FREQUENT) {
            val usage by model.appUsage.collectAsStateWithLifecycle()
            remember(usage, apps, prefs.hiddenApps, prefs.drawerColumns, recentKeys) {
                FrequentApps.top(usage, System.currentTimeMillis(), prefs.drawerColumns, apps.keys, prefs.hiddenApps).ifEmpty { recentKeys }
            }
        } else recentKeys
        keys.asSequence().filterNot { it in prefs.hiddenApps }.mapNotNull { apps[it] }.take(prefs.drawerColumns).toList()
    } else emptyList()
    var newDrawerFolder by remember { mutableStateOf(false) }
    var folderPicker by remember { mutableStateOf<ItemPayload?>(null) }
    var addingAppsToFolder by remember { mutableStateOf<String?>(null) }
    val notify: (String) -> Unit = { message -> scope.launch { snackbar.showSnackbar(message) } }
    val launchApp: (LauncherApp) -> Unit = { app -> if (!model.launchApp(app)) { model.refresh(); notify(launchError) } }
    val launch: (LayoutItem) -> Unit = { item ->
        if (item.isWidget) menu = ItemPayload(item.id, title = item.title)
        else if (item.isFolder) folderId = item.id
        else {
            val app = apps[item.appKey]
            if (app == null) notify(unavailable)
            else launchApp(app)
        }
    }
    val openMenu: (ItemPayload) -> Unit = { menu = it }
    val shelfExpansion = rememberShelfExpansion(prefs.shelf.iconSize.dp)
    var shelfArea by remember { mutableStateOf(Rect.Zero) }
    val drawerDragEdge = with(density) { 32.dp.toPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val shelfApps = remember(prefs.shelf, apps, prefs.hiddenApps) { prefs.shelf.apps.filter { it !in prefs.hiddenApps }.mapNotNull { apps[it] } }
    val folderSuggestions by model.folderSuggestions.collectAsStateWithLifecycle()
    val drawerCanDismiss by rememberUpdatedState(showApps && menu == null && drag == null && !editDrawerCategories)
    val dismissDrawer by rememberUpdatedState(closeDrawer)
    LaunchedEffect(showApps) {
        if(!showApps) {
            drawerCategory = null
            editDrawerCategories = false
        }
    }
    val selectSlot: (Slot) -> Unit = { slot ->
        placement?.let { model.place(it, slot); placement = null }
    }
    LaunchedEffect(model) { model.notifications.collect { snackbar.showSnackbar(resourceValues.getString(it)) } }
    LaunchedEffect(showApps, searchRequested) {
        if (showApps && searchRequested) { searchFocus.requestFocus(); searchRequested = false }
    }
    val undoId by model.undoAvailable.collectAsStateWithLifecycle()
    LaunchedEffect(undoId) {
        val id = undoId ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(resourceValues.getString(R.string.desktop_changed),
            resourceValues.getString(R.string.glass_undo), duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) model.undo(id) else model.dismissUndo(id)
    }
    LaunchedEffect(model) { model.layoutErrors.collect { snackbar.showSnackbar(messages[it] ?: messages.getValue(null)) } }
    LaunchedEffect(homeEvent) {
        if (homeEvent > 0) {
            showApps = false; query = ""; folderId = null; placement = null; drag = null
            menu = null; rename = null; layoutDialog = false; newFolder = false; removeFolder = null
            addingAppsToFolder = null
            editingFolderAppearance = null
            personalization = false; widgetPicker = false; resizingWidget = null
            desktopOptions = false; preview = false
            panelDragging = false
            if (shelfExpansion.targetValue) scope.launch { shelfExpansion.animateTo(false) }
            pager.scrollToPage(pages.firstDesktop)
        }
    }
    LaunchedEffect(layout?.config?.pages, pendingPage) {
        pendingPage?.let { target ->
            if (target < (layout?.config?.pages ?: 1)) { pager.scrollToPage(pages.index(target)); pendingPage = null }
        }
    }
    BackHandler {
        when {
            preview -> closePreview()
            showGame && gameLocked -> gameLocked = false
            !onDesktop -> goHome()
            drag != null -> drag = null
            resizingWidget != null -> resizingWidget = null
            folderId != null -> folderId = null
            placement != null -> placement = null
            showApps -> closeDrawer()
            else -> goHome()
        }
    }
    fun targetAt(point: Offset): Pair<Slot, Rect>? {
        if (shelfArea.contains(point)) return null
        val session = drag
        val item = layout?.items?.find { item -> item.id == session?.payload?.itemId }
        if(item?.occupiesRectangle == true && session != null) {
            if(!pageArea.contains(point)) return null
            val config = layout.config
            val origin = point - (session.grabOffset ?: Offset.Zero)
            return registry.targets.entries.filter {
                it.key.container == pageContainer(desktopPage) && it.value.width > 0f && it.value.height > 0f &&
                    it.key.position % config.columns <= config.columns - item.spanX &&
                    it.key.position / config.columns <= config.rows - item.spanY
            }.minByOrNull { (it.value.topLeft - origin).getDistanceSquared() }?.let { it.key to it.value }
        }
        return registry.targets.entries.firstOrNull {
            val container = it.key.container
            val active = when {
                folderId != null -> container == folderContainer(folderId!!)
                showApps -> container == DRAWER
                else -> container == pageContainer(desktopPage) || container == DOCK
            }
            active && it.value.contains(point)
        }?.let { it.key to it.value }
    }
    val selected = drag?.takeIf { it.moved && !shelfArea.contains(it.point) }?.let { targetAt(it.point)?.first }
    val beginDrag by rememberUpdatedState<(Offset) -> Boolean>({ point ->
        if (onDesktop && layout != null && !layoutDialog && menu == null && !desktopOptions && resizingWidget == null) {
            registry.sources.values.lastOrNull { (bounds, payload) ->
                val item = layout.items.find { it.id == payload.itemId }
                val visibleLayer = when {
                    folderId != null -> item?.container == folderContainer(folderId!!)
                    showApps -> payload.itemId == null && !payload.fromShelf
                    shelfArea.contains(point) -> payload.fromShelf
                    payload.fromShelf -> false
                    else -> item?.container == pageContainer(desktopPage) || item?.container == DOCK
                }
                bounds.contains(point) && visibleLayer
            }?.let { (bounds, payload) ->
                if (prefs.locked) menu = payload else {
                    val rectangle = layout.items.find { it.id == payload.itemId && it.occupiesRectangle }
                    drag = IconDrag(payload, point, point, grabOffset = rectangle?.let { point - bounds.topLeft })
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            }
        }
        drag != null
    })
    val updateDrag by rememberUpdatedState<(Offset) -> Unit>({ delta ->
        drag?.let {
            val point = it.point + delta
            val moved = it.moved || (point - it.start).getDistance() > 12f
            drag = it.copy(point = point, moved = moved)
            if (moved) {
                placement = null
                if (folderId != null && !folderArea.contains(point)) folderId = null
                if (showApps && folderId == null && (shownDrawerFolders.isEmpty() ||
                        (!drawerArea.isEmpty && point.y >= drawerArea.bottom - drawerDragEdge && point.y > it.start.y && targetAt(point) == null))) {
                    showApps = false
                }
                if (!it.payload.fromShelf && prefs.shelf.enabled && prefs.shelf.rows > 1 && it.payload.appKey != null &&
                    shelfArea.contains(point) && !shelfExpansion.targetValue) {
                    scope.launch { shelfExpansion.animateTo(true) }
                }
            }
        }
    })
    val endDrag by rememberUpdatedState<() -> Unit>({
        drag?.let { session ->
            val shelfKey = session.payload.appKey
            if (!session.moved) {
                val widget = layout?.items?.find { it.id == session.payload.itemId && it.isWidget }
                val info = widget?.widgetId?.let { id -> runCatching { widgetController?.manager?.getAppWidgetInfo(id) }.getOrNull() }
                if (widget != null && !prefs.locked && canResizeWidget(widget, info)) resizingWidget = widget
                else menu = session.payload
            }
            else if (shelfKey != null && prefs.shelf.enabled && shelfArea.contains(session.point)) {
                val visible = shelfApps.take(prefs.shelf.capacity).mapNotNull { app ->
                    registry.sources["shelf:${app.key}"]?.first?.takeUnless(Rect::isEmpty)?.let { app.key to it }
                }
                val destination = visible.firstOrNull { (_, bounds) -> bounds.contains(session.point) }
                val after = destination == null || ((session.point.x >= destination.second.center.x) != rtl)
                model.moveToShelf(session.payload, destination?.first ?: visible.lastOrNull()?.first, after)
            } else {
                val target = targetAt(session.point)
                if (target != null) {
                    val (slot, bounds) = target
                    if (slot.container == DRAWER) {
                        layout?.at(DRAWER, slot.position)?.let { folder ->
                            model.editLayout { LayoutEngine.addToFolder(it, session.payload, folder.id) }
                        }
                    } else {
                        val center = bounds.center
                        val merge = layout?.at(slot.container, slot.position)?.isExpandedFolder == true ||
                            (kotlin.math.abs(session.point.x - center.x) < bounds.width * .30f &&
                                kotlin.math.abs(session.point.y - center.y) < bounds.height * .30f)
                        model.place(session.payload, slot, merge)
                    }
                }
            }
        }
        drag = null
    })
    val activeDrag by rememberUpdatedState(drag)
    LaunchedEffect(drag?.payload) {
        while (activeDrag != null) {
            delay(650)
            val session = activeDrag ?: break
            if (showApps) {
                if (session.moved && folderId == null && drawerArea.contains(session.point) && session.point.y < drawerArea.top + drawerDragEdge) {
                    drawerGridState.scrollBy(-drawerArea.height / 2)
                }
                continue
            }
            val bounds = pageArea
            if (session.moved && folderId == null && bounds.contains(session.point) && !shelfArea.contains(session.point)) {
                val target = when {
                    session.point.x < bounds.left + edge -> pages.desktop(pager.currentPage) - 1
                    session.point.x > bounds.right - edge -> pages.desktop(pager.currentPage) + 1
                    else -> pages.desktop(pager.currentPage)
                }
                if (target in 0 until pages.desktops && target != pages.desktop(pager.currentPage)) pager.scrollToPage(pages.index(target))
            }
        }
    }
    val desktopGesturesAvailable = onDesktop && !desktopOptions && layout != null && !showApps && folderId == null &&
        placement == null && drag == null && !layoutDialog && menu == null && rename == null && !newFolder &&
        removeFolder == null && !personalization && !widgetPicker && resizingWidget == null
    val pinchAvailable by rememberUpdatedState<(Offset) -> Boolean>({ point ->
        desktopGesturesAvailable && editingIcon == null && !shelfArea.contains(point)
    })
    val gestureEligible by rememberUpdatedState<(Offset) -> Boolean>({ point ->
        desktopGesturesAvailable &&
            !shelfArea.contains(point) &&
            pageArea.contains(point) && point.x > pageArea.left + edge && point.x < pageArea.right - edge &&
            registry.sources.values.none { it.first.contains(point) }
    })
    val closeShelfOnTap by rememberUpdatedState<(Offset) -> Unit>({ point ->
        if (desktopGesturesAvailable && pageArea.contains(point) && shelfExpansion.targetValue) {
            scope.launch { shelfExpansion.animateTo(false) }
        }
    })
    val desktopLabelHeight = workspaceLabelHeight(prefs)
    val verticalGestures by rememberUpdatedState<() -> Boolean>({
        val required = with(density) {
            workspaceCellMinimumHeight(prefs, (pageArea.width / (layout?.config?.columns ?: 6)).toDp(),
                desktopLabelHeight).toPx() * (layout?.config?.rows ?: 5)
        }
        pageArea.height + 1 >= required
    })
    val swipeEligible by rememberUpdatedState<(Offset) -> Boolean>({ point ->
        desktopGesturesAvailable && !shelfArea.contains(point) && (pageArea.contains(point) ||
                layout.items.any { !it.isWidget && registry.sources["item:${it.id}"]?.first?.contains(point) == true }) &&
            layout.items.none { it.isWidget && registry.sources["item:${it.id}"]?.first?.contains(point) == true }
    })
    val iconAt by rememberUpdatedState<(Offset) -> Boolean>({ point ->
        layout?.items?.any { !it.isWidget && registry.sources["item:${it.id}"]?.first?.contains(point) == true } == true
    })
    val swipeUpOpensApps = prefs.gestures[DesktopGesture.SWIPE_UP]?.action == GestureAction.APPS
    val drawerStartAtBottom = with(density) { 48.dp.toPx() }
    val quickDrawerSwipe by rememberUpdatedState<(Offset) -> Boolean>({ point ->
        swipeUpOpensApps && desktopGesturesAvailable && desktopArea.contains(point) && !shelfArea.contains(point) &&
            if (pageArea.contains(point)) {
                swipeEligible(point) && (verticalGestures() || iconAt(point) || point.y >= pageArea.bottom - drawerStartAtBottom)
            } else point.y >= pageArea.bottom
    })
    val performGesture by rememberUpdatedState<(DesktopGesture) -> Unit>({ gesture ->
        val binding = prefs.gestures[gesture] ?: GestureBinding()
        val action = if (prefs.locked && gesture == DesktopGesture.LONG_PRESS) GestureAction.SETTINGS else binding.action
        when(action) {
            GestureAction.APPS -> { query = ""; showApps = true }
            GestureAction.SEARCH -> { query = ""; showApps = true; searchRequested = true }
            GestureAction.SETTINGS -> if (gesture == DesktopGesture.LONG_PRESS) desktopOptions = true else personalization = true
            GestureAction.WIDGETS -> widgetPicker = true
            GestureAction.ASSISTANT -> assistantOpen = true
            GestureAction.APP -> apps[binding.appKey]?.let(launchApp) ?: systemActions.execute(binding)
            GestureAction.NONE -> Unit
            else -> systemActions.execute(binding)
        }
    })
    val nativeWidgetAt by rememberUpdatedState<(Offset) -> Boolean>({ point -> !showApps && onDesktop && !shelfArea.contains(point) && layout?.items?.any { item ->
                item.isWidget && item.container == pageContainer(desktopPage) && registry.sources["item:${item.id}"]?.first?.contains(point) == true
            } == true })
    // Keep one animation clock across desktop pages; panel boundaries reveal the scene spatially.
    val pagerPosition = pager.currentPage + pager.currentPageOffsetFraction
    val petSceneLeft = (pages.firstDesktop - pagerPosition).coerceIn(0f, 1f)
    val petSceneRight = (pages.lastDesktop + 1f - pagerPosition).coerceIn(0f, 1f)
    val petActive = !preview && petSettings.sceneEnabled && layout != null && !showApps && petSceneLeft < petSceneRight &&
        !desktopOptions && !personalization && folderId == null && drag == null && placement == null &&
        !widgetPicker && !layoutDialog && menu == null && rename == null && !newFolder && removeFolder == null && resizingWidget == null && editingIcon == null
    val petVisible by rememberUpdatedState(petActive && !pager.isScrollInProgress && onDesktop)
    var hopOrigin by remember(pager) { mutableStateOf<Offset?>(null) }
    LaunchedEffect(pager) {
        snapshotFlow { pager.isScrollInProgress }.collect { moving ->
            hopOrigin = if (moving) pet.ui.value.takeIf { it.ready && it.visible && it.sleepingDesktop == null }?.feet else null
        }
    }
    val hopDelta = pagerPosition - pager.settledPage
    val hopDestination = pager.settledPage + if (hopDelta >= 0f) 1 else -1
    val desktopHop = pager.isScrollInProgress && hopDestination in 0 until pages.count &&
        (pager.settledPage in pages.firstDesktop..pages.lastDesktop || hopDestination in pages.firstDesktop..pages.lastDesktop)
    Box(Modifier.fillMaxSize().testTag("launcherRoot").pointerInput(preview) {
        if (preview) return@pointerInput
        detectLauncherDrag(
            acceptsConsumed = { nativeWidgetAt(it) },
            onStart = { beginDrag(it) }, onDrag = { updateDrag(it) },
            onEnd = { endDrag() }, onCancel = { drag = null },
        )
    }.pointerInput(preview) {
        if (preview) return@pointerInput
        detectDesktopGestures({ gestureEligible(it) }, { verticalGestures() || iconAt(it) }, { performGesture(it) }, { swipeEligible(it) },
            pinchEligible = { pinchAvailable(it) },
            fastSwipeUp = { quickDrawerSwipe(it) },
            onPinch = { desktopOptions = true },
            onTap = { point ->
                closeShelfOnTap(point)
                if (petVisible) {
                    if (pet.hit(point)) {
                        petTap()
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    } else pet.touch(point)
                }
            },
            interceptTap = { point -> petVisible && !shelfArea.contains(point) && !nativeWidgetAt(point) && pet.hit(point) })
    }) {
        HorizontalPager(pager, beyondViewportPageCount = 2,
            key = { pages.key(it) }, userScrollEnabled = !preview && !gameLocked && drag == null && resizingWidget == null && placement == null && !showApps && folderId == null,
            modifier = Modifier.fillMaxSize().testTag("screenPager")) { screen ->
        if (pages.kind(screen) == LauncherPage.DESKTOP) {
        val inactiveRegistry = remember(screen) { DragRegistry() }
        val pageRegistry = if(screen == pager.currentPage) registry else inactiveRegistry
        val page = pages.desktop(screen)
        val drawerHere = showApps && screen == pager.currentPage
        val needsBackdrop = menu != null || layoutDialog || personalization || widgetPicker ||
            rename != null || newFolder || removeFolder != null || editDrawerCategories || editingFolderAppearance != null
        val labelBackdrop = when {
            drawerHere -> WorkspaceLabelBackdrop.SURFACE
            petSettings.wallpaperEnabled && petSettings.background.isProcedural -> WorkspaceLabelBackdrop.DARK
            prefs.systemWallpaper || petSettings.wallpaperEnabled && petPhoto != null -> WorkspaceLabelBackdrop.PHOTO
            else -> WorkspaceLabelBackdrop.SURFACE
        }
        val wallpaperBackdrop = if (LocalGlassPolicy.current.blurDp > 0 &&
            petSettings.wallpaperEnabled && (petSettings.background.isProcedural || petPhoto != null)) {
            val layer = rememberGraphicsLayer()
            remember(layer) { GlassBackdrop(layer) }
        } else null
        CompositionLocalProvider(
            LocalGridSurfaceTracker provides if(petSettings.sceneEnabled && screen == pager.currentPage && !drawerHere) petTracker else null,
            LocalWorkspaceLabelBackdrop provides labelBackdrop,
            LocalGlassBackdrop provides (wallpaperBackdrop ?: LocalSceneBackdrop.current),
        ) {
        Box(Modifier.fillMaxSize()) {
        Scaffold(modifier = Modifier.then(if (screen != pager.currentPage) Modifier.clearAndSetSemantics {} else Modifier)
            .recordGlassBackdrop(if (needsBackdrop && screen == pager.currentPage) LocalWorkspaceBackdrop.current else null), containerColor = androidx.compose.ui.graphics.Color.Transparent,
            contentColor = if (prefs.systemWallpaper && !drawerHere) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onBackground,
            snackbarHost = { SnackbarHost(snackbar) }) { insets ->
            Box(Modifier.fillMaxSize()) {
            InteractiveWallpaperLayer(pet, petSettings, Modifier.fillMaxSize().recordGlassBackdrop(wallpaperBackdrop))
            Column(Modifier.fillMaxSize().padding(insets).imePadding().padding(horizontal = prefs.margin.dp)) {
                val showShelf = !drawerHere && layout != null && prefs.shelf.enabled && !landscape && placement == null
                DesktopShelfLayout(shelfExpansion, prefs.shelf.rows > 1, screen == pager.currentPage,
                    Modifier.weight(1f).fillMaxWidth(), desktop = {
                    if (preview && screen == pager.currentPage) {
                        GlassDrawerPreview(state.apps.filter { it.key !in prefs.hiddenApps }, model.repository, state.revision,
                            onCancel = closePreview, onSave = { value, corners ->
                                model.updatePreferences { it.copy(glass = it.glass.copy(transparency = value, corners = corners)) }
                                closePreview()
                            })
                    } else if (drawerHere) {
                        GlassSurface(GlassTarget.DRAWER, Modifier.weight(1f).fillMaxWidth(), systemWallpaperBehind = prefs.systemWallpaper) {
                        Column(Modifier.fillMaxSize().padding(12.dp)) {
                        val textShadow = drawerTextShadow()
                        DrawerHeader(
                            onBack = closeDrawer,
                            onNewFolder = { keyboard?.hide(); newDrawerFolder = true },
                            onManageCategories = { keyboard?.hide(); editDrawerCategories = true },
                            onLayout = { keyboard?.hide(); settingsSection = "DRAWER"; personalization = true },
                            canCreateFolder = layout != null && !prefs.locked,
                            reverseApps = prefs.reverseApps,
                        )
                        DrawerSearchField(query, { query = it }, Modifier.testTag("appSearch").focusRequester(searchFocus))
                        if (prefs.drawerCategories.isNotEmpty()) {
                            DrawerCategoryBar(prefs.drawerCategories, selectedCategory) { drawerCategory = it }
                        }
                        if (hasWorkProfile) ProfileTabs(profileFilter) { profileFilter = it }
                        key(query, selectedCategory) {
                            val gridState = drawerGridState
                            if (!state.loading && !state.failed && visible.isNotEmpty() && !browsingAll) {
                                Text(stringResource(R.string.apps_count, visible.size),
                                    style = MaterialTheme.typography.labelMedium.copy(shadow = textShadow))
                            }
                            Box(Modifier.weight(1f).fillMaxWidth().testTag("drawerViewport").onGloballyPositioned { drawerArea = it.boundsInRoot() }.pointerInput(gridState) {
                                detectDrawerReturn(atTop = { !gridState.canScrollBackward && !gridState.isScrollInProgress },
                                    canDismiss = { drawerCanDismiss }, onDismiss = { dismissDrawer() })
                            }) {
                                when {
                                    state.loading -> Column {
                                        CircularProgressIndicator()
                                        Text(stringResource(R.string.loading), style = LocalTextStyle.current.copy(shadow = textShadow))
                                    }
                                    state.failed -> Column {
                                        Text(stringResource(R.string.load_error), style = LocalTextStyle.current.copy(shadow = textShadow))
                                        Button(onClick = model::refresh) { Text(stringResource(R.string.retry)) }
                                    }
                                    visible.isEmpty() && shownDrawerFolders.isEmpty() && topRow.isEmpty() && query.isBlank() -> Text(stringResource(when {
                                        query.isNotBlank() -> R.string.no_results
                                        selectedCategory != null -> R.string.drawer_category_empty
                                        else -> R.string.no_apps
                                    }), style = LocalTextStyle.current.copy(shadow = textShadow))
                                    else -> AppDrawer(visible, model.repository, state.revision, pageRegistry,
                                        { if (!model.launchApp(it)) { model.refresh(); notify(launchError) } },
                                        openMenu, Modifier.fillMaxSize(), gridState,
                                        folders = shownDrawerFolders, layout = drawerLayout, appsByKey = apps,
                                        onOpenFolder = { folderId = it.id }, recent = topRow, showIndex = browsingAll,
                                        topRowLabel = if (prefs.drawerTopRow == DrawerTopRow.FREQUENT) R.string.drawer_frequent else R.string.drawer_recent,
                                        footer = if (query.isNotBlank()) ({ SearchResults(query, model) }) else null, selectedFolder = selected)
                                }
                                if (drag?.moved == true && folderId == null && shownDrawerFolders.isNotEmpty()) {
                                    Surface(Modifier.align(Alignment.BottomCenter), shape = RoundedCornerShape(12.dp)) {
                                        Text(stringResource(R.string.drawer_drop_hint), Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                        }
                        }
                    } else if (layout == null) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                            Text(stringResource(if (workspace.failed) R.string.layout_load_error else R.string.layout_loading))
                            if (workspace.failed) Button(onClick = model::retryLayout) { Text(stringResource(R.string.retry)) }
                        }
                    } else {
                        if (placement != null) {
                            Text(stringResource(R.string.place_hint), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { placement = null }) { Text(stringResource(R.string.cancel)) }
                        }
                        if (drag?.moved == true) Text(stringResource(R.string.drop_hint), style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned {
                            if (screen == pager.currentPage) desktopArea = it.boundsInRoot()
                        }, horizontalArrangement = Arrangement.spacedBy(if (landscape && prefs.dockVisible) 8.dp else 0.dp)) {
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth().testTag("desktopPager")
                                .semantics { onLongClick(resourceValues.getString(R.string.desktop_options)) { desktopOptions = true; true } }
                                .onGloballyPositioned { if(screen == pager.currentPage) pageArea = it.boundsInRoot() }) {
                            WorkspaceGrid(visibleLayout ?: layout, page, apps, model.repository, state.revision, pageRegistry, selected, placement != null,
                                selectSlot, launch, openMenu, Modifier.fillMaxSize(),
                                resizingId = resizingWidget?.id, onResizeWidget = { item ->
                                    model.editLayout { LayoutEngine.resizeWidget(it, item.id, item.spanX, item.spanY, item.position) }
                                }, onResizeDone = { resizingWidget = null }, onResizeOptions = { widget ->
                                    resizingWidget = null
                                    menu = ItemPayload(widget.id, title = widget.title)
                                }, pet = pet)
                        }
                        if (prefs.dockVisible || layout.config.pages > 1) Row(Modifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            repeat(layout.config.pages) { index ->
                                val pageLabel = stringResource(R.string.page_number, index + 1, layout.config.pages)
                                Box(Modifier.size(30.dp, 24.dp).testTag("page:$index")
                                    .clickable { scope.launch { pager.animateScrollToPage(pages.index(index)) } }
                                    .semantics { contentDescription = pageLabel; this.selected = index == desktopPage }, contentAlignment = Alignment.Center) {
                                    Text(if (index == desktopPage) "●" else "○", fontSize = 10.sp, lineHeight = 12.sp,
                                        color = labelTint(com.prismglass.launcher.settings.LabelColor.AUTO, labelBackdrop),
                                        modifier = if (index == desktopPage) Modifier.testTag("pageIndicator") else Modifier)
                                }
                            }
                        }
                        if (folderSuggestions.isNotEmpty() && placement == null) FolderSuggestionCard(folderSuggestions, layout, apps,
                            model.repository, state.revision, model::acceptSuggestion, model::dismissSuggestion, model::acceptAllSuggestions, model::acceptSuggestions)
                        if (prefs.dockVisible && !landscape) WorkspaceDock(layout, apps, model.repository, state.revision, pageRegistry, selected, placement != null, selectSlot, launch, openMenu, compact)
                        }
                        if (prefs.dockVisible && landscape) WorkspaceSideDock(layout, apps, model.repository, state.revision, pageRegistry, selected, placement != null, selectSlot, launch, openMenu)
                        }
                    }
                }, shelf = {
                    // The shelf sits below the dock. Desktop swipes can still open the app drawer.
                    if (showShelf) AppShelf(shelfApps, model.repository, state.revision,
                        shelfExpansion, launchApp, prefs.shelf.rows, prefs.shelf.columns,
                        labelTint(com.prismglass.launcher.settings.LabelColor.AUTO, labelBackdrop),
                        registry = pageRegistry, onMenu = openMenu,
                        modifier = Modifier.onGloballyPositioned {
                            if (screen == pager.currentPage) shelfArea = it.boundsInRoot()
                        },
                        isCurrentPage = screen == pager.currentPage,
                        dropActive = drag?.let { it.moved && it.payload.appKey != null && shelfArea.contains(it.point) } == true)
                })
                LaunchedEffect(showShelf, screen == pager.currentPage) {
                    if (!showShelf && screen == pager.currentPage) shelfArea = Rect.Zero
                }
                if (!drawerHere && !(showShelf && swipeUpOpensApps)) {
                    val openAppsLabel = stringResource(R.string.open_apps_gesture)
                    Box(Modifier.fillMaxWidth().height(24.dp).testTag("appDrawerGestureArea")
                        .semantics { contentDescription = openAppsLabel; onClick(openAppsLabel) { showApps = true; true }
                            onLongClick(resourceValues.getString(R.string.desktop_options)) { desktopOptions = true; true } }
                        .pointerInput(Unit) {
                            detectDesktopGestures(eligible = { false }, allowVertical = { false },
                                onGesture = { query = ""; showApps = true }, fastSwipeUp = { true })
                        }.pointerInput(Unit) { detectTapGestures(onLongPress = { desktopOptions = true }) })
                }
            }
        }
        }
        val folder = layout?.items?.find { it.id == folderId && it.isFolder }
        if (folder != null && screen == pager.currentPage) {
            FolderOverlay(folder, if (folder.container == DRAWER) drawerLayout ?: layout else layout, apps, model.repository, state.revision, registry,
                { folderId = null }, launch, openMenu, onBounds = { folderArea = it },
                onAddApps = if (folder.container == DRAWER) ({ addingAppsToFolder = folder.id }) else null)
        }
        }
        }
        } else if (pages.kind(screen) == LauncherPage.HOME_ASSISTANT) {
            if(!floatingHa) {
            val active by remember(pager, screen) { derivedStateOf { kotlin.math.abs(pager.currentPage - screen + pager.currentPageOffsetFraction) < 1f } }
            val haRefresh by model.haRefresh.collectAsStateWithLifecycle()
            HomeAssistantScreen(prefs.ha, onHome = goHome,
                onSettings = { settingsSection = "HA"; personalization = true }, active = active, refreshKey = haRefresh)
            } else Box(Modifier.fillMaxSize().testTag("haPage"))
        }
        else if (pages.kind(screen) == LauncherPage.PET_GAME) {
            PetGamePanel(pet, petSettings.appearance, pager.settledPage == screen && !pager.isScrollInProgress && !personalization,
                locked = gameLocked, onToggleLock = { gameLocked = !gameLocked })
        } else DiscoverScreen(prefs.discover, goHome, { settingsSection = "DISCOVER"; personalization = true },
            progress = { if(personalization) 0f else (1f - kotlin.math.abs(pager.currentPage - screen + pager.currentPageOffsetFraction)).coerceIn(0f, 1f) },
            onNativeScroll = { value -> scope.launch {
                if(floatingHa && pager.currentPage + pager.currentPageOffsetFraction < screen - .001f) return@launch
                val position = screen + 1f - value
                val target = position.roundToInt().coerceIn(0, pages.count - 1)
                pager.scrollToPage(target, position - target)
            } }, connection = discoverConnection)
        }
        if(floatingHa) {
            val refresh by model.haRefresh.collectAsStateWithLifecycle()
            FloatingHaPanel(prefs.ha, pager.currentPage + pager.currentPageOffsetFraction, refresh, personalization, overlayLayer, panelDragging,
                goHome, { settingsSection = "HA"; personalization = true }) { position, released ->
                scope.launch {
                    panelDragging = !released
                    if(released) pager.animateScrollToPage(if(position > .25f) 1 else 0)
                    else { val page = position.roundToInt(); pager.scrollToPage(page, position - page) }
                }
            }
        }
        val restDesktop = remember(layout, petSettings.restPlace) {
            layout?.items?.firstOrNull { petRestItem(it.id) == petSettings.restPlace && it.container.startsWith("page:") }
                ?.container?.substringAfter(':')?.toIntOrNull()
        }
        InteractiveTamagotchiOverlay(pet, petTracker, petSettings, petActive,
            sceneLeftFraction = petSceneLeft, interactive = petVisible, sceneRightFraction = petSceneRight,
            hopOrigin = if (desktopHop) hopOrigin else null, hopPageDelta = hopDelta, pagerMoving = pager.isScrollInProgress,
            desktopPage = if (onDesktop) desktopPage else null, restPage = restDesktop,
            desktopPosition = pagerPosition - pages.firstDesktop,
            onPetTap = petTap, trackCareStats = !petSettings.talkMode &&
                (petSettings.enabled || layout?.items?.any { PetWidgetKind.fromProvider(it.provider) != null } == true))
        val desktopBars = !showApps && onDesktop
        val darkWallpaper = desktopBars && petSettings.wallpaperEnabled && petSettings.background.isProcedural
        LauncherSystemBars(
            darkBackground = darkWallpaper || showGame,
            systemWallpaper = prefs.systemWallpaper && !showHa,
            photo = petPhoto.takeIf { desktopBars && petSettings.wallpaperEnabled },
        )
        drag?.takeIf { it.moved }?.let { session ->
            Surface(Modifier.offset { IntOffset((session.point.x - previewHalf).roundToInt(), (session.point.y - previewHalf).roundToInt()) }
                .size(76.dp).zIndex(5f), shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.primaryContainer, shadowElevation = 10.dp) {
                Box(contentAlignment = Alignment.Center) { AppIcon(apps[session.payload.appKey], session.payload.title, model.repository, state.revision) }
            }
        }
    }
    CompositionLocalProvider(LocalDialogParticles provides pet.takeIf { petSettings.hasAmbientEffect }) {
    if (desktopOptions) DesktopOptions(
        onDismiss = { desktopOptions = false }, onSettings = { desktopOptions = false; personalization = true },
        onLayout = { desktopOptions = false; layoutDialog = true }, onWidgets = { desktopOptions = false; widgetPicker = true },
        onWallpaper = { desktopOptions = false; systemActions.execute(GestureBinding(GestureAction.WALLPAPER)) },
        onAddPage = { desktopOptions = false; pendingPage = layout?.config?.pages; model.editLayout(LayoutEngine::addPage) },
        locked = prefs.locked, onToggleLock = { model.updatePreferences { it.copy(locked = !it.locked) }; desktopOptions = false },
        canAddPage = layout != null && layout.config.pages < 10 && !prefs.locked,
        onDefault = requestDefault, isDefault = isDefault)
    if(showApps && editDrawerCategories) {
        val categoryCandidates = remember(state.apps, prefs.hiddenApps) { state.apps.filter { it.key !in prefs.hiddenApps } }
        DrawerCategoryDialog(prefs.drawerCategories, categoryCandidates, selectedCategory,
            onSave = { oldName, name, keys ->
                model.updatePreferences { current ->
                    val categories = current.drawerCategories
                    val nameTaken = categories.keys.any { it != oldName && it.equals(name, ignoreCase = true) }
                    if(nameTaken || oldName == null && categories.size >= MAX_DRAWER_CATEGORIES) current
                    else current.copy(drawerCategories = (if(oldName == null) categories else categories - oldName) + (name to keys))
                }
                if(oldName == selectedCategory && oldName != null) drawerCategory = name
                editDrawerCategories = false
            }, onDelete = { name ->
                model.updatePreferences { it.copy(drawerCategories = it.drawerCategories - name) }
                if(drawerCategory == name) drawerCategory = null
                editDrawerCategories = false
            }, onDismiss = { editDrawerCategories = false })
    }
    if (personalization) PersonalizationDialog(model, state.apps, systemActions, { personalization = false; settingsSection = null },
        { layoutDialog = true }, { widgetPicker = true }, onGlassPreview = {
            scope.launch {
                if (!onDesktop) pager.scrollToPage(pages.firstDesktop)
                personalization = false
                preview = true
            }
        }, initialSection = settingsSection, onDrawerFilters = {
            personalization = false
            settingsSection = null
            showApps = true
            editDrawerCategories = true
        })
    if (widgetPicker && widgetController != null) WidgetPicker(widgetController, desktopPage, { widgetPicker = false }) { kind, title ->
        model.editLayout { LayoutEngine.addBuiltInWidget(it, kind.provider, title, kind.columns, kind.rows, desktopPage) }
        widgetPicker = false
    }
    if (layout != null) {
        addingAppsToFolder?.let { id ->
            var selectedKeys by remember(id) { mutableStateOf(emptySet<String>()) }
            val members = layout.children(id).mapNotNullTo(HashSet()) { it.appKey }
            val available = state.apps.filter { it.key !in members && it.key !in prefs.hiddenApps }
            AppSelectionDialog(available, stringResource(R.string.folder_add_apps), { addingAppsToFolder = null },
                selected = selectedKeys,
                onToggle = { app -> selectedKeys = if (app.key in selectedKeys) selectedKeys - app.key else selectedKeys + app.key },
                onAddSelected = {
                    val chosen = available.filter { it.key in selectedKeys }
                    addingAppsToFolder = null
                    model.editLayout { start -> chosen.fold(start) { state, app ->
                        LayoutEngine.addToFolder(state, ItemPayload(appKey = app.key, title = app.label), id)
                    } }
                })
        }
        editingIcon?.let { payload -> payload.appKey?.let { key -> IndividualIconPicker(model, key, payload.title) { editingIcon = null } } }
        menu?.let { payload ->
            val item = layout.items.find { it.id == payload.itemId }
            if (item?.isWidget == true) WidgetMenu(item, prefs.locked, { menu = null },
                onMove = { placement = payload; showApps = false }, onResize = { resizingWidget = item }, onRemove = { model.removeItem(item.id) })
            else ItemMenu(payload, item?.isFolder == true, { menu = null },
                onResizeFolder = item?.takeIf { it.isFolder && it.container.startsWith("page:") }?.let { folder ->
                    { model.editLayout { LayoutEngine.resizeFolder(it, folder.id, !folder.isExpandedFolder) } }
                },
                expandedFolder = item?.isExpandedFolder == true,
                onFolderAppearance = item?.takeIf { it.isFolder }?.let { folder -> { editingFolderAppearance = folder } },
                onUninstall = apps[payload.appKey]?.takeIf { model.repository.canUninstall(it) }?.let { app -> ({ systemActions.uninstall(app) }) },
                onIcon = { editingIcon = payload },
                onAddToFolder = payload.appKey?.takeIf { item?.isFolder != true }?.let { { folderPicker = payload } },
                movingBetweenFolders = item?.container?.startsWith("folder:") == true,
                inShelf = payload.appKey?.takeIf { prefs.shelf.enabled && item?.isFolder != true }?.let { it in prefs.shelf },
                onToggleShelf = { payload.appKey?.let { key -> model.updatePreferences { p -> p.copy(shelf = p.shelf.toggle(key)) } } },
                onAdd = { container -> model.add(payload, if (container == "home") pageContainer(desktopPage) else container) },
                onMove = { placement = payload; showApps = false; folderId = null },
                onRename = { rename = item },
                onRemove = {
                    if (item?.isFolder == true) removeFolder = item
                    else item?.let { model.removeItem(it.id) }
                })
        }
        editingFolderAppearance?.let { folder ->
            FolderAppearanceDialog(folder, prefs.folderAppearances[folder.id] ?: FolderAppearance(), { editingFolderAppearance = null }) { appearance ->
                model.updatePreferences { current ->
                    val styles = if (appearance == FolderAppearance()) current.folderAppearances - folder.id else current.folderAppearances + (folder.id to appearance)
                    current.copy(folderAppearances = styles)
                }
            }
        }
        rename?.let { item -> NameDialog(stringResource(if (item.isFolder) R.string.folder_name else R.string.shortcut_name), item.title,
            { rename = null }, { name -> model.editLayout { LayoutEngine.rename(it, item.id, name) } }) }
        if (assistantOpen) AssistantScreen(model) { assistantOpen = false }
        if (newDrawerFolder) NameDialog(stringResource(R.string.drawer_new_folder_title), "", { newDrawerFolder = false },
            { names -> model.editLayout { LayoutEngine.addFolders(it, DRAWER, names.split(',', ';', '\n')) } }, maxLength = 1000)
        folderPicker?.let { payload ->
            val currentFolder = layout.items.find { it.id == payload.itemId }?.container?.takeIf { it.startsWith("folder:") }
            val destinations = layout.items.filter {
                it.isFolder && !it.container.startsWith("folder:") && folderContainer(it.id) != currentFolder
            }
            FolderPickerDialog(destinations, { folderPicker = null }, movingBetweenFolders = currentFolder != null) { target ->
                folderPicker = null
                model.editLayout { LayoutEngine.addToFolder(it, payload, target.id) }
            }
        }
        if (newFolder) NameDialog(stringResource(R.string.folder_name), stringResource(R.string.new_folder), { newFolder = false },
            { name -> model.editLayout { LayoutEngine.addFolder(it, pageContainer(desktopPage), name) } })
        if (layoutDialog) LayoutDialog(layout.config, { layoutDialog = false },
            { columns, rows, dock -> model.editLayout { LayoutEngine.resize(it, columns, rows, dock) } },
            { newFolder = true }, { model.editLayout(LayoutEngine::removeLastPage) }, requestDefault, homeSettings, isDefault,
            onWidgets = { widgetPicker = true }, onPersonalization = { personalization = true })
        removeFolder?.let { item ->
            GlassAlertDialog(onDismissRequest = { removeFolder = null }, title = { Text(item.title) },
                text = { Text(stringResource(R.string.remove_folder_confirm)) }, confirmButton = {
                    TextButton(onClick = { model.removeItem(item.id); removeFolder = null }) { Text(stringResource(R.string.remove)) }
                }, dismissButton = { TextButton(onClick = { removeFolder = null }) { Text(stringResource(R.string.cancel)) } })
        }
    }
    }
}









