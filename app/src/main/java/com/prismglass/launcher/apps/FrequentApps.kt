package com.prismglass.launcher.apps

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.math.pow

/** Launch history lives in its own store: it is device-local and never part of the JSON backup. */
val Context.appUsageDataStore by preferencesDataStore(name = "app_usage")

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
        return updated.entries.sortedByDescending { decayed(it.value, now) }.take(MAX_ENTRIES).associate { it.key to it.value }
    }

    /**
     * Pinned apps come first, then the most used ones. [available] is the set of currently installed
     * launchable app keys; [excluded] covers user exclusions, hidden apps and apps already in the dock.
     */
    fun top(usage: Map<String, AppUsage>, now: Long, count: Int, available: Set<String>,
        pinned: Set<String> = emptySet(), excluded: Set<String> = emptySet()): List<String> {
        val order = compareByDescending<String> { usage[it]?.let { u -> decayed(u, now) } ?: 0.0 }
            .thenByDescending { usage[it]?.lastLaunch ?: 0L }.thenBy { it }
        val allowed = { key: String -> key in available && key !in excluded }
        val pinnedKeys = pinned.filter(allowed).sortedWith(order)
        val ranked = usage.keys.filter { allowed(it) && it !in pinned }.sortedWith(order)
        return (pinnedKeys + ranked).take(count.coerceAtLeast(0))
    }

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

class AppUsageRepository(private val store: DataStore<Preferences>) {
    private val key = stringSetPreferencesKey("launches")
    val data: Flow<Map<String, AppUsage>> = store.data.map { FrequentApps.decode(it[key] ?: emptySet()) }
    suspend fun record(appKey: String, now: Long = System.currentTimeMillis()) {
        store.edit { it[key] = FrequentApps.encode(FrequentApps.record(FrequentApps.decode(it[key] ?: emptySet()), appKey, now)) }
    }
    suspend fun clear() { store.edit { it.remove(key) } }
}
