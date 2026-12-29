package app.keepsake.gallery.data.encrypted

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.edit

/** Time that the date and time settings can't change. */
internal interface AttemptClock {
    /** Milliseconds since the phone started, sleep included. */
    fun elapsedMs(): Long

    /** Differs after every restart of the phone. */
    fun bootCount(): Int
}

internal class SystemAttemptClock(private val context: Context) : AttemptClock {
    override fun elapsedMs(): Long = SystemClock.elapsedRealtime()
    override fun bootCount(): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
}

/**
 * Project: Keepsake
 * File: WrongPasswordDelay
 *
 * The growing wait after wrong passwords for the encrypted folders. Kept on disk, so closing the
 * app doesn't shorten it, and counted from the phone's start, so moving the clock doesn't either.
 * Restarting the phone starts the current wait again. It never locks for good and deletes nothing.
 *
 * This slows down someone typing on this phone. Someone who copied the key file can guess without
 * it, which is what the slow key derivation and a good password are for.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
internal class WrongPasswordDelay(
    private val preferences: () -> SharedPreferences,
    private val clock: AttemptClock
) {
    /** How long until the next try, 0 when it may come now. */
    @Synchronized
    fun remainingMs(): Long {
        val prefs = preferences()
        val wait = waitAfter(prefs.getInt(KEY_FAILURES, 0))
        if (wait == 0L) return 0
        val waited = clock.elapsedMs() - prefs.getLong(KEY_STARTED_AT, 0)
        if (prefs.getInt(KEY_BOOT, Int.MIN_VALUE) != clock.bootCount() || waited < 0) {
            startWait(prefs)
            return wait
        }
        return maxOf(0, wait - waited)
    }

    /** Written to disk before it returns, so the result can't be shown and then forgotten. */
    @Synchronized
    fun recordFailure() {
        val prefs = preferences()
        val failures = prefs.getInt(KEY_FAILURES, 0)
        prefs.edit(commit = true) { putInt(KEY_FAILURES, minOf(failures, MAX_COUNTED) + 1) }
        startWait(prefs)
    }

    @Synchronized
    fun reset() {
        if (preferences().contains(KEY_FAILURES)) preferences().edit(commit = true) { clear() }
    }

    private fun startWait(prefs: SharedPreferences) = prefs.edit(commit = true) {
        putLong(KEY_STARTED_AT, clock.elapsedMs())
        putInt(KEY_BOOT, clock.bootCount())
    }

    companion object {
        private const val KEY_FAILURES = "failures"
        private const val KEY_STARTED_AT = "started_at"
        private const val KEY_BOOT = "boot"
        private const val MAX_COUNTED = 1000

        // the first three are free: everyone mistypes
        private const val FREE_FAILURES = 3
        private val WAITS_MS = longArrayOf(5_000, 15_000, 30_000, 60_000, 5 * 60_000, 15 * 60_000)

        /** The wait after this many wrong passwords in a row. */
        fun waitAfter(failures: Int): Long =
            if (failures <= FREE_FAILURES) 0 else WAITS_MS[minOf(failures - FREE_FAILURES, WAITS_MS.size) - 1]
    }
}
