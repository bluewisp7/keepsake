package app.keepsake.gallery.data.encrypted

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Locking cuts off everything that was open, and only real items can be opened. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class EncryptedFolderSessionTest {

    @get:Rule val folder = TemporaryFolder()

    private val key = SecretKeySpec(ByteArray(32) { 5 }, "AES")
    private val content = ByteArray(200_000) { it.toByte() }
    private val session = EncryptedFolderSession()
    private val id = EncryptedFileFormat.newId()

    @Before fun writeItem() = write(id.toHexId(), id, EncryptedFileKind.MEDIA)

    private fun write(name: String, id: ByteArray, kind: EncryptedFileKind) =
        File(folder.root, name + EncryptedFolder.MEDIA_SUFFIX).outputStream().use {
            EncryptedFileFormat.encrypt(ByteArrayInputStream(content), content.size.toLong(), it, key, kind, id)
        }

    @Test fun `opens an item only while unlocked`() {
        assertThrows(EncryptedFolderLockedException::class.java) { session.openMedia(id.toHexId()) }
        session.open(folder.root, key)
        assertTrue(session.isOpen.value)
        assertArrayEquals(content, session.openMedia(id.toHexId()).use { it.readAll() })
    }

    @Test fun `lock stops a reader that is in use`() {
        session.open(folder.root, key)
        val reader = session.openMedia(id.toHexId())
        reader.read(0, ByteArray(10), 0, 10)
        session.lock()
        assertFalse(session.isOpen.value)
        assertThrows(IOException::class.java) { reader.read(0, ByteArray(10), 0, 10) }
        assertThrows(EncryptedFolderLockedException::class.java) { session.openMedia(id.toHexId()) }
    }

    @Test fun `an id that is not one of ours never reaches the disk`() {
        session.open(folder.root, key)
        for (bad in listOf("", "../secret", "a/b", id.toHexId().uppercase(), id.toHexId() + "0")) {
            assertThrows(EncryptedFileException.NotEncrypted::class.java) { session.openMedia(bad) }
        }
    }

    @Test fun `a file under another item's name or of another kind is refused`() {
        val other = EncryptedFileFormat.newId().toHexId()
        write(other, id, EncryptedFileKind.MEDIA)
        val thumbnailAsMedia = EncryptedFileFormat.newId()
        write(thumbnailAsMedia.toHexId(), thumbnailAsMedia, EncryptedFileKind.THUMBNAIL)
        session.open(folder.root, key)
        assertThrows(EncryptedFileException::class.java) { session.openMedia(other) }
        assertThrows(EncryptedFileException::class.java) { session.openMedia(thumbnailAsMedia.toHexId()) }
    }
}
