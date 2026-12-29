package app.keepsake.gallery.data.encrypted

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Project: Keepsake
 * File: EncryptedKeyFile
 *
 * The bytes of [EncryptedFolder.KEY_FILE_NAME]: the random master key that opens every encrypted
 * file, wrapped once by the password and once by the recovery key. Pure JCA, no Android.
 *
 * Layout (big-endian):
 *   magic        8 bytes  "KSENCKEY"
 *   version      1 byte   [VERSION]
 *   key id      16 bytes  start of HMAC-SHA256(master key, "keepsake master key id")
 *   two slots, the password's then the recovery key's, each:
 *     slot       1 byte   1 password, 2 recovery key
 *     iterations 4 bytes  PBKDF2 iteration count
 *     salt      16 bytes
 *     nonce     12 bytes
 *     sealed    48 bytes  the master key through AES-256-GCM, plus its 16-byte tag
 * A slot's associated data is everything before the first slot plus its own bytes before the nonce,
 * so one slot can be replaced without the secret of the other.
 *
 * A slot's key is PBKDF2-HMAC-SHA256 over the lowercase hex of the secret's UTF-8 bytes. The secret
 * is the password in Unicode form NFC, or the recovery key in capitals without separators.
 *
 * The caller owns every CharArray and clears it. Never log a password, a recovery key or a key.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
object EncryptedKeyFile {

    const val VERSION: Byte = 1
    const val MIN_PASSWORD_LENGTH = 8

    const val DEFAULT_ITERATIONS = 600_000

    // bounds on what a file may ask for: below is too weak to be ours, above would hang the unlock
    const val MIN_ITERATIONS = 100_000
    const val MAX_ITERATIONS = 10_000_000

    // a recovery key is too random to guess, so more rounds would only slow the setup down
    private const val RECOVERY_ITERATIONS = MIN_ITERATIONS

    private const val PASSWORD_SLOT: Byte = 1
    private const val RECOVERY_SLOT: Byte = 2

    private const val KEY_BYTES = 32
    private const val KEY_ID_BYTES = 16
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val TAG_BYTES = 16
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private val MAGIC = "KSENCKEY".toByteArray(Charsets.US_ASCII)
    private val KEY_ID_LABEL = "keepsake master key id".toByteArray(Charsets.US_ASCII)
    private val PREFIX_BYTES = MAGIC.size + 1 + KEY_ID_BYTES
    private const val SLOT_FIELDS_BYTES = 1 + 4 + SALT_BYTES
    private const val SLOT_BYTES = SLOT_FIELDS_BYTES + NONCE_BYTES + KEY_BYTES + TAG_BYTES
    private val FILE_BYTES = PREFIX_BYTES + 2 * SLOT_BYTES

    // every character below this one is already in form NFC
    private const val FIRST_COMBINING_CHARACTER = '\u0300'

    private val secureRandom = SecureRandom()

    /** A new key file. [recoveryKey] is in its display form and exists nowhere else. */
    class Created(val bytes: ByteArray, val masterKey: SecretKey, val recoveryKey: CharArray)

    /** A key file whose old recovery key no longer opens it. */
    class RecoveryKeyReplaced(val bytes: ByteArray, val recoveryKey: CharArray)

    /** Long enough, counted in characters as the user sees them: an emoji or an accented letter is one. */
    fun isValidPassword(password: CharArray): Boolean {
        val normalized = normalize(password)
        return Character.codePointCount(normalized, 0, normalized.length) >= MIN_PASSWORD_LENGTH
    }

    /** Makes a new master key. Slow on purpose, so never on the main thread. */
    fun create(password: CharArray, iterations: Int = DEFAULT_ITERATIONS): Created {
        requireUsable(password, iterations)
        val keyBytes = ByteArray(KEY_BYTES).also(secureRandom::nextBytes)
        val masterKey = try {
            SecretKeySpec(keyBytes, "AES")
        } finally {
            Arrays.fill(keyBytes, 0)
        }
        val prefix = ByteBuffer.allocate(PREFIX_BYTES).put(MAGIC).put(VERSION).put(keyId(masterKey)).array()
        val recoveryKey = RecoveryKeyText.generate(secureRandom)
        val passwordSlot = sealSlot(prefix, PASSWORD_SLOT, password, iterations, masterKey)
        val recoverySlot = sealRecoverySlot(prefix, recoveryKey, masterKey)
        return Created(prefix + passwordSlot + recoverySlot, masterKey, recoveryKey)
    }

