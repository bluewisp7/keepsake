package app.keepsake.gallery.ui.component.directoriesTree

import androidx.compose.runtime.snapshots.Snapshot
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.ui.component.common.FolderEntry
import app.keepsake.gallery.ui.component.common.MediaSection
import app.keepsake.gallery.ui.component.viewer.ViewerController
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

/** The tree's rows follow the open folders, their files and the folded sections. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class DirectoriesTreeViewModelTest {

    private val fileRepository = mockk<FileRepository>(relaxed = true)
    private val directoryRepository = mockk<DirectoryRepository>(relaxed = true)
    private val files = listOf("a", "b").map { FileEntity(it, "/r/$it.jpg", "$it.jpg", "image/jpeg", "/r", "$it.jpg", 1, 1, 1) }

    // for all work of the view model: a real background thread could outlive the test and race resetMain
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before fun setUp() {
        Dispatchers.setMain(testDispatcher)
        coEvery { directoryRepository.getAllDirectories() } returns listOf(DirectoryEntity("/r", "r", null, 1, 1, 0))
        coEvery { fileRepository.getFilesWithTagsByDirectoryUri("/r") } returns files.map { FileWithTags(it, emptyList()) }
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = DirectoriesTreeViewModel(
        fileRepository, directoryRepository, mockk(relaxed = true), mockk(relaxed = true), ViewerController(),
        ioDispatcher = testDispatcher, rowsDispatcher = testDispatcher
    )

    private fun DirectoriesTreeViewModel.awaitRows(count: Int): List<FolderEntry> = runBlocking {
        // no Compose UI runs here to announce snapshot writes, which the row flow waits for
        Snapshot.sendApplyNotifications()
        withTimeout(5_000) { entries.first { it?.size == count }!! }
    }

    @Test fun `opening a folder lists its files and folding a section hides them`() {
        val vm = viewModel()
        vm.awaitRows(1)
        vm.toggleDirectoryExpanded("/r")
        vm.awaitRows(4)
        vm.toggleSectionFolded(MediaSection("/r", isVideo = false))
        vm.awaitRows(2)
        vm.toggleSectionFolded(MediaSection("/r", isVideo = false))
        vm.awaitRows(4)
        vm.toggleDirectoryExpanded("/r")
        vm.awaitRows(1)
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
