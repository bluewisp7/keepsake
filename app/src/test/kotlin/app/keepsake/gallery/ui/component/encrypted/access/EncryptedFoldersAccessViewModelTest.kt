package app.keepsake.gallery.ui.component.encrypted.access

import app.keepsake.gallery.data.encrypted.EncryptedFolderAccess
import app.keepsake.gallery.data.encrypted.EncryptedFolderResult
import app.keepsake.gallery.data.encrypted.EncryptedFolderState
import app.keepsake.gallery.data.encrypted.FingerprintUnlock
import app.keepsake.gallery.data.repository.LibraryFiles
import app.keepsake.gallery.utils.AppStrings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** What the screens are told while a password is tried and after it. */
@OptIn(ExperimentalCoroutinesApi::class)
class EncryptedFoldersAccessViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val state = MutableStateFlow<EncryptedFolderState>(EncryptedFolderState.Locked)
    private var waitMs = 0L
    private val access = mockk<EncryptedFolderAccess>(relaxed = true) {
        every { state } returns this@EncryptedFoldersAccessViewModelTest.state
        coEvery { remainingWaitMs() } answers { waitMs }
    }
    private val fingerprint = mockk<FingerprintUnlock>(relaxed = true) {
        coEvery { isSupported() } returns true
        coEvery { isOn() } answers { state.value == EncryptedFolderState.Open }
    }
    private val showsEncrypted = MutableStateFlow(true)
    private val libraryFiles = mockk<LibraryFiles> {
        every { showsEncrypted } returns this@EncryptedFoldersAccessViewModelTest.showsEncrypted
        coEvery { setShowsEncrypted(any()) } answers { this@EncryptedFoldersAccessViewModelTest.showsEncrypted.value = firstArg() }
    }
    private lateinit var viewModel: EncryptedFoldersAccessViewModel

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = EncryptedFoldersAccessViewModel(access, fingerprint, libraryFiles, mockk<AppStrings>(relaxed = true))
    }

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `a second try while one runs is dropped and wiped`() = runTest(dispatcher) {
        val answer = CompletableDeferred<EncryptedFolderResult>()
        coEvery { access.unlock(any()) } coAnswers { answer.await() }
        viewModel.unlock("correct horse".toCharArray())
        runCurrent()
        assertTrue(viewModel.form.value.isWorking)

        val second = "another one".toCharArray()
        viewModel.unlock(second)
        assertTrue(second.all { it == '\u0000' })

        answer.complete(EncryptedFolderResult.Done)
        runCurrent()
        assertFalse(viewModel.form.value.isWorking)
        assertNull(viewModel.form.value.problem)
        coVerify(exactly = 1) { access.unlock(any()) }
    }

    @Test fun `showing encrypted files in the library is switched and remembered`() = runTest(dispatcher) {
        runCurrent()
        assertEquals(true, viewModel.showsEncrypted.value)
        viewModel.setShowsEncrypted(false)
        runCurrent()
        assertEquals(false, viewModel.showsEncrypted.value)
        coVerify(exactly = 1) { libraryFiles.setShowsEncrypted(false) }
    }

    @Test fun `the wait counts down to nothing`() = runTest(dispatcher) {
        coEvery { access.unlock(any()) } returns EncryptedFolderResult.WrongPassword(2_000)
        waitMs = 2_000
        viewModel.unlock("wrong password".toCharArray())
        runCurrent()
        assertEquals(EncryptedFolderResult.WrongPassword(2_000), viewModel.form.value.problem)
        assertEquals(2, viewModel.form.value.waitSeconds)
        waitMs = 1_000
        advanceTimeBy(1_001)
        assertEquals(1, viewModel.form.value.waitSeconds)
        waitMs = 0
        advanceTimeBy(1_000)
        assertEquals(0, viewModel.form.value.waitSeconds)
    }

    @Test fun `a dialog closes only after a success`() = runTest(dispatcher) {
        var closed = 0
        coEvery { access.changePassword(any(), any()) } returnsMany
            listOf(EncryptedFolderResult.WrongPassword(0), EncryptedFolderResult.Done)
        repeat(2) { round ->
            viewModel.changePassword("current one".toCharArray(), "brand new password".toCharArray()) { closed++ }
            runCurrent()
            assertEquals(round, closed)
        }
    }

    @Test fun `the fingerprint option follows the state`() = runTest(dispatcher) {
        runCurrent()
        assertFalse(viewModel.form.value.isFingerprintOn)
        state.value = EncryptedFolderState.Open
        runCurrent()
        assertTrue(viewModel.form.value.isFingerprintOn)
        viewModel.turnOffFingerprint()
        runCurrent()
        coVerify { fingerprint.turnOff() }
    }
}
