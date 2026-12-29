package app.keepsake.gallery.ui.component.fileList

import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.paging.PagingData
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.enums.SortOrder
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.testing.FakePreferencesDataStore
import app.keepsake.gallery.testing.testLibraryFiles
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What FileListViewModel adds to the base: persisted view and sort order, queries in that order, scroll-to after tagging. */
// Robolectric only for android.util.Log, which AppLog.e calls on every error
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class FileListViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val fileRepository = mockk<FileRepository>(relaxed = true)
    private val tagRepository = mockk<TagRepository>(relaxed = true)

    private fun file(id: String) = FileEntity(id, "/r/$id.jpg", "$id.jpg", "image/jpeg", "/r", "$id.jpg", 1, 1, 1)

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { fileRepository.getFileWithTagsListExcludingHidden(any()) } returns flowOf(PagingData.empty())
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(dataStore: FakePreferencesDataStore = FakePreferencesDataStore()) = FileListViewModel(
        fileRepository, mockk<DirectoryRepository>(relaxed = true), tagRepository,
        testLibraryFiles(fileRepository, tagRepository), mockk(relaxed = true), dataStore
    )

    @Test fun `sort order defaults to newest first and a stored one is read back`() {
        assertEquals(SortOrder.CREATED_TIME_NEWEST, viewModel().sortOrder.value)
        val stored = FakePreferencesDataStore(preferencesOf(stringPreferencesKey("file_list_sort_order") to SortOrder.NAME_ASCENDING.name))
        assertEquals(SortOrder.NAME_ASCENDING, viewModel(stored).sortOrder.value)
    }

    @Test fun `an unknown stored sort order falls back to newest first`() {
        val stored = FakePreferencesDataStore(preferencesOf(stringPreferencesKey("file_list_sort_order") to "GONE"))
        assertEquals(SortOrder.CREATED_TIME_NEWEST, viewModel(stored).sortOrder.value)
    }

    @Test fun `changing the sort order persists it and requeries in that order`() = runTest(dispatcher) {
        val dataStore = FakePreferencesDataStore()
        val vm = viewModel(dataStore)
        val paging = backgroundScope.launch { vm.fileList.collect {} }

        vm.setSortOrder(SortOrder.SIZE_LARGEST)

        assertEquals(SortOrder.SIZE_LARGEST, vm.sortOrder.value)
        assertEquals(SortOrder.SIZE_LARGEST.name, dataStore.data.first()[stringPreferencesKey("file_list_sort_order")])
        verify { fileRepository.getFileWithTagsListExcludingHidden(SortOrder.CREATED_TIME_NEWEST) }
        verify { fileRepository.getFileWithTagsListExcludingHidden(SortOrder.SIZE_LARGEST) }
        paging.cancel()
    }

    @Test fun `all files follow the same sort order as the paged list`() = runTest(dispatcher) {
        val files = listOf(file("a"), file("b"))
        every { fileRepository.observeFilesExcludingHidden(SortOrder.NAME_DESCENDING) } returns flowOf(files)
        val stored = FakePreferencesDataStore(preferencesOf(stringPreferencesKey("file_list_sort_order") to SortOrder.NAME_DESCENDING.name))
        val vm = viewModel(stored)
        val collector = backgroundScope.launch { vm.allFiles.collect {} }
        assertEquals(files, vm.allFiles.value)
        collector.cancel()
    }

    @Test fun `grid view is persisted`() = runTest(dispatcher) {
        val vm = viewModel()
        assertEquals(false, vm.isGridView.first())
        vm.setGridView(true)
        assertEquals(true, vm.isGridView.first())
    }

    @Test fun `tagging the selection scrolls back to the first selected file`() {
        val vm = viewModel()
        vm.selectAllFiles(listOf(file("a"), file("b")))
        vm.addTagToSelectedFiles(listOf("trip"))
        coVerify { tagRepository.addTagsToFiles(listOf("a", "b"), listOf("trip")) }
        assertTrue(vm.selectedFiles.value.isEmpty())
        assertEquals("a", vm.scrollToFileId.value)
        vm.clearScrollToFileId()
        vm.addTagToSingleFile(file("b"), listOf("beach"))
        assertEquals("b", vm.scrollToFileId.value)
    }

    @Test fun `a failed tag add shows an error, keeps the selection and does not scroll`() {
        io.mockk.coEvery { tagRepository.addTagsToFiles(any(), any()) } throws IllegalStateException("boom")
        val vm = viewModel()
        val files = listOf(file("a"), file("b"))
        vm.selectAllFiles(files)
        vm.addTagToSelectedFiles(listOf("trip"))
        assertEquals(files, vm.selectedFiles.value)
        org.junit.Assert.assertNotNull(vm.errorMessage.value)
        org.junit.Assert.assertNull(vm.scrollToFileId.value)

        vm.clearErrorMessage()
        vm.addTagToSingleFile(file("b"), listOf("beach"))
        org.junit.Assert.assertNotNull(vm.errorMessage.value)
        org.junit.Assert.assertNull(vm.scrollToFileId.value)
    }
}
