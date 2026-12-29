package app.keepsake.gallery.data.encrypted

import java.security.SecureRandom
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The key file: both ways in, replacing either of them, damage, and the recovery key's checksum. */
class EncryptedKeyFileTest {

    // the minimum keeps these fast
    private val fast = EncryptedKeyFile.MIN_ITERATIONS
    private val password = "correct horse"

    // where the parts lie, as the class comment documents them
    private val versionAt = 8
    private val prefixSize = 25
    private val slotSize = 81

    // both ends of every field; each try costs a key derivation, so not every byte
    private val prefixBytes = listOf(0, 7, 8, 9, 24)
    private val slotBytes = listOf(0, 1, 4, 5, 20, 21, 32, 33, 64, 65, 80)

    private fun create(password: String = this.password) = EncryptedKeyFile.create(password.toCharArray(), fast)
    private fun open(bytes: ByteArray, password: String = this.password) =
        EncryptedKeyFile.openWithPassword(bytes, password.toCharArray())

    private fun assertSameKey(expected: SecretKey, actual: SecretKey) =
        assertArrayEquals(expected.encoded, actual.encoded)

    private fun assertWrongKey(block: () -> Unit) {
        assertThrows(EncryptedKeyFileException.WrongKeyOrDamaged::class.java) { block() }
    }

    private fun flip(bytes: ByteArray, index: Int) =
        bytes.copyOf().also { it[index] = (it[index].toInt() xor 1).toByte() }

    @Test fun `the password and the recovery key open the same master key`() {
        val created = create()
        assertEquals(32, created.masterKey.encoded.size)
        assertEquals("AES", created.masterKey.algorithm)
        assertSameKey(created.masterKey, open(created.bytes))
        assertSameKey(created.masterKey, EncryptedKeyFile.openWithRecoveryKey(created.bytes, created.recoveryKey))
    }

    @Test fun `two key files share nothing but the magic and version`() {
        val first = create()
        val second = create()
        assertFalse(first.masterKey.encoded.contentEquals(second.masterKey.encoded))
        assertFalse(first.recoveryKey.contentEquals(second.recoveryKey))
        assertWrongKey { EncryptedKeyFile.openWithRecoveryKey(first.bytes, second.recoveryKey) }
    }

    @Test fun `a wrong or empty password is refused`() {
        val bytes = create().bytes
        assertWrongKey { open(bytes, "correct horsf") }
        assertWrongKey { open(bytes, "Correct horse") }
        assertWrongKey { open(bytes, "") }
    }

    @Test fun `passwords that differ only in a non-ASCII letter don't open each other`() {
        // the last pair has the same low 8 bits, which is all some providers look at
        for ((one, other) in listOf("heslo-\u017elt\u00e9" to "heslo-\u017elt\u00fd", "password\u0141" to "passwordA")) {
            val created = create(one)
            assertSameKey(created.masterKey, open(created.bytes, one))
            assertWrongKey { open(created.bytes, other) }
        }
    }

    @Test fun `a password opens whether its accents were typed as one character or two`() {
        val created = create("heslo-k\u00f4\u0148")
        assertSameKey(created.masterKey, open(created.bytes, "heslo-ko\u0302n\u030c"))
    }

    @Test fun `the derivation matches PBKDF2 computed by another implementation`() {
        // python: pbkdf2_hmac("sha256", NFC(password).encode().hex().encode(), bytes(range(16)), 1000)
        val vectors = mapOf(
            "correct horse" to "b4512369f892a067ee295c72059f28f4587a8c7f9d794a2163c14d89fbc5061e",
            "\u017elt\u00fd k\u00f4\u0148 \uD83D\uDC34" to
                "bb119a5ddaeb747101f77d84dd0a536b3270b5d5c4619ab79090ad528645cd7c"
        )
        val salt = ByteArray(16) { it.toByte() }
        for ((secret, expected) in vectors) {
            val key = EncryptedKeyFile.deriveKey(secret.toCharArray(), salt, 1000)
            assertEquals(expected, key.joinToString("") { "%02x".format(it) })
        }
    }

