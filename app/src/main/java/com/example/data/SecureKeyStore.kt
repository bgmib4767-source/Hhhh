package com.example.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts and stores the user-supplied Gemini API key using Android Keystore AES-GCM.
 * Stored in jarvis_secure_prefs.xml, which is excluded from backup and device transfer.
 * Never logs the key and never validates keys by prefix or length.
 */
class SecureKeyStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun saveApiKey(rawKey: String): Boolean {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(trimmed.toByteArray(StandardCharsets.UTF_8))
            val encodedIv = Base64.encodeToString(iv, Base64.NO_WRAP)
            val encodedCt = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
            prefs.edit()
                .putString(PREF_KEY_BLOB, "$encodedIv:$encodedCt")
                .commit()
        } catch (_: Exception) {
            false
        }
    }

    fun getApiKey(): String? {
        val blob = prefs.getString(PREF_KEY_BLOB, null) ?: return null
        val sep = blob.indexOf(':')
        if (sep <= 0) return null
        return try {
            val iv = Base64.decode(blob.substring(0, sep), Base64.NO_WRAP)
            val ciphertext = Base64.decode(blob.substring(sep + 1), Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8).takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    fun hasApiKey(): Boolean = !prefs.getString(PREF_KEY_BLOB, null).isNullOrBlank()

    fun getMaskedPreview(): String {
        val key = getApiKey() ?: return ""
        return when {
            key.length <= 6 -> "••••••"
            key.length <= 12 -> "${key.take(3)}••••${key.takeLast(2)}"
            else -> "${key.take(4)}••••••••${key.takeLast(4)}"
        }
    }

    fun deleteApiKey(): Boolean {
        return prefs.edit().remove(PREF_KEY_BLOB).commit()
    }

    companion object {
        const val PREFS_NAME = "jarvis_secure_prefs"
        private const val PREF_KEY_BLOB = "gemini_api_key_gcm"
        private const val KEY_ALIAS = "jarvis_gemini_master_key_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
