package com.prismglass.launcher.settings

import com.prismglass.launcher.icons.decodeIconChoices
import com.prismglass.launcher.icons.encodeIconChoice

internal fun LauncherPreferences.savedAppKeys(): Set<String> = buildSet {
    addAll(hiddenApps)
    addAll(shelf.apps)
    addAll(haLaunchApps)
    drawerCategories.values.forEach(::addAll)
    gestures.values.forEach { if (it.appKey.isNotEmpty()) add(it.appKey) }
    addAll(decodeIconChoices(iconOverrides).keys)
}

internal fun LauncherPreferences.relinkAppKeys(replacements: Map<String, String>): LauncherPreferences {
    fun replacement(key: String) = replacements[key] ?: key
    fun Set<String>.relinked() = mapTo(linkedSetOf(), ::replacement)
    val choices = decodeIconChoices(iconOverrides)
    val icons = choices.filterKeys { it !in replacements }.toMutableMap()
    for ((key, choice) in choices) {
        val newKey = replacements[key] ?: continue
        if (newKey !in icons) icons[newKey] = choice
    }
    return copy(
        hiddenApps = hiddenApps.relinked(),
        shelf = shelf.copy(apps = shelf.apps.map(::replacement).distinct()),
        haLaunchApps = haLaunchApps.relinked(),
        drawerCategories = drawerCategories.mapValues { (_, keys) -> keys.relinked() },
        gestures = gestures.mapValues { (_, binding) -> binding.copy(appKey = replacement(binding.appKey)) },
        iconOverrides = icons.mapTo(linkedSetOf()) { (key, choice) -> encodeIconChoice(key, choice) },
    )
}
