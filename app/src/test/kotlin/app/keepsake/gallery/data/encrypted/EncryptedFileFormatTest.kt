package app.keepsake.gallery.data.encrypted

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The encrypted container: round trips, random access, and every kind of damage being refused. */
class EncryptedFileFormatTest {

    @get:Rule val folder = TemporaryFolder()

    private val chunk = 1024
    private val key = keyOf(1)
    private val id = ByteArray(EncryptedFileFormat.ID_BYTES) { it.toByte() }

    private fun keyOf(seed: Int): SecretKey = SecretKeySpec(Random(seed).nextBytes(32), "AES")
    private fun content(size: Int) = Random(size).nextBytes(size)

    private fun encrypt(plain: ByteArray, size: Long = plain.size.toLong()): ByteArray =
        ByteArrayOutputStream().also {
            EncryptedFileFormat.encrypt(ByteArrayInputStream(plain), size, it, key, EncryptedFileKind.MEDIA, id, chunk)
        }.toByteArray()

    private fun fileOf(bytes: ByteArray): File = folder.newFile().apply { writeBytes(bytes) }

    private fun decrypt(bytes: ByteArray, with: SecretKey = key): ByteArray =
        EncryptedFileReader(fileOf(bytes), with).use { it.readAll() }

    private fun assertRefused(bytes: ByteArray) {
        try {
            decrypt(bytes)
        } catch (_: EncryptedFileException) {
            return
        }
        fail("a damaged file opened")
    }

    @Test fun `every size around a chunk edge comes back unchanged`() {
        for (size in listOf(0, 1, chunk - 1, chunk, chunk + 1, 3 * chunk, 3 * chunk + 7)) {
            val sealed = encrypt(content(size))
            assertEquals(EncryptedFileFormat.encryptedSize(size.toLong(), chunk), sealed.size.toLong())
            assertArrayEquals("size $size", content(size), decrypt(sealed))
        }
    }

    @Test fun `reads from any position match the original`() {
        val plain = content(10 * chunk + 123)
        EncryptedFileReader(fileOf(encrypt(plain)), key).use { reader ->
            val random = Random(7)
            repeat(500) {
                val at = random.nextInt(plain.size)
                val target = ByteArray(random.nextInt(1, 3 * chunk))
                val count = reader.read(at.toLong(), target, 0, target.size)
                assertArrayEquals(plain.copyOfRange(at, at + count), target.copyOf(count))
            }
            assertEquals(-1, reader.read(plain.size.toLong(), ByteArray(1), 0, 1))
            assertArrayEquals(plain.copyOfRange(1500, plain.size), reader.stream(1500).readBytes())
        }
    }

    @Test fun `header tells kind, id and size`() {
        EncryptedFileReader(fileOf(encrypt(content(5))), key).use {
            assertEquals(EncryptedFileKind.MEDIA, it.kind)
            assertArrayEquals(id, it.id)
            assertEquals(5L, it.size)
        }
    }

    @Test fun `the same content encrypts differently each time`() {
        assertFalse(encrypt(content(100)).contentEquals(encrypt(content(100))))
    }

    @Test fun `the plain content is not in the file`() {
        val plain = ByteArray(chunk) { 'A'.code.toByte() }
        assertFalse(String(encrypt(plain), Charsets.ISO_8859_1).contains("AAAAAAAA"))
    }

    @Test fun `another key is refused`() {
        assertThrows(EncryptedFileException.WrongKeyOrDamaged::class.java) { decrypt(encrypt(content(10)), keyOf(2)) }
    }

    @Test fun `one changed bit anywhere is refused`() {
        val sealed = encrypt(content(2 * chunk + 5))
        for (index in sealed.indices) {
            assertRefused(sealed.copyOf().also { it[index] = (it[index].toInt() xor 1).toByte() })
        }
    }

    @Test fun `a cut or extended file is refused, also at a chunk edge`() {
        val sealed = encrypt(content(3 * chunk))
        val sealedChunk = chunk + EncryptedFileFormat.TAG_BYTES
        for (cut in listOf(1, sealedChunk, 2 * sealedChunk, 3 * sealedChunk, sealed.size - 3, sealed.size)) {
            assertRefused(sealed.copyOf(sealed.size - cut))
        }
        assertRefused(sealed + ByteArray(1))
        assertRefused(sealed + sealed.copyOfRange(sealed.size - sealedChunk, sealed.size))
    }

    @Test fun `swapped chunks are refused`() {
        val sealed = encrypt(content(2 * chunk))
        val head = EncryptedFileFormat.HEADER_BYTES
        val middle = head + chunk + EncryptedFileFormat.TAG_BYTES
        assertRefused(
            sealed.copyOf(head) + sealed.copyOfRange(middle, sealed.size) + sealed.copyOfRange(head, middle)
        )
    }

    @Test fun `a chunk from another file is refused`() {
        val first = encrypt(content(chunk))
        val second = encrypt(content(chunk))
        val head = EncryptedFileFormat.HEADER_BYTES
        assertRefused(first.copyOf(head) + second.copyOfRange(head, second.size))
    }

    @Test fun `an input that is shorter or longer than announced fails`() {
        assertThrows(IOException::class.java) { encrypt(content(10), size = 11) }
        assertThrows(IOException::class.java) { encrypt(content(10), size = 9) }
    }

    @Test fun `a plain file is recognised as not encrypted`() {
        assertThrows(EncryptedFileException.NotEncrypted::class.java) { decrypt(content(5000)) }
        assertThrows(EncryptedFileException.NotEncrypted::class.java) { decrypt(ByteArray(0)) }
    }

    @Test fun `a closed reader hands out nothing`() {
        val reader = EncryptedFileReader(fileOf(encrypt(content(10))), key)
        reader.close()
        assertThrows(IOException::class.java) { reader.read(0, ByteArray(1), 0, 1) }
    }
}
