package app.keepsake.gallery.data.security.biometric

/**
 * How long the app may stay in the background before it asks for the unlock again.
 * [storageKey] is what is persisted, so it must never change once released.
 */
enum class LockTimeout(val storageKey: String, val millis: Long) {
    IMMEDIATELY("immediately", 0L),
    ONE_MINUTE("1_min", 60_000L),
    FIVE_MINUTES("5_min", 5 * 60_000L),
    FIFTEEN_MINUTES("15_min", 15 * 60_000L),
    THIRTY_MINUTES("30_min", 30 * 60_000L);

    companion object {
        /** Same window the app always used, so nothing changes for existing users. */
        val DEFAULT = FIVE_MINUTES

        fun fromStorageKey(key: String?): LockTimeout = entries.firstOrNull { it.storageKey == key } ?: DEFAULT
    }
}

/** The lock decisions as pure functions of time, so they can be tested without Android. */
object LockPolicy {
    /** A hand-off (picker, app chooser, permission page) counts when the app stops within this long after it. */
    const val HANDOFF_WINDOW_MS = 10_000L

    /** A returning hand-off is forgiven when it was this short, whatever the timeout; longer ones follow the timeout. */
    const val HANDOFF_GRACE_MS = 2 * 60_000L

    /** True when the time away is long enough to lock. A clock that moved backwards locks too. */
    fun isLockDue(timeout: LockTimeout, awayMs: Long): Boolean = awayMs < 0 || awayMs >= timeout.millis

    /** Whether an unlock stamped at [lastActiveMs] still holds at [nowMs], used when the process starts. */
    fun isSessionValid(timeout: LockTimeout, lastActiveMs: Long, nowMs: Long): Boolean =
        !isLockDue(timeout, nowMs - lastActiveMs)

    /** Whether the app stopping at [stoppedAtMs] belongs to a hand-off started at [handoffAtMs]. */
    fun isHandoff(handoffAtMs: Long?, stoppedAtMs: Long): Boolean =
        handoffAtMs != null && stoppedAtMs - handoffAtMs in 0..HANDOFF_WINDOW_MS

    /** Whether returning at [nowMs] after leaving at [leftAtMs] must lock. */
    fun shouldLockOnReturn(timeout: LockTimeout, leftAtMs: Long, nowMs: Long, handoff: Boolean): Boolean {
        val awayMs = nowMs - leftAtMs
        if (handoff && awayMs in 0 until HANDOFF_GRACE_MS) return false
        return isLockDue(timeout, awayMs)
    }
}
