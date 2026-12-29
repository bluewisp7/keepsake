package app.keepsake.gallery.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.keepsake.gallery.data.cache.CacheManager
import app.keepsake.gallery.data.database.AppDatabase
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileHashCacheEntity
import app.keepsake.gallery.data.encrypted.EncryptedFolder
import app.keepsake.gallery.data.repository.move.DestinationEntry
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.File
import java.io.FileNotFoundException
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

/** The encrypted folder on a real temp tree against an in-memory Room: never listed, never entered, never deleted. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EncryptedFolderHiddenTest {

    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var root: File
    private val thumbnails = mockk<ThumbnailRepository>(relaxed = true)
    private val cache = mockk<CacheManager>(relaxed = true)
    private val hashes = mockk<FileHashRepository>()
    private val scanFolderResolver = mockk<ScanFolderResolver>()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        root = tmp.newFolder("scan")
        coEvery { scanFolderResolver.getScanFolderPath() } returns root.absolutePath
        coEvery { hashes.getFileHash(any()) } answers { firstArg<File>().readText() }
        coEvery { hashes.getCachedHash(any()) } returns null
    }

    @After fun tearDown() = db.close()

    private fun finder() = FileCopyFinder(db.fileHashCacheDao(), db.fileDao(), scanFolderResolver)

    private fun files() = FileRepository(
        db.fileDao(), db.directoryDao(), db.syncDao(), db.fileTagCrossRefDao(), thumbnails, hashes, cache,
        scanFolderResolver, finder(), mockk<Context>(relaxed = true)
    )

    private fun folders() = DirectoryRepository(db.fileDao(), db.directoryDao(), thumbnails, cache, scanFolderResolver, finder())

    private fun write(relative: String): File =
        File(root, relative).apply { parentFile!!.mkdirs(); writeText("id-$relative") }

    private fun addLibrary() {
        write("a.jpg")
        write("trip/b.jpg")
        write("trip/day1/c.mp4")
    }

    /** One at the root, and one deeper as if a parent of an earlier scan folder was picked. */
    private fun addEncryptedFolders(): List<File> {
        val modified = listOf(root, File(root, "trip")).associateWith { it.lastModified() }
        val added = listOf("", "trip/").flatMap { parent ->
            listOf(EncryptedFolder.KEY_FILE_NAME, "1f${EncryptedFolder.MEDIA_SUFFIX}", "sub/2f${EncryptedFolder.METADATA_SUFFIX}")
                .map { write("$parent${EncryptedFolder.DIR_NAME}/$it") }
        }
        // the folder rows carry the time, which adding an entry changes
        modified.forEach { (folder, time) -> folder.setLastModified(time) }
        return added
    }

    private suspend fun fileRows() = db.fileDao().getAllFiles().sortedBy { it.uri }
    private suspend fun directoryRows() = db.directoryDao().getAllDirectories().sortedBy { it.uri }

    private suspend fun directory(relative: String): DirectoryEntity =
        buildDirectoryEntity(File(root, relative).apply { mkdirs() }).also { db.directoryDao().insertDirectories(listOf(it)) }

    private suspend fun addRow(file: File): FileEntity =
        buildFileEntity(file, root.absolutePath, file.readText()).also { db.fileDao().insertFiles(listOf(it)) }

    private inline fun <reified T : Exception> assertRefused(action: () -> Unit) {
        try {
            action()
        } catch (e: Exception) {
            assertTrue("refused with ${e::class.simpleName}", e is T)
            return
        }
        fail("expected a refusal")
    }

    // ====== scan ======

    @Test fun `a rebuild gives the same rows as without the encrypted folder`() = runBlocking {
        addLibrary()
        val repository = files()
        repository.rebuildDatabase(root.absolutePath)
        val expectedFiles = fileRows()
        val expectedDirectories = directoryRows()
        assertEquals(3, expectedFiles.size)

        val encrypted = addEncryptedFolders()
        repository.rebuildDatabase(root.absolutePath)

        assertEquals(expectedFiles, fileRows())
        assertEquals(expectedDirectories, directoryRows())
        // the count and the walk agree, so the progress ends at its total
        assertEquals(3, repository.totalFiles.value)
        assertEquals(3, repository.scanProgress.value)
        encrypted.forEach { coVerify(exactly = 0) { hashes.getFileHash(it) } }
    }

    @Test fun `a sync gives the same rows as a rebuild without the encrypted folder`() = runBlocking {
        addLibrary()
        files().rebuildDatabase(root.absolutePath)
        val expectedFiles = fileRows()
        val expectedDirectories = directoryRows()
        files().clearDatabase()

        val encrypted = addEncryptedFolders()
        val result = files().syncScanFolder(root.absolutePath)

        assertEquals(3, result.added)
        assertEquals(expectedFiles, fileRows())
        assertEquals(expectedDirectories, directoryRows())
        encrypted.forEach { coVerify(exactly = 0) { hashes.getFileHash(it) } }
    }

    @Test fun `the new-files count ignores the encrypted folder`() = runBlocking {
        addLibrary()
        files().rebuildDatabase(root.absolutePath)
        addEncryptedFolders()
        write("new.jpg")
        val repository = files()
        repository.checkForNewFiles(root.absolutePath)
        assertEquals(1, repository.newFilesFound.value)
    }

    @Test fun `a sync removes rows that were in the encrypted folder`() = runBlocking {
        addLibrary()
        files().rebuildDatabase(root.absolutePath)
        val expectedFiles = fileRows()
        val expectedDirectories = directoryRows()
        val encrypted = addEncryptedFolders()
        encrypted.forEach { addRow(it) }
        directory(EncryptedFolder.DIR_NAME)

        val result = files().syncScanFolder(root.absolutePath)

        assertEquals(encrypted.size, result.removed)
        assertEquals(expectedFiles, fileRows())
        assertEquals(expectedDirectories, directoryRows())
        assertTrue(encrypted.all { it.exists() })
    }

    @Test fun `a file that only has the name is scanned like any other`() = runBlocking {
        write("trip/${EncryptedFolder.DIR_NAME}")
        files().rebuildDatabase(root.absolutePath)
        assertEquals(1, fileRows().size)
    }

    // ====== folder operations ======

    @Test fun `deleting a folder with an encrypted folder in it is refused and deletes nothing`() = runBlocking {
        addLibrary()
        files().rebuildDatabase(root.absolutePath)
        val encrypted = addEncryptedFolders()
        val expectedFiles = fileRows()

        for (relative in listOf("", "trip", EncryptedFolder.DIR_NAME)) {
            assertRefused<HoldsEncryptedFilesException> { folders().deleteDirectory(buildDirectoryEntity(File(root, relative))) }
        }

        assertTrue(encrypted.all { it.exists() })
        assertTrue(File(root, "trip/day1/c.mp4").exists())
        assertEquals(expectedFiles, fileRows())
        // a folder without one still goes
        folders().deleteDirectory(buildDirectoryEntity(File(root, "trip/day1")))
        assertFalse(File(root, "trip/day1").exists())
    }

    @Test fun `nothing can be renamed or moved onto the reserved name`() = runBlocking {
        val trip = directory("trip")
        directory("dest")
        val file = addRow(write("trip/b.jpg"))

        for (name in listOf(EncryptedFolder.DIR_NAME, EncryptedFolder.DIR_NAME.uppercase())) {
            assertRefused<ReservedNameException> { folders().renameDirectory(trip.uri, name) }
            assertRefused<ReservedNameException> { files().renameFile(file, name) }
            assertRefused<ReservedNameException> { folders().moveDirectory(trip, File(root, "dest").path, name) }
        }
        assertTrue(File(root, "trip/b.jpg").exists())
        assertEquals(listOf(file), fileRows())
    }

    @Test fun `nothing moves into or out of the encrypted folder`() = runBlocking {
        val file = addRow(write("a.jpg"))
        val trip = directory("trip")
        addEncryptedFolders()
        val encryptedFolder = File(root, EncryptedFolder.DIR_NAME)

        for (destination in listOf(encryptedFolder.path, File(encryptedFolder, "sub").path)) {
            assertRefused<FileNotFoundException> { folders().getDestinationEntries(destination) }
            assertRefused<FileNotFoundException> { folders().moveDirectory(trip, destination) }
            assertRefused<FileNotFoundException> { files().moveFile(file, destination) }
            assertRefused<FileNotFoundException> { files().replaceFile(file, destination, "1f.data") }
        }
        val stale = buildDirectoryEntity(encryptedFolder)
        assertRefused<FileNotFoundException> { folders().renameDirectory(stale.uri, "open") }
        assertRefused<FileNotFoundException> { folders().moveDirectory(stale, trip.uri) }
        assertTrue(File(root, "a.jpg").exists())
        assertTrue(File(encryptedFolder, "1f.data").exists())
    }

    @Test fun `the destination of a move does not list the encrypted folder`() = runBlocking {
        write("a.jpg")
        addEncryptedFolders()
        assertEquals(
            setOf(DestinationEntry("a.jpg", isDirectory = false), DestinationEntry("trip", isDirectory = true)),
            folders().getDestinationEntries(root.absolutePath).toSet()
        )
    }

    @Test fun `a deleted file's row never moves to a copy in the encrypted folder`() = runBlocking {
        val file = write("a.jpg")
        val row = addRow(file)
        val copy = File(root, "${EncryptedFolder.DIR_NAME}/a.jpg").apply { parentFile!!.mkdirs(); writeText(row.fileId) }
        db.fileHashCacheDao().insertHash(FileHashCacheEntity("${copy.absolutePath}-${copy.lastModified()}", row.fileId))
        assertNull(files().deleteFile(row))
        assertTrue(fileRows().isEmpty())
    }

    @Test fun `the encrypted folder cannot be the scan folder`() {
        for (path in listOf("/x/${EncryptedFolder.DIR_NAME}", "/x/${EncryptedFolder.DIR_NAME}/sub")) {
            assertEquals(ScanFolderStatus.Unavailable, ScanFolderStatus.classify(true, path, isDirectory = true, canList = true))
        }
        assertEquals(
            ScanFolderStatus.Available("/x${EncryptedFolder.DIR_NAME}"),
            ScanFolderStatus.classify(true, "/x${EncryptedFolder.DIR_NAME}", isDirectory = true, canList = true)
        )
    }
}
