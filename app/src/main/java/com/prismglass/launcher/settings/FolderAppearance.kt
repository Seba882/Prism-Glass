package com.prismglass.launcher.settings

data class FolderAppearance(val color: Int? = null, val transparency: Int? = null) {
    companion object {
        private val folderId = Regex("[A-Za-z0-9_-]{1,80}")
        private const val MAX_STYLES = 1024

        internal fun encode(styles: Map<String, FolderAppearance>): Set<String> = styles.toSortedMap().asSequence()
            .filter { (id, style) -> folderId.matches(id) && style != FolderAppearance() }
            .take(MAX_STYLES)
            .map { (id, style) ->
                val color = style.color?.let(AccentPalette::opaque)?.toString().orEmpty()
                val transparency = style.transparency?.coerceIn(0, 100)?.toString().orEmpty()
                "$id|$color|$transparency"
            }.toSet()

        internal fun decode(entries: Set<String>): Map<String, FolderAppearance> = entries.asSequence().sorted()
            .mapNotNull { entry ->
                val parts = entry.split('|')
                if (parts.size != 3 || !folderId.matches(parts[0])) return@mapNotNull null
                val color = parts[1].toIntOrNull()?.let(AccentPalette::opaque)
                val transparency = parts[2].toIntOrNull()?.coerceIn(0, 100)
                if (color == null && transparency == null) null else parts[0] to FolderAppearance(color, transparency)
            }.take(MAX_STYLES).toMap()
    }
}
