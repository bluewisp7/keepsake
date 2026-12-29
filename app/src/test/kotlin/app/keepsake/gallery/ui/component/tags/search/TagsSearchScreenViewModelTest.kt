package app.keepsake.gallery.ui.component.tags.search

import androidx.lifecycle.SavedStateHandle
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.SavedSearch
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.testing.FakePreferencesDataStore
import app.keepsake.gallery.testing.testLibraryFiles
import app.keepsake.gallery.ui.component.viewer.ViewerController
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Adding tags from tag search: success re-runs the search and scrolls back, failure shows an error. */
// Robolectric only for android.util.Log, which AppLog.e calls on every error
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class TagsSearchScreenViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val tagRepository = mockk<TagRepository>(relaxed = true)
    private val fileRepository = mockk<FileRepository>(relaxed = true)
    private val handOver = SavedSearchHandOver()

    private fun file(id: String) = FileEntity(id, "/r/$id.jpg", "$id.jpg", "image/jpeg", "/r", "$id.jpg", 1, id.length.toLong(), 1)

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { tagRepository.getVisibleTagsWithFiles() } returns flowOf(emptyList())
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = TagsSearchScreenViewModel(
        fileRepository, mockk<DirectoryRepository>(relaxed = true), tagRepository,
        testLibraryFiles(fileRepository, tagRepository), mockk(relaxed = true), SavedStateHandle(), FakePreferencesDataStore(), ViewerController(), handOver
    ).apply { searchQuery = "trip" }

    @Test fun `tagging the selection re-runs the search and scrolls back to the first file`() {
        val vm = viewModel()
        vm.selectAllFiles(listOf(file("a"), file("b")))
        vm.addTagToSelectedFiles(listOf("beach"))
        coVerify { tagRepository.addTagsToFiles(listOf("a", "b"), listOf("beach")) }
        coVerify { tagRepository.searchFilesByTags(listOf("trip"), emptyList(), any()) }
        assertTrue(vm.selectedFiles.value.isEmpty())
        assertEquals("a", vm.scrollToFileId.value)
        assertEquals(1, vm.tagsRefreshToken.value)
    }

    @Test fun `a handed-over saved search replaces the query and mode and runs once`() {
        val vm = viewModel()
        vm.selectAllFiles(listOf(file("a")))
        handOver.handOver(SavedSearch("id", "Evenings", listOf("sunset"), listOf("blurry"), matchAll = true))
        assertEquals("sunset, -blurry", vm.searchQuery)
        assertTrue(vm.isExclusiveSearch.value)
        assertTrue(vm.selectedFiles.value.isEmpty())
        assertEquals(1, vm.queryVersion.value)
        assertNull(handOver.pending.value)
        coVerify(exactly = 1) { tagRepository.searchFilesByTags(listOf("sunset"), listOf("blurry"), true) }
        assertEquals(SavedSearchQuery(listOf("sunset"), listOf("blurry"), true), vm.currentSavedSearchQuery())
    }

    @Test fun `a query without include terms cannot be saved`() {
        val vm = viewModel()
        vm.updateSearchQuery("-blurry")
        assertNull(vm.currentSavedSearchQuery())
    }

    @Test fun `a failed tag add shows an error instead of crashing`() {
        coEvery { tagRepository.addTagsToFiles(any(), any()) } throws IllegalStateException("boom")
        val vm = viewModel()
        val files = listOf(file("a"))
        vm.selectAllFiles(files)
        vm.addTagToSelectedFiles(listOf("beach"))
        assertNotNull(vm.errorMessage.value)
        assertEquals(files, vm.selectedFiles.value)
        assertNull(vm.scrollToFileId.value)

        vm.clearErrorMessage()
        vm.addTagToSingleFile(file("a"), listOf("beach"))
        assertNotNull(vm.errorMessage.value)
        assertNull(vm.scrollToFileId.value)
    }

    @Test fun `an older, slower search does not overwrite the results of a newer one`() {
        val slow = CompletableDeferred<List<FileEntity>>()
        coEvery { tagRepository.searchFilesByTags(listOf("tr"), any(), any()) } coAnswers { slow.await() }
        coEvery { tagRepository.searchFilesByTags(listOf("trip"), any(), any()) } returns listOf(file("new"))
        val vm = viewModel()
        vm.updateSearchQuery("tr")
        vm.updateSearchQuery("trip")
        slow.complete(listOf(file("old")))
        assertEquals(listOf(file("new")), vm.searchResults.value)
    }

    @Test fun `clearing the query cancels a running search`() {
        val slow = CompletableDeferred<List<FileEntity>>()
        coEvery { tagRepository.searchFilesByTags(any(), any(), any()) } coAnswers { slow.await() }
        val vm = viewModel()
        vm.updateSearchQuery("trip")
        vm.updateSearchQuery("")
        slow.complete(listOf(file("old")))
        assertTrue(vm.searchResults.value.isEmpty())
    }

    @Test fun `a cancelled search does not clear the results on screen`() {
        val slow = CompletableDeferred<List<FileEntity>>()
        coEvery { tagRepository.searchFilesByTags(listOf("trip"), any(), any()) } returns listOf(file("a"))
        coEvery { tagRepository.searchFilesByTags(listOf("beach"), any(), any()) } coAnswers { slow.await() }
        coEvery { tagRepository.searchFilesByTags(listOf("beaches"), any(), any()) } coAnswers { CompletableDeferred<List<FileEntity>>().await() }
        val vm = viewModel()
        vm.updateSearchQuery("trip")
        vm.updateSearchQuery("beach")
        vm.updateSearchQuery("beaches")
        assertEquals(listOf(file("a")), vm.searchResults.value)
    }
}
