package com.example.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val VAULT_TAG = "SecureCredentialVault"
private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
private const val KEY_ALIAS = "roohu_ai_os_vault_key_v1"
private const val PREFS_NAME = "roohu_secure_vault"
private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val GCM_IV_LENGTH = 12
private const val GCM_TAG_BITS = 128

/**
 * Android Keystore-backed encrypted storage for user-supplied BYOK provider API keys.
 * Secrets are never stored in Room, backups, or log output.
 */
class SecureCredentialVault(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            KEYSTORE_PROVIDER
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

    fun saveCredential(credentialRef: String, secret: String): Boolean {
        val trimmed = secret.trim()
        if (credentialRef.isBlank() || trimmed.isBlank()) return false
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + ciphertext.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
            val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
            prefs.edit()
                .putString(credentialRef, encoded)
                .putString("${credentialRef}_hint", maskSecret(trimmed))
                .apply()
            true
        } catch (e: Exception) {
            Log.e(VAULT_TAG, "Failed to encrypt credential for ref=$credentialRef", e)
            false
        }
    }

    fun readCredential(credentialRef: String): String? {
        if (credentialRef.isBlank()) return null
        val encoded = prefs.getString(credentialRef, null) ?: return null
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= GCM_IV_LENGTH) return null
            val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
            val ciphertext = combined.copyOfRange(GCM_IV_LENGTH, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateKey(),
                GCMParameterSpec(GCM_TAG_BITS, iv)
            )
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.e(VAULT_TAG, "Failed to decrypt credential for ref=$credentialRef", e)
            null
        }
    }

    fun getMaskedHint(credentialRef: String): String? {
        if (credentialRef.isBlank()) return null
        return prefs.getString("${credentialRef}_hint", null)
    }

    fun hasCredential(credentialRef: String): Boolean {
        if (credentialRef.isBlank()) return false
        return prefs.contains(credentialRef)
    }

    fun removeCredential(credentialRef: String) {
        if (credentialRef.isBlank()) return
        prefs.edit()
            .remove(credentialRef)
            .remove("${credentialRef}_hint")
            .apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    companion object {
        fun maskSecret(secret: String): String {
            val clean = secret.trim()
            return if (clean.length <= 4) {
                "••••"
            } else {
                "••••${clean.takeLast(4)}"
            }
        }
    }
}
