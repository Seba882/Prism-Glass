package com.prismglass.launcher.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * Google Gemini generateContent client. The key travels only in the x-goog-api-key header
 * (never in the URL) and only over HTTPS. Nothing is logged.
 */
class GeminiClassifier(
    private val endpoint: String,
    private val model: String,
    private val apiKey: () -> String?,
) : AppClassifier {
    override suspend fun classify(apps: List<AppDescriptor>, folders: List<FolderDescriptor>): Map<String, Classification> {
        if (apps.isEmpty() || folders.isEmpty()) return emptyMap()
        val key = apiKey()?.takeIf { it.isNotBlank() } ?: throw AiException(AiException.Reason.NO_KEY)
        val url = requestUrl(endpoint, model)
        return apps.chunked(AiProtocol.MAX_APPS_PER_REQUEST).flatMap { chunk ->
            val body = post(url, key, AiProtocol.requestBody(chunk, folders).toString())
            val text = runCatching { AiProtocol.responseText(body) }.getOrElse { throw AiException(AiException.Reason.RESPONSE) }
            AiProtocol.parse(text, chunk, folders).entries
        }.associate { it.key to it.value }
    }

    /** Checks key and model without sending any app data (GET models/{model}). */
    suspend fun testConnection() {
        val key = apiKey()?.takeIf { it.isNotBlank() } ?: throw AiException(AiException.Reason.NO_KEY)
        val base = requestUrl(endpoint, model).toString().removeSuffix(":generateContent")
        request(URL(base), mapOf("x-goog-api-key" to key), null)
    }

    private suspend fun post(url: URL, key: String, body: String): String = request(url, mapOf("x-goog-api-key" to key), body)

    companion object Http {
        /** Small HTTPS/HTTP client: no redirects, bounded response, typed errors, nothing logged. */
        suspend fun request(url: URL, headers: Map<String, String>, body: String?): String = withContext(Dispatchers.IO) {
        val connection = (url.openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = if (body == null) "GET" else "POST"
            connection.connectTimeout = 15_000; connection.readTimeout = 30_000
            connection.instanceFollowRedirects = false
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            when {
                code == 400 || code == 401 || code == 403 || code == 404 -> throw AiException(AiException.Reason.KEY_REJECTED, "HTTP $code")
                code == 429 -> throw AiException(AiException.Reason.QUOTA)
                code !in 200..299 -> throw AiException(AiException.Reason.NETWORK, "HTTP $code")
            }
            connection.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    if (out.size() > MAX_RESPONSE_BYTES) throw AiException(AiException.Reason.RESPONSE)
                }
                out.toString(Charsets.UTF_8.name())
            }
        } catch (error: IOException) {
            throw AiException(AiException.Reason.NETWORK, error.javaClass.simpleName)
        } finally { connection.disconnect() }
        }

        const val DEFAULT_ENDPOINT = "https://generativelanguage.googleapis.com/v1beta"
        const val DEFAULT_MODEL = "gemini-flash-latest"
        private const val MAX_RESPONSE_BYTES = 256 * 1024

        /** Only https:// endpoints and plain model ids are accepted, so the key cannot leak over cleartext. */
        fun requestUrl(endpoint: String, model: String): URL {
            val base = runCatching { URI(endpoint.trim().trimEnd('/')) }.getOrNull()
            if (base == null || base.scheme != "https" || base.host.isNullOrBlank() || base.userInfo != null || base.query != null || base.fragment != null)
                throw AiException(AiException.Reason.INSECURE_URL)
            if (!model.matches(Regex("[A-Za-z0-9._-]{1,64}"))) throw AiException(AiException.Reason.INSECURE_URL)
            return URL("$base/models/$model:generateContent")
        }
    }
}