    /**
     * @throws EncryptedKeyFileException.WrongKeyOrDamaged when the password is wrong or a byte
     *   that belongs to the password was changed
     */
    fun openWithPassword(bytes: ByteArray, password: CharArray): SecretKey {
        checkReadable(bytes)
        // some providers refuse an empty password with an exception of their own
        if (password.isEmpty()) throw EncryptedKeyFileException.WrongKeyOrDamaged()
        return openSlot(bytes, PASSWORD_SLOT, password)
    }

    /**
     * Case, spaces and dashes in [recoveryKey] don't matter.
     *
     * @throws EncryptedKeyFileException.MistypedRecoveryKey when it can't be any recovery key
     * @throws EncryptedKeyFileException.WrongKeyOrDamaged when it is one, but not this file's
     */
    fun openWithRecoveryKey(bytes: ByteArray, recoveryKey: CharArray): SecretKey {
        checkReadable(bytes)
        val secret = RecoveryKeyText.parse(recoveryKey) ?: throw EncryptedKeyFileException.MistypedRecoveryKey()
        try {
            return openSlot(bytes, RECOVERY_SLOT, secret)
        } finally {
            Arrays.fill(secret, '\u0000')
        }
    }

    /**
     * The key file with a new password; the recovery key stays the same.
     *
     * @throws EncryptedKeyFileException.WrongKeyOrDamaged when [masterKey] is not this file's
     */
    fun changePassword(
        bytes: ByteArray,
        masterKey: SecretKey,
        newPassword: CharArray,
        iterations: Int = DEFAULT_ITERATIONS
    ): ByteArray {
        requireUsable(newPassword, iterations)
        checkBelongsTo(bytes, masterKey)
        val slot = sealSlot(bytes.copyOf(PREFIX_BYTES), PASSWORD_SLOT, newPassword, iterations, masterKey)
        return bytes.copyOf().also { slot.copyInto(it, slotOffset(PASSWORD_SLOT)) }
    }

    /**
     * The key file with a new recovery key; the password stays the same.
     *
     * @throws EncryptedKeyFileException.WrongKeyOrDamaged when [masterKey] is not this file's
     */
    fun replaceRecoveryKey(bytes: ByteArray, masterKey: SecretKey): RecoveryKeyReplaced {
        checkBelongsTo(bytes, masterKey)
        val recoveryKey = RecoveryKeyText.generate(secureRandom)
        val slot = sealRecoverySlot(bytes.copyOf(PREFIX_BYTES), recoveryKey, masterKey)
        val replaced = bytes.copyOf().also { slot.copyInto(it, slotOffset(RECOVERY_SLOT)) }
        return RecoveryKeyReplaced(replaced, recoveryKey)
    }

    /** Which master key the file is for, as hex. Not a secret: it opens nothing. */
    fun keyIdOf(bytes: ByteArray): String {
        checkReadable(bytes)
        return bytes.copyOfRange(MAGIC.size + 1, PREFIX_BYTES).toHexId()
    }

    fun keyIdOf(masterKey: SecretKey): String = keyId(masterKey).toHexId()

    /**
     * [bytes] with every damaged part taken from [intact], an undamaged copy of the same key file;
     * null when the two are not for the same master key.
     *
     * A slot counts as damaged only when it can't be a newer one: writing a slot draws a new salt and
     * nonce, so two different slots that share either of them began as the same. A slot that shares
     * nothing holds another password, which an older copy must never undo.
     */
    fun repair(bytes: ByteArray, intact: ByteArray): ByteArray? {
        checkReadable(bytes)
        checkReadable(intact)
        val slots = listOf(PASSWORD_SLOT, RECOVERY_SLOT)
        val isSameKey = keyIdOf(bytes) == keyIdOf(intact) || slots.any { sharesSealing(bytes, intact, it) }
        if (!isSameKey) return null
        val repaired = bytes.copyOf()
        intact.copyInto(repaired, 0, 0, PREFIX_BYTES)
        for (slot in slots) {
            val offset = slotOffset(slot)
            if (!hasValidFields(bytes, slot) || sharesSealing(bytes, intact, slot)) {
                intact.copyInto(repaired, offset, offset, offset + SLOT_BYTES)
            }
        }
        return repaired
    }

    private fun hasValidFields(bytes: ByteArray, slot: Byte): Boolean {
        val offset = slotOffset(slot)
        return bytes[offset] == slot && ByteBuffer.wrap(bytes).getInt(offset + 1) in MIN_ITERATIONS..MAX_ITERATIONS
    }

    private fun sharesSealing(bytes: ByteArray, other: ByteArray, slot: Byte): Boolean {
        val salt = slotOffset(slot) + 1 + 4
        val nonce = salt + SALT_BYTES
        val sealed = nonce + NONCE_BYTES
        return listOf(salt to SALT_BYTES, nonce to NONCE_BYTES, sealed to KEY_BYTES + TAG_BYTES).any { (start, size) ->
            (start until start + size).all { bytes[it] == other[it] }
        }
    }

