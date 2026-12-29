package app.keepsake.gallery.ui.component.viewer

import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.testing.testLibraryFiles
import app.keepsake.gallery.utils.AppStrings
import io.mockk.coEvery
import io.mockk.every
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class ViewerViewModelTest {

    private val fileRepository = mockk<FileRepository>()
    private val tagRepository = mockk<TagRepository>()
    private val appStrings = mockk<AppStrings>()
    private val controller = ViewerController()

    private fun file(id: String, parent: String = "/r") =
        FileEntity(id, "$parent/$id.jpg", "$id.jpg", "image/jpeg", parent, "$id.jpg", 1, 1, 1)

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `a deleted file leaves the viewer even when its row moved to another copy`() = runBlocking {
        val copy = file("a", parent = "/r/Holidays")
        every { appStrings.get(any(), *anyVararg()) } returns "copy remains"
        coEvery { tagRepository.getFileWithTagsById("a") } returnsMany
            listOf(FileWithTags(file("a"), emptyList()), FileWithTags(copy, emptyList()))
        coEvery { fileRepository.deleteFiles(listOf(file("a"))) } returns listOf(copy)
        controller.open(buildViewerMediaList(listOf(file("a"), file("b")), file("a")))
        val viewModel = ViewerViewModel(fileRepository, mockk(), tagRepository, testLibraryFiles(fileRepository, tagRepository), appStrings, controller)

        viewModel.delete(controller.session.value!!.items.first())

        // the delete runs on the IO dispatcher
        withTimeout(5_000) {
            controller.session.first { it?.items?.map { item -> item.fileId } == listOf("b") }
            assertEquals("copy remains", controller.notice.first { it != null })
        }
    }
}
