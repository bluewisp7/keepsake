// AuthViewModel.kt
package app.keepsake.gallery.ui.component.auth.viewmodel

/**
 * Project: Keepsake
 * File: AuthViewModel
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import android.app.Application
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewModelScope
import app.keepsake.gallery.R
import app.keepsake.gallery.data.security.AuthRepository
import app.keepsake.gallery.data.security.biometric.BiometricAuthManager
import app.keepsake.gallery.data.security.biometric.BiometricAuthResult
import app.keepsake.gallery.ui.base.AndroidBaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AuthViewModel @Inject constructor(
    application: Application,
    private val biometricAuthManager: BiometricAuthManager,
    private val authRepository: AuthRepository
) : AndroidBaseViewModel(application) {
    private val _authState = MutableStateFlow<AuthState>(AuthState.NotAuthenticated)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    val isAuthenticated = authRepository.isAuthenticated

    init {
        viewModelScope.launch {
            authRepository.isAuthenticated.collect { isAuth ->
                if (isAuth) {
                    _authState.value = AuthState.Authenticated
                } else if (authRepository.isAuthRequired()) {
                    _authState.value = AuthState.NotAuthenticated
                } else {
                    _authState.value = AuthState.NotRequired
                }
            }
        }
    }

    fun isPinEnabled(): Boolean = authRepository.isPinEnabled()

    /** Returns true (and unlocks the app) if [pin] is correct. */
    fun verifyPin(pin: String): Boolean {
        val ok = authRepository.verifyPin(pin)
        if (ok) {
            _authState.value = AuthState.Authenticated
            _errorMessage.value = null
        }
        return ok
    }

    fun authenticate(activity: FragmentActivity) {
        // PIN lock is verified through the PIN screen, never auto-unlocked here
        if (authRepository.isPinEnabled()) return
        val context = getApplication<Application>()

        if (!biometricAuthManager.isBiometricEnabled()) {
            _authState.value = AuthState.Authenticated
            return
        }

        biometricAuthManager.authenticate(
            activity = activity,
            title = context.getString(R.string.biometric_auth_title),
            subtitle = context.getString(R.string.biometric_auth_subtitle),
            description = context.getString(R.string.biometric_auth_description),
            negativeButtonText = context.getString(R.string.biometric_auth_negative),
            onSuccess = {
                _authState.value = AuthState.Authenticated
                _errorMessage.value = null
            },
            onError = { result ->
                when (result) {
                    is BiometricAuthResult.Error -> _errorMessage.value = result.message
                    BiometricAuthResult.NotAvailable ->
                        _errorMessage.value = context.getString(R.string.biometric_not_available)
                    BiometricAuthResult.NotEnrolled ->
                        _errorMessage.value = context.getString(R.string.biometric_not_enrolled)
                    // a cancel is the user's own choice, not an error to show
                    else -> Unit
                }
            }
        )
    }

    fun logout() {
        authRepository.logout()
        _authState.value = AuthState.NotAuthenticated
    }

    sealed class AuthState {
        object NotRequired : AuthState()
        object NotAuthenticated : AuthState()
        object Authenticated : AuthState()
    }
}
