package app.keepsake.gallery.data.encrypted

import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Items on disk: stopped at every single change, damaged, out of space, and in the way of other files. */
class EncryptedFolderStoreTest {

    @get:Rule val temporary = TemporaryFolder()

    private val key = SecretKeySpec(ByteArray(32) { 9 }, "AES")
    private val content = Random(1).nextBytes(150_000)
    private val thumbnail = Random(2).nextBytes(9_000)
    private lateinit var folder: File
    private lateinit var plain: File
    private lateinit var source: File
    private var folderCount = 0

    @Before fun setUp() = startOver()

    private fun startOver() {
        val top = temporary.newFolder("run${folderCount++}")
        folder = File(top, EncryptedFolder.DIR_NAME).apply { mkdirs() }
        plain = File(top, "plain").apply { mkdirs() }
        source = File(plain, "a.jpg").apply { writeBytes(content); setLastModified(1_600_000_000_000) }
    }

    private fun store(disk: EncryptedDisk = EncryptedDisk()) = EncryptedFolderStore(folder, key, disk)
    private fun newItem(name: String = "a.jpg") =
        NewEncryptedItem(name, "Private", "Camera", "image/jpeg", "id1", addedTime = 5, width = 4, height = 3)

    private fun add(disk: EncryptedDisk = EncryptedDisk()) = store(disk).add(source, newItem(), thumbnail)
    private fun files() = folder.list()!!.sorted()

    private inline fun untilStopped(block: () -> Unit) {
        try {
            block()
        } catch (_: SimulatedCrash) {
        }
    }

    private fun assertComplete(item: EncryptedItem) {
        assertTrue(store().isIntact(item.id))
        assertArrayEquals(thumbnail, store().readThumbnail(item.id))
        assertEquals(source.name, item.metadata.name)
    }

    @Test fun `an added file is listed and comes back with the same bytes and time`() {
        val item = add()
        assertEquals(listOf(item), store().list().items)
        assertEquals("Private", item.metadata.folder)
        assertEquals(content.size.toLong(), item.metadata.size)
        assertTrue(item.hasThumbnail)
        assertComplete(item)

        val restored = File(plain, "back.jpg")
        store().restore(item.id, restored)
        assertArrayEquals(content, restored.readBytes())
        assertEquals(source.lastModified(), restored.lastModified())
        assertTrue(store().hasSameContent(item.id, restored))
        assertEquals(listOf("a.jpg", "back.jpg"), plain.list()!!.sorted())
    }

    @Test fun `an empty file and one without a thumbnail work too`() {
        source.writeBytes(ByteArray(0))
        val item = store().add(source, newItem(), thumbnail = null)
        assertFalse(store().list().items.single().hasThumbnail)
        assertNull(store().readThumbnail(item.id))
        store().restore(item.id, File(plain, "b.jpg"))
        assertEquals(0L, File(plain, "b.jpg").length())
    }

    @Test fun `progress counts every byte twice`() {
        var handled = 0L
        store().add(source, newItem(), null) { handled += it }
        assertEquals(2L * content.size, handled)
    }

    // ====== stopped halfway ======

    @Test fun `adding stopped anywhere leaves the source, and an item only when it is complete`() {
        val stops = StoppingDisk.forEveryStop { disk, stopAt ->
            startOver()
            untilStopped { add(disk) }

            assertArrayEquals("stop $stopAt", content, source.readBytes())
            assertEquals("stop $stopAt", emptyList<String>(), store().cleanUp())
            val listing = store().list()
            assertEquals("stop $stopAt", 0, listing.unreadableCount)
            if (listing.items.isEmpty()) assertEquals("stop $stopAt", emptyList<String>(), files())
            else assertComplete(listing.items.single())

            val again = add()
            assertComplete(again)
        }
        assertTrue("only $stops stops", stops >= 10)
    }

