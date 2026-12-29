package app.keepsake.gallery.ui.component.tags.tagger

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.testing.FakePreferencesDataStore
import app.keepsake.gallery.testing.testLibraryFiles
import app.keepsake.gallery.utils.AppConstants
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What TaggerViewModel adds to the base: the filtered rotation, stepping through it, and reloads after grid actions. */
// Robolectric only for android.util.Log, which the view model calls on failures
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class TaggerViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val fileRepository = mockk<FileRepository>(relaxed = true)
    private val tagRepository = mockk<TagRepository>(relaxed = true)

    private fun file(name: String) = FileEntity("id-$name", "/r/$name", name, "", "/r", name, 1, 1, 1)

    private val photo1 = file("a.jpg")
    private val video = file("b.mp4")
    private val photo2 = file("c.png")
    private val notes = file("d.txt")

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { tagRepository.getVisibleTagsWithFiles() } returns flowOf(emptyList())
        coEvery { fileRepository.getAllFilesExcludingHidden() } returns listOf(photo1, video, photo2, notes)
        coEvery { fileRepository.deleteFiles(any()) } returns emptyList()
        coEvery { tagRepository.getFileWithTagsById(any()) } answers {
            val id = firstArg<String>()
            listOf(photo1, video, photo2, notes).firstOrNull { it.fileId == id }?.let { FileWithTags(it, emptyList()) }
        }
    }

    @After fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(dataStore: DataStore<Preferences> = FakePreferencesDataStore()) = TaggerViewModel(
        fileRepository, mockk<DirectoryRepository>(relaxed = true), tagRepository,
        testLibraryFiles(fileRepository, tagRepository), mockk(relaxed = true), dataStore, dispatcher
    )

    private fun TaggerViewModel.currentName() = currentFile.value?.file?.name

    @Test fun `the rotation holds photos and videos only and starts at the first`() {
        val vm = viewModel()
        assertEquals(listOf(photo1, video, photo2), vm.files.value)
        assertEquals("a.jpg", vm.currentName())
    }

    @Test fun `next and previous wrap around`() {
        val vm = viewModel()
        vm.previousFile()
        assertEquals("c.png", vm.currentName())
        vm.nextFile()
        assertEquals("a.jpg", vm.currentName())
        vm.nextFile()
        assertEquals("b.mp4", vm.currentName())
    }

    @Test fun `files that moved into the encrypted folders leave the rotation`() {
        val encryptedMoves = MutableStateFlow(3)
        every { fileRepository.encryptedMoves } returns encryptedMoves
        val vm = viewModel()
        coEvery { fileRepository.getAllFilesExcludingHidden() } returns listOf(video, photo2)
        assertEquals(listOf(photo1, video, photo2), vm.files.value)
        encryptedMoves.value++
        assertEquals(listOf(video, photo2), vm.files.value)
        assertEquals("b.mp4", vm.currentName())
    }

    @Test fun `opening a file from the grid keeps next in step`() {
        val vm = viewModel()
        vm.openFile(video)
        assertEquals("b.mp4", vm.currentName())
        vm.nextFile()
        assertEquals("c.png", vm.currentName())
        vm.openFile(file("not-in-rotation.jpg"))
        assertEquals("c.png", vm.currentName())
    }

    @Test fun `the photo and video filters narrow the rotation`() {
        val vm = viewModel()
        vm.updateFilters(showPhotos = false, showVideos = true)
        assertEquals(listOf(video), vm.files.value)
        vm.updateFilters(showPhotos = true, showVideos = false)
        assertEquals(listOf(photo1, photo2), vm.files.value)
    }

    @Test fun `only untagged reads untagged files and ignores the wanted tags`() {
        coEvery { fileRepository.getAllUntaggedFiles() } returns listOf(photo2)
        val vm = viewModel()
        vm.updateFilters(showPhotos = true, showVideos = true, onlyUntagged = true, filterTagNames = listOf("trip"))
        assertEquals(listOf(photo2), vm.files.value)
        coVerify(exactly = 0) { tagRepository.searchFilesByTags(any(), any(), any()) }
    }

    @Test fun `wanted tags keep files carrying any of them`() {
        coEvery { tagRepository.searchFilesByTags(listOf("trip", "beach"), any(), false) } returns listOf(video, notes)
        val vm = viewModel()
        vm.updateFilters(showPhotos = true, showVideos = true, filterTagNames = listOf("trip", "beach"))
        assertEquals(listOf(video), vm.files.value)
    }

    @Test fun `an empty rotation shows no file`() {
        coEvery { fileRepository.getAllFilesExcludingHidden() } returns listOf(notes)
        val vm = viewModel()
        assertEquals(emptyList<FileEntity>(), vm.files.value)
        assertNull(vm.currentFile.value)
    }

    @Test fun `deleting the current file drops it and shows the next`() {
        val vm = viewModel()
        vm.deleteCurrentFile()
        coVerify { fileRepository.deleteFiles(listOf(photo1)) }
        assertEquals(listOf(video, photo2), vm.files.value)
        assertEquals("b.mp4", vm.currentName())
    }

    @Test fun `tagging the current file shows its updated tags`() {
        val vm = viewModel()
        vm.addTagsToCurrentFile(listOf("trip"))
        coVerify { tagRepository.addTagToFile(photo1.fileId, "trip") }
        coVerify(atLeast = 2) { tagRepository.getFileWithTagsById(photo1.fileId) }
    }

    @Test fun `the view mode is unknown until the stored choice is read`() {
        val stored = MutableSharedFlow<Preferences>()
        val vm = viewModel(mockk { every { data } returns stored })
        assertNull(vm.isGridView.value)
        runBlocking { stored.emit(preferencesOf(booleanPreferencesKey(AppConstants.TAGGER_GRID_VIEW) to true)) }
        assertEquals(true, vm.isGridView.value)
    }

    @Test fun `the view mode defaults to one file and a change is kept`() {
        val dataStore = FakePreferencesDataStore()
        val vm = viewModel(dataStore)
        assertEquals(false, vm.isGridView.value)
        vm.setGridView(true)
        assertEquals(true, vm.isGridView.value)
        assertEquals(true, viewModel(dataStore).isGridView.value)
    }

    @Test fun `a grid tag action reloads the rotation so filters apply again`() {
        val vm = viewModel()
        coVerify(exactly = 1) { fileRepository.getAllFilesExcludingHidden() }
        vm.selectAllFiles(listOf(photo1))
        vm.addTagToSelectedFiles(listOf("trip"))
        coVerify(exactly = 2) { fileRepository.getAllFilesExcludingHidden() }
    }
}