    private fun requireUsable(password: CharArray, iterations: Int) {
        require(isValidPassword(password)) { "The password is too short" }
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "Iterations out of range" }
    }

    private fun checkReadable(bytes: ByteArray) {
        if (bytes.size <= MAGIC.size || !MAGIC.indices.all { bytes[it] == MAGIC[it] }) {
            throw EncryptedKeyFileException.NotAKeyFile()
        }
        if (bytes[MAGIC.size] != VERSION) throw EncryptedKeyFileException.UnsupportedVersion()
        if (bytes.size != FILE_BYTES) throw EncryptedKeyFileException.NotAKeyFile()
    }

    // without this, a key file swapped for another one would end up with two different master keys
    private fun checkBelongsTo(bytes: ByteArray, masterKey: SecretKey) {
        checkReadable(bytes)
        val stored = bytes.copyOfRange(MAGIC.size + 1, PREFIX_BYTES)
        if (!MessageDigest.isEqual(stored, keyId(masterKey))) throw EncryptedKeyFileException.WrongKeyOrDamaged()
    }

    private fun keyId(masterKey: SecretKey): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(masterKey) }.doFinal(KEY_ID_LABEL).copyOf(KEY_ID_BYTES)

    private fun slotOffset(slot: Byte): Int = PREFIX_BYTES + (slot - PASSWORD_SLOT) * SLOT_BYTES

    private fun sealRecoverySlot(prefix: ByteArray, recoveryKey: CharArray, masterKey: SecretKey): ByteArray {
        val secret = checkNotNull(RecoveryKeyText.parse(recoveryKey))
        try {
            return sealSlot(prefix, RECOVERY_SLOT, secret, RECOVERY_ITERATIONS, masterKey)
        } finally {
            Arrays.fill(secret, '\u0000')
        }
    }

    private fun sealSlot(
        prefix: ByteArray,
        slot: Byte,
        secret: CharArray,
        iterations: Int,
        masterKey: SecretKey
    ): ByteArray {
        val salt = ByteArray(SALT_BYTES).also(secureRandom::nextBytes)
        val nonce = ByteArray(NONCE_BYTES).also(secureRandom::nextBytes)
        val fields = ByteBuffer.allocate(SLOT_FIELDS_BYTES).put(slot).putInt(iterations).put(salt).array()
        val slotKey = deriveKey(secret, salt, iterations)
        val masterBytes = masterKey.encoded
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(slotKey, "AES"), GCMParameterSpec(TAG_BYTES * 8, nonce))
            cipher.updateAAD(prefix)
            cipher.updateAAD(fields)
            return fields + nonce + cipher.doFinal(masterBytes)
        } finally {
            Arrays.fill(slotKey, 0)
            Arrays.fill(masterBytes, 0)
        }
    }

    private fun openSlot(bytes: ByteArray, slot: Byte, secret: CharArray): SecretKey {
        val offset = slotOffset(slot)
        val buffer = ByteBuffer.wrap(bytes)
        buffer.position(offset)
        val storedSlot = buffer.get()
        val iterations = buffer.int
        if (storedSlot != slot || iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
            throw EncryptedKeyFileException.WrongKeyOrDamaged()
        }
        val salt = ByteArray(SALT_BYTES).also { buffer.get(it) }
        val nonce = ByteArray(NONCE_BYTES).also { buffer.get(it) }

        val slotKey = deriveKey(secret, salt, iterations)
        var masterBytes: ByteArray? = null
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(slotKey, "AES"), GCMParameterSpec(TAG_BYTES * 8, nonce))
            cipher.updateAAD(bytes, 0, PREFIX_BYTES)
            cipher.updateAAD(bytes, offset, SLOT_FIELDS_BYTES)
            masterBytes = cipher.doFinal(bytes, buffer.position(), KEY_BYTES + TAG_BYTES)
            return SecretKeySpec(masterBytes, "AES")
        } catch (_: GeneralSecurityException) {
            throw EncryptedKeyFileException.WrongKeyOrDamaged()
        } finally {
            Arrays.fill(slotKey, 0)
            masterBytes?.let { Arrays.fill(it, 0) }
        }
    }

    /**
     * PBKDF2 over hex, not over the characters themselves: how a provider turns a non-ASCII
     * character into bytes is its own choice, and some keep only the low 8 bits.
     */
    internal fun deriveKey(secret: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val hex = hexOfUtf8(normalize(secret))
        val spec = PBEKeySpec(hex, salt, iterations, KEY_BYTES * 8)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            Arrays.fill(hex, '\u0000')
        }
    }

    // Normalizer only gives a String, which can't be cleared, so it is used only where it matters
    private fun normalize(text: CharArray): CharSequence {
        val chars = CharBuffer.wrap(text)
        if (text.all { it < FIRST_COMBINING_CHARACTER }) return chars
        return Normalizer.normalize(chars, Normalizer.Form.NFC)
    }

    private fun hexOfUtf8(text: CharSequence): CharArray {
        // a char never needs more than 3 bytes, so the encoder leaves no smaller copy behind
        val utf8 = ByteBuffer.allocate(text.length * 3)
        Charsets.UTF_8.newEncoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .encode(CharBuffer.wrap(text), utf8, true)
        utf8.flip()
        val hex = CharArray(utf8.remaining() * 2)
        for (index in 0 until utf8.remaining()) {
            val byte = utf8.get(index).toInt() and 0xFF
            hex[2 * index] = Character.forDigit(byte shr 4, 16)
            hex[2 * index + 1] = Character.forDigit(byte and 0xF, 16)
        }
        Arrays.fill(utf8.array(), 0)
        return hex
    }
}