    @Test fun `restoring stopped anywhere keeps the item, and another try ends clean`() {
        val stops = StoppingDisk.forEveryStop { disk, stopAt ->
            startOver()
            val item = add()
            val target = File(plain, "back.jpg")
            untilStopped { store(disk).restore(item.id, target) }

            assertComplete(store().list().items.single())
            // the name holds the whole file or nothing yet, never a part of it
            if (target.exists() && target.length() > 0) assertArrayEquals("stop $stopAt", content, target.readBytes())

            if (!store().list().items.single().let { store().hasSameContent(it.id, target) }) {
                store().restore(item.id, target)
            }
            assertArrayEquals("stop $stopAt", content, target.readBytes())
            assertEquals("stop $stopAt", listOf("a.jpg", "back.jpg"), plain.list()!!.sorted())
            assertEquals("stop $stopAt", source.lastModified(), target.lastModified())
        }
        assertTrue("only $stops stops", stops >= 6)
    }

    @Test fun `removing stopped anywhere leaves the whole item or, after the next clean-up, nothing`() {
        val stops = StoppingDisk.forEveryStop { disk, stopAt ->
            startOver()
            val item = add()
            untilStopped { store(disk).remove(item.id) }
            assertEquals("stop $stopAt", emptyList<String>(), store().cleanUp())
            if (stopAt == 0) assertComplete(store().list().items.single())
            else assertEquals("stop $stopAt", emptyList<String>(), files())
        }
        assertTrue("only $stops stops", stops >= 5)
    }

    @Test fun `changing the description stopped anywhere leaves the old or the new one`() {
        StoppingDisk.forEveryStop { disk, stopAt ->
            startOver()
            val item = add()
            val renamed = item.metadata.copy(name = "b.jpg", folder = "Private/Trips")
            untilStopped { store(disk).updateMetadata(item.id, renamed) }
            store().cleanUp()
            val found = store().list().items.single().metadata
            assertTrue("stop $stopAt", found == item.metadata || found == renamed)
            assertEquals("stop $stopAt", 3, files().size)
            assertTrue(store().isIntact(item.id))
        }
    }

    // ====== failures ======

    @Test fun `a failing change takes back everything written and reports the failure`() {
        for (suffix in listOf(".data", ".thumb", ".meta")) {
            val disk = object : EncryptedDisk() {
                override fun rename(source: File, target: File) {
                    if (target.name.endsWith(suffix)) throw IOException("no")
                    super.rename(source, target)
                }
            }
            assertThrows(IOException::class.java) { add(disk) }
            assertEquals(suffix, emptyList<String>(), files())
        }
        assertArrayEquals(content, source.readBytes())
    }

    @Test fun `a copy that reached the disk damaged is refused`() {
        for (suffix in listOf(".data.part", ".thumb.part", ".meta.part")) {
            val disk = object : EncryptedDisk() {
                override fun write(target: File, content: (OutputStream) -> Unit) {
                    super.write(target, content)
                    if (target.name.endsWith(suffix)) flipByte(target)
                }
            }
            assertThrows(IOException::class.java) { add(disk) }
            assertEquals(suffix, emptyList<String>(), files())
        }
    }

    @Test fun `without enough space nothing is written`() {
        val full = object : EncryptedDisk() {
            override fun freeSpace(folder: File) = content.size + EncryptedFolderStore.SPACE_MARGIN_BYTES
        }
        assertThrows(NotEnoughSpaceException::class.java) { add(full) }
        assertEquals(emptyList<String>(), files())

        val item = add()
        val fuller = object : EncryptedDisk() {
            override fun freeSpace(folder: File) = 0L
        }
        assertThrows(NotEnoughSpaceException::class.java) { store(fuller).restore(item.id, File(plain, "b.jpg")) }
        assertFalse(File(plain, "b.jpg").exists())
    }

    @Test fun `a source that changes while it is copied is refused`() {
        val changes = listOf<(File) -> Unit>(
            { it.appendBytes(byteArrayOf(1)) },
            { it.writeBytes(ByteArray(10)) },
            { it.setLastModified(1_700_000_000_000) }
        )
        for (change in changes) {
            startOver()
            val disk = object : EncryptedDisk() {
                override fun write(target: File, content: (OutputStream) -> Unit) {
                    if (target.name.endsWith(".data.part")) change(source)
                    super.write(target, content)
                }
            }
            assertThrows(SourceChangedException::class.java) { add(disk) }
            assertEquals(emptyList<String>(), files())
        }
    }

