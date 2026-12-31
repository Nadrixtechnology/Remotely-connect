package com.example.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest

class SecurePinStore(context: Context) {

    private val prefs: SharedPreferences = createEncryptedPrefs(context.applicationContext)

    private fun createEncryptedPrefs(appContext: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            // Recover cleanly if Keystore key was invalidated (e.g. backup restore across devices)
            appContext.deleteSharedPreferences(PREFS_NAME)
            try {
                val masterKey = MasterKey.Builder(appContext)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    appContext,
                    PREFS_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            } catch (_: Exception) {
                appContext.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
            }
        }
    }

    /**
     * Returns the configured unlock sequence normalized with trailing '=' (default "1357=").
     */
    fun getSecretSequence(): String {
        val stored = prefs.getString(KEY_SECRET_PIN, null)
        return if (stored.isNullOrBlank()) DEFAULT_SEQUENCE else normalize(stored)
    }

    /**
     * Saves a new PIN sequence in EncryptedSharedPreferences.
     * Accepts digits with or without trailing '='; stores normalized with trailing '='.
     */
    fun setSecretSequence(rawPin: String): Boolean {
        val digitsOnly = rawPin.trim().removeSuffix("=")
        if (digitsOnly.length !in 4..12 || !digitsOnly.all { it.isDigit() }) {
            return false
        }
        val normalized = "$digitsOnly="
        prefs.edit()
            .putString(KEY_SECRET_PIN, normalized)
            .putString(KEY_SECRET_HASH, sha256(normalized))
            .apply()
        return true
    }

    /**
     * Constant-time comparison against the stored unlock sequence.
     */
    fun matchesUnlockSequence(candidateSequence: String): Boolean {
        val target = getSecretSequence().toByteArray(Charsets.UTF_8)
        val candidate = normalize(candidateSequence).toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(target, candidate)
    }

    fun getPinDigitsOnly(): String = getSecretSequence().removeSuffix("=")

    private fun normalize(value: String): String {
        val trimmed = value.trim()
        return if (trimmed.endsWith("=")) trimmed else "$trimmed="
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val PREFS_NAME = "secure_pin_prefs"
        private const val FALLBACK_PREFS_NAME = "secure_pin_fallback"
        private const val KEY_SECRET_PIN = "secret_unlock_pin"
        private const val KEY_SECRET_HASH = "secret_unlock_hash"
        const val DEFAULT_SEQUENCE = "1357="
    }
}
