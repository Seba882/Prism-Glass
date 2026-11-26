package com.prismglass.launcher.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import com.prismglass.launcher.ai.AiException
import com.prismglass.launcher.ai.AiProtocol
import com.prismglass.launcher.ai.GeminiClassifier
import com.prismglass.launcher.ai.SecretStore
import com.prismglass.launcher.ha.HaConnection
import com.prismglass.launcher.ha.HaSettings
import com.prismglass.launcher.ha.HaUrls

enum class AssistantBackend { GEMINI, HOME_ASSISTANT }
data class AssistantSettings(
    val backend: AssistantBackend = AssistantBackend.GEMINI,
    val speak: Boolean = false,
    /** Optional Home Assistant conversation agent, e.g. "conversation.google_generative_ai". */
    val haAgentId: String = "",
)
data class ChatMessage(val fromUser: Boolean, val text: String, val error: Boolean = false)

/** Gemini chat: the conversation is sent with each request (stateless API), capped to recent turns. */
object GeminiChat {
    const val MAX_TURNS = 20
    private const val SYSTEM = "Jesteś asystentem w launcherze Androida Prism Glass. Odpowiadaj po polsku, krótko i konkretnie, " +
        "zwykłym tekstem bez formatowania Markdown, bo odpowiedź może być czytana na głos."

    fun body(history: List<ChatMessage>): JSONObject {
        val contents = JSONArray()
        history.filterNot { it.error }.takeLast(MAX_TURNS).forEach { message ->
            contents.put(JSONObject().put("role", if (message.fromUser) "user" else "model")
                .put("parts", JSONArray().put(JSONObject().put("text", message.text.take(4000)))))
        }
        return JSONObject().put("contents", contents)
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM))))
            .put("generationConfig", JSONObject().put("temperature", .7).put("maxOutputTokens", 800))
    }
}

/** Home Assistant Assist: POST /api/conversation/process with a long-lived access token. */
object HaConversation {
    /** Same address rules as the HA panel: https for remote, http only for private LAN hosts. */
    fun url(settings: HaSettings): URL? {
        val remote = settings.connection == HaConnection.REMOTE
        val base = HaUrls.endpoint(if (remote) settings.remoteUrl else settings.localUrl, remote) ?: return null
        return URL(base.toASCIIString().trimEnd('/') + "/api/conversation/process")
    }
    fun body(text: String, conversationId: String?, agentId: String): JSONObject = JSONObject()
        .put("text", text.take(2000)).put("language", "pl")
        .apply { if (!conversationId.isNullOrBlank()) put("conversation_id", conversationId) }
        .apply { if (agentId.matches(Regex("[a-z0-9_]+\\.[a-z0-9_]+"))) put("agent_id", agentId) }

    /** Returns spoken reply and conversation id. */
    fun parse(body: String): Pair<String, String?> {
        val root = JSONObject(body)
        val speech = root.getJSONObject("response").optJSONObject("speech")?.optJSONObject("plain")?.optString("speech").orEmpty()
        return speech to root.optString("conversation_id").takeIf { it.isNotBlank() }
    }
}

class AssistantClient(private val secrets: SecretStore) {
    private var haConversationId: String? = null
    fun reset() { haConversationId = null }

    suspend fun reply(history: List<ChatMessage>, settings: AssistantSettings, ha: HaSettings,
        endpoint: String, model: String): String = when (settings.backend) {
        AssistantBackend.GEMINI -> {
            val key = secrets.apiKey()?.takeIf { it.isNotBlank() } ?: throw AiException(AiException.Reason.NO_KEY)
            val url = URL(GeminiClassifier.requestUrl(endpoint, model).toString())
            val response = GeminiClassifier.request(url, mapOf("x-goog-api-key" to key), GeminiChat.body(history).toString())
            runCatching { AiProtocol.responseText(response) }.getOrElse { throw AiException(AiException.Reason.RESPONSE) }.trim()
        }
        AssistantBackend.HOME_ASSISTANT -> {
            val token = secrets.get(SecretStore.HA_TOKEN)?.takeIf { it.isNotBlank() } ?: throw AiException(AiException.Reason.NO_KEY)
            val url = HaConversation.url(ha) ?: throw AiException(AiException.Reason.INSECURE_URL)
            val text = history.last { it.fromUser }.text
            val response = GeminiClassifier.request(url, mapOf("Authorization" to "Bearer $token"),
                HaConversation.body(text, haConversationId, settings.haAgentId).toString())
            val (speech, id) = runCatching { HaConversation.parse(response) }.getOrElse { throw AiException(AiException.Reason.RESPONSE) }
            haConversationId = id
            speech
        }
    }
}
