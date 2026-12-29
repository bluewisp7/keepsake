package app.keepsake.gallery.ui.component.folders

import androidx.compose.runtime.snapshots.Snapshot
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.testing.testLibraryFiles
import app.keepsake.gallery.ui.component.common.FolderEntry
import app.keepsake.gallery.ui.component.common.MediaKind
import app.keepsake.gallery.ui.component.common.MediaSection
import app.keepsake.gallery.ui.component.viewer.ViewerController
import app.keepsake.gallery.testing.FakePreferencesDataStore
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The rows follow the open folders, their files, the folded sections and the chosen view. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class FoldersViewModelTest {

    private val dataStore = FakePreferencesDataStore()
    private val fileRepository = mockk<FileRepository>(relaxed = true)
    private val directoryRepository = mockk<DirectoryRepository>(relaxed = true)
    private val tagRepository = mockk<TagRepository>(relaxed = true)
    private val files = listOf("a", "b").map { FileEntity(it, "/r/$it.jpg", "$it.jpg", "image/jpeg", "/r", "$it.jpg", 1, 1, 1) }

    // for all work of the view model: a real background thread could outlive the test and race resetMain
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before fun setUp() {
        Dispatchers.setMain(testDispatcher)
        coEvery { directoryRepository.getAllDirectories() } returns listOf(DirectoryEntity("/r", "r", null, 1, 1, 0))
        coEvery { fileRepository.getFilesWithTagsByDirectoryUri("/r") } returns files.map { FileWithTags(it, emptyList()) }
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = FoldersViewModel(
        fileRepository, directoryRepository, tagRepository, testLibraryFiles(fileRepository, tagRepository),
        mockk(relaxed = true), ViewerController(), dataStore,
        ioDispatcher = testDispatcher, rowsDispatcher = testDispatcher
    )

    private fun FoldersViewModel.awaitRows(count: Int): List<FolderEntry> = runBlocking {
        // no Compose UI runs here to announce snapshot writes, which the row flow waits for
        Snapshot.sendApplyNotifications()
        withTimeout(5_000) { rows.first { it?.entries?.size == count }!!.entries }
    }

    @Test fun `opening a folder lists its files and folding a section hides them`() {
        val vm = viewModel()
        vm.setGridView(false)
        vm.awaitRows(1)
        vm.toggleDirectoryExpanded("/r")
        vm.awaitRows(4)
        vm.toggleSectionFolded(MediaSection("/r", MediaKind.Photo))
        vm.awaitRows(2)
        vm.toggleSectionFolded(MediaSection("/r", MediaKind.Photo))
        vm.awaitRows(4)
        vm.toggleDirectoryExpanded("/r")
        vm.awaitRows(1)
    }

    @Test fun `switching the view keeps folders and sections as they are and is remembered`() {
        val vm = viewModel()
        assertEquals(true, vm.isGridView.value)
        vm.toggleDirectoryExpanded("/r")
        vm.awaitRows(3) // the folder, its photos header and one line of two cells
        vm.toggleFileSelection(files[0], true)

        vm.setGridView(false)
        assertEquals(4, vm.awaitRows(4).size)
        assertEquals(false, vm.rows.value?.isGrid)
        assertEquals(true, vm.isDirectoryExpanded("/r"))
        assertEquals(listOf(files[0]), vm.selectedFiles.value)

        assertEquals(false, viewModel().isGridView.value)
    }

    @Test fun `select all of a section adds to the selection and deselects only its own files`() {
        val vm = viewModel()
        val other = files[0].copy(fileId = "c", uri = "/x/c.jpg")
        vm.toggleFileSelection(other, true)
        vm.toggleFileSelection(files[1], true)
        vm.setFilesSelected(files, true)
        assertEquals(listOf(other, files[1], files[0]), vm.selectedFiles.value)
        vm.setFilesSelected(files, false)
        assertEquals(listOf(other), vm.selectedFiles.value)
    }
}
