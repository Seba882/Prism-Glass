package com.prismglass.launcher.settings

/** Slide-up app shelf above the dock. The user chooses the apps and their order. */
data class ShelfSettings(
    val enabled: Boolean = true, val rows: Int = 2, val columns: Int = 5,
    val apps: List<String> = emptyList(), val iconSize: Int = 40,
) {
    val capacity: Int get() = rows * columns
    operator fun contains(appKey: String) = appKey in apps
    /** Adds at the end (if there is room) or removes; order of the others is kept. */
    fun toggle(appKey: String): ShelfSettings = when {
        appKey in apps -> copy(apps = apps - appKey)
        apps.size >= MAX_APPS -> this
        else -> copy(apps = apps + appKey)
    }
    /** Drag and drop: moves or inserts [appKey] before [before] (or at the end). Full shelf ignores new apps. */
    fun insert(appKey: String, before: String? = null): ShelfSettings {
        if (appKey !in apps && apps.size >= MAX_APPS || before == appKey) return this
        val rest = apps - appKey
        val index = before?.takeIf { it != appKey }?.let { rest.indexOf(it) }?.takeIf { it >= 0 } ?: rest.size
        return copy(apps = rest.subList(0, index) + appKey + rest.subList(index, rest.size))
    }
    fun canAccept(appKey: String) = appKey in apps || apps.size < MAX_APPS
    companion object {
        val ROWS = 1..2
        val COLUMNS = 3..8
        const val MAX_APPS = 16
        /** Shelf icons have their own size (dp), independent of the home screen icons. */
        val ICON_SIZES = 28..56

        /** DataStore has no ordered list: entries are stored as "NN|appKey" in a string set. */
        fun encode(apps: List<String>): Set<String> = apps.distinct().take(MAX_APPS)
            .mapIndexed { index, key -> "${index.toString().padStart(2, '0')}|$key" }.toSet()
        fun decode(raw: Set<String>): List<String> = raw.mapNotNull { entry ->
            val index = entry.substringBefore('|', "").toIntOrNull() ?: return@mapNotNull null
            entry.substringAfter('|').takeIf { it.isNotBlank() }?.let { index to it }
        }.sortedBy { it.first }.map { it.second }.distinct().take(MAX_APPS)
    }
}