/**
 * The recovery key as people see it: 7 groups of 5 characters from 31 that don't look alike (no 0,
 * O, 1, I, L). 33 are random, 163 bits in all; the last 2 are a checksum.
 *
 * 31 is prime, so with both sums taken modulo 31 one wrong character, or two neighbours swapped,
 * is always noticed. Any other mistake slips through once in 961 times and then just fails to open.
 */
internal object RecoveryKeyText {

    const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    const val RANDOM_CHARACTERS = 33
    const val CHARACTERS = RANDOM_CHARACTERS + 2
    private const val GROUP_SIZE = 5

    fun generate(random: SecureRandom): CharArray {
        val values = IntArray(CHARACTERS)
        for (index in 0 until RANDOM_CHARACTERS) values[index] = random.nextInt(ALPHABET.length)
        values[RANDOM_CHARACTERS] = plainSum(values)
        values[RANDOM_CHARACTERS + 1] = weightedSum(values)
        val text = CharArray(CHARACTERS + CHARACTERS / GROUP_SIZE - 1) { '-' }
        values.forEachIndexed { index, value -> text[index + index / GROUP_SIZE] = ALPHABET[value] }
        Arrays.fill(values, 0)
        return text
    }

    /** The bare characters in capitals, or null when [text] can't be a recovery key. */
    fun parse(text: CharArray): CharArray? {
        val characters = CharArray(CHARACTERS)
        val values = IntArray(CHARACTERS)
        var count = 0
        var isValid = true
        for (typed in text) {
            if (isSeparator(typed)) continue
            val character = if (typed in 'a'..'z') typed - ('a' - 'A') else typed
            val value = ALPHABET.indexOf(character)
            if (value < 0 || count == CHARACTERS) {
                isValid = false
                break
            }
            characters[count] = character
            values[count++] = value
        }
        isValid = isValid && count == CHARACTERS &&
            values[RANDOM_CHARACTERS] == plainSum(values) &&
            values[RANDOM_CHARACTERS + 1] == weightedSum(values)
        Arrays.fill(values, 0)
        if (isValid) return characters
        Arrays.fill(characters, '\u0000')
        return null
    }

    // keyboards and note apps like to turn a hyphen into a longer dash
    private fun isSeparator(character: Char): Boolean =
        character.isWhitespace() || character.category == CharCategory.DASH_PUNCTUATION || character == '\u2212'

    private fun plainSum(values: IntArray): Int =
        (0 until RANDOM_CHARACTERS).sumOf { values[it] } % ALPHABET.length

    private fun weightedSum(values: IntArray): Int =
        (0 until RANDOM_CHARACTERS).sumOf { (it + 1) * values[it] } % ALPHABET.length
}

/** Fixed messages only: these can reach a log or the screen. */
sealed class EncryptedKeyFileException(message: String) : IOException(message) {
    class NotAKeyFile : EncryptedKeyFileException("Not a Keepsake key file")
    class UnsupportedVersion : EncryptedKeyFileException("Made by a newer version")

    /** The checksum is wrong, so there is a typo; nothing was tried on the file. */
    class MistypedRecoveryKey : EncryptedKeyFileException("Mistyped recovery key")

    /** GCM can't tell a wrong password or recovery key from changed bytes. */
    class WrongKeyOrDamaged : EncryptedKeyFileException("Wrong password or recovery key, or damaged key file")
}