    @Test fun `the length rule counts characters as the user sees them`() {
        fun isValid(password: String) = EncryptedKeyFile.isValidPassword(password.toCharArray())
        assertFalse(isValid(""))
        assertFalse(isValid("1234567"))
        assertTrue(isValid("12345678"))
        assertFalse(isValid("\uD83D\uDC34".repeat(7)))
        assertTrue(isValid("\uD83D\uDC34".repeat(8)))
        assertFalse(isValid("o\u0302".repeat(7)))
        assertThrows(IllegalArgumentException::class.java) { create("1234567") }
    }

    @Test fun `the caller's password is left as it was`() {
        val typed = password.toCharArray()
        EncryptedKeyFile.openWithPassword(EncryptedKeyFile.create(typed, fast).bytes, typed)
        assertArrayEquals(password.toCharArray(), typed)
    }

    @Test fun `a new password replaces the old one and keeps the recovery key`() {
        val created = create()
        val changed =
            EncryptedKeyFile.changePassword(created.bytes, created.masterKey, "battery staple".toCharArray(), fast + 1)
        assertSameKey(created.masterKey, open(changed, "battery staple"))
        assertWrongKey { open(changed) }
        assertSameKey(created.masterKey, EncryptedKeyFile.openWithRecoveryKey(changed, created.recoveryKey))
        assertSameKey(created.masterKey, open(created.bytes))
    }

    @Test fun `a new recovery key replaces the old one and keeps the password`() {
        val created = create()
        val replaced = EncryptedKeyFile.replaceRecoveryKey(created.bytes, created.masterKey)
        assertSameKey(created.masterKey, EncryptedKeyFile.openWithRecoveryKey(replaced.bytes, replaced.recoveryKey))
        assertWrongKey { EncryptedKeyFile.openWithRecoveryKey(replaced.bytes, created.recoveryKey) }
        assertSameKey(created.masterKey, open(replaced.bytes))
    }

    @Test fun `a master key of another key file can't be put into this one`() {
        val bytes = create().bytes
        val foreign = SecretKeySpec(ByteArray(32) { 7 }, "AES")
        assertWrongKey { EncryptedKeyFile.changePassword(bytes, foreign, password.toCharArray(), fast) }
        assertWrongKey { EncryptedKeyFile.replaceRecoveryKey(bytes, foreign) }
    }

    @Test fun `a changed byte in the shared part or the password's slot stops the password`() {
        val bytes = create().bytes
        for (index in prefixBytes + slotBytes.map { prefixSize + it }) {
            assertThrows("byte $index", EncryptedKeyFileException::class.java) { open(flip(bytes, index)) }
        }
    }

    @Test fun `a changed byte in the shared part or the recovery slot stops the recovery key`() {
        val created = create()
        for (index in prefixBytes + slotBytes.map { prefixSize + slotSize + it }) {
            assertThrows("byte $index", EncryptedKeyFileException::class.java) {
                EncryptedKeyFile.openWithRecoveryKey(flip(created.bytes, index), created.recoveryKey)
            }
        }
    }

    @Test fun `damage to one slot leaves the other way in`() {
        val created = create()
        assertSameKey(created.masterKey, open(flip(created.bytes, created.bytes.lastIndex)))
        val damaged = flip(created.bytes, prefixSize + slotSize - 1)
        assertSameKey(created.masterKey, EncryptedKeyFile.openWithRecoveryKey(damaged, created.recoveryKey))
    }

    @Test fun `swapped slots and an absurd iteration count are refused`() {
        val bytes = create().bytes
        val second = prefixSize + slotSize
        val swapped = bytes.copyOf(prefixSize) + bytes.copyOfRange(second, bytes.size) +
            bytes.copyOfRange(prefixSize, second)
        assertWrongKey { open(swapped) }
        assertWrongKey { open(bytes.copyOf().also { it[prefixSize + 1] = 0x7F }) }
    }

