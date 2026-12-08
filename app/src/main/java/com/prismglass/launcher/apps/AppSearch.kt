package com.prismglass.launcher.apps

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

object AppSearch {
    private val accents = Regex("\\p{M}+")
    private val spaces = Regex("\\s+")
    fun normalize(text: String): String = Normalizer.normalize(text.trim(), Normalizer.Form.NFD)
        .replace(accents, "")
        .lowercase(Locale.ROOT).replace('ł', 'l')

    fun matches(label: String, packageName: String, query: String): Boolean = matcher(query)(label, packageName)

    internal fun matcher(query: String): (String, String) -> Boolean {
        val words = normalize(query).split(spaces).filter(String::isNotEmpty)
        if (words.isEmpty()) return { _, _ -> true }
        return { label, packageName ->
            val haystack = normalize("$label $packageName")
            words.all(haystack::contains)
        }
    }

    fun sort(apps: List<LauncherApp>): List<LauncherApp> = alphabetical(apps, Locale.getDefault(), LauncherApp::label, LauncherApp::key)

    internal fun <T> alphabetical(items: List<T>, locale: Locale, title: (T) -> String, key: (T) -> String): List<T> {
        val collator = Collator.getInstance(locale)
        return items.sortedWith { a, b ->
            collator.compare(title(a), title(b)).takeIf { it != 0 } ?: key(a).compareTo(key(b))
        }
    }
}
