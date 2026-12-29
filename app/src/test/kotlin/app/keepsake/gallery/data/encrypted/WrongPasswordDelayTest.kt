package app.keepsake.gallery.data.encrypted

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

internal class FakeAttemptClock(var elapsed: Long = 1_000_000, var boot: Int = 7) : AttemptClock {
    override fun elapsedMs() = elapsed
    override fun bootCount() = boot
}

/** The wait after wrong passwords grows, and neither a restart nor the clock gets around it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class WrongPasswordDelayTest {

    private val prefs: SharedPreferences = ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences("delay_test", Context.MODE_PRIVATE)
    private val clock = FakeAttemptClock()
    private fun newProcess() = WrongPasswordDelay({ prefs }, clock)
    private val delay = newProcess()

    private fun fail(times: Int) = repeat(times) { delay.recordFailure() }

    @Test fun `a few mistakes cost nothing`() {
        assertEquals(0, delay.remainingMs())
        fail(3)
        assertEquals(0, delay.remainingMs())
        fail(1)
        assertEquals(5_000, delay.remainingMs())
    }

    @Test fun `the wait only grows and stops growing at a quarter of an hour`() {
        val waits = (0..50).map(WrongPasswordDelay::waitAfter)
        assertEquals(waits.sorted(), waits)
        assertEquals(15 * 60_000L, waits.last())
        assertEquals(15 * 60_000L, WrongPasswordDelay.waitAfter(Int.MAX_VALUE))
    }

    @Test fun `the wait passes with time and the next mistake waits longer`() {
        fail(4)
        clock.elapsed += 4_999
        assertEquals(1, delay.remainingMs())
        clock.elapsed += 1
        assertEquals(0, delay.remainingMs())
        fail(1)
        assertEquals(15_000, delay.remainingMs())
    }

    @Test fun `closing the app does not shorten it`() {
        fail(6)
        clock.elapsed += 10_000
        assertEquals(20_000, newProcess().remainingMs())
    }

    @Test fun `restarting the phone starts the wait again`() {
        fail(6)
        clock.elapsed += 29_000
        clock.boot++
        assertEquals(30_000, newProcess().remainingMs())
        clock.elapsed += 30_000
        assertEquals(0, newProcess().remainingMs())
    }

    @Test fun `a time before the start of the wait counts as a restart`() {
        fail(6)
        clock.elapsed = 5
        assertEquals(30_000, delay.remainingMs())
    }

    @Test fun `the right password clears it`() {
        fail(9)
        delay.reset()
        assertEquals(0, delay.remainingMs())
        fail(1)
        assertEquals(0, delay.remainingMs())
        assertTrue(prefs.contains("failures"))
    }
}
