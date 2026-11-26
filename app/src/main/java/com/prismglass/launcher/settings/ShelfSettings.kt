package com.prismglass.launcher.settings

/** Slide-up app shelf above the dock. The user chooses the apps and their order. */
data class ShelfSettings(
    val enabled: Boolean = true, val rows: Int = 1, val columns: Int = 5,
    val apps: List<String> = emptyList(),
) {
    val capacity: Int get() = rows * columns
    operator fun contains(appKey: String) = appKey in apps
    /** Adds at the end (if there is room) or removes; order of the others is kept. */
    fun toggle(appKey: String): ShelfSettings = when {
        appKey in apps -> copy(apps = apps - appKey)
        apps.size >= MAX_APPS -> this
        else -> copy(apps = apps + appKey)
    }
    companion object {
        val ROWS = 1..2
        val COLUMNS = 3..8
        const val MAX_APPS = 16

        /** DataStore has no ordered list: entries are stored as "NN|appKey" in a string set. */
        fun encode(apps: List<String>): Set<String> = apps.distinct().take(MAX_APPS)
            .mapIndexed { index, key -> "${index.toString().padStart(2, '0')}|$key" }.toSet()
        fun decode(raw: Set<String>): List<String> = raw.mapNotNull { entry ->
            val index = entry.substringBefore('|', "").toIntOrNull() ?: return@mapNotNull null
            entry.substringAfter('|').takeIf { it.isNotBlank() }?.let { index to it }
        }.sortedBy { it.first }.map { it.second }.distinct().take(MAX_APPS)
    }
}
