package com.prismglass.launcher.apps

import kotlin.math.pow

data class AppUsage(val score: Double, val lastLaunch: Long)

/** Frequency ranking with exponential decay, so habits from months ago fade out. */
object FrequentApps {
    const val HALF_LIFE_MS = 7L * 24 * 60 * 60 * 1000
    const val MAX_ENTRIES = 150

    fun decayed(usage: AppUsage, now: Long): Double =
        usage.score * 0.5.pow((now - usage.lastLaunch).coerceAtLeast(0).toDouble() / HALF_LIFE_MS)

    fun record(usage: Map<String, AppUsage>, key: String, now: Long): Map<String, AppUsage> {
        val previous = usage[key]?.let { decayed(it, now) } ?: 0.0
        val updated = usage + (key to AppUsage(previous + 1.0, now))
        if (updated.size <= MAX_ENTRIES) return updated
        return ranked(updated.entries.asSequence(), now).take(MAX_ENTRIES).associate { it.key to it.value }
    }

    /** Rank only installed apps that are visible in the drawer. */
    fun top(usage: Map<String, AppUsage>, now: Long, count: Int, available: Set<String>,
        excluded: Set<String> = emptySet()): List<String> = ranked(
        usage.entries.asSequence().filter { it.key in available && it.key !in excluded }, now
    ).take(count.coerceAtLeast(0)).map { it.key }.toList()

    private fun ranked(entries: Sequence<Map.Entry<String, AppUsage>>, now: Long) = entries
        .map { it to decayed(it.value, now) }
        .sortedWith(compareByDescending<Pair<Map.Entry<String, AppUsage>, Double>> { it.second }
            .thenByDescending { it.first.value.lastLaunch }.thenBy { it.first.key })
        .map { it.first }

    fun encode(usage: Map<String, AppUsage>): Set<String> =
        usage.map { (key, value) -> "${value.score}|${value.lastLaunch}|$key" }.toSet()

    fun decode(raw: Set<String>): Map<String, AppUsage> = raw.mapNotNull { line ->
        val parts = line.split('|', limit = 3)
        if (parts.size != 3 || parts[2].isEmpty()) return@mapNotNull null
        val score = parts[0].toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 } ?: return@mapNotNull null
        val last = parts[1].toLongOrNull()?.takeIf { it >= 0 } ?: return@mapNotNull null
        parts[2] to AppUsage(score, last)
    }.toMap()
}
