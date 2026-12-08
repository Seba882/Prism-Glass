package com.prismglass.launcher.workspace

import java.util.UUID

/** Pure, validated layout transformations; the repository commits each in one Room transaction. */
object LayoutEngine {
    fun compactFolders(state: LayoutState): LayoutState = compactFolders(state, state.items.mapTo(HashSet()) { it.container })
    private fun compactFolders(state: LayoutState, containers: Set<String>): LayoutState {
        val positions = containers.filter { it.startsWith("folder:") }.flatMap { container ->
            state.items.filter { it.container == container }.sortedBy { it.position }
                .mapIndexed { index, item -> item.id to index }
        }.toMap()
        return state.copy(items = state.items.map { item -> positions[item.id]?.let { item.copy(position = it) } ?: item })
    }
    private fun reject(reason: LayoutRejected.Reason = LayoutRejected.Reason.INVALID): Nothing = throw LayoutRejected(reason)
    private fun capacity(state: LayoutState, container: String): Int = when {
        container == DOCK -> state.config.dockSlots
        container == DRAWER -> MAX_DRAWER_FOLDERS
        container.startsWith("page:") -> {
            val page = container.removePrefix("page:").toIntOrNull() ?: reject()
            if (page !in 0 until state.config.pages) reject()
            state.config.capacity
        }
        container.startsWith("folder:") -> {
            val folder = state.items.find { it.id == container.removePrefix("folder:") } ?: reject()
            if (!folder.isFolder || folder.container.startsWith("folder:")) reject()
            if (folder.container == DRAWER) MAX_DRAWER_FOLDER_APPS else MAX_DESKTOP_FOLDER_APPS
        }
        else -> reject()
    }

    fun fits(state: LayoutState, item: LayoutItem): Boolean {
        if (!item.container.startsWith("page:") || item.spanX !in 1..state.config.columns || item.spanY !in 1..state.config.rows) return false
        val col = item.position % state.config.columns
        val row = item.position / state.config.columns
        if (item.position < 0 || col + item.spanX > state.config.columns || row + item.spanY > state.config.rows) return false
        val cells = occupiedCells(item, state.config)
        return state.items.none { it.id != item.id && it.container == item.container && occupiedCells(it, state.config).any(cells::contains) }
    }

    fun firstFree(state: LayoutState, container: String): Slot {
        val position = (0 until capacity(state, container)).firstOrNull { state.at(container, it) == null }
            ?: reject(LayoutRejected.Reason.FULL)
        return Slot(container, position)
    }

    private fun firstRectangle(state: LayoutState, item: LayoutItem, container: String): LayoutItem {
        capacity(state, container)
        return (0 until state.config.capacity).asSequence().map { item.copy(container = container, position = it) }
            .firstOrNull { fits(state, it) } ?: reject(LayoutRejected.Reason.FULL)
    }

    fun place(state: LayoutState, payload: ItemPayload, target: Slot, merge: Boolean = true): LayoutState {
        if (target.position !in 0 until capacity(state, target.container)) reject()
        val incoming = if (payload.itemId != null) state.items.find { it.id == payload.itemId } ?: reject()
        else {
            if (payload.appKey.isNullOrBlank()) reject()
            LayoutItem(UUID.randomUUID().toString(), title = payload.title.take(48), appKey = payload.appKey,
                container = target.container, position = target.position)
        }
        if (incoming.occupiesRectangle) {
            val moved = incoming.copy(container = target.container, position = target.position)
            if (!target.container.startsWith("page:") || !fits(state, moved)) reject(LayoutRejected.Reason.FULL)
            return state.copy(items = state.items.map { if (it.id == moved.id) moved else it }).also(::validate)
        }
        if (incoming.isFolder && target.container.startsWith("folder:")) reject()
        val occupant = state.at(target.container, target.position)
        if (occupant?.id == incoming.id) return state
        if (occupant?.isWidget == true) reject(LayoutRejected.Reason.FULL)
        val result = state.items.toMutableList()
        result.removeAll { it.id == incoming.id }
        if (merge && !incoming.isFolder && occupant != null && !target.container.startsWith("folder:")) {
            if (occupant.isFolder) {
                if (incoming.container == folderContainer(occupant.id)) return state
                val free = firstFree(state, folderContainer(occupant.id))
                result.add(incoming.copy(container = free.container, position = free.position))
            } else {
                val folderId = UUID.randomUUID().toString()
                result.removeAll { it.id == occupant.id }
                result.add(LayoutItem(folderId, title = "Folder", container = target.container, position = target.position))
                result.add(occupant.copy(container = folderContainer(folderId), position = 0))
                result.add(incoming.copy(container = folderContainer(folderId), position = 1))
            }
        } else {
            if (occupant != null) {
                if (occupant.isExpandedFolder) reject(LayoutRejected.Reason.FULL)
                if (payload.itemId == null || (occupant.isFolder && incoming.container.startsWith("folder:"))) reject(LayoutRejected.Reason.FULL)
                result.removeAll { it.id == occupant.id }
                result.add(occupant.copy(container = incoming.container, position = incoming.position))
            }
            result.add(incoming.copy(container = target.container, position = target.position))
        }
        val destination = result.first { it.id == incoming.id }.container
        return compactFolders(state.copy(items = result), setOf(incoming.container, destination)).also(::validate)
    }

