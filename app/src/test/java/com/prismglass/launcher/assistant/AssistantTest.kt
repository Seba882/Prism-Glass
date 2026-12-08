package com.prismglass.launcher.assistant

import org.junit.Assert.*
import org.junit.Test
import com.prismglass.launcher.ha.HaConnection
import com.prismglass.launcher.ha.HaSettings
import com.prismglass.launcher.settings.*

/** All addresses and texts are synthetic test data. */
class AssistantTest {
    @Test fun geminiBodyMapsRolesSkipsErrorsAndCapsHistory() {
        val history = (1..30).map { ChatMessage(it % 2 == 1, "m$it") } + ChatMessage(false, "błąd", error = true)
        val contents = GeminiChat.body(history).getJSONArray("contents")
        assertEquals(GeminiChat.MAX_TURNS, contents.length())
        assertEquals("model", contents.getJSONObject(contents.length() - 1).getString("role"))
        assertEquals("m30", contents.getJSONObject(contents.length() - 1).getJSONArray("parts").getJSONObject(0).getString("text"))
    }
    @Test fun haUrlRequiresHttpsForRemoteAndPrivateHostForHttp() {
        assertEquals("http://192.168.1.10:8123/api/conversation/process",
            HaConversation.url(HaSettings(localUrl = "http://192.168.1.10:8123"))!!.toString())
        assertNull(HaConversation.url(HaSettings(localUrl = "http://example.com")))
        assertNull(HaConversation.url(HaSettings(remoteUrl = "http://example.com", connection = HaConnection.REMOTE)))
        assertNotNull(HaConversation.url(HaSettings(remoteUrl = "https://ha.example.com", connection = HaConnection.REMOTE)))
    }
    @Test fun haBodyAndResponse() {
        val body = HaConversation.body("włącz światło", "abc", "conversation.google_generative_ai")
        assertEquals("pl", body.getString("language"))
        assertEquals("abc", body.getString("conversation_id"))
        assertFalse(HaConversation.body("x", null, "bad agent!").has("agent_id"))
        val (speech, id) = HaConversation.parse("""{"response":{"speech":{"plain":{"speech":"Włączono światło"}}},"conversation_id":"c1"}""")
        assertEquals("Włączono światło", speech); assertEquals("c1", id)
    }
    @Test fun automaticHaUsesLocalAddressOnlyOnConfiguredWifi() {
        val auto = HaSettings(localUrl = "http://192.168.1.10:8123", remoteUrl = "https://ha.example.com",
            connection = HaConnection.AUTO, homeWifiNetworks = setOf("my-home"))
        assertEquals("http://192.168.1.10:8123/api/conversation/process", HaConversation.url(auto, "my-home").toString())
        assertEquals("https://ha.example.com/api/conversation/process", HaConversation.url(auto, "other").toString())
    }
    @Test fun settingsPersistAndDoubleTapOpensAssistantByDefault() {
        val value = AssistantSettings(AssistantBackend.HOME_ASSISTANT, true, "conversation.home")
        assertEquals(value, PreferencesRepository.decode(PreferencesRepository.snapshot(LauncherPreferences(assistant = value))).assistant)
        assertEquals(GestureAction.ASSISTANT, defaultGestures().getValue(DesktopGesture.DOUBLE_TAP).action)
    }
}
