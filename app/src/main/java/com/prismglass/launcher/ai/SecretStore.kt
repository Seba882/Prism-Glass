package com.prismglass.launcher.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the AI API key encrypted with a non-exportable Android Keystore AES-GCM key.
 * It lives outside launcher preferences, so it never reaches the JSON backup, and
 * data_extraction_rules exclude it from cloud backup and device transfer.
 */
class SecretStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ai_secrets", Context.MODE_PRIVATE)

    fun hasApiKey(): Boolean = has(GEMINI_KEY)
    fun apiKey(): String? = get(GEMINI_KEY)
    fun setApiKey(value: String) = set(GEMINI_KEY, value)
    fun clear() = clear(GEMINI_KEY)

    fun has(name: String): Boolean = prefs.contains(name)

    fun get(name: String): String? = prefs.getString(name, null)?.let { stored ->
        runCatching {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
            String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
        }.getOrNull()
    }

    fun set(name: String, value: String) {
        val trimmed = value.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= 512 && trimmed.none { it.isISOControl() })
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.iv + cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
        prefs.edit { putString(name, Base64.encodeToString(encrypted, Base64.NO_WRAP)) }
    }

    fun clear(name: String) {
        prefs.edit { remove(name) }
        if (prefs.all.isEmpty()) runCatching { KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(ALIAS) }
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
        }.generateKey()
    }

    companion object {
        const val GEMINI_KEY = "api_key"
        const val HA_TOKEN = "ha_token"
        private const val KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "prism_ai_api_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
    }
}