    fun addWidget(state: LayoutState, widgetId: Int, provider: String, title: String, spanX: Int, spanY: Int, page: Int, replaceId: String? = null): LayoutState {
        if (widgetId <= 0 || provider.isBlank()) reject()
        val old = replaceId?.let { id -> state.items.find { it.id == id && it.isWidget } ?: reject() }
        val item = old?.copy(widgetId = widgetId, provider = provider, title = title)
            ?: LayoutItem(UUID.randomUUID().toString(), title = title.ifBlank { "Widget" }, container = pageContainer(page),
                position = 0, widgetId = widgetId, provider = provider, spanX = spanX, spanY = spanY)
        val base = state.copy(items = state.items.filterNot { it.id == old?.id })
        val placed = if (old != null) item.also { if (!fits(base, it)) reject(LayoutRejected.Reason.FULL) }
            else firstRectangle(base, item, pageContainer(page))
        return base.copy(items = base.items + placed).also(::validate)
    }

    internal fun addBuiltInWidget(state: LayoutState, provider: String, title: String, spanX: Int, spanY: Int, page: Int): LayoutState {
        val item = LayoutItem(UUID.randomUUID().toString(), title = title, container = pageContainer(page),
            position = 0, provider = provider, spanX = spanX, spanY = spanY)
        return state.copy(items = state.items + firstRectangle(state, item, item.container)).also(::validate)
    }

    /** Live resize from the desktop frame; dragging the left/top edge also moves the widget's origin [position]. */
    fun resizeWidget(state: LayoutState, id: String, spanX: Int, spanY: Int, position: Int? = null): LayoutState {
        val widget = state.items.find { it.id == id && it.isWidget } ?: reject()
        val next = widget.copy(spanX = spanX, spanY = spanY, position = position ?: widget.position)
        if (!fits(state, next)) reject(LayoutRejected.Reason.FULL)
        return state.copy(items = state.items.map { if (it.id == id) next else it }).also(::validate)
    }

    fun addFolder(state: LayoutState, container: String, title: String): LayoutState {
        if (container.startsWith("folder:")) reject()
        val slot = firstFree(state, container)
        return state.copy(items = state.items + LayoutItem(UUID.randomUUID().toString(), title = title.trim().ifEmpty { "Folder" }.take(48), container = container, position = slot.position)).also(::validate)
    }

    /** Creates several folders at once, e.g. "Dokumenty, Dom, Firma". Existing names are skipped. */
    fun addFolders(state: LayoutState, container: String, titles: List<String>): LayoutState {
        val existing = state.items.filter { it.isFolder && it.container == container }.mapTo(HashSet()) { it.title.trim().lowercase() }
        return titles.map { it.trim().take(48) }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
            .filter { it.lowercase() !in existing }
            .fold(state) { next, title -> addFolder(next, container, title) }
    }

