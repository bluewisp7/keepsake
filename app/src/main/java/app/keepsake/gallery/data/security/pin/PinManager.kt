package app.keepsake.gallery.data.security.pin

/**
 * Project: Keepsake
 * File: PinManager
 *
 * Stores and verifies the app PIN. The PIN itself is never stored: only a random salt and a
 * PBKDF2-HMAC-SHA256 hash of it, kept in the private auth SharedPreferences. Never log a PIN.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import android.content.SharedPreferences
import android.util.Base64
import androidx.core.content.edit
import app.keepsake.gallery.di.AuthPreferences
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PinManager @Inject constructor(
    @AuthPreferences private val prefs: SharedPreferences
) {
    companion object {
        const val MIN_PIN_LENGTH = 4
        const val MAX_PIN_LENGTH = 32

        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val SALT_BYTES = 16
        private const val ITERATIONS = 120_000
        private const val KEY_BITS = 256
        private const val ALGORITHM = "PBKDF2WithHmacSHA256"

        /** A PIN is digits only, between [MIN_PIN_LENGTH] and [MAX_PIN_LENGTH] long. */
        fun isValidPin(pin: String): Boolean =
            pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it in '0'..'9' }
    }

    fun hasPin(): Boolean = prefs.contains(KEY_PIN_HASH) && prefs.contains(KEY_PIN_SALT)

    /** Replaces any existing PIN. Returns false (and stores nothing) if [pin] is not valid. */
    fun setPin(pin: String): Boolean {
        if (!isValidPin(pin)) return false
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val hash = hash(pin, salt)
        prefs.edit(commit = true) {
            putString(KEY_PIN_SALT, encode(salt))
            putString(KEY_PIN_HASH, encode(hash))
        }
        return true
    }

    fun verify(pin: String): Boolean {
        val storedHash = prefs.getString(KEY_PIN_HASH, null) ?: return false
        val storedSalt = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val candidate = hash(pin, decode(storedSalt))
        // constant-time comparison
        return MessageDigest.isEqual(candidate, decode(storedHash))
    }

    fun clear() {
        prefs.edit(commit = true) {
            remove(KEY_PIN_HASH)
            remove(KEY_PIN_SALT)
        }
    }

    private fun hash(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun decode(value: String): ByteArray = Base64.decode(value, Base64.NO_WRAP)
}
