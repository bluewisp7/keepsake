package app.keepsake.gallery.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.keepsake.gallery.data.cache.CacheManager
import app.keepsake.gallery.data.database.AppDatabase
import app.keepsake.gallery.data.database.dao.FileDao
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.encrypted.EncryptedDisk
import app.keepsake.gallery.data.encrypted.EncryptedFolder
import app.keepsake.gallery.data.encrypted.EncryptedFolderLockedException
import app.keepsake.gallery.data.encrypted.EncryptedFolderSession
import app.keepsake.gallery.data.encrypted.EncryptedFolderStore
import app.keepsake.gallery.data.encrypted.EncryptedItem
import app.keepsake.gallery.data.encrypted.MediaDetails
import app.keepsake.gallery.data.encrypted.MediaDetailsReader
import app.keepsake.gallery.data.encrypted.SimulatedCrash
import app.keepsake.gallery.data.encrypted.StoppingDisk
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.util.concurrent.CountDownLatch
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Moving files between the library and the encrypted folder, on real files and an in-memory Room:
 * wherever a move stops, one complete copy is left, the tags stay, and doing it again ends clean.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class EncryptedItemRepositoryTest {

    @get:Rule val temporary = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val key = SecretKeySpec(ByteArray(32) { 3 }, "AES")
    private val scanFolderResolver = mockk<ScanFolderResolver>()
    private val thumbnails = ThumbnailRepository(context, mockk(relaxed = true))
    private val detailsReader = mockk<MediaDetailsReader> { every { read(any(), any()) } returns MediaDetails(4, 3) }

    private lateinit var db: AppDatabase
    private lateinit var root: File
    private lateinit var encrypted: File
    private lateinit var app: App
    private var runCount = 0

    /** The app since its last start: what lives only in memory. */
    private inner class App(disk: EncryptedDisk = EncryptedDisk()) {
        private val cacheManager = CacheManager()
        private val hashes = FileHashRepository(db.fileHashCacheDao(), cacheManager)
        private val fileDao = if (disk is StoppingDisk) StoppingFileDao(db.fileDao(), disk) else db.fileDao()
        private val copyFinder = FileCopyFinder(db.fileHashCacheDao(), fileDao, scanFolderResolver)
        val files = FileRepository(
            fileDao, db.directoryDao(), db.syncDao(), db.fileTagCrossRefDao(), thumbnails, hashes, cacheManager,
            scanFolderResolver, copyFinder, context
        )
        val session = EncryptedFolderSession()
        val items = EncryptedItemRepository(
            session, files, fileDao, db.directoryDao(), db.fileTagCrossRefDao(), copyFinder, hashes, thumbnails,
            scanFolderResolver, cacheManager, detailsReader, disk
        )

        suspend fun open(): App {
            session.open(encrypted, key)
            // changes nothing, but returns only after the folder was read
            items.moveToFolder(emptyList(), "")
            return this
        }
    }

    private class StoppingFileDao(private val dao: FileDao, private val disk: StoppingDisk) : FileDao by dao {
        override suspend fun deleteFileById(fileId: String) { disk.step(); dao.deleteFileById(fileId); disk.step() }
        override suspend fun insertFiles(files: List<FileEntity>) { disk.step(); dao.insertFiles(files); disk.step() }
        override suspend fun updateFiles(files: List<FileEntity>) { disk.step(); dao.updateFiles(files); disk.step() }
    }

    @Before fun setUp() = startOver()
    @After fun tearDown() = db.close()

    private fun startOver() {
        if (::db.isInitialized) db.close()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        root = temporary.newFolder("scan${runCount++}")
        encrypted = File(root, EncryptedFolder.DIR_NAME).apply { mkdirs() }
        coEvery { scanFolderResolver.getScanFolderPath() } returns root.absolutePath
        File(context.filesDir, "thumbnails").deleteRecursively()
        app = App()
    }

    private fun store() = EncryptedFolderStore(encrypted, key)
    private fun contentOf(seed: String) = seed.repeat(30_000).toByteArray()

    /** A scanned and tagged file with a thumbnail. Files with the same [seed] are identical copies. */
    private suspend fun addFile(relative: String, seed: String = relative, withRow: Boolean = true, isHidden: Boolean = false): FileEntity {
        val file = File(root, relative).apply { parentFile!!.mkdirs(); writeBytes(contentOf(seed)) }
        file.setLastModified(1_600_000_000_000)
        val fileId = FileHashRepository(db.fileHashCacheDao(), CacheManager()).getFileHash(file)
        val row = buildFileEntity(file, root.absolutePath, fileId)
        if (withRow) {
            db.fileDao().insertFiles(listOf(row))
            val tagId = db.tagDao().insertTag(TagEntity(tagName = "tag of $relative", isHidden = isHidden))
            db.fileTagCrossRefDao().insertFileTagCrossRef(FileTagCrossRef(fileId, tagId))
            thumbnails.saveThumbnail(fileId, thumbnailOf(fileId))
        }
        return row
    }

    private fun thumbnailOf(fileId: String) = "thumbnail $fileId".toByteArray()
    private suspend fun links() = db.fileTagCrossRefDao().getAllFileTagCrossRefs().first().toSet()
    private suspend fun row(fileId: String) = db.fileDao().getFilesByIds(listOf(fileId)).singleOrNull()
    private fun plainFiles() = root.walkTopDown().onEnter { it != encrypted }.filter { it.isFile }
        .map { it.relativeTo(root).path }.toList().sorted()

    private fun reasons(result: EncryptedBatchResult) = (result.skipped + result.failed).map { it.reason }

    private suspend inline fun <reified T : Throwable> assertThrows(block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            if (e is T) return
            throw e
        }
        fail("expected ${T::class.simpleName}")
    }

    private suspend fun assertEncrypted(file: FileEntity, folder: String = "Private"): EncryptedItem {
        val item = store().list().items.single { it.metadata.fileId == file.fileId }
        assertTrue(store().isIntact(item.id))
        assertEquals(folder, item.metadata.folder)
        assertFalse(File(file.uri).exists())
        assertNull(row(file.fileId))
        assertFalse(thumbnails.thumbnailExists(file.fileId))
        return item
    }

    private suspend fun assertInLibrary(file: FileEntity, seed: String) {
        assertArrayEquals(contentOf(seed), File(file.uri).readBytes())
        assertEquals(file, row(file.fileId))
        assertArrayEquals(thumbnailOf(file.fileId), thumbnails.readThumbnail(file.fileId))
    }

    // ====== in and out ======

    @Test fun `a round trip brings back the same row, bytes, tags and thumbnail`() = runBlocking {
        val file = addFile("Camera/a.jpg")
        val video = addFile("Camera/b.mp4", isHidden = true)
        val links = links()
        app.open()

        val moved = app.items.moveIn(listOf(file, video), "Private")
        assertEquals(emptyList<NotMovedReason>(), reasons(moved))
        assertEquals(2, moved.done.size)
        assertEquals(emptyList<FileEntity>(), moved.readableCopies)
        val item = assertEncrypted(file)
        assertEncrypted(video)
        assertEquals("Camera", item.metadata.originalFolder)
        assertEquals(4 to 3, item.metadata.width to item.metadata.height)
        assertArrayEquals(thumbnailOf(file.fileId), store().readThumbnail(item.id))
        assertEquals(links, links())
        assertEquals(moved.done.toSet(), app.items.items.value.toSet())
        assertNull(app.items.progress.value)

        val back = app.items.moveOut(moved.done.map { it.id })
        assertEquals(emptyList<NotMovedReason>(), reasons(back))
        assertInLibrary(file, "Camera/a.jpg")
        assertInLibrary(video, "Camera/b.mp4")
        assertEquals(links, links())
        assertEquals(emptyList<EncryptedItem>(), app.items.items.value)
        assertEquals(emptyList<String>(), encrypted.list()!!.toList())
    }

    @Test fun `moving in stopped anywhere loses nothing and ends clean when repeated`() = runBlocking {
        var leftoversSeen = 0
        val stops = StoppingDisk.forEveryStop { disk, stopAt ->
            startOver()
            val file = addFile("Camera/a.jpg")
            val links = links()
            val stopped = App(disk)
            stopped.session.open(encrypted, key)
            try {
                stopped.items.moveIn(listOf(file), "Private")
            } catch (_: SimulatedCrash) {
            }

            val isPlainComplete = File(file.uri).let { it.isFile && it.readBytes().contentEquals(contentOf("Camera/a.jpg")) }
            val isEncryptedComplete = store().list().items.any { store().isIntact(it.id) }
            assertTrue("stop $stopAt lost the file", isPlainComplete || isEncryptedComplete)

            val restarted = App().open()
            val leftovers = restarted.items.leftoverOriginals.value
            // opening may have finished an item that only lacked its last rename
            val hasItem = restarted.items.items.value.isNotEmpty()
            assertEquals("stop $stopAt", isPlainComplete && hasItem, leftovers.isNotEmpty())
            // half of them through the offer, half by moving the file again
            val result = if (leftovers.isNotEmpty() && leftoversSeen++ % 2 == 0) {
                restarted.items.finishLeftovers(leftovers.map { it.item.id })
            } else restarted.items.moveIn(listOf(file), "Private")

            assertEquals("stop $stopAt", emptyList<NotMovedReason>(), reasons(result))
            assertEncrypted(file)
            assertEquals("stop $stopAt", 3, encrypted.list()!!.size)
            assertEquals("stop $stopAt", 1, restarted.items.items.value.size)
            assertEquals(emptyList<LeftoverOriginal>(), restarted.items.leftoverOriginals.value)
            assertEquals("stop $stopAt", links, links())
        }
        assertTrue("only $stops stops, $leftoversSeen leftovers", stops >= 13 && leftoversSeen >= 2)
    }

    @Test fun `moving out stopped anywhere loses nothing and ends clean when repeated`() = runBlocking {
        val stops = StoppingDisk.forEveryStop { disk, stopAt ->
            startOver()
            val file = addFile("Camera/a.jpg")
            val links = links()
            val id = app.open().items.moveIn(listOf(file), "Private").done.single().id
            val stopped = App(disk)
            stopped.session.open(encrypted, key)
            try {
                stopped.items.moveOut(listOf(id))
            } catch (_: SimulatedCrash) {
            }

            val isPlainComplete = File(file.uri).let { it.isFile && it.readBytes().contentEquals(contentOf("Camera/a.jpg")) }
            val items = store().list().items
            assertTrue("stop $stopAt lost the file", isPlainComplete || items.any { store().isIntact(it.id) })

            val restarted = App().open()
            if (items.isNotEmpty()) {
                assertEquals("stop $stopAt", emptyList<NotMovedReason>(), reasons(restarted.items.moveOut(listOf(id))))
            }
            assertInLibrary(file, "Camera/a.jpg")
            assertEquals("stop $stopAt", listOf("Camera/a.jpg"), plainFiles())
            assertEquals("stop $stopAt", emptyList<String>(), encrypted.list()!!.toList())
            assertEquals("stop $stopAt", links, links())
        }
        assertTrue("only $stops stops", stops >= 12)
    }

    @Test fun `opening the folder takes out the row of an original that is already gone`() = runBlocking {
        val file = addFile("a.jpg")
        app.open().items.moveIn(listOf(file), "")
        db.fileDao().insertFiles(listOf(file))
        thumbnails.saveThumbnail(file.fileId, thumbnailOf(file.fileId))
        App().open()
        assertEncrypted(file, folder = "")
        assertEquals(1, links().size)
    }

    // ====== folders and names ======

    @Test fun `a folder moves in with its subfolders and the files find their way back`() = runBlocking {
        val file = addFile("Trips/a.jpg")
        val inner = addFile("Trips/2024/May/b.jpg")
        val outside = addFile("Trips2/c.jpg")
        app.open()
        val directory = buildDirectoryEntity(File(root, "Trips"))
        val moved = app.items.moveInDirectory(directory, "Private")
        assertEquals(2, moved.done.size)
        assertEncrypted(file, "Private/Trips")
        assertEncrypted(inner, "Private/Trips/2024/May")
        assertEquals(listOf("Trips2/c.jpg"), plainFiles())

        app.items.moveOut(moved.done.map { it.id })
        assertInLibrary(file, "Trips/a.jpg")
        assertInLibrary(inner, "Trips/2024/May/b.jpg")
        assertInLibrary(outside, "Trips2/c.jpg")
    }

    @Test fun `a taken name gets a number and the file that has it is left alone`() = runBlocking {
        val file = addFile("Camera/a.jpg", seed = "mine")
        val id = app.open().items.moveIn(listOf(file), "").done.single().id
        val other = addFile("Camera/A.jpg", seed = "other")
        // a row without its file holds its name too
        val stale = addFile("Camera/a (1).jpg", seed = "stale")
        File(stale.uri).delete()

        app.items.moveOut(listOf(id))
        assertInLibrary(other, "other")
        val restored = row(file.fileId)!!
        assertEquals("a (2).jpg", restored.name)
        assertEquals("Camera/a (2).jpg", restored.relativePath)
        assertArrayEquals(contentOf("mine"), File(restored.uri).readBytes())
        assertNotNull(row(stale.fileId))
    }

    @Test fun `without its old folder a file goes to the scan folder, or where the user wants it`() = runBlocking {
        val file = addFile("Gone/a.jpg")
        val other = addFile("Gone/b.jpg")
        val ids = app.open().items.moveIn(listOf(file, other), "").done.map { it.id }
        File(root, "Gone").delete()
        val target = File(root, "Chosen").apply { mkdirs() }

        app.items.moveOut(ids.take(1))
        app.items.moveOut(ids.drop(1), target.path)
        assertEquals(listOf("Chosen/b.jpg", "a.jpg"), plainFiles())
        for (bad in listOf(encrypted.path, temporary.root.path, File(root, "missing").path)) {
            assertThrows<java.io.FileNotFoundException> { app.items.moveOut(ids, bad) }
        }
    }

    @Test fun `renaming and moving between encrypted folders only changes the description`() = runBlocking {
        val file = addFile("a.jpg")
        val id = app.open().items.moveIn(listOf(file), "").done.single().id
        app.items.rename(id, "b.jpg")
        app.items.moveToFolder(listOf(id), "Private/New")
        val item = assertEncrypted(file, "Private/New")
        assertEquals("b.jpg", item.metadata.name)
        assertEquals(listOf(item), app.items.items.value)
        for (bad in listOf("", "a/b", "..")) assertThrows<InvalidNameException> { app.items.rename(id, bad) }
        assertThrows<InvalidNameException> { app.items.moveToFolder(listOf(id), "../x") }
        assertThrows<InvalidNameException> { app.items.moveIn(listOf(file), "/x") }
    }

    // ====== identical copies ======

    @Test fun `the row moves to a readable copy, which is reported`() = runBlocking {
        val file = addFile("a.jpg", seed = "same")
        val copy = addFile("Copies/b.jpg", seed = "same", withRow = false)
        val links = links()
        val result = app.open().items.moveIn(listOf(file), "")
        assertEquals(listOf(copy), result.readableCopies)
        assertEquals(copy, row(file.fileId))
        assertTrue(thumbnails.thumbnailExists(file.fileId))
        assertEquals(links, links())

        // the copy keeps the row when the other one comes back
        app.items.moveOut(result.done.map { it.id })
        assertEquals(copy, row(file.fileId))
        assertEquals(listOf("Copies/b.jpg", "a.jpg"), plainFiles())
    }

    @Test fun `a folder with identical copies moves in completely`() = runBlocking {
        val file = addFile("Trips/a.jpg", seed = "same")
        addFile("Trips/b.jpg", seed = "same", withRow = false)
        val result = app.open().items.moveInDirectory(buildDirectoryEntity(File(root, "Trips")), "")
        assertEquals(setOf("a.jpg", "b.jpg"), result.done.map { it.metadata.name }.toSet())
        assertEquals(emptyList<FileEntity>(), result.readableCopies)
        assertEquals(emptyList<String>(), plainFiles())
        assertNull(row(file.fileId))
    }

    @Test fun `a folder moves in completely when the row is at a copy in another folder`() = runBlocking {
        val elsewhere = addFile("Home/copy.jpg", seed = "same")
        addFile("Trips/a.jpg", seed = "same", withRow = false)
        addFile("Trips/2024/new.jpg", withRow = false)
        val result = app.open().items.moveInDirectory(buildDirectoryEntity(File(root, "Trips")), "")
        assertEquals(setOf("a.jpg", "new.jpg"), result.done.map { it.metadata.name }.toSet())
        assertEquals(listOf(elsewhere.uri), result.readableCopies.map { it.uri })
        assertEquals(listOf("Home/copy.jpg"), plainFiles())
        assertEquals(elsewhere.uri, row(elsewhere.fileId)!!.uri)
    }

    @Test fun `every kind of file in a folder goes in and comes back with its tags`() = runBlocking {
        val names = listOf("song.mp3", "archive.zip", "notes.txt", "no extension", ".hidden", "a.jpg")
        val files = names.map { addFile("Mixed/$it", withRow = it != "archive.zip") }
        val empty = File(root, "Mixed/empty.txt").apply { createNewFile() }
        val otherEmpty = File(root, "other empty").apply { createNewFile() }
        db.fileDao().insertFiles(listOf(buildFileEntity(
            otherEmpty, root.path, FileHashRepository(db.fileHashCacheDao(), CacheManager()).getFileHash(otherEmpty)
        )))
        val linksBefore = links()
        val result = app.open().items.moveInDirectory(buildDirectoryEntity(File(root, "Mixed")), "")
        assertEquals(emptyList<NotMovedReason>(), reasons(result))
        assertEquals((names + empty.name).toSet(), result.done.map { it.metadata.name }.toSet())
        assertEquals(listOf("other empty"), plainFiles())
        assertEquals(emptyList<FileEntity>(), result.readableCopies)
        // only what has a picture gets a thumbnail
        assertEquals(listOf("a.jpg"), result.done.filter { it.hasThumbnail }.map { it.metadata.name })

        val out = app.items.moveOut(result.done.map { it.id })
        assertEquals(emptyList<NotMovedReason>(), reasons(out))
        assertEquals((names + empty.name).map { "Mixed/$it" }.plus(otherEmpty.name).sorted(), plainFiles())
        names.forEach { assertArrayEquals(contentOf("Mixed/$it"), File(root, "Mixed/$it").readBytes()) }
        assertEquals(0, empty.length())
        assertEquals(linksBefore, links())
        files.forEach { assertEquals(it.uri, row(it.fileId)!!.uri) }
    }

    @Test fun `backups and the marker for other galleries stay readable`() = runBlocking {
        val staying = listOf(
            "Mixed/.nomedia", "Mixed/keepsake-encrypted-folders-20261229-151628.key",
            "Mixed/keepsake-tags-20261229-151628.enc", "Mixed/tags_backup.json"
        )
        staying.forEach { addFile(it) }
        addFile("Mixed/a.jpg")
        val result = app.open().items.moveInDirectory(buildDirectoryEntity(File(root, "Mixed")), "")
        assertEquals(listOf("a.jpg"), result.done.map { it.metadata.name })
        assertEquals(List(3) { NotMovedReason.KEEPSAKE_BACKUP }, reasons(result))
        assertEquals(staying.sorted(), plainFiles())
    }

    @Test fun `a folder whose move stopped after deleting an original can be finished`() = runBlocking {
        val gone = addFile("Trips/a.jpg")
        val other = addFile("Trips/b.jpg")
        app.open().items.moveIn(listOf(gone), "")
        db.fileDao().insertFiles(listOf(gone))
        val result = app.items.moveInDirectory(buildDirectoryEntity(File(root, "Trips")), "")
        assertEquals(setOf("a.jpg", "b.jpg"), result.done.map { it.metadata.name }.toSet())
        assertEquals(emptyList<NotMovedReason>(), reasons(result))
        assertNull(row(gone.fileId))
        assertNull(row(other.fileId))
    }

    @Test fun `copies moved by a later batch are not reported as readable`() = runBlocking {
        val file = addFile("a.jpg", seed = "same")
        addFile("Trips/b.jpg", seed = "same", withRow = false)
        app.open()
        val first = app.items.moveIn(listOf(file), "")
        assertEquals(1, first.readableCopies.size)
        val second = app.items.moveInDirectory(buildDirectoryEntity(File(root, "Trips")), "")
        val all = EncryptedBatchResult.of(listOf(first, second))
        assertEquals(2, all.done.size)
        assertEquals(emptyList<FileEntity>(), all.readableCopies)
    }

    @Test fun `deleting takes the tag links only with the last file of that content`() = runBlocking {
        val file = addFile("a.jpg", seed = "same")
        addFile("b.jpg", seed = "same", withRow = false)
        val other = addFile("c.jpg")
        app.open()
        val first = app.items.moveIn(listOf(file), "").done.single()
        val otherItem = app.items.moveIn(listOf(other), "").done.single()

        app.items.delete(listOf(first.id))
        assertTrue(links().any { it.fileId == file.fileId })
        app.items.delete(listOf(otherItem.id))
        assertFalse(links().any { it.fileId == other.fileId })
        assertEquals(emptyList<String>(), encrypted.list()!!.toList())
        assertEquals(listOf("b.jpg"), plainFiles())

        // two encrypted items with the same content
        val second = app.items.moveIn(listOf(row(file.fileId)!!), "").done.single()
        addFile("d.jpg", seed = "same", withRow = false)
        val third = app.items.moveIn(listOf(buildFileEntity(File(root, "d.jpg"), root.path, file.fileId)), "").done.single()
        app.items.delete(listOf(second.id))
        assertTrue(links().any { it.fileId == file.fileId })
        app.items.delete(listOf(third.id))
        assertEquals(emptySet<FileTagCrossRef>(), links())
    }

    // ====== what can go wrong ======

    @Test fun `files that can't go in are reported and the rest still moves`() = runBlocking {
        val good = addFile("good.jpg")
        val backup = addFile("keepsake-tags-20261229-151628.json")
        val oddName = addFile("odd\\name.jpg")
        val missing = addFile("missing.jpg").also { File(it.uri).delete() }
        val changed = addFile("changed.jpg").also { File(it.uri).writeText("new content") }
        val result = app.open().items.moveIn(listOf(backup, oddName, missing, changed, good), "")

        assertEquals(listOf("good.jpg"), result.done.map { it.metadata.name })
        assertEquals(
            listOf(NotMoved(backup.name, NotMovedReason.KEEPSAKE_BACKUP), NotMoved(oddName.name, NotMovedReason.INVALID_NAME)),
            result.skipped
        )
        assertEquals(
            listOf(NotMoved(missing.name, NotMovedReason.MISSING), NotMoved(changed.name, NotMovedReason.CHANGED)),
            result.failed
        )
        assertEquals("new content", File(changed.uri).readText())
        assertNotNull(row(changed.fileId))
    }

    @Test fun `an original that can't be deleted stays the only copy`() = runBlocking {
        val file = addFile("a.jpg")
        val stubborn = App(object : EncryptedDisk() {
            override fun delete(file: File) = file.name != "a.jpg" && super.delete(file)
        }).open()
        val result = stubborn.items.moveIn(listOf(file), "")
        assertEquals(listOf(NotMovedReason.COULD_NOT_DELETE), reasons(result))
        assertInLibrary(file, "a.jpg")
        assertEquals(emptyList<String>(), encrypted.list()!!.toList())
        assertEquals(emptyList<EncryptedItem>(), stubborn.items.items.value)
    }

    @Test fun `an original that disappears by itself leaves the encrypted copy`() = runBlocking {
        val file = addFile("a.jpg")
        val disk = object : EncryptedDisk() {
            override fun rename(source: File, target: File) {
                super.rename(source, target)
                if (target.name.endsWith(EncryptedFolder.METADATA_SUFFIX)) File(file.uri).delete()
            }
        }
        val result = App(disk).open().items.moveIn(listOf(file), "")
        assertEquals(1, result.done.size)
        assertEncrypted(file, folder = "")
        Unit
    }

    @Test fun `without space or with a source that changes nothing moves`() = runBlocking {
        val file = addFile("a.jpg")
        val full = App(object : EncryptedDisk() {
            override fun freeSpace(folder: File) = 0L
        }).open()
        assertEquals(listOf(NotMovedReason.NO_SPACE), reasons(full.items.moveIn(listOf(file), "")))
        assertInLibrary(file, "a.jpg")

        // changed at the last moment, after the copy was finished
        val late = App(object : EncryptedDisk() {
            override fun rename(source: File, target: File) {
                super.rename(source, target)
                if (target.name.endsWith(EncryptedFolder.METADATA_SUFFIX)) File(file.uri).appendText("more")
            }
        }).open()
        assertEquals(listOf(NotMovedReason.CHANGED), reasons(late.items.moveIn(listOf(file), "")))
        assertTrue(File(file.uri).readText().endsWith("more"))
        assertEquals(emptyList<String>(), encrypted.list()!!.toList())
    }

    @Test fun `a leftover original is not deleted when the encrypted copy is damaged or another file took its place`() = runBlocking {
        val file = addFile("a.jpg")
        val id = app.open().items.moveIn(listOf(file), "").done.single().id
        File(file.uri).apply { writeBytes(contentOf("a.jpg")); setLastModified(file.modifiedTime) }
        val damaged = App().open()
        assertEquals(listOf(file.uri), damaged.items.leftoverOriginals.value.map { it.originalPath })
        val data = File(encrypted, id + EncryptedFolder.MEDIA_SUFFIX)
        val intact = data.readBytes()
        RandomAccessFile(data, "rw").use { it.seek(500); it.write(byteArrayOf(1, 2, 3, 4)) }

        assertEquals(listOf(NotMovedReason.DAMAGED), reasons(damaged.items.finishLeftovers(listOf(id))))
        assertTrue(File(file.uri).isFile)
        assertEquals(listOf(NotMovedReason.DAMAGED), reasons(damaged.items.moveOut(listOf(id), File(root, "x").apply { mkdirs() }.path)))
        assertEquals(listOf("a.jpg"), plainFiles())

        data.writeBytes(intact)
        val replaced = App().open()
        File(file.uri).writeText("another photo")
        assertEquals(listOf(NotMovedReason.CHANGED), reasons(replaced.items.finishLeftovers(listOf(id))))
        assertEquals("another photo", File(file.uri).readText())
        assertTrue(store().isIntact(id))
    }

    // ====== locking and other work ======

    @Test fun `the list is there only while open, damaged items are counted`() = runBlocking {
        val files = listOf(addFile("a.jpg"), addFile("b.jpg"))
        assertThrows<EncryptedFolderLockedException> { app.items.moveIn(files, "") }
        val done = app.open().items.moveIn(files, "").done
        File(encrypted, done[0].id + EncryptedFolder.METADATA_SUFFIX).writeText("damaged")
        app.session.lock()
        withTimeout(5_000) { app.items.items.first { it.isEmpty() } }

        app.session.open(encrypted, key)
        withTimeout(5_000) { app.items.items.first { it.isNotEmpty() } }
        assertEquals(listOf(done[1]), app.items.items.value)
        assertEquals(1, app.items.unreadableCount.value)
        app.session.lock()
        assertEquals(0, withTimeout(5_000) { app.items.unreadableCount.first { it == 0 } })
    }

    @Test fun `a batch finishes after the folders lock, and nothing else runs meanwhile`() = runBlocking {
        val files = listOf(addFile("a.jpg"), addFile("b.jpg"))
        val isWriting = CountDownLatch(1)
        val mayContinue = CountDownLatch(1)
        val slow = App(object : EncryptedDisk() {
            override fun write(target: File, content: (OutputStream) -> Unit) {
                isWriting.countDown()
                mayContinue.await()
                super.write(target, content)
            }
        }).open()
        val batch = async(Dispatchers.IO) { slow.items.moveIn(files, "") }
        isWriting.await()

        assertEquals(2, slow.items.progress.value?.filesTotal)
        assertThrows<LibraryBusyException> { slow.files.syncScanFolder(root.path) }
        assertThrows<LibraryBusyException> { slow.files.rebuildDatabase(root.path) }
        assertFalse(slow.files.isRebuilding.value)
        assertThrows<LibraryBusyException> { slow.items.moveOut(listOf("x")) }
        slow.session.lock()
        mayContinue.countDown()

        assertEquals(2, batch.await().done.size)
        assertEquals(emptyList<EncryptedItem>(), slow.items.items.value)
        assertEquals(emptyList<String>(), plainFiles())
        assertEquals(2, slow.open().items.items.value.size)
        assertEquals(0, slow.files.syncScanFolder(root.path).added)
    }

    @Test fun `no batch starts while the library is being scanned`() = runBlocking {
        val file = addFile("a.jpg")
        app.open()
        app.files.withoutScans {
            assertThrows<LibraryBusyException> { app.items.moveIn(listOf(file), "") }
        }
        assertEquals(1, app.items.moveIn(listOf(file), "").done.size)
    }
}
