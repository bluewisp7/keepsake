package app.keepsake.gallery.ui.component.tags.manager

import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.database.entity.TagFileCount
import app.keepsake.gallery.data.repository.RecentTagsRepository
import app.keepsake.gallery.data.repository.SavedSearchRepository
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.testing.FakePreferencesDataStore
import app.keepsake.gallery.testing.testLibraryFiles
import app.keepsake.gallery.utils.AppStrings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric only for android.util.Log, which AppLog.e calls on every error
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class TagManagerViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val tagRepository = mockk<TagRepository>(relaxed = true)
    private val recentTags = mockk<RecentTagsRepository>(relaxed = true)
    private val appStrings = mockk<AppStrings>()
    private val tag = TagEntity(tagId = 1, tagName = "trip")

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { appStrings.get(any(), *anyVararg()) } answers { "string-${firstArg<Int>()}" }
        every { tagRepository.getAllTags() } returns flowOf(listOf(tag))
        every { tagRepository.getFileCountPerTag() } returns flowOf(emptyList())
        every { tagRepository.getCategoryTags() } returns flowOf(emptyList())
        every { tagRepository.getAllCategoryMemberships() } returns flowOf(emptyList())
        every { tagRepository.getMemberCountPerCategory() } returns flowOf(emptyList())
        every { recentTags.recentCategoryNames } returns flowOf(emptyList())
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = TagManagerViewModel(
        tagRepository, testLibraryFiles(mockk(relaxed = true), tagRepository), recentTags,
        mockk<SavedSearchRepository>(relaxed = true), FakePreferencesDataStore(), appStrings
    )

    @Test fun `a bulk merge is one repository call`() {
        val vm = viewModel()
        vm.mergeTagsInto(listOf(1, 2, 3), 3)
        coVerify(exactly = 1) { tagRepository.mergeTags(listOf(1L, 2L, 3L), 3) }
        assertNull(vm.groupError.value)
    }

    @Test fun `a tag whose files are all out of reach is not listed as unused`() {
        val outOfReach = TagEntity(tagId = 2, tagName = "beach")
        every { tagRepository.getAllTags() } returns flowOf(listOf(tag, outOfReach))
        every { tagRepository.getFileCountPerTag() } returns flowOf(listOf(TagFileCount(tagId = 2, fileCount = 0)))
        val vm = viewModel()
        vm.setFilter(TagFilter.UNUSED)
        assertEquals(listOf(tag), vm.filteredTags.value)
    }

    // runTest reports an exception that escaped a coroutine, which is what would crash the app
    @Test fun `every failing action shows an error instead of crashing`() = runTest(dispatcher) {
        coEvery { tagRepository.mergeTags(any<List<Long>>(), any()) } throws IllegalStateException("boom")
        coEvery { tagRepository.deleteTagEntirely(any()) } throws IllegalStateException("boom")
        coEvery { tagRepository.renameTag(any(), any()) } throws IllegalStateException("boom")
        coEvery { tagRepository.getOrCreateCategoryTag(any()) } throws IllegalStateException("boom")
        coEvery { tagRepository.removeTagFromCategory(any(), any()) } throws IllegalStateException("boom")
        val vm = viewModel()
        assertShowsError(vm) { mergeTagsInto(listOf(1), 2) }
        assertShowsError(vm) { deleteTag(tag) }
        assertShowsError(vm) { deleteTags(listOf(tag)) }
        assertShowsError(vm) { renameTag(1, "beach") }
        assertShowsError(vm) { groupTagIntoCategory(tag, "places") }
        assertShowsError(vm) { groupTagsIntoCategory(listOf(tag), "places") }
        assertShowsError(vm) { removeTagFromCategory(2, 1) }
    }

    private fun TestScope.assertShowsError(vm: TagManagerViewModel, action: TagManagerViewModel.() -> Unit) {
        vm.action()
        assertNotNull(vm.groupError.value)
        vm.clearGroupError()
    }
}
