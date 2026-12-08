package com.prismglass.launcher.ha

import com.prismglass.launcher.ai.GeminiClassifier
import org.json.JSONObject
import java.net.URL

internal object HaAppLaunchEvent {
    fun url(settings: HaSettings, ssid: String?): URL? {
        if (!settings.enabled) return null
        val base = HaUrls.base(settings, ssid)?.toASCIIString()?.trimEnd('/') ?: return null
        return URL("$base/api/events/prism_glass_app_launched")
    }

    suspend fun send(url: URL, token: String, packageName: String) {
        val body = JSONObject().put("package_name", packageName).toString()
        GeminiClassifier.request(url, mapOf("Authorization" to "Bearer $token"), body)
    }
}
