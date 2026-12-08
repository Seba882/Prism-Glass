package com.prismglass.launcher.ai

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer

/** What we may send to an AI provider: app label, package and Android category. No personal data. */
data class AppDescriptor(val key: String, val label: String, val packageName: String, val category: Int = CATEGORY_UNDEFINED)

/** A user folder with the apps it already contains (labels and packages only). */
data class FolderDescriptor(val id: String, val title: String, val apps: List<AppDescriptor>)

enum class ClassificationSource { AI, OFFLINE }
data class Classification(val folderId: String, val confidence: Double, val source: ClassificationSource)

interface AppClassifier {
    /** Returns a folder proposal per app key; apps without a sensible folder are absent. */
    suspend fun classify(apps: List<AppDescriptor>, folders: List<FolderDescriptor>): Map<String, Classification>
}

class AiException(val reason: Reason, message: String? = null) : Exception(message ?: reason.name) {
    enum class Reason { NO_KEY, INSECURE_URL, KEY_REJECTED, QUOTA, NETWORK, RESPONSE }
}

fun AiException.Reason.messageRes(): Int = when (this) {
    AiException.Reason.NO_KEY -> com.prismglass.launcher.R.string.ai_error_no_key
    AiException.Reason.INSECURE_URL -> com.prismglass.launcher.R.string.ai_error_url
    AiException.Reason.KEY_REJECTED -> com.prismglass.launcher.R.string.ai_error_key
    AiException.Reason.QUOTA -> com.prismglass.launcher.R.string.ai_error_quota
    AiException.Reason.NETWORK -> com.prismglass.launcher.R.string.ai_error_network
    AiException.Reason.RESPONSE -> com.prismglass.launcher.R.string.ai_error_response
}

// Mirrors android.content.pm.ApplicationInfo.CATEGORY_* so the logic stays unit-testable.
const val CATEGORY_UNDEFINED = -1
const val CATEGORY_GAME = 0
const val CATEGORY_AUDIO = 1
const val CATEGORY_VIDEO = 2
const val CATEGORY_IMAGE = 3
const val CATEGORY_SOCIAL = 4
const val CATEGORY_NEWS = 5
const val CATEGORY_MAPS = 6
const val CATEGORY_PRODUCTIVITY = 7
const val CATEGORY_ACCESSIBILITY = 8

object FolderNames {
    /** Lowercase, without Polish diacritics and punctuation, for tolerant matching. */
    fun normalize(value: String): String = Normalizer.normalize(value.lowercase().replace('ł', 'l'), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), " ").trim()

    fun resolve(name: String, folders: List<FolderDescriptor>): FolderDescriptor? {
        val wanted = normalize(name)
        if (wanted.isEmpty()) return null
        return folders.firstOrNull { normalize(it.title) == wanted }
    }
}

/** Works without network: same vendor as apps already in a folder, then Android category keywords. */
class OfflineClassifier : AppClassifier {
    override suspend fun classify(apps: List<AppDescriptor>, folders: List<FolderDescriptor>) =
        apps.mapNotNull { app -> (byVendor(app, folders) ?: byCategory(app, folders))?.let { app.key to it } }.toMap()

    /**
     * A folder named after the vendor ("Microsoft" for com.microsoft.*) is a confident match.
     * Merely sharing a vendor with apps in a themed folder is only a suggestion: big vendors
     * like Google spread over many themes, so "Komunikacja" with Gmail must not swallow Maps.
     */
    fun byVendor(app: AppDescriptor, folders: List<FolderDescriptor>): Classification? {
        val vendor = vendor(app.packageName) ?: return null
        val brand = vendor.substringAfter('.')
        if (brand.length >= 3) folders.firstOrNull { folder -> FolderNames.normalize(folder.title).split(' ').any { it == brand } }
            ?.let { return Classification(it.id, .95, ClassificationSource.OFFLINE) }
        val counts = folders.associateWith { folder -> folder.apps.count { vendor(it.packageName) == vendor } }.filterValues { it > 0 }
        if (counts.isEmpty()) return null
        val (best, count) = counts.maxBy { it.value }
        val share = count.toDouble() / counts.values.sum()
        return Classification(best.id, share * if (count >= 2) .65 else .5, ClassificationSource.OFFLINE)
    }

    fun byCategory(app: AppDescriptor, folders: List<FolderDescriptor>): Classification? {
        val keywords = CATEGORY_KEYWORDS[app.category] ?: return null
        val folder = folders.firstOrNull { folder -> FolderNames.normalize(folder.title).split(' ').any { it in keywords } }
            ?: return null
        return Classification(folder.id, .6, ClassificationSource.OFFLINE)
    }

