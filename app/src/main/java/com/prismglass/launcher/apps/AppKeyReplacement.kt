package com.prismglass.launcher.apps

/** Match a retired launcher activity to its sole replacement in the same Android profile. */
internal fun replacementAppKeys(saved: Set<String>, installed: Set<String>): Map<String, String> {
    val missing = saved - installed
    if (missing.isEmpty()) return emptyMap()
    fun groupByApp(keys: Set<String>) = keys.mapNotNull { key -> profilePackage(key)?.let { it to key } }
        .groupBy({ it.first }, { it.second })
    val byPackage = groupByApp(installed)
    return buildMap {
        for ((identity, candidates) in groupByApp(missing)) {
            val key = candidates.singleOrNull() ?: continue
            val replacement = byPackage[identity]?.singleOrNull() ?: continue
            put(key, replacement)
        }
    }
}

private fun profilePackage(key: String): String? {
    val colon = key.indexOf(':')
    val slash = key.indexOf('/', colon + 1)
    if (colon <= 0 || slash <= colon + 1 || slash == key.lastIndex) return null
    if (key.substring(0, colon).toIntOrNull() == null) return null
    return key.substring(0, slash)
}
