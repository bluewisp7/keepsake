// AuthRepository.kt
package app.keepsake.gallery.data.security

/**
 * Project: Keepsake
 * File: AuthRepository
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import app.keepsake.gallery.data.security.biometric.BiometricAuthManager
import app.keepsake.gallery.data.security.biometric.LockTimeout
import app.keepsake.gallery.data.security.pin.PinManager
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepository @Inject constructor(
    private val biometricAuthManager: BiometricAuthManager,
    private val pinManager: PinManager
) {
    val isAuthenticated: StateFlow<Boolean> = biometricAuthManager.authState

    fun isBiometricEnabled(): Boolean {
        return biometricAuthManager.isBiometricEnabled()
    }

    fun isAuthRequired(): Boolean {
        return biometricAuthManager.isAuthRequired()
    }

    fun isPinEnabled(): Boolean = biometricAuthManager.isPinEnabled() && pinManager.hasPin()

    /** Checks [pin]; on success the app is unlocked. */
    fun verifyPin(pin: String): Boolean {
        if (!isPinEnabled() || !pinManager.verify(pin)) return false
        biometricAuthManager.markAuthenticated()
        return true
    }

    /** Turns the PIN lock on (replacing biometric). Returns false if [pin] is invalid. */
    fun setPin(pin: String): Boolean {
        if (!pinManager.setPin(pin)) return false
        biometricAuthManager.setPinEnabled(true)
        return true
    }

    /** Changes the PIN after checking [currentPin]. */
    fun changePin(currentPin: String, newPin: String): Boolean {
        if (!isPinEnabled() || !pinManager.verify(currentPin)) return false
        return pinManager.setPin(newPin)
    }

    /** Turns the PIN lock off after checking [currentPin]. */
    fun disablePin(currentPin: String): Boolean {
        if (!isPinEnabled() || !pinManager.verify(currentPin)) return false
        biometricAuthManager.setPinEnabled(false)
        pinManager.clear()
        return true
    }

    fun setBiometricEnabled(enabled: Boolean) {
        // While a PIN is set, the PIN has to be removed first (see disablePin)
        if (isPinEnabled()) return
        biometricAuthManager.setBiometricEnabled(enabled)
    }

    fun getLockTimeout(): LockTimeout = biometricAuthManager.getLockTimeout()

    fun setLockTimeout(timeout: LockTimeout) = biometricAuthManager.setLockTimeout(timeout)

    fun onAppBackgrounded() = biometricAuthManager.onAppBackgrounded()

    fun onAppForegrounded() = biometricAuthManager.onAppForegrounded()

    fun markHandoff() = biometricAuthManager.markHandoff()

    fun logout() {
        biometricAuthManager.logout()
    }
}