    companion object {
        /** "com.microsoft.teams" -> "com.microsoft". Single-segment or empty packages have no vendor. */
        fun vendor(packageName: String): String? = packageName.split('.').takeIf { it.size >= 3 }?.take(2)?.joinToString(".")

        private val CATEGORY_KEYWORDS: Map<Int, Set<String>> = mapOf(
            CATEGORY_GAME to setOf("gry", "gra", "games", "game"),
            CATEGORY_AUDIO to setOf("odtwarzacze", "muzyka", "audio", "media", "multimedia", "podcasty"),
            CATEGORY_VIDEO to setOf("odtwarzacze", "wideo", "video", "filmy", "media", "multimedia"),
            CATEGORY_IMAGE to setOf("zdjecia", "foto", "grafika", "media"),
            CATEGORY_SOCIAL to setOf("komunikatory", "komunikacja", "social", "spolecznosci"),
            CATEGORY_NEWS to setOf("portale", "wiadomosci", "news", "informacje"),
            CATEGORY_MAPS to setOf("nawigacja", "mapy", "podroze", "maps"),
            CATEGORY_PRODUCTIVITY to setOf("narzedzia", "dokumenty", "biuro", "praca", "produktywnosc"),
            CATEGORY_ACCESSIBILITY to setOf("narzedzia"),
        )
    }
}

/** Prompt and response handling for the AI provider, kept pure for tests. */
object AiProtocol {
    const val AUTO_ASSIGN_CONFIDENCE = .8
    const val MAX_APPS_PER_REQUEST = 30
    private const val MAX_EXAMPLES = 8

    fun prompt(apps: List<AppDescriptor>, folders: List<FolderDescriptor>): String = buildString {
        appendLine("Jesteś asystentem launchera Androida. Przypisz każdą NOWĄ aplikację do jednego z ISTNIEJĄCYCH folderów użytkownika.")
        appendLine("Zasady: używaj wyłącznie nazw folderów z listy, nie twórz nowych. Jeśli żaden folder nie pasuje, zwróć pusty folder \"\".")
        appendLine("Folder nazwany jak producent aplikacji (np. Microsoft, Google) ma pierwszeństwo przed folderem tematycznym.")
        appendLine("Folderów typu „Różne/Inne” używaj tylko, gdy nic innego nie pasuje, z niską pewnością.")
        appendLine("confidence to liczba 0–1: 0.9+ tylko gdy dopasowanie jest oczywiste.")
        appendLine()
        appendLine("Foldery (nazwa: przykładowe aplikacje):")
        folders.forEach { folder ->
            append("- ").append(clean(folder.title))
            val examples = folder.apps.take(MAX_EXAMPLES).joinToString(", ") { clean(it.label) }
            if (examples.isNotEmpty()) append(": ").append(examples)
            appendLine()
        }
        appendLine()
        appendLine("Nowe aplikacje (nazwa | pakiet | kategoria Androida):")
        apps.forEach { appendLine("- ${clean(it.label)} | ${clean(it.packageName)} | ${categoryName(it.category)}") }
    }

    fun requestBody(apps: List<AppDescriptor>, folders: List<FolderDescriptor>): JSONObject {
        val item = JSONObject().put("type", "OBJECT")
            .put("properties", JSONObject()
                .put("package", JSONObject().put("type", "STRING"))
                .put("folder", JSONObject().put("type", "STRING"))
                .put("confidence", JSONObject().put("type", "NUMBER")))
            .put("required", JSONArray(listOf("package", "folder", "confidence")))
        return JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", prompt(apps, folders))))))
            .put("generationConfig", JSONObject().put("temperature", 0)
                .put("responseMimeType", "application/json")
                .put("responseSchema", JSONObject().put("type", "ARRAY").put("items", item)))
    }

    /** Extracts candidates[0].content.parts[*].text from a Gemini generateContent response. */
    fun responseText(body: String): String {
        val parts = JSONObject(body).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
        return (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }
    }

    /** Validates the model output: unknown apps/folders are dropped, confidence is clamped. */
    fun parse(text: String, apps: List<AppDescriptor>, folders: List<FolderDescriptor>): Map<String, Classification> {
        val json = text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val array = runCatching { JSONArray(json) }.getOrElse { throw AiException(AiException.Reason.RESPONSE) }
        val byPackage = apps.associateBy { it.packageName }
        val result = mutableMapOf<String, Classification>()
        for (i in 0 until array.length()) {
            val entry = array.optJSONObject(i) ?: continue
            val app = byPackage[entry.optString("package")] ?: continue
            val folder = FolderNames.resolve(entry.optString("folder"), folders) ?: continue
            val confidence = entry.optDouble("confidence", 0.0).takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
            if (confidence > 0) result[app.key] = Classification(folder.id, confidence, ClassificationSource.AI)
        }
        return result
    }

    /** Labels are chosen by app authors: strip control characters/markup and cap length before prompting. */
    fun clean(value: String): String = value.replace(Regex("[\\p{Cntrl}|`\"\\[\\]{}<>]"), " ").replace(Regex("\\s+"), " ").trim().take(60)

    private fun categoryName(category: Int) = when (category) {
        CATEGORY_GAME -> "gra"; CATEGORY_AUDIO -> "audio"; CATEGORY_VIDEO -> "wideo"; CATEGORY_IMAGE -> "zdjęcia"
        CATEGORY_SOCIAL -> "społecznościowa"; CATEGORY_NEWS -> "wiadomości"; CATEGORY_MAPS -> "mapy"
        CATEGORY_PRODUCTIVITY -> "produktywność"; CATEGORY_ACCESSIBILITY -> "ułatwienia dostępu"; else -> "brak"
    }
}
