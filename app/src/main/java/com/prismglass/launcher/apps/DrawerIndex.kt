package com.prismglass.launcher.apps

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.prismglass.launcher.settings.ShelfSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.text.Normalizer

/** A–Z fast-scroll index of the app drawer (Microsoft Launcher style). */
object DrawerIndex {
    /** First letter without diacritics ("Łódź" -> 'L'); digits and symbols go to '#'. */
    fun letter(label: String): Char {
        val first = label.trim().firstOrNull() ?: return '#'
        val base = Normalizer.normalize(first.toString().replace("ł", "l").replace("Ł", "L"), Normalizer.Form.NFD)
            .firstOrNull()?.uppercaseChar() ?: return '#'
        return if (base in 'A'..'Z') base else '#'
    }
    /** Letter -> position of its first app in the given (already sorted) list. */
    fun positions(labels: List<String>): List<Pair<Char, Int>> =
        labels.mapIndexed { index, label -> letter(label) to index }.distinctBy { it.first }
}

/** Launch history for the optional top row. Stored locally on the device. */
val Context.recentAppsDataStore by preferencesDataStore(name = "recent_apps")

object RecentApps {
    const val MAX = 10
    fun record(recent: List<String>, key: String): List<String> = (listOf(key) + (recent - key)).take(MAX)
}

class RecentAppsRepository(private val store: DataStore<Preferences>) {
    private val key = stringSetPreferencesKey("recent")
    private val usageKey = stringSetPreferencesKey("launches")
    val data: Flow<List<String>> = store.data.map { ShelfSettings.decode(it[key].orEmpty()) }
    val usage: Flow<Map<String, AppUsage>> = store.data.map { FrequentApps.decode(it[usageKey].orEmpty()) }
    suspend fun record(appKey: String, now: Long = System.currentTimeMillis()) {
        store.edit { prefs ->
            val recent = ShelfSettings.decode(prefs[key].orEmpty())
            val usage = FrequentApps.decode(prefs[usageKey].orEmpty())
            prefs[key] = ShelfSettings.encode(RecentApps.record(recent, appKey))
            prefs[usageKey] = FrequentApps.encode(FrequentApps.record(usage, appKey, now))
        }
    }

    suspend fun clear() {
        store.edit {
            it.remove(key)
            it.remove(usageKey)
        }
    }
}
