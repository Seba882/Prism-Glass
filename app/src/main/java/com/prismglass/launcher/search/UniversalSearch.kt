package com.prismglass.launcher.search

import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import com.prismglass.launcher.apps.AppSearch
import com.prismglass.launcher.ha.HaConnection
import com.prismglass.launcher.ha.HaSettings
import com.prismglass.launcher.ha.HaUrls

/** Calculator for the search field: + − × ÷ ^ %, parentheses, decimal comma or dot. */
object Calculator {
    private val looksLikeMath = Regex("^[0-9\\s.,+\\-*/xX×÷^%()]+$")

    fun evaluate(input: String): Double? {
        val text = input.trim()
        if (text.length > 120 || !looksLikeMath.matches(text) || text.none { it in "+-*/xX×÷^%" } || text.none(Char::isDigit)) return null
        return runCatching { Parser(text.replace(',', '.').replace('×', '*').replace('x', '*').replace('X', '*').replace('÷', '/')).parse() }
            .getOrNull()?.takeIf { it.isFinite() }
    }

    fun format(value: Double): String =
        DecimalFormat("#,##0.##########", DecimalFormatSymbols(Locale.forLanguageTag("pl-PL"))).format(value)

    private class Parser(private val s: String) {
        private var i = 0
        fun parse(): Double { val v = expr(); skip(); require(i == s.length); return v }
        private fun skip() { while (i < s.length && s[i] == ' ') i++ }
        private fun eat(c: Char): Boolean { skip(); return if (i < s.length && s[i] == c) { i++; true } else false }
        private fun expr(): Double { var v = term(); while (true) v = when { eat('+') -> v + term(); eat('-') -> v - term(); else -> return v } }
        private fun term(): Double { var v = power(); while (true) v = when { eat('*') -> v * power(); eat('/') -> v / power(); eat('%') -> v % power(); else -> return v } }
        private fun power(): Double { val b = unary(); return if (eat('^')) Math.pow(b, power()) else b }
        private fun unary(): Double = if (eat('-')) -unary() else if (eat('+')) unary() else atom()
        private fun atom(): Double {
            if (eat('(')) { val v = expr(); require(eat(')')); return v }
            skip(); val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            require(i > start); return s.substring(start, i).toDouble()
        }
    }
}

/** Android settings screens reachable from search (public Settings actions only). */
data class SettingsShortcut(val label: String, val action: String, val keywords: String = "")

object SettingsShortcuts {
    val all = listOf(
        SettingsShortcut("Wi-Fi", "android.settings.WIFI_SETTINGS", "wifi sieć internet"),
        SettingsShortcut("Bluetooth", "android.settings.BLUETOOTH_SETTINGS", "bt słuchawki"),
        SettingsShortcut("Bateria", "android.intent.action.POWER_USAGE_SUMMARY", "akumulator energia"),
        SettingsShortcut("Wyświetlacz", "android.settings.DISPLAY_SETTINGS", "ekran jasność"),
        SettingsShortcut("Dźwięk", "android.settings.SOUND_SETTINGS", "głośność dzwonek"),
        SettingsShortcut("Aplikacje", "android.settings.APPLICATION_SETTINGS", "programy"),
        SettingsShortcut("Aplikacje domyślne", "android.settings.MANAGE_DEFAULT_APPS_SETTINGS", "launcher ekran główny"),
        SettingsShortcut("Lokalizacja", "android.settings.LOCATION_SOURCE_SETTINGS", "gps"),
        SettingsShortcut("Tryb samolotowy", "android.settings.AIRPLANE_MODE_SETTINGS", "samolot"),
        SettingsShortcut("Sieci komórkowe", "android.settings.DATA_ROAMING_SETTINGS", "dane mobilne roaming"),
        SettingsShortcut("NFC", "android.settings.NFC_SETTINGS", "płatności zbliżeniowe"),
        SettingsShortcut("VPN", "android.settings.VPN_SETTINGS"),
        SettingsShortcut("Data i godzina", "android.settings.DATE_SETTINGS", "czas zegar"),
        SettingsShortcut("Język i klawiatura", "android.settings.LOCALE_SETTINGS", "język"),
        SettingsShortcut("Pamięć", "android.settings.INTERNAL_STORAGE_SETTINGS", "miejsce dysk"),
        SettingsShortcut("Bezpieczeństwo", "android.settings.SECURITY_SETTINGS", "blokada ekranu"),
        SettingsShortcut("Konta", "android.settings.SYNC_SETTINGS", "synchronizacja"),
        SettingsShortcut("Ułatwienia dostępu", "android.settings.ACCESSIBILITY_SETTINGS", "dostępność"),
        SettingsShortcut("Opcje programisty", "android.settings.APPLICATION_DEVELOPMENT_SETTINGS", "debugowanie adb deweloper"),
        SettingsShortcut("Ustawienia", "android.settings.SETTINGS", "system"),
    )
    fun matching(query: String): List<SettingsShortcut> =
        if (query.isBlank()) emptyList() else all.filter { AppSearch.matches(it.label + " " + it.keywords, "", query) }.take(4)
}

/** Home Assistant entities: GET /api/states, toggle via /api/services/{domain}/{service}. */
data class HaEntity(val id: String, val name: String, val state: String) {
    val domain: String get() = id.substringBefore('.')
    val toggleable: Boolean get() = domain in TOGGLEABLE
    /** Service used on tap: scenes/scripts are run, the rest toggled. */
    val service: String get() = if (domain == "scene" || domain == "script") "turn_on" else "toggle"
    companion object { val TOGGLEABLE = setOf("light", "switch", "fan", "input_boolean", "cover", "scene", "script", "automation") }
}

object HaEntities {
    fun baseUrl(settings: HaSettings): String? {
        val remote = settings.connection == HaConnection.REMOTE
        return HaUrls.endpoint(if (remote) settings.remoteUrl else settings.localUrl, remote)?.toASCIIString()?.trimEnd('/')
    }
    fun statesUrl(settings: HaSettings): URL? = baseUrl(settings)?.let { URL("$it/api/states") }
    fun serviceUrl(settings: HaSettings, entity: HaEntity): URL? {
        if (!entity.toggleable || !entity.id.matches(Regex("[a-z0-9_]+\\.[a-z0-9_]+"))) return null
        return baseUrl(settings)?.let { URL("$it/api/services/${entity.domain}/${entity.service}") }
    }
    fun serviceBody(entity: HaEntity): String = JSONObject().put("entity_id", entity.id).toString()

    fun parse(body: String): List<HaEntity> {
        val array = JSONArray(body)
        return (0 until minOf(array.length(), 5000)).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("entity_id").takeIf { it.contains('.') } ?: return@mapNotNull null
            val name = item.optJSONObject("attributes")?.optString("friendly_name").orEmpty().ifBlank { id }
            HaEntity(id, name.take(80), item.optString("state").take(40))
        }
    }
    fun matching(entities: List<HaEntity>, query: String): List<HaEntity> =
        if (query.isBlank()) emptyList() else entities.filter { AppSearch.matches(it.name, it.id, query) }
            .sortedWith(compareByDescending<HaEntity> { it.toggleable }.thenBy { it.name }).take(6)
}
