package app.keepsake.gallery.utils

import android.util.Log
import app.keepsake.gallery.BuildConfig

/**
 * Project: Keepsake
 * File: AppLog
 *
 * Thin wrapper around [android.util.Log] that no-ops verbose/debug/info/warn
 * logging in release builds (IMPROVEMENTS.md #15). Errors still log in release —
 * there's no crash-reporting or analytics pipeline in this app (no network calls
 * at all), so they only ever reach the device's own logcat.
 *
 * Call sites are still responsible for never passing file paths, URIs, filenames,
 * or biometric outcomes in the message (see CLAUDE.md) — this wrapper only
 * controls *when* a message logs, not *what's* safe to put in one.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
object AppLog {
    fun d(tag: String, msg: String) {
        if (BuildConfig.DEBUG) Log.d(tag, msg)
    }

    fun i(tag: String, msg: String) {
        if (BuildConfig.DEBUG) Log.i(tag, msg)
    }

    fun w(tag: String, msg: String) {
        if (BuildConfig.DEBUG) Log.w(tag, msg)
    }

    fun e(tag: String, msg: String, throwable: Throwable? = null) {
        if (throwable != null) Log.e(tag, msg, throwable) else Log.e(tag, msg)
    }
}
