package app.keepsake.gallery.ui.component.slideshow

import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.data.encrypted.EncryptedFolderSession
import app.keepsake.gallery.data.encrypted.EncryptedMediaUri
import app.keepsake.gallery.data.repository.LibraryFiles
import app.keepsake.gallery.testing.FakePreferencesDataStore
import io.mockk.coEvery
import io.mockk.mockk
import java.io.File
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What locking the encrypted folders does to a running slideshow. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class SlideshowViewModelTest {

    private val session = EncryptedFolderSession()
    private val libraryFiles = mockk<LibraryFiles>()
    private val encryptedUri = EncryptedMediaUri.of("1")

    private fun file(uri: String) =
        FileWithTags(FileEntity("id", uri, "a.jpg", "image/jpeg", "/r", "a.jpg", 1, 1, 1), emptyList())

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun open() = session.open(File("/r"), SecretKeySpec(ByteArray(32), "AES"))

    private fun viewModel() =
        SlideshowViewModel(FakePreferencesDataStore(), mockk(relaxed = true), libraryFiles, session, mockk(relaxed = true))

    @Test fun `the encrypted slides go when the folders lock and stay away`() {
        open()
        val viewModel = viewModel()
        assertFalse(viewModel.isWithoutEncrypted.value)
        session.lock()
        assertTrue(viewModel.isWithoutEncrypted.value)
        open()
        assertTrue(viewModel.isWithoutEncrypted.value)
    }

    @Test fun `locking closes the tag dialog of an encrypted slide only`() {
        coEvery { libraryFiles.getFileWithTagsByUri(any()) } answers { file(firstArg()) }
        for ((uri, afterLock) in listOf(
            encryptedUri to SlideshowTagDialogState.Closed, "/r/a.jpg" to SlideshowTagDialogState.Open("id")
        )) {
            open()
            val viewModel = viewModel()
            viewModel.openTagDialog(uri)
            assertEquals(SlideshowTagDialogState.Open("id"), viewModel.tagDialogState.value)
            session.lock()
            assertEquals(afterLock, viewModel.tagDialogState.value)
        }
    }

    @Test fun `a lookup that ends after the lock opens nothing and is no error`() {
        val lookup = CompletableDeferred<FileWithTags?>()
        coEvery { libraryFiles.getFileWithTagsByUri(encryptedUri) } coAnswers { lookup.await() }
        open()
        val viewModel = viewModel()
        viewModel.openTagDialog(encryptedUri)
        session.lock()
        lookup.complete(null)
        assertEquals(SlideshowTagDialogState.Closed, viewModel.tagDialogState.value)
        assertNull(viewModel.errorMessage.value)
    }
}
