package app.keepsake.gallery.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The PIN envelope: round trip, wrong PIN, tampering, truncation and plain pass-through. */
class TagBackupCryptoTest {

    // the minimum keeps these fast; the real count is measured in its own test below
    private val fast = TagBackupCrypto.MIN_ITERATIONS
    private val plain = """{"kind":"keepsake-tag-backup"}""".toByteArray()

    private fun encrypt(pin: String = "1234") = TagBackupCrypto.encrypt(plain, pin.toCharArray(), fast)

    private inline fun <reified T : Throwable> assertThrows(block: () -> Unit) {
        try {
            block()
            fail("expected ${T::class.simpleName}")
        } catch (e: Throwable) {
            if (e !is T) throw e
        }
    }

    @Test fun `round trip gives back the same bytes`() {
        val envelope = encrypt()
        assertTrue(TagBackupCrypto.isEncrypted(envelope))
        assertArrayEquals(plain, TagBackupCrypto.decrypt(envelope, "1234".toCharArray()))
    }

    @Test fun `the same input encrypts differently each time (random salt and nonce)`() {
        assertFalse(encrypt().contentEquals(encrypt()))
    }

    @Test fun `a long PIN works`() {
        val pin = "1234567890".repeat(8)
        assertArrayEquals(plain, TagBackupCrypto.decrypt(encrypt(pin), pin.toCharArray()))
    }

    @Test fun `a wrong PIN is WrongPin`() {
        assertThrows<TagBackupException.WrongPin> { TagBackupCrypto.decrypt(encrypt(), "1235".toCharArray()) }
    }

    @Test fun `one changed byte anywhere is WrongPin or a rejected header`() {
        val envelope = encrypt()
        for (index in envelope.indices) {
            val tampered = envelope.copyOf().also { it[index] = (it[index].toInt() xor 0x01).toByte() }
            try {
                TagBackupCrypto.decrypt(tampered, "1234".toCharArray())
                fail("byte $index changed but the file still opened")
            } catch (_: TagBackupException) {
            }
        }
    }

    @Test fun `a truncated file never opens`() {
        val envelope = encrypt()
        for (length in listOf(0, 4, 8, 20, 40, 41, 56, envelope.size - 1)) {
            try {
                TagBackupCrypto.decrypt(envelope.copyOf(length), "1234".toCharArray())
                fail("truncated to $length but still opened")
            } catch (_: TagBackupException) {
            }
        }
    }

    @Test fun `a plain file is not taken for an envelope`() {
        assertFalse(TagBackupCrypto.isEncrypted(plain))
        assertFalse(TagBackupCrypto.isEncrypted(ByteArray(0)))
        assertThrows<TagBackupException.NotABackup> { TagBackupCrypto.decrypt(plain, "1234".toCharArray()) }
    }

    @Test fun `the iteration count is read from the header`() {
        val envelope = TagBackupCrypto.encrypt(plain, "1234".toCharArray(), fast + 1)
        assertArrayEquals(plain, TagBackupCrypto.decrypt(envelope, "1234".toCharArray()))
    }

    @Test fun `a header asking for absurd iterations is rejected before deriving`() {
        val envelope = encrypt()
        // iterations sit right after the 8-byte magic and the version byte
        envelope[9] = 0x7f
        assertThrows<TagBackupException.NotABackup> { TagBackupCrypto.decrypt(envelope, "1234".toCharArray()) }
    }

    @Test fun `an unknown envelope version is UnsupportedVersion`() {
        val envelope = encrypt().also { it[8] = 9 }
        assertThrows<TagBackupException.UnsupportedVersion> { TagBackupCrypto.decrypt(envelope, "1234".toCharArray()) }
    }

    @Test fun `derived keys are 256-bit and depend on PIN and salt`() {
        val salt = ByteArray(16) { it.toByte() }
        val key = TagBackupCrypto.deriveKey("1234".toCharArray(), salt, fast)
        assertEquals(32, key.size)
        assertNotEquals(key.toList(), TagBackupCrypto.deriveKey("1235".toCharArray(), salt, fast).toList())
        assertNotEquals(key.toList(), TagBackupCrypto.deriveKey("1234".toCharArray(), salt.reversedArray(), fast).toList())
    }

    @Test fun `deriving with the default count takes a noticeable but short time`() {
        val salt = ByteArray(16)
        TagBackupCrypto.deriveKey("1234".toCharArray(), salt, fast) // warm up the JIT
        val started = System.nanoTime()
        TagBackupCrypto.deriveKey("1234".toCharArray(), salt, TagBackupCrypto.DEFAULT_ITERATIONS)
        val millis = (System.nanoTime() - started) / 1_000_000
        println("PBKDF2-HMAC-SHA256 x ${TagBackupCrypto.DEFAULT_ITERATIONS} on this JVM: $millis ms")
        assertTrue("took $millis ms", millis < 30_000)
    }
}
