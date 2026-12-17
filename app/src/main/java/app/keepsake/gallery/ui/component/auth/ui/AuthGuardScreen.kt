// AuthGuardScreen.kt
package app.keepsake.gallery.ui.component.auth.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import app.keepsake.gallery.ui.component.auth.viewmodel.AuthViewModel

/**
 * Project: Keepsake
 * File: AuthGuardScreen
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Composable
fun AuthGuardScreen(
    viewModel: AuthViewModel = hiltViewModel(),
    content: @Composable () -> Unit
) {
    val authState by viewModel.authState.collectAsState()

    when (authState) {
        AuthViewModel.AuthState.Authenticated,
        AuthViewModel.AuthState.NotRequired -> {
            content()
        }
        AuthViewModel.AuthState.NotAuthenticated -> {
            if (viewModel.isPinEnabled()) {
                PinPromptScreen(authViewModel = viewModel)
            } else {
                BiometricPromptScreen(
                    authViewModel = viewModel,
                    onAuthSuccess = {}
                )
            }
        }
    }
}