    /** Fill the preset drawer folders without changing any existing shortcut or folder membership. */
    internal fun categorizeDrawerApps(state: LayoutState, titles: List<String>, appsByCategory: Map<String, List<ItemPayload>>,
        renamedTitles: Map<String, String> = emptyMap()): LayoutState {
        val existing = state.items.filter { it.container == DRAWER && it.isFolder }
        val existingTitles = existing.mapTo(HashSet()) { it.title.lowercase() }
        val renamed = renamedTitles.mapNotNull { (former, title) ->
            val folder = existing.firstOrNull { it.title.equals(former, ignoreCase = true) }
            if (folder == null || !existingTitles.add(title.lowercase())) null else folder.id to title
        }.toMap()
        val updated = if (renamed.isEmpty()) state else state.copy(items = state.items.map { item ->
            renamed[item.id]?.let { item.copy(title = it) } ?: item
        })
        val available = MAX_DRAWER_FOLDERS - existing.size
        val missing = titles.filterNot { it.lowercase() in existingTitles }.take(available.coerceAtLeast(0))
        val seeded = if (missing.isEmpty()) updated else addFolders(updated, DRAWER, missing)
        val folders = seeded.items.filter { it.container == DRAWER && it.isFolder }
        val children = folders.associate { folderContainer(it.id) to seeded.children(it.id) }
        val assigned = children.values.flatten().mapNotNullTo(HashSet()) { it.appKey }
        val additions = mutableListOf<LayoutItem>()
        for ((name, candidates) in appsByCategory) {
            val folder = folders.firstOrNull { it.title.equals(name, ignoreCase = true) } ?: continue
            val container = folderContainer(folder.id)
            val used = children.getValue(container).mapTo(HashSet()) { it.position }
            val free = (0 until MAX_DRAWER_FOLDER_APPS).asSequence().filterNot { it in used }.iterator()
            for (app in candidates) {
                val key = app.appKey ?: continue
                if (key in assigned) continue
                if (!free.hasNext()) break
                assigned += key
                additions += LayoutItem(UUID.randomUUID().toString(), title = app.title.take(48), appKey = key,
                    container = container, position = free.next())
            }
        }
        return if (additions.isEmpty()) seeded else seeded.copy(items = seeded.items + additions).also(::validate)
    }

    /** Only reclassify an app still in its old preset folder. Save the revision in the same transaction. */
    internal fun correctDrawerCategories(state: LayoutState, revision: Int, corrections: Map<String, Pair<String, String>>): LayoutState {
        if (state.config.drawerCategoryRevision >= revision) return state
        val revised = state.copy(config = state.config.copy(drawerCategoryRevision = revision))
        if (corrections.isEmpty()) return revised
        val folders = state.items.filter { it.container == DRAWER && it.isFolder }
        val containers = folders.mapTo(HashSet()) { folderContainer(it.id) }
        val uniqueFolders = folders.groupBy { it.title.lowercase() }.mapValues { (_, matches) ->
            matches.singleOrNull()?.let { folderContainer(it.id) }
        }
        val assignments = state.items.filter { it.container in containers && it.appKey != null }
        val memberships = assignments.groupingBy { it.appKey }.eachCount()
        val positions = assignments.groupBy { it.container }.mapValuesTo(HashMap()) { (_, items) ->
            items.mapTo(HashSet()) { it.position }
        }
        val moved = mutableMapOf<String, LayoutItem>()
        val sources = mutableSetOf<String>()
        for (item in assignments) {
            val (former, next) = corrections[item.appKey] ?: continue
            if (memberships[item.appKey] != 1 || uniqueFolders[former.lowercase()] != item.container) continue
            val destination = uniqueFolders[next.lowercase()] ?: continue
            if (destination == item.container) continue
            val used = positions.getOrPut(destination) { HashSet() }
            val free = (0 until MAX_DRAWER_FOLDER_APPS).firstOrNull { it !in used } ?: continue
            used += free
            positions.getValue(item.container).remove(item.position)
            sources += item.container
            moved[item.id] = item.copy(container = destination, position = free)
        }
        if (moved.isEmpty()) return revised
        return compactFolders(revised.copy(items = revised.items.map { moved[it.id] ?: it }), sources).also(::validate)
    }

