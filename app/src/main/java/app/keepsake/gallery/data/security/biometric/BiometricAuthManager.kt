package app.keepsake.gallery.data.security.biometric

/**
 * Project: Keepsake
 * File: BiometricAuthManager
 *
 * Orchestrates biometric prompts and tracks auth state (enabled flag, timeout
 * window, last-authenticated timestamp) backed by SharedPreferences.
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import android.content.Context
import android.content.SharedPreferences
import androidx.biometric.BiometricPrompt
import androidx.core.content.edit
import androidx.fragment.app.FragmentActivity
import app.keepsake.gallery.utils.AppLog as Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BiometricAuthManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: SharedPreferences
) {
    companion object {
        private const val TAG = "BiometricAuthManager"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_PIN_ENABLED = "pin_enabled"
        private const val KEY_AUTH_REQUIRED = "auth_required"
        // time of the last unlock, refreshed whenever the app goes to the background while unlocked
        private const val KEY_LAST_AUTHENTICATED = "last_authenticated"
        private const val KEY_LOCK_TIMEOUT = "lock_timeout"
    }

    private val _authState = MutableStateFlow<Boolean>(false)
    val authState: StateFlow<Boolean> = _authState

    // when the app left the foreground while unlocked, null when it did not (or was locked already)
    private var leftAtMs: Long? = null

    // when the app last started another screen on purpose (picker, chooser, permission page)
    private var handoffAtMs: Long? = null

    init {
        // still unlocked if the app was last used within the lock timeout
        _authState.value = LockPolicy.isSessionValid(
            timeout = getLockTimeout(),
            lastActiveMs = prefs.getLong(KEY_LAST_AUTHENTICATED, 0),
            nowMs = System.currentTimeMillis()
        )
    }

    fun getLockTimeout(): LockTimeout = LockTimeout.fromStorageKey(prefs.getString(KEY_LOCK_TIMEOUT, null))

    fun setLockTimeout(timeout: LockTimeout) {
        prefs.edit { putString(KEY_LOCK_TIMEOUT, timeout.storageKey) }
    }

    /**
     * The app stopped (home, app switch, screen off). Not called for a rotation. While locked there is
     * nothing to protect, and recording nothing here is what keeps the system biometric prompt from
     * locking the app again right after it unlocked it.
     */
    fun onAppBackgrounded(nowMs: Long = System.currentTimeMillis()) {
        if (!_authState.value) return
        leftAtMs = nowMs
        prefs.edit { putLong(KEY_LAST_AUTHENTICATED, nowMs) }
    }

    /** The app is visible again: lock it if it was away for the timeout. */
    fun onAppForegrounded(nowMs: Long = System.currentTimeMillis()) {
        val left = leftAtMs ?: return
        leftAtMs = null
        if (!_authState.value) return
        val handoff = LockPolicy.isHandoff(handoffAtMs, left)
        handoffAtMs = null
        if (LockPolicy.shouldLockOnReturn(getLockTimeout(), left, nowMs, handoff)) logout()
    }

    /** Called right before the app starts another screen on purpose, so its return is not treated as leaving. */
    fun markHandoff(nowMs: Long = System.currentTimeMillis()) {
        handoffAtMs = nowMs
    }

    fun isBiometricAvailable(): BiometricAuthResult {
        return BiometricPromptUtils.getBiometricStatus(context)
    }

    fun isBiometricEnabled(): Boolean {
        return prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false)
    }

    fun isPinEnabled(): Boolean = prefs.getBoolean(KEY_PIN_ENABLED, false)

    fun isAuthRequired(): Boolean {
        return prefs.getBoolean(KEY_AUTH_REQUIRED, false) && !_authState.value
    }

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit {
            putBoolean(KEY_BIOMETRIC_ENABLED, enabled)
            putBoolean(KEY_AUTH_REQUIRED, enabled)
            if (enabled) putBoolean(KEY_PIN_ENABLED, false)
        }
    }

    /** PIN and biometric are mutually exclusive: enabling one turns the other off. */
    fun setPinEnabled(enabled: Boolean) {
        prefs.edit(commit = true) {
            putBoolean(KEY_PIN_ENABLED, enabled)
            putBoolean(KEY_AUTH_REQUIRED, enabled)
            if (enabled) putBoolean(KEY_BIOMETRIC_ENABLED, false)
        }
    }

    /** Records a successful unlock (biometric or PIN) and opens the app. */
    fun markAuthenticated() {
        prefs.edit {
            putLong(KEY_LAST_AUTHENTICATED, System.currentTimeMillis())
        }
        _authState.value = true
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        description: String,
        negativeButtonText: String,
        onSuccess: () -> Unit,
        onError: (BiometricAuthResult) -> Unit
    ) {
        val biometricPrompt = BiometricPromptUtils.createBiometricPrompt(
            activity = activity,
            onAuthSuccess = {
                markAuthenticated()
                onSuccess()
            },
            onAuthError = { errorCode, errorMessage ->
                val result = when (errorCode) {
                    BiometricPrompt.ERROR_CANCELED -> BiometricAuthResult.Canceled
                    BiometricPrompt.ERROR_HW_NOT_PRESENT,
                    BiometricPrompt.ERROR_HW_UNAVAILABLE -> BiometricAuthResult.NotAvailable
                    BiometricPrompt.ERROR_NO_BIOMETRICS -> BiometricAuthResult.NotEnrolled
                    else -> BiometricAuthResult.Error(errorCode, errorMessage)
                }
                onError(result)
            }
        )

        val promptInfo = BiometricPromptUtils.createPromptInfo(
            title = title,
            subtitle = subtitle,
            description = description,
            negativeButtonText = negativeButtonText
        )

        try {
            biometricPrompt.authenticate(promptInfo)
        } catch (e: Exception) {
            Log.e(TAG, "Error displaying biometric prompt", e)
            onError(BiometricAuthResult.Error(-1, "Failed to show biometric prompt: ${e.message}"))
        }
    }

    fun logout() {
        _authState.value = false
        prefs.edit {
            putLong(KEY_LAST_AUTHENTICATED, 0)
        }
    }
}
