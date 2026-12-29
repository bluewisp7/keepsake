package app.keepsake.gallery.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.keepsake.gallery.data.cache.CacheManager
import app.keepsake.gallery.data.database.AppDatabase
import app.keepsake.gallery.data.database.dao.observeFilesExcludingHidden
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.encrypted.EncryptedItem
import app.keepsake.gallery.data.encrypted.EncryptedMediaUri
import app.keepsake.gallery.data.enums.SortOrder
import app.keepsake.gallery.testing.TestEncryptedItems
import app.keepsake.gallery.testing.encryptedItem
import app.keepsake.gallery.testing.testLibraryFiles
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/** Plain files from a real Room next to encrypted ones: what the lists show, and that nothing of the latter is stored. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LibraryFilesTest {

    @get:Rule val temporary = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val encrypted = TestEncryptedItems()
    private lateinit var db: AppDatabase
    private lateinit var library: LibraryFiles

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val cacheManager = CacheManager()
        val resolver = mockk<ScanFolderResolver> { coEvery { getScanFolderPath() } returns "/r" }
        val files = FileRepository(
            db.fileDao(), db.directoryDao(), db.syncDao(), db.fileTagCrossRefDao(),
            ThumbnailRepository(context, mockk(relaxed = true)), FileHashRepository(db.fileHashCacheDao(), cacheManager),
            cacheManager, resolver, FileCopyFinder(db.fileHashCacheDao(), db.fileDao(), resolver), context
        )
        val tags = TagRepository(db.fileDao(), db.tagDao(), db.fileTagCrossRefDao(), db.tagGroupDao())
        library = testLibraryFiles(
            files, tags, encrypted, fileDao = db.fileDao(), tagDao = db.tagDao(), fileTagCrossRefDao = db.fileTagCrossRefDao()
        )
        coEvery { encrypted.repository.delete(any()) } answers { batch(done = encrypted.items.value) }
    }

    @After fun tearDown() = db.close()

    private fun batch(done: List<EncryptedItem> = emptyList(), failed: List<NotMoved> = emptyList()) =
        EncryptedBatchResult(done, emptyList(), failed)

    private fun plain(name: String, id: String = "id-$name", parent: String = "/r", time: Long = 1, size: Long = 1) =
        FileEntity(id, "$parent/$name", name, "image/jpeg", parent, name, time, time, size)

    private suspend fun addPlain(vararg files: FileEntity) = db.fileDao().insertFiles(files.toList())

    private suspend fun tag(name: String, vararg fileIds: String, isHidden: Boolean = false): Long {
        val tagId = db.tagDao().insertTag(TagEntity(tagName = name, isHidden = isHidden))
        db.fileTagCrossRefDao().insertFileTagCrossRefs(fileIds.map { FileTagCrossRef(it, tagId) })
        return tagId
    }

    private fun List<FileEntity>.names() = map { it.name }.sorted()
    private fun uri(id: String) = EncryptedMediaUri.of(id)

    // ====== lists ======

    @Test fun `every sort order places encrypted files where SQL would`() = runBlocking {
        // capitals sort before small letters in SQL, and no two files tie
        val all = listOf(
            plain("b.jpg", time = 5, size = 70), plain("B.jpg", time = 1, size = 20), plain("a.jpg", time = 9, size = 10),
            plain("Z.jpg", time = 3, size = 90), plain("é.jpg", time = 7, size = 50), plain("c.jpg", time = 2, size = 60)
        )
        addPlain(*all.toTypedArray())
        val expected = SortOrder.entries.associateWith { order ->
            db.fileDao().observeFilesExcludingHidden(order).first().map { it.name }
        }
        val toEncrypt = all.filter { it.name in setOf("B.jpg", "a.jpg", "é.jpg") }
        toEncrypt.forEach { db.fileDao().deleteFileById(it.fileId) }
        encrypted.unlock(*toEncrypt.mapIndexed { index, file ->
            encryptedItem("item$index", file.name, modifiedTime = file.modifiedTime, size = file.size)
        }.toTypedArray())

        SortOrder.entries.forEach { order ->
            assertEquals("$order", expected[order], library.observeFiles(order).first().map { it.name })
        }
    }

    @Test fun `merging keeps the plain order among files that sort the same`() {
        val plain = listOf(plain("x.jpg"), plain("a.jpg"))
        val merged = mergeSorted(plain, listOf(plain("m.jpg")), SortOrder.CREATED_TIME_NEWEST.comparator())
        assertEquals(listOf("x.jpg", "a.jpg", "m.jpg"), merged.map { it.name })
    }

    @Test fun `an encrypted file looks like the row it had, apart from its uri`() {
        val file = encryptedItem("one", "trip.mp4", "Trips/2024", "f1", modifiedTime = 7, size = 8, mimeType = "video/mp4")
            .toLibraryFile("/r")
        assertEquals(FileEntity("f1", uri("one"), "trip.mp4", "video/mp4", "/r/Trips/2024", "Trips/2024/trip.mp4", 7, 7, 8), file)
        assertEquals("/r", encryptedItem("two").toLibraryFile("/r").parentUri)
    }

    @Test fun `identical plain and encrypted copies are both listed, in every list`() = runBlocking {
        addPlain(plain("a.jpg", id = "same"))
        tag("trip", "same")
        encrypted.unlock(encryptedItem("one", "a.jpg", fileId = "same"))
        val both = setOf("/r/a.jpg", uri("one"))
        assertEquals(both, library.observeFiles(SortOrder.NAME_ASCENDING).first().map { it.uri }.toSet())
        assertEquals(both, library.getAllFiles().map { it.uri }.toSet())
        assertEquals(both, library.searchFilesByTags(listOf("trip"), matchAllIncluded = false).map { it.uri }.toSet())
        assertEquals(both, library.getFilesWithTagsInDirectory("/r").map { it.file.uri }.toSet())
    }

    @Test fun `files with a hidden tag stay out unless that tag is searched for`() = runBlocking {
        addPlain(plain("a.jpg"))
        tag("private", "h", isHidden = true)
        tag("trip", "h", "id-a.jpg")
        encrypted.unlock(encryptedItem("one", "hidden.jpg", fileId = "h"))
        assertEquals(listOf("a.jpg"), library.getAllFiles().names())
        assertEquals(listOf("a.jpg"), library.observeFiles(SortOrder.NAME_ASCENDING).first().names())
        assertEquals(listOf("a.jpg"), library.searchFilesByTags(listOf("trip"), matchAllIncluded = false).names())
        assertEquals(listOf("hidden.jpg"), library.searchFilesByTags(listOf("private"), matchAllIncluded = false).names())
    }

    @Test fun `untagged files include encrypted ones without a tag`() = runBlocking {
        addPlain(plain("a.jpg"), plain("tagged.jpg"))
        tag("trip", "id-tagged.jpg", "f1")
        encrypted.unlock(encryptedItem("one", "tagged too.jpg", fileId = "f1"), encryptedItem("two", "b.jpg"))
        assertEquals(listOf("a.jpg", "b.jpg"), library.getUntaggedFiles().names())
    }

    @Test fun `a tag search finds encrypted files by all, any and excluded tags`() = runBlocking {
        addPlain(plain("a.jpg"))
        tag("trip", "id-a.jpg", "f1", "f2")
        tag("beach", "f1")
        encrypted.unlock(encryptedItem("one", "1.jpg", fileId = "f1"), encryptedItem("two", "2.jpg", fileId = "f2"))
        assertEquals(listOf("1.jpg", "2.jpg", "a.jpg"), library.searchFilesByTags(listOf("trip"), matchAllIncluded = true).names())
        assertEquals(listOf("1.jpg"), library.searchFilesByTags(listOf("trip", "beach"), matchAllIncluded = true).names())
        assertEquals(listOf("2.jpg", "a.jpg"), library.searchFilesByTags(listOf("trip"), listOf("beach"), false).names())
    }

    @Test fun `folders list encrypted files where they came from, with their tags`() = runBlocking {
        addPlain(plain("a.jpg", parent = "/r/Trips"))
        tag("trip", "f1")
        encrypted.unlock(encryptedItem("one", "1.jpg", "Trips", "f1"), encryptedItem("two", "2.jpg", "Trips/2024"))
        val files = library.getFilesWithTagsInDirectory("/r/Trips")
        assertEquals(listOf("1.jpg", "a.jpg"), files.map { it.file }.names())
        assertEquals(listOf("trip"), files.single { it.file.name == "1.jpg" }.tags.map { it.tagName })
        assertEquals(listOf("1.jpg", "2.jpg"), library.encryptedFilesIn(listOf("/r/Trips", "/r/Trips/2024")).names())
    }

    @Test fun `one file is read again by its uri and is gone once locked`() = runBlocking {
        tag("trip", "f1")
        encrypted.unlock(encryptedItem("one", fileId = "f1"))
        val file = library.encryptedFiles.value.single()
        assertEquals(listOf("trip"), library.getFileWithTags(file)?.tags?.map { it.tagName })
        assertEquals(file, library.getFileWithTagsByUri(uri("one"))?.file)
        encrypted.lock()
        assertNull(library.getFileWithTags(file))
        assertNull(library.getFileWithTagsByUri(uri("one")))
    }

    @Test fun `counts add encrypted files and take them off the absent ones`() = runBlocking {
        addPlain(plain("a.jpg"), plain("b.jpg", id = "same"))
        // f1 twice encrypted, "same" plain and encrypted, "out" on a card that is out
        val trip = tag("trip", "id-a.jpg", "same", "f1", "out")
        encrypted.unlock(
            encryptedItem("one", fileId = "f1"), encryptedItem("two", fileId = "f1"), encryptedItem("three", fileId = "same")
        )
        val open = library.fileCountPerTag().first().single { it.tagId == trip }
        assertEquals(5, open.fileCount)
        assertEquals(1, open.absentFileCount)
        assertEquals(open.fileCount, library.searchFilesByTags(listOf("trip"), matchAllIncluded = true).size)
        encrypted.lock()
        val locked = library.fileCountPerTag().first().single { it.tagId == trip }
        assertEquals(2, locked.fileCount)
        assertEquals(2, locked.absentFileCount)
    }

    @Test fun `locked or switched off the lists hold exactly the plain files`() = runBlocking {
        val file = plain("a.jpg")
        addPlain(file)
        tag("trip", "id-a.jpg", "f1")
        suspend fun assertOnlyPlain() {
            assertTrue(library.encryptedFiles.value.isEmpty())
            assertEquals(listOf(file), library.observeFiles(SortOrder.SIZE_LARGEST).first())
            assertEquals(listOf(file), library.getAllFiles())
            assertEquals(listOf(file), library.searchFilesByTags(listOf("trip"), matchAllIncluded = false))
            assertEquals(listOf(file), library.getFilesWithTagsInDirectory("/r").map { it.file })
        }
        assertOnlyPlain()
        encrypted.unlock(encryptedItem("one", fileId = "f1"))
        assertEquals(2, library.getAllFiles().size)
        library.setShowsEncrypted(false)
        assertFalse(library.showsEncrypted.first())
        assertOnlyPlain()
        library.setShowsEncrypted(true)
        assertEquals(2, library.getAllFiles().size)
        encrypted.lock()
        assertOnlyPlain()
    }

    // ====== changes ======

    private suspend fun addOnDisk(name: String, id: String): FileEntity {
        val file = temporary.newFile(name).apply { writeText("content of $id") }
        return plain(name, id, parent = file.parent!!).also { addPlain(it) }
    }

    @Test fun `deleting takes each kind its own way`() = runBlocking {
        val file = addOnDisk("a.jpg", "f1")
        encrypted.unlock(encryptedItem("one"), encryptedItem("two"))
        val one = library.encryptedFiles.value.single { it.uri == uri("one") }
        library.deleteFiles(listOf(file, one))
        coVerify(exactly = 1) { encrypted.repository.delete(listOf("one")) }
        assertFalse(java.io.File(file.uri).exists())
        assertTrue(db.fileDao().getAllFiles().isEmpty())
    }

    @Test fun `one kind failing does not keep the other from being deleted`() = runBlocking {
        encrypted.unlock(encryptedItem("one"))
        val one = library.encryptedFiles.value.single()
        try {
            library.deleteFiles(listOf(plain("not on disk.jpg"), one))
            fail()
        } catch (_: Exception) {
        }
        coVerify(exactly = 1) { encrypted.repository.delete(listOf("one")) }

        coEvery { encrypted.repository.delete(any()) } returns
            batch(failed = listOf(NotMoved("one.jpg", NotMovedReason.FAILED)))
        val file = addOnDisk("a.jpg", "f1")
        try {
            library.deleteFiles(listOf(file, one))
            fail()
        } catch (e: EncryptedDeleteFailedException) {
            assertEquals(1, e.count)
        }
        assertFalse(java.io.File(file.uri).exists())
    }

    @Test fun `deleting the plain twin keeps the tags of the encrypted copy`() = runBlocking {
        val twin = addOnDisk("a.jpg", "same")
        val other = addOnDisk("b.jpg", "other")
        val trip = tag("trip", "same", "other")
        encrypted.unlock(encryptedItem("one", fileId = "same"))
        library.deleteFiles(listOf(twin, other))
        assertEquals(listOf(trip), db.fileTagCrossRefDao().getTagIdsByFileId("same"))
        assertEquals(emptyList<Long>(), db.fileTagCrossRefDao().getTagIdsByFileId("other"))
    }

    @Test fun `kept tags survive a failing change, but not the tag's own deletion`() = runBlocking {
        val trip = tag("trip", "f1")
        val gone = tag("gone", "f1")
        encrypted.unlock(encryptedItem("one", fileId = "f1"))
        try {
            library.keepingEncryptedTags {
                db.fileTagCrossRefDao().deleteFileTagCrossRefsByFileId("f1")
                db.tagDao().deleteTag(db.tagDao().getTagById(gone)!!)
                throw IllegalStateException("stopped halfway")
            }
            fail()
        } catch (_: IllegalStateException) {
        }
        assertEquals(listOf(trip), db.fileTagCrossRefDao().getTagIdsByFileId("f1"))
    }

    @Test fun `no encrypted file ever gets a row`() = runBlocking {
        val file = plain("a.jpg")
        addPlain(file)
        tag("trip", "id-a.jpg", "f1")
        encrypted.unlock(encryptedItem("one", fileId = "f1"), encryptedItem("two"))
        SortOrder.entries.forEach { library.observeFiles(it).first() }
        library.getAllFiles()
        library.getUntaggedFiles()
        library.searchFilesByTags(listOf("trip"), matchAllIncluded = true)
        library.getFilesWithTagsInDirectory("/r")
        library.fileCountPerTag().first()
        library.encryptedFiles.value.forEach { library.getFileWithTags(it) }
        library.keepingEncryptedTags { }
        assertEquals(listOf(file), db.fileDao().getAllFiles())
    }
}