    /** Manual "add to folder": adds the app unless that folder already contains it; layout items are moved. */
    fun addToFolder(state: LayoutState, payload: ItemPayload, folderId: String): LayoutState {
        val folder = state.items.find { it.id == folderId } ?: reject()
        if (!folder.isFolder || folder.container.startsWith("folder:")) reject()
        val target = folderContainer(folderId)
        if (payload.itemId == null && state.children(folderId).any { it.appKey == payload.appKey }) return state
        // A drawer assignment is separate from a pinned shortcut on the home screen.
        val source = if (payload.itemId == null && folder.container == DRAWER) {
            val containers = state.items.filter { it.container == DRAWER && it.isFolder }.mapTo(HashSet()) { folderContainer(it.id) }
            state.items.firstOrNull { it.appKey == payload.appKey && it.container in containers }?.id
        } else payload.itemId
        return place(state, payload.copy(itemId = source), firstFree(state, target), merge = false)
    }

    fun resizeFolder(state: LayoutState, id: String, expanded: Boolean): LayoutState {
        val folder = state.items.find { it.id == id && it.isFolder && it.container.startsWith("page:") } ?: reject()
        val span = if (expanded) 2 else 1
        val resized = folder.copy(spanX = span, spanY = span)
        val next = if (fits(state, resized)) resized else {
            val columns = state.config.columns
            val origin = folder.position
            (0 until state.config.capacity).asSequence()
                .sortedBy { kotlin.math.abs(it / columns - origin / columns) + kotlin.math.abs(it % columns - origin % columns) }
                .map { resized.copy(position = it) }
                .firstOrNull { fits(state, it) } ?: reject(LayoutRejected.Reason.FULL)
        }
        return state.copy(items = state.items.map { if (it.id == id) next else it }).also(::validate)
    }

    fun rename(state: LayoutState, id: String, title: String): LayoutState {
        val name = title.trim().take(48)
        if (name.isBlank() || state.items.none { it.id == id }) reject()
        return state.copy(items = state.items.map { if (it.id == id) it.copy(title = name) else it })
    }

    fun remove(state: LayoutState, id: String): LayoutState = compactFolders(state.copy(
        items = state.items.filterNot { it.id == id || it.container == folderContainer(id) },
    ), setOfNotNull(state.items.find { it.id == id }?.container)).also(::validate)

    private fun appPackage(key: String?) = key?.substringAfter(':')?.substringBefore('/')

    internal fun relinkAppKeys(state: LayoutState, replacements: Map<String, String>): LayoutState {
        if (replacements.isEmpty()) return state
        val items = state.items.map { item -> replacements[item.appKey]?.let { item.copy(appKey = it) } ?: item }
        return if (items == state.items) state else state.copy(items = items)
    }

    fun addNewApp(state: LayoutState, appKey: String, title: String): LayoutState {
        if (state.items.any { appPackage(it.appKey) == appPackage(appKey) }) return state
        for (page in 0 until state.config.pages) {
            val container = pageContainer(page)
            val position = (0 until state.config.capacity).firstOrNull { state.at(container, it) == null } ?: continue
            return place(state, ItemPayload(appKey = appKey, title = title), Slot(container, position), merge = false)
        }
        if (state.config.pages >= MAX_PAGES) return state
        return place(addPage(state), ItemPayload(appKey = appKey, title = title), Slot(pageContainer(state.config.pages), 0), merge = false)
    }

    /**
     * Puts a new app into an existing top-level folder. Apps whose package is already placed
     * anywhere (desktop, dock or folder) are never moved: the state is returned unchanged.
     */
    fun addAppToFolder(state: LayoutState, appKey: String, title: String, folderId: String): LayoutState {
        if (state.items.any { appPackage(it.appKey) == appPackage(appKey) }) return state
        val folder = state.items.find { it.id == folderId } ?: reject()
        if (!folder.isFolder || folder.container.startsWith("folder:")) reject()
        return place(state, ItemPayload(appKey = appKey, title = title), firstFree(state, folderContainer(folderId)), merge = false)
    }

    fun removePackage(state: LayoutState, packageName: String): LayoutState {
        val removed = state.items.filter { appPackage(it.appKey) == packageName }
        val ids = removed.mapTo(HashSet()) { it.id }
        return compactFolders(state.copy(items = state.items.filterNot { it.id in ids }), removed.mapTo(HashSet()) { it.container }).also(::validate)
    }

