package app.keepsake.gallery.data.encrypted

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import java.util.Arrays
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A key that a cipher can only use once the user's fingerprint was accepted for that very cipher.
 * Functions fail with a GeneralSecurityException or a ProviderException.
 */
internal interface FingerprintKey {
    /** Whether the phone has a strong biometric that is set up. */
    fun isSupported(): Boolean

    /** For a new key, which replaces an earlier one. */
    fun createEncryptCipher(): Cipher

    /** Null when the key is gone for good, such as after a fingerprint was added. */
    fun createDecryptCipher(iv: ByteArray): Cipher?

    fun destroy()
}

/**
 * Project: Keepsake
 * File: FingerprintUnlock
 *
 * The optional shortcut into the encrypted folders: their master key, encrypted by a key in the
 * Android Keystore that asks for a strong biometric every single time. Off until turned on.
 *
 * There is no way around it with the phone's PIN, and adding a fingerprint destroys the key, so
 * someone who knows that PIN and adds their own finger still needs the password. Then this turns
 * itself off quietly, and the password always works.
 *
 * Use: get a cipher, show the prompt for it ([FingerprintPrompt]), hand the accepted cipher back.
 * Never log a key, or whether this is on.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Singleton
class FingerprintUnlock internal constructor(
    private val preferences: () -> SharedPreferences,
    private val fingerprintKey: FingerprintKey,
    private val session: EncryptedFolderSession,
    private val access: EncryptedFolderAccess,
    private val io: CoroutineDispatcher
) {
    @Inject constructor(
        @ApplicationContext context: Context,
        session: EncryptedFolderSession,
        access: EncryptedFolderAccess
    ) : this(
        { context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE) },
        KeystoreFingerprintKey(context),
        session,
        access,
        Dispatchers.IO
    )

    private class Stored(val keyId: String, val iv: ByteArray, val sealed: ByteArray)

    suspend fun isSupported(): Boolean = withContext(io) { fingerprintKey.isSupported() }

    /** Whether the current folders can be opened this way. Another scan folder's are not. */
    suspend fun isOn(): Boolean = withContext(io) {
        val stored = load() ?: return@withContext false
        val currentKeyId = access.currentKeyId()
        currentKeyId == null || currentKeyId == stored.keyId
    }

    /** The cipher to show the prompt for, or null when this phone can't do it now. Only while open. */
    suspend fun beginTurningOn(): Cipher? = withContext(io) {
        if (!session.isOpen.value) return@withContext null
        keystore { fingerprintKey.createEncryptCipher() }
    }

    /** [accepted] is the cipher the prompt gave back. False leaves it off. */
    suspend fun finishTurningOn(accepted: Cipher): Boolean = withContext(io) {
        val isStored = keystore { seal(accepted) } == true
        if (!isStored) turnOff()
        isStored
    }

    private fun seal(cipher: Cipher): Boolean = try {
        session.withKey { _, masterKey ->
            val keyId = EncryptedKeyFile.keyIdOf(masterKey)
            val plain = masterKey.encoded
            try {
                cipher.updateAAD(keyId.toByteArray(Charsets.US_ASCII))
                save(Stored(keyId, cipher.iv, cipher.doFinal(plain)))
            } finally {
                Arrays.fill(plain, 0)
            }
        }
    } catch (_: EncryptedFolderLockedException) {
        false
    }

    /** The cipher to show the prompt for, or null when only the password will do. */
    suspend fun beginUnlock(): Cipher? = withContext(io) {
        val stored = load() ?: return@withContext null
        try {
            fingerprintKey.createDecryptCipher(stored.iv) ?: null.also { turnOff() }
        } catch (_: GeneralSecurityException) {
            // the Keystore may only be busy, so the option stays on
            null
        } catch (_: ProviderException) {
            null
        }
    }

    /** [accepted] is the cipher the prompt gave back. */
    suspend fun finishUnlock(accepted: Cipher): EncryptedFolderResult = withContext(io) {
        val masterKey = unseal(accepted) ?: return@withContext EncryptedFolderResult.Failed
        access.unlockWithMasterKey(masterKey)
    }

    private fun unseal(cipher: Cipher): SecretKey? {
        val stored = load() ?: return null
        return keystore {
            var plain: ByteArray? = null
            try {
                cipher.updateAAD(stored.keyId.toByteArray(Charsets.US_ASCII))
                plain = cipher.doFinal(stored.sealed)
                SecretKeySpec(plain, "AES")
            } catch (_: AEADBadTagException) {
                turnOff()
                null
            } finally {
                plain?.let { Arrays.fill(it, 0) }
            }
        }
    }

    /** Forgets the wrapped key and destroys the key around it. */
    fun turnOff() {
        preferences().edit(commit = true) { clear() }
        keystore { fingerprintKey.destroy() }
    }

    private fun save(stored: Stored): Boolean = preferences().edit()
        .putString(KEY_ID, stored.keyId)
        .putString(KEY_IV, Base64.encodeToString(stored.iv, Base64.NO_WRAP))
        .putString(KEY_SEALED, Base64.encodeToString(stored.sealed, Base64.NO_WRAP))
        .commit()

    private fun load(): Stored? {
        val prefs = preferences()
        val keyId = prefs.getString(KEY_ID, null) ?: return null
        val iv = prefs.getString(KEY_IV, null) ?: return null
        val sealed = prefs.getString(KEY_SEALED, null) ?: return null
        return try {
            Stored(keyId, Base64.decode(iv, Base64.NO_WRAP), Base64.decode(sealed, Base64.NO_WRAP))
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    // the Keystore reports trouble in both ways; either means the password has to do
    private inline fun <T> keystore(block: () -> T): T? = try {
        block()
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: ProviderException) {
        null
    }

    private companion object {
        const val PREFERENCES_NAME = "encrypted_folder_fingerprint"
        const val KEY_ID = "key_id"
        const val KEY_IV = "iv"
        const val KEY_SEALED = "sealed"
    }
}

/** [FingerprintKey] in the Android Keystore, in its separate security chip where the phone has one. */
internal class KeystoreFingerprintKey(private val context: Context) : FingerprintKey {

    override fun isSupported(): Boolean = BiometricManager.from(context)
        .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    override fun createEncryptCipher(): Cipher {
        val key = try {
            createKey(isStrongBoxBacked = true)
        } catch (_: ProviderException) {
            // no such chip, or it can't take this key
            createKey(isStrongBoxBacked = false)
        }
        return Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    override fun createDecryptCipher(iv: ByteArray): Cipher? {
        val key = try {
            keyStore().getKey(ALIAS, null) ?: return null
        } catch (_: UnrecoverableKeyException) {
            return null
        }
        return try {
            Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv)) }
        } catch (_: KeyPermanentlyInvalidatedException) {
            null
        }
    }

    override fun destroy() {
        val keyStore = keyStore()
        if (keyStore.containsAlias(ALIAS)) keyStore.deleteEntry(ALIAS)
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private fun createKey(isStrongBoxBacked: Boolean): SecretKey {
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            // 0 seconds: every use needs its own fingerprint. The phone's PIN is not accepted
            .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            .setInvalidatedByBiometricEnrollment(true)
            .setIsStrongBoxBacked(isStrongBoxBacked)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "keepsake_encrypted_folders"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
    }
}
