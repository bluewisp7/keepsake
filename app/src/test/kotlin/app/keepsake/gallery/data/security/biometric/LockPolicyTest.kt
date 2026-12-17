package app.keepsake.gallery.data.security.biometric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockPolicyTest {

    private val minute = 60_000L

    @Test fun `default is five minutes like before`() {
        assertEquals(LockTimeout.FIVE_MINUTES, LockTimeout.DEFAULT)
        assertEquals(5 * minute, LockTimeout.DEFAULT.millis)
    }

    @Test fun `storage keys round trip and unknown falls back to the default`() {
        LockTimeout.entries.forEach { assertEquals(it, LockTimeout.fromStorageKey(it.storageKey)) }
        assertEquals(LockTimeout.DEFAULT, LockTimeout.fromStorageKey(null))
        assertEquals(LockTimeout.DEFAULT, LockTimeout.fromStorageKey("garbage"))
    }

    @Test fun `immediately locks on any return, even after a split second`() {
        assertTrue(LockPolicy.shouldLockOnReturn(LockTimeout.IMMEDIATELY, leftAtMs = 1_000, nowMs = 1_000, handoff = false))
        assertTrue(LockPolicy.shouldLockOnReturn(LockTimeout.IMMEDIATELY, leftAtMs = 1_000, nowMs = 1_200, handoff = false))
    }

    @Test fun `a timeout locks exactly at its boundary and not before`() {
        val left = 10_000L
        assertFalse(LockPolicy.shouldLockOnReturn(LockTimeout.ONE_MINUTE, left, left + minute - 1, handoff = false))
        assertTrue(LockPolicy.shouldLockOnReturn(LockTimeout.ONE_MINUTE, left, left + minute, handoff = false))
        assertFalse(LockPolicy.shouldLockOnReturn(LockTimeout.FIVE_MINUTES, left, left + 4 * minute, handoff = false))
        assertTrue(LockPolicy.shouldLockOnReturn(LockTimeout.FIVE_MINUTES, left, left + 5 * minute, handoff = false))
        assertFalse(LockPolicy.shouldLockOnReturn(LockTimeout.FIFTEEN_MINUTES, left, left + 14 * minute, handoff = false))
        assertTrue(LockPolicy.shouldLockOnReturn(LockTimeout.THIRTY_MINUTES, left, left + 30 * minute, handoff = false))
    }

    @Test fun `a quick return from a hand-off never locks, even with immediately`() {
        assertFalse(LockPolicy.shouldLockOnReturn(LockTimeout.IMMEDIATELY, 0, 30_000, handoff = true))
        assertFalse(LockPolicy.shouldLockOnReturn(LockTimeout.ONE_MINUTE, 0, 90_000, handoff = true))
    }

    @Test fun `a long stay in another app locks even after a hand-off`() {
        assertTrue(LockPolicy.shouldLockOnReturn(LockTimeout.IMMEDIATELY, 0, LockPolicy.HANDOFF_GRACE_MS, handoff = true))
        assertTrue(LockPolicy.shouldLockOnReturn(LockTimeout.ONE_MINUTE, 0, 10 * minute, handoff = true))
        assertFalse(LockPolicy.shouldLockOnReturn(LockTimeout.THIRTY_MINUTES, 0, 10 * minute, handoff = true))
    }

    @Test fun `a clock that moved backwards locks`() {
        assertTrue(LockPolicy.shouldLockOnReturn(LockTimeout.THIRTY_MINUTES, leftAtMs = 100_000, nowMs = 50_000, handoff = false))
        assertTrue(LockPolicy.shouldLockOnReturn(LockTimeout.THIRTY_MINUTES, leftAtMs = 100_000, nowMs = 50_000, handoff = true))
    }

    @Test fun `a hand-off only counts when the app stopped right after it`() {
        assertTrue(LockPolicy.isHandoff(handoffAtMs = 1_000, stoppedAtMs = 1_300))
        assertTrue(LockPolicy.isHandoff(handoffAtMs = 1_000, stoppedAtMs = 1_000 + LockPolicy.HANDOFF_WINDOW_MS))
        assertFalse(LockPolicy.isHandoff(handoffAtMs = 1_000, stoppedAtMs = 2_000 + LockPolicy.HANDOFF_WINDOW_MS))
        assertFalse(LockPolicy.isHandoff(handoffAtMs = 5_000, stoppedAtMs = 1_000))
        assertFalse(LockPolicy.isHandoff(handoffAtMs = null, stoppedAtMs = 1_000))
    }

    @Test fun `process start keeps the session inside the timeout`() {
        val last = 1_000_000L
        assertTrue(LockPolicy.isSessionValid(LockTimeout.FIVE_MINUTES, last, last + 5 * minute - 1))
        assertFalse(LockPolicy.isSessionValid(LockTimeout.FIVE_MINUTES, last, last + 5 * minute))
        assertFalse(LockPolicy.isSessionValid(LockTimeout.IMMEDIATELY, last, last))
        assertFalse(LockPolicy.isSessionValid(LockTimeout.THIRTY_MINUTES, lastActiveMs = 0, nowMs = 1_700_000_000_000))
    }
}