    private const val MAX_PAGES = 10
    const val MAX_DRAWER_FOLDERS = 64
    const val MAX_DESKTOP_FOLDER_APPS = 64
    const val MAX_DRAWER_FOLDER_APPS = 1024

    fun addPage(state: LayoutState): LayoutState {
        if (state.config.pages >= MAX_PAGES) reject(LayoutRejected.Reason.LIMIT)
        return state.copy(config = state.config.copy(pages = state.config.pages + 1))
    }

    fun removeLastPage(state: LayoutState): LayoutState {
        if (state.config.pages <= 1) reject()
        if (state.items.any { it.container == pageContainer(state.config.pages - 1) }) reject(LayoutRejected.Reason.PAGE_NOT_EMPTY)
        return state.copy(config = state.config.copy(pages = state.config.pages - 1))
    }

    fun resize(state: LayoutState, columns: Int, rows: Int, dockSlots: Int): LayoutState {
        if (columns !in 3..8 || rows !in 3..8 || dockSlots !in 3..7) reject()
        val desktop = state.items.filter { it.container.startsWith("page:") }
            .sortedWith(compareBy({ it.container.removePrefix("page:").toInt() }, { it.position }))
        val overflow = state.items.filter { it.container == DOCK && it.position >= dockSlots }.sortedBy { it.position }
        val config = state.config.copy(columns = columns, rows = rows, dockSlots = dockSlots)
        var next = LayoutState(config, state.items.filterNot { it in desktop || it in overflow })
        val deferred = mutableListOf<LayoutItem>()
        for (original in desktop) {
            val item = original.copy(position = original.position / state.config.columns * columns + original.position % state.config.columns)
            if (item.spanX > columns || item.spanY > rows) reject(LayoutRejected.Reason.FULL)
            val col = original.position % state.config.columns
            val row = original.position / state.config.columns
            val fitsGrid = col + item.spanX <= columns && row + item.spanY <= rows
            if (fitsGrid && (if(item.occupiesRectangle) fits(next, item) else next.at(item.container, item.position) == null))
                next = next.copy(items = next.items + item)
            else deferred += original
        }
        for (item in deferred + overflow) {
            var placed: LayoutItem? = null
            val firstPage = if(item.container.startsWith("page:")) item.container.removePrefix("page:").toInt() else 0
            while (placed == null) {
                for (page in firstPage until next.config.pages) {
                    placed = if (item.occupiesRectangle) runCatching { firstRectangle(next, item, pageContainer(page)) }.getOrNull()
                    else runCatching { firstFree(next, pageContainer(page)) }.getOrNull()?.let { item.copy(container = it.container, position = it.position) }
                    if (placed != null) break
                }
                if (placed == null) {
                    if (next.config.pages >= 10) reject(LayoutRejected.Reason.FULL)
                    next = addPage(next)
                }
            }
            next = next.copy(items = next.items + placed)
        }
        return next.also(::validate)
    }

    fun validate(state: LayoutState) {
        val config = state.config
        if (config.id != 0 || config.columns !in 3..8 || config.rows !in 3..8 || config.pages !in 1..MAX_PAGES || config.dockSlots !in 3..7) reject()
        if (state.items.map { it.id }.distinct().size != state.items.size) reject()
        val widgetIds = state.items.mapNotNull { it.widgetId }
        if (widgetIds.distinct().size != widgetIds.size) reject()
        val occupied = mutableSetOf<Pair<String, Int>>()
        state.items.forEach { item ->
            if (item.position !in 0 until capacity(state, item.container) || item.title.isBlank() || item.layoutId != 0) reject()
            if (item.isFolder && item.container.startsWith("folder:")) reject()
            if (item.isWidget) {
                if (item.widgetId != null && item.widgetId <= 0 || item.provider.isNullOrBlank() || item.appKey != null || !fits(state, item)) reject()
            } else if (item.isExpandedFolder) {
                if (!fits(state, item)) reject()
            } else if (item.spanX != 1 || item.spanY != 1) reject()
            for (cell in occupiedCells(item, config)) if (!occupied.add(item.container to cell)) reject()
        }
    }
}
