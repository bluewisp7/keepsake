package app.keepsake.gallery.data.encrypted

import app.keepsake.gallery.data.encrypted.EncryptedFolderIdleLock.Companion.IDLE_LIMIT_MS
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The encrypted folders lock after five untouched minutes, but never under a move or a playing video. */
@OptIn(ExperimentalCoroutinesApi::class)
class EncryptedFolderIdleLockTest {

    private val isOpen = MutableStateFlow(true)
    private val isMoving = MutableStateFlow(false)

    private fun TestScope.idleLock() =
        EncryptedFolderIdleLock(isOpen, isMoving, { isOpen.value = false }, backgroundScope).also { runCurrent() }

    private fun TestScope.pass(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test fun `locks after five minutes without a touch`() = runTest {
        idleLock()
        pass(IDLE_LIMIT_MS - 1)
        assertTrue(isOpen.value)
        pass(1)
        assertFalse(isOpen.value)
    }

    @Test fun `a touch starts the time again`() = runTest {
        val idleLock = idleLock()
        repeat(3) {
            pass(IDLE_LIMIT_MS - 1)
            idleLock.onUserInteraction()
            runCurrent()
        }
        pass(IDLE_LIMIT_MS - 1)
        assertTrue(isOpen.value)
        pass(1)
        assertFalse(isOpen.value)
    }

    @Test fun `a running move keeps them open and the full time follows it`() = runTest {
        idleLock()
        isMoving.value = true
        pass(3 * IDLE_LIMIT_MS)
        assertTrue(isOpen.value)
        isMoving.value = false
        runCurrent()
        pass(IDLE_LIMIT_MS - 1)
        assertTrue(isOpen.value)
        pass(1)
        assertFalse(isOpen.value)
    }

    @Test fun `playback keeps them open until the last hold is released`() = runTest {
        val idleLock = idleLock()
        val releaseFirst = idleLock.hold()
        val releaseSecond = idleLock.hold()
        releaseFirst()
        pass(3 * IDLE_LIMIT_MS)
        assertTrue(isOpen.value)
        releaseSecond()
        runCurrent()
        pass(IDLE_LIMIT_MS)
        assertFalse(isOpen.value)
    }

    @Test fun `unlocking again gets the full time`() = runTest {
        idleLock()
        pass(IDLE_LIMIT_MS)
        assertFalse(isOpen.value)
        pass(IDLE_LIMIT_MS - 1)
        isOpen.value = true
        runCurrent()
        pass(IDLE_LIMIT_MS - 1)
        assertTrue(isOpen.value)
        pass(1)
        assertFalse(isOpen.value)
    }
}