    @Test fun `other files, cut files and newer versions are told apart`() {
        val bytes = create().bytes
        assertEquals(prefixSize + 2 * slotSize, bytes.size)
        for (other in listOf(ByteArray(0), ByteArray(bytes.size), bytes.copyOf(8), bytes.copyOf(bytes.size - 1), bytes + 0)) {
            assertThrows(EncryptedKeyFileException.NotAKeyFile::class.java) { open(other) }
        }
        val newer = bytes.copyOf(bytes.size + 40).also { it[versionAt] = 2 }
        assertThrows(EncryptedKeyFileException.UnsupportedVersion::class.java) { open(newer) }
        assertThrows(EncryptedKeyFileException.UnsupportedVersion::class.java) {
            EncryptedKeyFile.changePassword(newer, SecretKeySpec(ByteArray(32), "AES"), password.toCharArray(), fast)
        }
    }

    @Test fun `a recovery key may be typed in any case and with any separators`() {
        val created = create()
        val bare = String(created.recoveryKey).replace("-", "")
        val spellings = listOf(
            bare.lowercase(),
            " " + bare.chunked(4).joinToString(" ") + "\n",
            String(created.recoveryKey).replace('-', '\u2013')
        )
        for (typed in spellings) {
            assertSameKey(
                created.masterKey,
                EncryptedKeyFile.openWithRecoveryKey(created.bytes, typed.toCharArray())
            )
        }
    }

    @Test fun `a recovery key is seven groups of characters that don't look alike`() {
        repeat(200) {
            val text = String(RecoveryKeyText.generate(SecureRandom()))
            assertTrue(text.matches(Regex("([2-9A-HJKMNP-Z]{5}-){6}[2-9A-HJKMNP-Z]{5}")))
            assertNotNull(RecoveryKeyText.parse(text.toCharArray()))
        }
    }

    @Test fun `every single typo and every swap of neighbours is noticed`() {
        val valid = String(RecoveryKeyText.generate(SecureRandom())).replace("-", "")
        for (index in valid.indices) {
            for (other in RecoveryKeyText.ALPHABET + "01OIL!") {
                if (other == valid[index]) continue
                assertNull(RecoveryKeyText.parse(valid.toCharArray().also { it[index] = other }))
            }
            if (index == 0 || valid[index] == valid[index - 1]) continue
            val swapped = valid.toCharArray().also { it[index] = valid[index - 1]; it[index - 1] = valid[index] }
            assertNull(RecoveryKeyText.parse(swapped))
        }
    }

    @Test fun `a mistyped or incomplete recovery key is not reported as a wrong one`() {
        val created = create()
        val text = String(created.recoveryKey)
        for (typed in listOf("", text.dropLast(1), text + "A", text.replaceFirst(text[0], '0'))) {
            assertThrows(EncryptedKeyFileException.MistypedRecoveryKey::class.java) {
                EncryptedKeyFile.openWithRecoveryKey(created.bytes, typed.toCharArray())
            }
        }
    }

    @Test fun `a damaged file is mended from an intact copy, wherever the damage is`() {
        val intact = create().bytes
        val everyField = prefixBytes.filter { it > versionAt } +
            slotBytes.map { prefixSize + it } + slotBytes.map { prefixSize + slotSize + it }
        for (index in everyField) {
            assertArrayEquals("byte $index", intact, EncryptedKeyFile.repair(flip(intact, index), intact))
        }
        val zeroedSlot = intact.copyOf().also { it.fill(0, prefixSize, prefixSize + slotSize) }
        assertArrayEquals(intact, EncryptedKeyFile.repair(zeroedSlot, intact))
    }

    @Test fun `mending never brings back an older password`() {
        val created = create()
        val changed = EncryptedKeyFile.changePassword(created.bytes, created.masterKey, "a newer one".toCharArray(), fast)
        assertArrayEquals(changed, EncryptedKeyFile.repair(changed, created.bytes))

        // damage in the slot both share is still mended
        val damaged = flip(changed, prefixSize + slotSize + 70)
        assertArrayEquals(changed, EncryptedKeyFile.repair(damaged, created.bytes))
    }

    @Test fun `another vault's copy mends nothing`() {
        assertNull(EncryptedKeyFile.repair(create().bytes, create().bytes))
    }

    @Test fun `the key id is the same in the file and from the key`() {
        val created = create()
        assertEquals(EncryptedKeyFile.keyIdOf(created.bytes), EncryptedKeyFile.keyIdOf(created.masterKey))
    }
}
