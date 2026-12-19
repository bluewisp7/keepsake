package app.keepsake.gallery.data.backup

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Project: Keepsake
 * File: TagBackupCrypto
 *
 * The PIN envelope around a tag backup's JSON. Pure JCA (PBKDF2-HMAC-SHA256, AES-256-GCM),
 * no Android and no stored secret: everything needed to open the file except the PIN is in
 * its header, so a backup opens on a new phone.
 *
 * Layout (big-endian):
 *   magic        8 bytes  "KSTAGENC"
 *   version      1 byte   [ENVELOPE_VERSION]
 *   iterations   4 bytes  PBKDF2 iteration count
 *   salt        16 bytes
 *   nonce       12 bytes
 *   ciphertext   rest     AES-GCM output, ending in the 16-byte tag
 * The whole header is the GCM associated data, so changing any header byte fails the tag too.
 *
 * Never log a PIN, a key or a decrypted result.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
object TagBackupCrypto {

    const val ENVELOPE_VERSION: Byte = 1

    // OWASP's 2023 figure for PBKDF2-HMAC-SHA256; see TagBackupCryptoTest for the measured cost
    const val DEFAULT_ITERATIONS = 600_000

    // bounds on what a file may ask for: below is too weak to be ours, above would hang restore
    const val MIN_ITERATIONS = 100_000
    const val MAX_ITERATIONS = 10_000_000

    private val MAGIC = "KSTAGENC".toByteArray(Charsets.US_ASCII)
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private const val KEY_BITS = 256
    private val HEADER_BYTES = MAGIC.size + 1 + 4 + SALT_BYTES + NONCE_BYTES

    private val secureRandom = SecureRandom()

    /** True when [bytes] start with the envelope's magic, so they need a PIN to open. */
    fun isEncrypted(bytes: ByteArray): Boolean =
        bytes.size >= MAGIC.size && MAGIC.indices.all { bytes[it] == MAGIC[it] }

    /** Wraps [plain] in the envelope. The caller still owns [pin] and should clear it. */
    fun encrypt(
        plain: ByteArray,
        pin: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
        random: SecureRandom = secureRandom
    ): ByteArray {
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS)
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val header = ByteBuffer.allocate(HEADER_BYTES)
            .put(MAGIC).put(ENVELOPE_VERSION).putInt(iterations).put(salt).put(nonce)
            .array()
        val key = deriveKey(pin, salt, iterations)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(header)
            return header + cipher.doFinal(plain)
        } finally {
            Arrays.fill(key, 0)
        }
    }

    /**
     * Opens an envelope made by [encrypt].
     *
     * @throws TagBackupException.WrongPin when the PIN is wrong or any byte was changed (GCM
     *   can't tell the two apart, and saying which would only help a guesser)
     * @throws TagBackupException.NotABackup when the header is missing or truncated
     * @throws TagBackupException.UnsupportedVersion when a newer envelope version made it
     */
    fun decrypt(envelope: ByteArray, pin: CharArray): ByteArray {
        if (!isEncrypted(envelope) || envelope.size < HEADER_BYTES + TAG_BITS / 8) {
            throw TagBackupException.NotABackup()
        }
        val buffer = ByteBuffer.wrap(envelope)
        buffer.position(MAGIC.size)
        val version = buffer.get()
        if (version != ENVELOPE_VERSION) throw TagBackupException.UnsupportedVersion()
        val iterations = buffer.int
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) throw TagBackupException.NotABackup()
        val salt = ByteArray(SALT_BYTES).also { buffer.get(it) }
        val nonce = ByteArray(NONCE_BYTES).also { buffer.get(it) }

        val key = deriveKey(pin, salt, iterations)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(envelope, 0, HEADER_BYTES)
            return cipher.doFinal(envelope, HEADER_BYTES, envelope.size - HEADER_BYTES)
        } catch (_: AEADBadTagException) {
            throw TagBackupException.WrongPin()
        } catch (_: GeneralSecurityException) {
            throw TagBackupException.WrongPin()
        } finally {
            Arrays.fill(key, 0)
        }
    }

    /** PBKDF2-HMAC-SHA256 → 256-bit key. The spec's own copy of the PIN is cleared after use. */
    fun deriveKey(pin: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin, salt, iterations, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
