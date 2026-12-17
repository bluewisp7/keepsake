// BiometricPromptScreen.kt
package app.keepsake.gallery.ui.component.auth.ui

/**
 * Project: Keepsake
 * File: BiometricPromptScreen
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.auth.ui.components.AuthErrorMessage
import app.keepsake.gallery.ui.component.auth.ui.components.FingerPrintIcon
import app.keepsake.gallery.ui.component.auth.viewmodel.AuthViewModel

@Composable
fun BiometricPromptScreen(
    authViewModel: AuthViewModel = hiltViewModel(),
    onAuthSuccess: () -> Unit
) {
    val authState by authViewModel.authState.collectAsState()
    val errorMessage by authViewModel.errorMessage.collectAsState()
    val activity = LocalActivity.current as FragmentActivity

    // Handle auth state changes
    LaunchedEffect(authState) {
        when (authState) {
            AuthViewModel.AuthState.Authenticated,
            AuthViewModel.AuthState.NotRequired -> {
                onAuthSuccess()
            }
            else -> {
                // Trigger authentication if not authenticated
                authViewModel.authenticate(activity)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp)
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // App logo - using foreground to avoid the previous error
            Image(
                painter = painterResource(id = R.mipmap.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(100.dp)
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Title
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Description
            Text(
                text = stringResource(R.string.biometric_auth_description),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(32.dp))

            // Fingerprint Icon
            FingerPrintIcon()

            Spacer(modifier = Modifier.height(16.dp))

            // Authenticate button
            Button(
                onClick = {
                    authViewModel.authenticate(activity)
                },
                modifier = Modifier.fillMaxWidth(0.7f)
            ) {
                Text(stringResource(R.string.authenticate))
            }

            // Error message
            errorMessage?.let { message ->
                Spacer(modifier = Modifier.height(16.dp))
                AuthErrorMessage(message)
            }
        }
    }
}