    @Test fun `restoring never replaces a file, not even one that appears meanwhile`() {
        val item = add()
        val taken = File(plain, "b.jpg").apply { writeText("mine") }
        assertThrows(DestinationTakenException::class.java) { store().restore(item.id, taken) }
        val emptyFile = File(plain, "empty.jpg").apply { createNewFile() }
        assertThrows(DestinationTakenException::class.java) { store().restore(item.id, emptyFile) }

        val late = File(plain, "c.jpg")
        val disk = object : EncryptedDisk() {
            override fun reserve(target: File): Boolean {
                target.writeText("appeared")
                return super.reserve(target)
            }
        }
        assertThrows(DestinationTakenException::class.java) { store(disk).restore(item.id, late) }
        assertEquals("mine", taken.readText())
        assertEquals("appeared", late.readText())
        assertEquals(listOf("a.jpg", "b.jpg", "c.jpg", "empty.jpg"), plain.list()!!.sorted())
    }

    @Test fun `damaged content is never restored`() {
        val item = add()
        flipByte(File(folder, item.id + ".data"))
        assertFalse(store().isIntact(item.id))
        assertThrows(EncryptedFileException::class.java) { store().restore(item.id, File(plain, "b.jpg")) }
        assertEquals(listOf("a.jpg"), plain.list()!!.toList())
        assertThrows(FileNotFoundException::class.java) { store().restore("0".repeat(32), File(plain, "b.jpg")) }
    }

    @Test fun `names that can't be stored and foreign descriptions are refused`() {
        assertThrows(IllegalArgumentException::class.java) { store().add(source, newItem("../a.jpg"), null) }
        assertEquals(emptyList<String>(), files())
        val item = add()
        assertThrows(IllegalArgumentException::class.java) {
            store().updateMetadata(item.id, item.metadata.copy(sha256 = "1".repeat(64)))
        }
    }

    // ====== what else can be in the folder ======

    @Test fun `one damaged item is counted and does not hide the others`() {
        val good = add()
        val damaged = add()
        flipByte(File(folder, damaged.id + ".meta"))
        val withoutContent = add()
        assertTrue(File(folder, withoutContent.id + ".data").delete())
        val swapped = add()
        File(folder, good.id + ".meta").copyTo(File(folder, swapped.id + ".meta"), overwrite = true)

        val listing = store().list()
        assertEquals(listOf(good), listing.items)
        assertEquals(3, listing.unreadableCount)
        // tidying up is no reason to delete any of them
        val before = files()
        store().cleanUp()
        assertEquals(before, files())
    }

    @Test fun `content whose description was deleted is kept and reported`() {
        val item = add()
        val foreign = add()
        for (id in listOf(item.id, foreign.id)) assertTrue(File(folder, "$id.meta").delete())
        flipByte(File(folder, foreign.id + ".data"))
        val before = files()
        assertEquals(setOf(item.id, foreign.id), store().cleanUp().toSet())
        assertEquals(before, files())
        assertEquals(0, store().list().items.size)
    }

    @Test fun `clean-up only touches files of ours`() {
        val id = "ab".repeat(16)
        for (name in listOf("$id.thumb", "$id.data.part", "$id.meta.part", "$id.thumb.part")) File(folder, name).writeText("x")
        val others = listOf(EncryptedFolder.KEY_FILE_NAME, "vault.key.part", "notes.txt", "x.data.part", ".nomedia")
        for (name in others) File(folder, name).writeText("x")
        assertEquals(emptyList<String>(), store().cleanUp())
        assertEquals(others.sorted(), files())
    }

    @Test fun `a folder that can't be read is an error, not an empty one`() {
        folder.deleteRecursively()
        assertThrows(FileNotFoundException::class.java) { store().list() }
        assertThrows(FileNotFoundException::class.java) { store().cleanUp() }
    }

    private fun flipByte(file: File) = RandomAccessFile(file, "rw").use {
        it.seek(it.length() / 2)
        val byte = it.read()
        it.seek(it.length() / 2)
        it.write(byte xor 1)
    }
}
