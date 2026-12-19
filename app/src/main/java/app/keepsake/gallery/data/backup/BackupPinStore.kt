package app.keepsake.gallery.data.backup

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** A PIN encrypted by [PinSealer]: the GCM nonce and the ciphertext with its tag. */
class SealedPin(val iv: ByteArray, val ciphertext: ByteArray)

/** Encrypts the remembered backup PIN with a device-bound key. Any failure throws. */
interface PinSealer {
    fun seal(plain: ByteArray): SealedPin
    fun open(sealed: SealedPin): ByteArray
    fun destroyKey()
}

/**
 * Project: Keepsake
 * File: BackupPinStore
 *
 * The optional "Remember this PIN on this device" of the backup dialog. Only used to pre-fill
 * that dialog; restore never reads it on its own, so the habit of knowing the PIN stays (after
 * an uninstall or on a new phone there is nothing here).
 *
 * The PIN is encrypted with an AES-GCM key in the Android Keystore that needs no user
 * authentication (no biometric, nothing from the auth flow), and the result is kept in
 * app-private SharedPreferences; allowBackup is false, so it never leaves the device.
 * When the key is gone or anything fails to decrypt, the stored PIN is forgotten silently.
 * Never log the PIN or whether one is stored. Call off the main thread: Keystore is slow.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Singleton
class BackupPinStore internal constructor(
    private val preferences: () -> SharedPreferences,
    private val sealer: PinSealer,
) {
    @Inject constructor(@ApplicationContext context: Context) : this(
        { context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE) },
        KeystorePinSealer()
    )

    /** The remembered PIN, or null. The caller clears the returned array. */
    @Synchronized
    fun load(): CharArray? {
        val prefs = preferences()
        val iv = prefs.getString(KEY_IV, null)
        val ciphertext = prefs.getString(KEY_CIPHERTEXT, null)
        if (iv == null || ciphertext == null) {
            if (iv != null || ciphertext != null) forget()
            return null
        }
        var plain: ByteArray? = null
        return try {
            plain = sealer.open(SealedPin(Base64.decode(iv, Base64.NO_WRAP), Base64.decode(ciphertext, Base64.NO_WRAP)))
            val pin = CharArray(plain.size) { plain[it].toInt().toChar() }
            if (pin.isEmpty() || !pin.all { it in '0'..'9' }) {
                Arrays.fill(pin, '\u0000')
                forget()
                null
            } else pin
        } catch (_: Exception) {
            // key invalidated, a restored device, damaged prefs: forget and show empty fields
            forget()
            null
        } finally {
            plain?.let { Arrays.fill(it, 0) }
        }
    }

    /** Remembers [pin] (digits). Returns false, with nothing stored, if it could not be kept. */
    @Synchronized
    fun remember(pin: CharArray): Boolean {
        val plain = ByteArray(pin.size) { pin[it].code.toByte() }
        return try {
            val sealed = sealer.seal(plain)
            val saved = preferences().edit()
                .putString(KEY_IV, Base64.encodeToString(sealed.iv, Base64.NO_WRAP))
                .putString(KEY_CIPHERTEXT, Base64.encodeToString(sealed.ciphertext, Base64.NO_WRAP))
                .commit()
            if (!saved) forget()
            saved
        } catch (_: Exception) {
            forget()
            false
        } finally {
            Arrays.fill(plain, 0)
        }
    }

    /** Deletes the stored PIN and its Keystore key. Never throws. */
    @Synchronized
    fun forget() {
        runCatching { preferences().edit(commit = true) { remove(KEY_IV).remove(KEY_CIPHERTEXT) } }
        runCatching { sealer.destroyKey() }
    }

    private companion object {
        const val PREFERENCES_NAME = "backup_pin"
        const val KEY_IV = "iv"
        const val KEY_CIPHERTEXT = "ciphertext"
    }
}

/** [PinSealer] backed by an AES-256-GCM key of its own in the Android Keystore. */
class KeystorePinSealer : PinSealer {

    override fun seal(plain: ByteArray): SealedPin {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, existingKey() ?: createKey())
        return SealedPin(cipher.iv, cipher.doFinal(plain))
    }

    override fun open(sealed: SealedPin): ByteArray {
        val key = existingKey() ?: throw IllegalStateException("no key")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed.iv))
        return cipher.doFinal(sealed.ciphertext)
    }

    override fun destroyKey() {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(ALIAS)) keyStore.deleteEntry(ALIAS)
    }

    private fun existingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        return (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }

    private fun createKey(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            // deliberately no user authentication: this must not involve the app lock
            .setUserAuthenticationRequired(false)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "keepsake_backup_pin"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
    }
}
