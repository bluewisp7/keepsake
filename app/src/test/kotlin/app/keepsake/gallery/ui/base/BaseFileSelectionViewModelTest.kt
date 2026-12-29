package app.keepsake.gallery.ui.base

import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.encrypted.EncryptedFolder
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.data.repository.EncryptedBatchResult
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.HoldsEncryptedFilesException
import app.keepsake.gallery.data.repository.LibraryFiles
import app.keepsake.gallery.data.repository.NotMoved
import app.keepsake.gallery.data.repository.NotMovedReason
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.data.repository.move.ConflictChoice
import app.keepsake.gallery.data.repository.move.DestinationEntry
import app.keepsake.gallery.data.repository.move.MoveStep
import app.keepsake.gallery.testing.TestEncryptedItems
import app.keepsake.gallery.testing.encryptedItem
import app.keepsake.gallery.testing.testLibraryFiles
import app.keepsake.gallery.utils.AppStrings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric only for android.util.Log, which AppLog.e calls on every error
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class BaseFileSelectionViewModelTest {

    // unconfined: every launch and the "IO" part run to completion before the call returns
    private val dispatcher = UnconfinedTestDispatcher()
    private val fileRepository = mockk<FileRepository>(relaxed = true)
    private val directoryRepository = mockk<DirectoryRepository>(relaxed = true)
    private val tagRepository = mockk<TagRepository>(relaxed = true)
    private val appStrings = mockk<AppStrings>()
    private val encrypted = TestEncryptedItems()
    private lateinit var libraryFiles: LibraryFiles
    private lateinit var viewModel: TestViewModel

    private class TestViewModel(
        fileRepository: FileRepository,
        directoryRepository: DirectoryRepository,
        tagRepository: TagRepository,
        libraryFiles: LibraryFiles,
        appStrings: AppStrings,
        ioDispatcher: kotlinx.coroutines.CoroutineDispatcher
    ) : BaseFileSelectionViewModel(fileRepository, directoryRepository, tagRepository, libraryFiles, appStrings, ioDispatcher) {
        var fileOperations = 0
        var dirOperations = 0
        var tagOperations = 0
        override fun onAfterFileOperation() { fileOperations++ }
        override fun onAfterDirOperation() { dirOperations++ }
        override fun onAfterTagOperation() { tagOperations++ }
    }

    private val dest = "/r/dest"

    private fun file(name: String, parent: String = "/r/src", id: String = "id-$parent/$name") = FileEntity(
        fileId = id, uri = "$parent/$name", name = name, mimeType = "image/jpeg", parentUri = parent,
        relativePath = "$parent/$name".removePrefix("/r/"), createdTime = 1, modifiedTime = 1, size = 1
    )

    private fun folder(name: String, parent: String = "/r/src") = DirectoryEntity("$parent/$name", name, parent, 1, 1, 0)

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { appStrings.get(any(), *anyVararg()) } answers { "string-${firstArg<Int>()}" }
        every { appStrings.getQuantity(any(), any(), *anyVararg()) } answers { "plural-${firstArg<Int>()}-${secondArg<Int>()}" }
        coEvery { directoryRepository.getDestinationEntries(any()) } returns emptyList()
        coEvery { fileRepository.deleteFiles(any()) } returns emptyList()
        coEvery { directoryRepository.deleteDirectory(any()) } returns emptyList()
        libraryFiles = testLibraryFiles(fileRepository, tagRepository, encrypted)
        viewModel = TestViewModel(fileRepository, directoryRepository, tagRepository, libraryFiles, appStrings, dispatcher)
    }

    @After fun tearDown() = Dispatchers.resetMain()

    // ====== selection ======

    @Test fun `toggling selects once and deselects`() {
        val a = file("a.jpg")
        viewModel.toggleFileSelection(a, true)
        viewModel.toggleFileSelection(a, true)
        assertEquals(listOf(a), viewModel.selectedFiles.value)
        viewModel.toggleFileSelection(a, false)
        assertEquals(emptyList<FileEntity>(), viewModel.selectedFiles.value)
    }

    @Test fun `select all replaces the selection and clear empties files and folders`() {
        val files = listOf(file("a.jpg"), file("b.jpg"))
        viewModel.toggleFileSelection(file("c.jpg"), true)
        viewModel.selectAllFiles(files)
        assertEquals(files, viewModel.selectedFiles.value)
        viewModel.toggleDirectorySelection(folder("x"), true)
        viewModel.clearSelection()
        assertEquals(emptyList<FileEntity>(), viewModel.selectedFiles.value)
        assertEquals(emptyList<DirectoryEntity>(), viewModel.selectedDirectories.value)
    }

    @Test fun `a range from an unselected anchor selects, from a selected anchor deselects`() {
        val (a, b, c) = listOf(file("a.jpg"), file("b.jpg"), file("c.jpg"))
        viewModel.startRangeSelection(a)
        viewModel.updateRangeSelection(listOf(a, b, c))
        viewModel.endRangeSelection()
        assertEquals(setOf(a, b, c), viewModel.selectedFiles.value.toSet())

        viewModel.startRangeSelection(b)
        viewModel.updateRangeSelection(listOf(b, c))
        viewModel.endRangeSelection()
        assertEquals(listOf(a), viewModel.selectedFiles.value)

        // after the gesture ended an update changes nothing
        viewModel.updateRangeSelection(listOf(a, b, c))
        assertEquals(listOf(a), viewModel.selectedFiles.value)
    }

    // ====== tags ======

    @Test fun `adding tags to the selection tags every file, clears and reloads`() {
        val files = listOf(file("a.jpg"), file("b.jpg"))
        viewModel.selectAllFiles(files)
        viewModel.addTagToSelectedFiles(listOf("trip", "beach"))
        // one write for the whole selection, not one per file and tag
        coVerify(exactly = 1) { tagRepository.addTagsToFiles(files.map { it.fileId }, listOf("trip", "beach")) }
        assertTrue(viewModel.selectedFiles.value.isEmpty())
        assertEquals(1, viewModel.tagOperations)
        assertNull(viewModel.errorMessage.value)
    }

    @Test fun `a failed tag add keeps the selection and shows an error`() {
        val files = listOf(file("a.jpg"))
        coEvery { tagRepository.addTagsToFiles(any(), any()) } throws IllegalStateException("boom")
        viewModel.selectAllFiles(files)
        viewModel.addTagToSelectedFiles(listOf("trip"))
        assertEquals(files, viewModel.selectedFiles.value)
        assertEquals(0, viewModel.tagOperations)
        assertNotNull(viewModel.errorMessage.value)
        viewModel.clearErrorMessage()
        assertNull(viewModel.errorMessage.value)
    }

    @Test fun `a failed tag add on one file shows an error instead of crashing`() {
        coEvery { tagRepository.addTagsToFiles(any(), any()) } throws IllegalStateException("boom")
        viewModel.addTagToSingleFile(file("a.jpg"), listOf("trip"))
        assertNotNull(viewModel.errorMessage.value)
        assertEquals(0, viewModel.tagOperations)
    }

    @Test fun `removing a tag from the selection removes it from each file`() {
        val files = listOf(file("a.jpg"), file("b.jpg"))
        val tag = TagEntity(tagId = 7, tagName = "trip")
        viewModel.selectAllFiles(files)
        viewModel.removeTagFromSelectedFiles(tag)
        coVerify(exactly = 1) { tagRepository.removeTagFromFiles(files.map { it.fileId }, 7) }
        assertTrue(viewModel.selectedFiles.value.isEmpty())
        assertEquals(1, viewModel.tagOperations)
    }

    @Test fun `tagging a folder tags the files of its whole subtree in one write`() {
        val sub = folder("sub", parent = "/r/src/top")
        val top = folder("top")
        coEvery { directoryRepository.getAllDirectories() } returns listOf(top, sub, folder("other"))
        coEvery { directoryRepository.getFilesInDirectory(top.uri) } returns listOf(file("a.jpg", top.uri, "a"))
        coEvery { directoryRepository.getFilesInDirectory(sub.uri) } returns listOf(file("b.jpg", sub.uri, "b"))
        viewModel.toggleDirectorySelection(top, true)
        viewModel.addTagToSelectedDirectories(listOf("trip"))
        coVerify(exactly = 1) { tagRepository.addTagsToFiles(listOf("a", "b"), listOf("trip")) }
        assertTrue(viewModel.selectedDirectories.value.isEmpty())
        assertEquals(1, viewModel.tagOperations)
    }

    @Test fun `tags of the selection are distinct and sorted by name`() = kotlinx.coroutines.test.runTest(dispatcher) {
        val a = file("a.jpg")
        val b = file("b.jpg")
        val trip = TagEntity(tagId = 1, tagName = "trip")
        val beach = TagEntity(tagId = 2, tagName = "beach")
        coEvery { tagRepository.getFileWithTagsById(a.fileId) } returns FileWithTags(a, listOf(trip, beach))
        coEvery { tagRepository.getFileWithTagsById(b.fileId) } returns FileWithTags(b, listOf(trip))
        viewModel.selectAllFiles(listOf(a, b))
        assertEquals(listOf(beach, trip), viewModel.tagsOfSelectedFiles())
    }

    // ====== delete ======

    @Test fun `delete clears the selection and reloads`() {
        viewModel.selectAllFiles(listOf(file("a.jpg")))
        viewModel.deleteSelectedFiles()
        coVerify { fileRepository.deleteFiles(listOf(file("a.jpg"))) }
        assertTrue(viewModel.selectedFiles.value.isEmpty())
        assertEquals(1, viewModel.fileOperations)
    }

    @Test fun `deleting a file whose copy remains says so`() {
        coEvery { fileRepository.deleteFiles(any()) } returns listOf(file("a.jpg", parent = "/r/Holidays"))
        viewModel.selectAllFiles(listOf(file("a.jpg")))
        viewModel.deleteSelectedFiles()
        assertEquals("string-${app.keepsake.gallery.R.string.copy_remains}", viewModel.errorMessage.value)
        verify { appStrings.get(app.keepsake.gallery.R.string.copy_remains, "Holidays") }
    }

    @Test fun `several remaining copies are counted, those deleted later in the same batch are not`() {
        fun copy(id: String, parent: String) = file("$id.jpg", parent, id)
        val other = folder("other")
        // the first step leaves a row in "other", which is deleted next and leaves a further copy of one file
        coEvery { fileRepository.deleteFiles(any()) } returns listOf(copy("1", trip.uri), copy("2", other.uri), copy("3", "/r/x"))
        coEvery { directoryRepository.deleteDirectory(trip) } returns emptyList()
        coEvery { directoryRepository.deleteDirectory(other) } returns listOf(copy("2", "/r/y"))
        viewModel.selectAllFiles(listOf(loose))
        viewModel.toggleDirectorySelection(trip, true)
        viewModel.toggleDirectorySelection(other, true)
        viewModel.deleteSelection()
        assertEquals("plural-${app.keepsake.gallery.R.plurals.copies_remain}-2", viewModel.errorMessage.value)
    }

    @Test fun `a failed delete shows the error and still reloads`() {
        coEvery { fileRepository.deleteFiles(any()) } throws Exception("Failed to delete 1 file(s): a.jpg")
        viewModel.selectAllFiles(listOf(file("a.jpg")))
        viewModel.deleteSelectedFiles()
        assertEquals("Failed to delete 1 file(s): a.jpg", viewModel.errorMessage.value)
        assertEquals(1, viewModel.fileOperations)
    }

    @Test fun `deleting folders reports each failure and forgets the deleted ones`() {
        val ok = folder("ok")
        val bad = folder("bad")
        viewModel.setDirectoryExpanded(ok.uri, true)
        coEvery { directoryRepository.deleteDirectory(bad) } throws Exception("busy")
        viewModel.toggleDirectorySelection(ok, true)
        viewModel.toggleDirectorySelection(bad, true)
        viewModel.deleteSelection()
        assertEquals("bad: busy", viewModel.errorMessage.value)
        assertFalse(viewModel.expandedStateMap.containsKey(ok.uri))
        assertEquals(1, viewModel.dirOperations)
        assertTrue(viewModel.selectedDirectories.value.isEmpty())
    }

    // ====== move ======

    private fun capturedMoves(): List<Pair<FileEntity, MoveStep>> {
        val planned = slot<List<Pair<FileEntity, MoveStep>>>()
        coVerify { fileRepository.moveFiles(capture(planned), dest) }
        return planned.captured
    }

    @Test fun `a move without clashes asks nothing and moves every file`() {
        val files = listOf(file("a.jpg"), file("b.jpg"))
        viewModel.selectAllFiles(files)
        viewModel.moveSelectedFiles(dest)
        assertNull(viewModel.moveConflict.value)
        assertEquals(files.map { it to MoveStep.Move(it.uri, it.name) }, capturedMoves())
        assertTrue(viewModel.selectedFiles.value.isEmpty())
        assertEquals(true, viewModel.expandedStateMap[dest])
        assertEquals(1, viewModel.fileOperations)
    }

    @Test fun `a clash is asked first and keep both moves under the free name`() {
        val a = file("a.jpg")
        coEvery { directoryRepository.getDestinationEntries(dest) } returns listOf(DestinationEntry("a.jpg", false))
        viewModel.selectAllFiles(listOf(a))
        viewModel.moveSelectedFiles(dest)

        val prompt = viewModel.moveConflict.value!!
        assertEquals("a.jpg", prompt.clash.existingName)
        assertEquals("dest", prompt.destinationName)
        coVerify(exactly = 0) { fileRepository.moveFiles(any(), any()) }

        viewModel.resolveMoveConflict(ConflictChoice.KEEP_BOTH, applyToAll = false)
        assertNull(viewModel.moveConflict.value)
        assertEquals(listOf(a to MoveStep.Move(a.uri, "a (1).jpg")), capturedMoves())
    }

    @Test fun `the replace question carries the tags that would be lost`() {
        val a = file("a.jpg")
        coEvery { directoryRepository.getDestinationEntries(dest) } returns listOf(DestinationEntry("a.jpg", false))
        coEvery { fileRepository.countTagsLostByReplacing(a, dest, "a.jpg") } returns 3
        viewModel.selectAllFiles(listOf(a))
        viewModel.moveSelectedFiles(dest)
        assertEquals(3, viewModel.moveConflict.value!!.tagsLostByReplacing)
        viewModel.resolveMoveConflict(ConflictChoice.REPLACE, applyToAll = false)
        assertEquals(listOf(a to MoveStep.Replace(a.uri, "a.jpg")), capturedMoves())
    }

    @Test fun `cancel moves nothing and keeps the selection`() {
        val a = file("a.jpg")
        coEvery { directoryRepository.getDestinationEntries(dest) } returns listOf(DestinationEntry("a.jpg", false))
        viewModel.selectAllFiles(listOf(a))
        viewModel.moveSelectedFiles(dest)
        viewModel.cancelMove()
        assertNull(viewModel.moveConflict.value)
        coVerify(exactly = 0) { fileRepository.moveFiles(any(), any()) }
        assertEquals(listOf(a), viewModel.selectedFiles.value)
        // a late answer after cancelling does nothing
        viewModel.resolveMoveConflict(ConflictChoice.KEEP_BOTH, applyToAll = false)
        coVerify(exactly = 0) { fileRepository.moveFiles(any(), any()) }
    }

    @Test fun `apply to all answers the remaining clashes`() {
        val files = listOf(file("a.jpg"), file("b.jpg"), file("c.jpg"))
        coEvery { directoryRepository.getDestinationEntries(dest) } returns
            listOf(DestinationEntry("a.jpg", false), DestinationEntry("b.jpg", false))
        viewModel.selectAllFiles(files)
        viewModel.moveSelectedFiles(dest)
        assertEquals(2, viewModel.moveConflict.value!!.clashesLeft)
        viewModel.resolveMoveConflict(ConflictChoice.SKIP, applyToAll = true)
        assertNull(viewModel.moveConflict.value)
        assertEquals(
            listOf(
                files[0] to MoveStep.Skip(files[0].uri),
                files[1] to MoveStep.Skip(files[1].uri),
                files[2] to MoveStep.Move(files[2].uri, "c.jpg")
            ),
            capturedMoves()
        )
    }

    @Test fun `an unreadable destination shows an error and moves nothing`() {
        coEvery { directoryRepository.getDestinationEntries(dest) } throws java.io.FileNotFoundException("Destination folder not found")
        viewModel.selectAllFiles(listOf(file("a.jpg")))
        viewModel.moveSelectedFiles(dest)
        assertEquals("Destination folder not found", viewModel.errorMessage.value)
        coVerify(exactly = 0) { fileRepository.moveFiles(any(), any()) }
    }

    @Test fun `a failed move shows the error and still reloads`() {
        coEvery { fileRepository.moveFiles(any(), any()) } throws Exception("Failed to move 1 file(s): a.jpg")
        viewModel.selectAllFiles(listOf(file("a.jpg")))
        viewModel.moveSelectedFiles(dest)
        assertEquals("Failed to move 1 file(s): a.jpg", viewModel.errorMessage.value)
        assertEquals(1, viewModel.fileOperations)
    }

    @Test fun `folders move under their keep-both name and open folders follow them`() {
        val trip = folder("trip")
        val inner = "${trip.uri}/day1"
        viewModel.setDirectoryExpanded(trip.uri, true)
        viewModel.setDirectoryExpanded(inner, true)
        coEvery { directoryRepository.getDestinationEntries(dest) } returns listOf(DestinationEntry("trip", true))
        viewModel.toggleDirectorySelection(trip, true)
        viewModel.moveSelection(dest)

        val prompt = viewModel.moveConflict.value!!
        assertFalse(prompt.clash.allowsReplace)
        viewModel.resolveMoveConflict(ConflictChoice.KEEP_BOTH, applyToAll = false)

        coVerify { directoryRepository.moveDirectory(trip, dest, "trip (1)") }
        assertEquals(true, viewModel.expandedStateMap["$dest/trip (1)"])
        assertEquals(true, viewModel.expandedStateMap["$dest/trip (1)/day1"])
        assertFalse(viewModel.expandedStateMap.containsKey(trip.uri))
        assertEquals(1, viewModel.dirOperations)
    }

    @Test fun `a skipped folder is not moved`() {
        val trip = folder("trip")
        coEvery { directoryRepository.getDestinationEntries(dest) } returns listOf(DestinationEntry("trip", true))
        viewModel.toggleDirectorySelection(trip, true)
        viewModel.moveSelection(dest)
        viewModel.resolveMoveConflict(ConflictChoice.SKIP, applyToAll = false)
        coVerify(exactly = 0) { directoryRepository.moveDirectory(any(), any(), any()) }
        assertEquals(1, viewModel.dirOperations)
    }

    @Test fun `a refused folder move is reported by name`() {
        val trip = folder("trip")
        coEvery { directoryRepository.moveDirectory(trip, dest, "trip") } throws IllegalArgumentException("Cannot move 'trip' into itself")
        viewModel.toggleDirectorySelection(trip, true)
        viewModel.moveSelection(dest)
        assertEquals("trip: Cannot move 'trip' into itself", viewModel.errorMessage.value)
    }

    @Test fun `refusals that protect the encrypted folder are shown from the string resources`() {
        val reserved = "string-${app.keepsake.gallery.R.string.error_reserved_name}"
        val trip = folder("trip")
        coEvery { directoryRepository.deleteDirectory(trip) } throws HoldsEncryptedFilesException()
        viewModel.toggleDirectorySelection(trip, true)
        viewModel.deleteSelection()
        assertEquals("trip: string-${app.keepsake.gallery.R.string.error_folder_holds_encrypted_files}", viewModel.errorMessage.value)

        viewModel.renameDirectoryWithChecks(trip, EncryptedFolder.DIR_NAME)
        assertEquals(reserved, viewModel.errorMessage.value)

        viewModel.clearErrorMessage()
        viewModel.selectAllFiles(listOf(file("a.jpg")))
        viewModel.renameFilesWithChecks(EncryptedFolder.DIR_NAME)
        assertEquals(reserved, viewModel.errorMessage.value)
        coVerify(exactly = 0) { directoryRepository.renameDirectory(any(), any()) }
        coVerify(exactly = 0) { fileRepository.renameFile(any(), any()) }
    }

    // ====== files and folders selected together ======

    private val trip = folder("trip")
    private val loose = file("a.jpg")
    private val insideTrip = file("b.jpg", parent = "/r/src/trip/day1")
    private val nestedFolder = folder("day1", parent = "/r/src/trip")

    /** A file next to the folder, the folder, and a file and a folder inside it. */
    private fun selectMixed() {
        viewModel.selectAllFiles(listOf(loose, insideTrip))
        viewModel.toggleDirectorySelection(nestedFolder, true)
        viewModel.toggleDirectorySelection(trip, true)
    }

    @Test fun `deleting a mixed selection deletes files and folders, and what lies inside a folder only with it`() {
        selectMixed()
        viewModel.deleteSelection()
        coVerify(exactly = 1) { fileRepository.deleteFiles(listOf(loose)) }
        coVerify(exactly = 1) { directoryRepository.deleteDirectory(any()) }
        coVerify { directoryRepository.deleteDirectory(trip) }
        assertNull(viewModel.errorMessage.value)
        assertTrue(viewModel.selectedFiles.value.isEmpty())
        assertTrue(viewModel.selectedDirectories.value.isEmpty())
        assertEquals(1, viewModel.dirOperations + viewModel.fileOperations)
    }

    @Test fun `a folder whose name only starts the same does not swallow a selected file`() {
        val lookAlike = file("c.jpg", parent = "/r/src/tripx")
        viewModel.selectAllFiles(listOf(lookAlike))
        viewModel.toggleDirectorySelection(trip, true)
        viewModel.deleteSelection()
        coVerify { fileRepository.deleteFiles(listOf(lookAlike)) }
        coVerify { directoryRepository.deleteDirectory(trip) }
    }

    @Test fun `a mixed delete reports the failures of both kinds and still tries the folders`() {
        coEvery { fileRepository.deleteFiles(any()) } throws Exception("Failed to delete 1 file(s): a.jpg")
        coEvery { directoryRepository.deleteDirectory(trip) } throws Exception("busy")
        selectMixed()
        viewModel.deleteSelection()
        assertEquals("Failed to delete 1 file(s): a.jpg\ntrip: busy", viewModel.errorMessage.value)
    }

    @Test fun `moving a mixed selection moves files and folders`() {
        selectMixed()
        viewModel.moveSelection(dest)
        assertEquals(listOf(loose to MoveStep.Move(loose.uri, "a.jpg")), capturedMoves())
        coVerify(exactly = 1) { directoryRepository.moveDirectory(any(), any(), any()) }
        coVerify { directoryRepository.moveDirectory(trip, dest, "trip") }
        assertNull(viewModel.errorMessage.value)
        assertTrue(viewModel.selectedFiles.value.isEmpty())
        assertTrue(viewModel.selectedDirectories.value.isEmpty())
    }

    @Test fun `a mixed move asks about files and folders before anything moves`() {
        coEvery { directoryRepository.getDestinationEntries(dest) } returns
            listOf(DestinationEntry("a.jpg", false), DestinationEntry("trip", true))
        selectMixed()
        viewModel.moveSelection(dest)

        assertEquals("a.jpg", viewModel.moveConflict.value!!.clash.existingName)
        assertEquals(2, viewModel.moveConflict.value!!.clashesLeft)
        viewModel.resolveMoveConflict(ConflictChoice.KEEP_BOTH, applyToAll = false)

        assertEquals("trip", viewModel.moveConflict.value!!.clash.existingName)
        coVerify(exactly = 0) { fileRepository.moveFiles(any(), any()) }
        coVerify(exactly = 0) { directoryRepository.moveDirectory(any(), any(), any()) }
        viewModel.resolveMoveConflict(ConflictChoice.KEEP_BOTH, applyToAll = false)

        assertEquals(listOf(loose to MoveStep.Move(loose.uri, "a (1).jpg")), capturedMoves())
        coVerify { directoryRepository.moveDirectory(trip, dest, "trip (1)") }
    }

    @Test fun `a mixed move reports the failures of both kinds`() {
        coEvery { fileRepository.moveFiles(any(), any()) } throws Exception("Failed to move 1 file(s): a.jpg")
        coEvery { directoryRepository.moveDirectory(any(), any(), any()) } throws Exception("busy")
        selectMixed()
        viewModel.moveSelection(dest)
        assertEquals("Failed to move 1 file(s): a.jpg\ntrip: busy", viewModel.errorMessage.value)
    }

    @Test fun `tagging a mixed selection tags the selected files and everything in the folders, once each`() {
        coEvery { directoryRepository.getAllDirectories() } returns listOf(trip, nestedFolder)
        coEvery { directoryRepository.getFilesInDirectory(trip.uri) } returns emptyList()
        coEvery { directoryRepository.getFilesInDirectory(nestedFolder.uri) } returns listOf(insideTrip)
        selectMixed()
        viewModel.addTagToSelection(listOf("beach"))
        coVerify(exactly = 1) { tagRepository.addTagsToFiles(any(), any()) }
        coVerify(exactly = 1) { tagRepository.addTagsToFiles(listOf(loose.fileId, insideTrip.fileId), listOf("beach")) }
        assertTrue(viewModel.selectedFiles.value.isEmpty())
        assertEquals(1, viewModel.tagOperations)
    }

    // ====== rename ======

    @Test fun `renaming a folder onto a taken name is refused`() {
        val trip = folder("trip")
        coEvery { fileRepository.isFileNameExists("home", "/r/src") } returns true
        viewModel.renameDirectoryWithChecks(trip, "home")
        assertNotNull(viewModel.errorMessage.value)
        coVerify(exactly = 0) { directoryRepository.renameDirectory(any(), any()) }
        assertEquals(0, viewModel.dirOperations)
    }

    @Test fun `a folder name taken in another case shows the folder-name-taken text`() {
        val trip = folder("trip")
        coEvery { fileRepository.isFileNameExists(any(), any()) } returns false
        coEvery { directoryRepository.renameDirectory(any(), any()) } throws app.keepsake.gallery.data.repository.FileNameTakenException("Home")
        viewModel.renameDirectoryWithChecks(trip, "home")
        assertEquals("string-${app.keepsake.gallery.R.string.error_folder_name_taken}", viewModel.errorMessage.value)
        assertEquals(0, viewModel.dirOperations)
    }

    @Test fun `changing only the case of a folder name renames it`() {
        val trip = folder("trip")
        // on shared storage the new case "exists": it is the folder itself
        coEvery { fileRepository.isFileNameExists(any(), any()) } returns true
        viewModel.renameDirectoryWithChecks(trip, "Trip")
        coVerify { directoryRepository.renameDirectory(trip.uri, "Trip") }
        assertEquals(1, viewModel.dirOperations)
    }

    @Test fun `renaming a folder keeps it open at its new uri`() {
        val trip = folder("trip")
        viewModel.setDirectoryExpanded(trip.uri, true)
        coEvery { fileRepository.isFileNameExists(any(), any()) } returns false
        viewModel.renameDirectoryWithChecks(trip, "holiday")
        coVerify { directoryRepository.renameDirectory(trip.uri, "holiday") }
        assertEquals(true, viewModel.expandedStateMap["/r/src/holiday"])
        assertEquals(1, viewModel.dirOperations)
    }

    @Test fun `a single file rename with a free name renames to it`() {
        val a = file("a.jpg")
        coEvery { fileRepository.isFileNameExists("b.jpg", a.parentUri) } returns false
        viewModel.selectAllFiles(listOf(a))
        viewModel.renameFilesWithChecks("b.jpg")
        coVerify { fileRepository.renameFile(a, "b.jpg") }
        assertEquals(1, viewModel.fileOperations)
    }

    @Test fun `a taken name from the repository shows the file-name-taken text`() {
        val a = file("a.jpg")
        coEvery { fileRepository.isFileNameExists(any(), any()) } returns false
        coEvery { fileRepository.renameFile(any(), any()) } throws app.keepsake.gallery.data.repository.FileNameTakenException("B.jpg")
        viewModel.selectAllFiles(listOf(a))
        viewModel.renameFilesWithChecks("b.jpg")
        assertEquals("string-${app.keepsake.gallery.R.string.error_file_name_taken}", viewModel.errorMessage.value)
    }

    @Test fun `changing only the case of a name renames to it instead of adding a suffix`() {
        val a = file("a.jpg")
        // on shared storage the new case "exists": it is the file itself
        coEvery { fileRepository.isFileNameExists(any(), any()) } returns true
        viewModel.selectAllFiles(listOf(a))
        viewModel.renameFilesWithChecks("A.jpg")
        coVerify { fileRepository.renameFile(a, "A.jpg") }
    }

    @Test fun `an invalid name renames nothing and says why`() {
        val invalidName = "string-${app.keepsake.gallery.R.string.error_invalid_name}"
        // "." and ".." always exist, which must not be reported as a taken name
        coEvery { fileRepository.isFileNameExists(any(), any()) } returns true

        viewModel.selectAllFiles(listOf(file("a.jpg")))
        viewModel.renameFilesWithChecks("../b.jpg")
        assertEquals(invalidName, viewModel.errorMessage.value)

        viewModel.clearErrorMessage()
        viewModel.selectAllFiles(listOf(file("a.jpg"), file("b.jpg")))
        viewModel.renameFilesWithChecks("")
        assertEquals(invalidName, viewModel.errorMessage.value)

        viewModel.clearErrorMessage()
        viewModel.renameDirectoryWithChecks(folder("trip"), "..")
        assertEquals(invalidName, viewModel.errorMessage.value)

        coVerify(exactly = 0) { fileRepository.renameFile(any(), any()) }
        coVerify(exactly = 0) { directoryRepository.renameDirectory(any(), any()) }
    }

    @Test fun `a failed rename shows the error`() {
        val a = file("a.jpg")
        coEvery { fileRepository.isFileNameExists(any(), any()) } returns false
        coEvery { fileRepository.renameFile(any(), any()) } throws Exception("File rename failed")
        viewModel.selectAllFiles(listOf(a))
        viewModel.renameFilesWithChecks("b.jpg")
        assertEquals("File rename failed", viewModel.errorMessage.value)
        assertEquals(0, viewModel.fileOperations)
    }

    // ====== encrypted files among the others ======

    private fun unlockOne(originalFolder: String = "src"): FileEntity {
        encrypted.unlock(encryptedItem("one", originalFolder = originalFolder, fileId = "secret"))
        return libraryFiles.encryptedFiles.value.single()
    }

    @Test fun `a move takes only the plain files`() {
        val locked = unlockOne()
        val a = file("a.jpg")
        viewModel.selectAllFiles(listOf(a, locked))
        viewModel.moveSelectedFiles(dest)
        coVerify(exactly = 1) { fileRepository.moveFiles(match { moves -> moves.map { it.first } == listOf(a) }, dest) }

        viewModel.selectAllFiles(listOf(locked))
        viewModel.moveSelectedFiles(dest)
        coVerify(exactly = 1) { fileRepository.moveFiles(any(), any()) }
    }

    @Test fun `moving a folder does not take an encrypted file selected with it`() {
        val locked = unlockOne()
        coEvery { directoryRepository.getAllDirectories() } returns emptyList()
        viewModel.selectAllFiles(listOf(locked))
        viewModel.toggleDirectorySelection(folder("trip"), true)
        viewModel.moveSelection(dest)
        coVerify(exactly = 1) { directoryRepository.moveDirectory(folder("trip"), dest, "trip") }
        coVerify(exactly = 0) { fileRepository.moveFiles(any(), any()) }
    }

    @Test fun `a rename takes only the plain files`() {
        val locked = unlockOne()
        coEvery { fileRepository.isFileNameExists(any(), any()) } returns false
        viewModel.selectAllFiles(listOf(locked))
        viewModel.renameFilesWithChecks("b.jpg")
        coVerify(exactly = 0) { fileRepository.renameFile(any(), any()) }

        val a = file("a.jpg")
        viewModel.selectAllFiles(listOf(locked, a))
        viewModel.renameFilesWithChecks("b.jpg")
        coVerify(exactly = 1) { fileRepository.renameFile(a, "b.jpg") }
    }

    @Test fun `tagging a folder tags the encrypted files that came from it too`() {
        unlockOne(originalFolder = "src/top/sub")
        val top = folder("top")
        coEvery { directoryRepository.getAllDirectories() } returns listOf(top, folder("sub", parent = top.uri))
        coEvery { directoryRepository.getFilesInDirectory(any()) } returns emptyList()
        coEvery { directoryRepository.getFilesInDirectory(top.uri) } returns listOf(file("a.jpg", top.uri, "a"))
        viewModel.toggleDirectorySelection(top, true)
        viewModel.addTagToSelectedDirectories(listOf("trip"))
        coVerify(exactly = 1) { tagRepository.addTagsToFiles(match { it.toSet() == setOf("a", "secret") }, listOf("trip")) }
    }

    @Test fun `locking takes encrypted files out of the selection and the open folders at once`() {
        val locked = unlockOne()
        val a = file("a.jpg")
        coEvery { fileRepository.getFilesWithTagsByDirectoryUri("/r/src") } returns listOf(FileWithTags(a, emptyList()))
        viewModel.toggleDirectoryExpanded("/r/src")
        assertEquals(listOf(a, locked), viewModel.getFilesWithTagsForDirectory("/r/src").map { it.file })
        viewModel.selectAllFiles(listOf(a, locked))

        encrypted.lock()

        assertEquals(listOf(a), viewModel.selectedFiles.value)
        assertEquals(listOf(a), viewModel.getFilesWithTagsForDirectory("/r/src").map { it.file })
    }

    @Test fun `moving back takes the encrypted files of the selection and says how many`() {
        val locked = unlockOne()
        val item = encrypted.items.value.single()
        coEvery { encrypted.repository.moveOut(any(), any()) } returns EncryptedBatchResult(listOf(item), emptyList(), emptyList())
        viewModel.selectAllFiles(listOf(file("a.jpg"), locked))
        viewModel.moveSelectionBackToLibrary()
        coVerify(exactly = 1) { encrypted.repository.moveOut(listOf("one"), any()) }
        assertTrue(viewModel.selectedFiles.value.isEmpty())
        assertEquals("plural-${app.keepsake.gallery.R.plurals.decrypted_done}-1", viewModel.errorMessage.value)

        coEvery { encrypted.repository.moveOut(any(), any()) } returns
            EncryptedBatchResult(emptyList(), emptyList(), listOf(NotMoved("one.jpg", NotMovedReason.NO_SPACE)))
        viewModel.selectAllFiles(listOf(locked))
        viewModel.moveSelectionBackToLibrary()
        assertEquals("plural-${app.keepsake.gallery.R.plurals.encrypted_not_moved_back}-1", viewModel.errorMessage.value)
    }
}
