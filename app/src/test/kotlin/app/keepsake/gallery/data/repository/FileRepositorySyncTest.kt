package app.keepsake.gallery.data.repository

import android.content.Context
import app.keepsake.gallery.data.cache.CacheManager
import app.keepsake.gallery.data.database.dao.DirectoryDao
import app.keepsake.gallery.data.database.dao.FileDao
import app.keepsake.gallery.data.database.dao.FileTagCrossRefDao
import app.keepsake.gallery.data.database.dao.SyncDao
import app.keepsake.gallery.data.database.entity.FileEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileRepositorySyncTest {

    @get:Rule val tmp = TemporaryFolder()

    private val fileDao = mockk<FileDao>(relaxed = true)
    private val directoryDao = mockk<DirectoryDao>(relaxed = true)
    private val syncDao = mockk<SyncDao>(relaxed = true)
    private val thumbs = mockk<ThumbnailRepository>(relaxed = true)
    private val hashes = mockk<FileHashRepository>()
    private val cache = mockk<CacheManager>(relaxed = true)
    private lateinit var repo: FileRepository

    @Before fun setUp() {
        coEvery { hashes.getFileHash(any()) } answers { "id-" + firstArg<File>().name }
        coEvery { fileDao.getAllFiles() } returns emptyList()
        coEvery { directoryDao.getAllDirectories() } returns emptyList()
        every { thumbs.thumbnailExists(any()) } returns false
        repo = FileRepository(
            fileDao, directoryDao, syncDao, mockk<FileTagCrossRefDao>(relaxed = true), thumbs, hashes, cache,
            mockk<ScanFolderResolver>(relaxed = true), mockk(), mockk<Context>(relaxed = true)
        )
    }

    @Test fun `missing scan folder aborts with no writes`() {
        try {
            runBlocking { repo.syncScanFolder(File(tmp.root, "nope").absolutePath) }
            fail("expected an error")
        } catch (e: IllegalStateException) {
            // expected
        }
        coVerify(exactly = 0) { syncDao.applySync(any()) }
        coVerify(exactly = 0) { cache.clearAllCaches() }
        assertEquals(false, repo.isRebuilding.value)
    }

    @Test fun `a file instead of a folder aborts too`() {
        val f = tmp.newFile("x.jpg")
        try {
            runBlocking { repo.syncScanFolder(f.absolutePath) }
            fail("expected an error")
        } catch (e: IllegalStateException) {
        }
        coVerify(exactly = 0) { syncDao.applySync(any()) }
    }

    @Test fun `sync applies the plan, clears caches and requests thumbnails only for new media`() = runBlocking {
        tmp.newFile("a.jpg"); tmp.newFile("notes.txt")
        val existing = FileEntity(
            "id-b.jpg", File(tmp.root, "b.jpg").absolutePath, "b.jpg", "image/jpg", tmp.root.absolutePath,
            "b.jpg", 1, 1, 0
        )
        val b = tmp.newFile("b.jpg")
        b.setLastModified(1); // stat differs from the row's size/mtime? make it identical
        val row = existing.copy(modifiedTime = b.lastModified(), createdTime = b.lastModified(), size = b.length(), parentUri = tmp.root.absolutePath)
        coEvery { fileDao.getAllFiles() } returns listOf(row)
        every { thumbs.thumbnailExists("id-b.jpg") } returns true

        val result = repo.syncScanFolder(tmp.root.absolutePath)

        assertEquals(2, result.added) // a.jpg and notes.txt
        assertEquals(0, result.removed)
        val plan = slot<app.keepsake.gallery.data.repository.sync.SyncPlan>()
        coVerify(exactly = 1) { syncDao.applySync(capture(plan)) }
        assertEquals(setOf("id-a.jpg", "id-notes.txt"), plan.captured.inserts.map { it.fileId }.toSet())
        verify(exactly = 1) { thumbs.generateAndSaveImageThumbnail(any(), "id-a.jpg") }
        verify(exactly = 0) { thumbs.generateAndSaveImageThumbnail(any(), "id-b.jpg") }
        verify(exactly = 0) { thumbs.generateAndSaveImageThumbnail(any(), "id-notes.txt") }
        coVerify(exactly = 1) { cache.clearAllCaches() }
        assertEquals(false, repo.isRebuilding.value)
        assertEquals(false, repo.isSyncing.value)
    }

    @Test fun `an existing row missing its thumbnail gets one`() = runBlocking {
        val a = tmp.newFile("a.jpg")
        val row = FileEntity("id-a.jpg", a.absolutePath, "a.jpg", "image/jpg", tmp.root.absolutePath, "a.jpg", a.lastModified(), a.lastModified(), a.length())
        coEvery { fileDao.getAllFiles() } returns listOf(row)
        every { thumbs.thumbnailExists("id-a.jpg") } returns false
        repo.syncScanFolder(tmp.root.absolutePath)
        verify(exactly = 1) { thumbs.generateAndSaveImageThumbnail(any(), "id-a.jpg") }
    }

    @Test fun `mass removal asks first and writes nothing`() = runBlocking {
        val rows = (1..300).map {
            FileEntity("f$it", "/gone/f$it.jpg", "f$it.jpg", "image/jpg", "/gone", "f$it.jpg", 1, 1, 1)
        }
        coEvery { fileDao.getAllFiles() } returns rows
        val result = repo.syncScanFolder(tmp.root.absolutePath)
        assertTrue(result.needsConfirmation)
        assertEquals(300, result.removed)
        coVerify(exactly = 0) { syncDao.applySync(any()) }
        val confirmed = repo.syncScanFolder(tmp.root.absolutePath, confirmMassRemoval = true)
        assertEquals(300, confirmed.removed)
        coVerify(exactly = 1) { syncDao.applySync(any()) }
    }

    @Test fun `a running sync rejects a second sync and holds the rebuild guard`() = runBlocking {
        tmp.newFile("a.jpg")
        val gate = CompletableDeferred<Unit>()
        coEvery { hashes.getFileHash(any()) } coAnswers { gate.await(); "id" }
        val first = async(kotlinx.coroutines.Dispatchers.Default) { repo.syncScanFolder(tmp.root.absolutePath) }
        while (!repo.isSyncing.value) kotlinx.coroutines.delay(5)
        try {
            repo.syncScanFolder(tmp.root.absolutePath)
            fail("expected a busy error")
        } catch (e: IllegalStateException) {
        }
        // a rebuild checks this same flag first, so it can't start while the sync runs
        assertTrue(repo.isRebuilding.value)
        gate.complete(Unit)
        first.await()
        Unit
    }
}
