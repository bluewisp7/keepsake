package app.keepsake.gallery.ui.component.encrypted.access

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import app.keepsake.gallery.R
import app.keepsake.gallery.data.encrypted.EncryptedFolder
import app.keepsake.gallery.data.encrypted.EncryptedFolderState
import app.keepsake.gallery.ui.component.common.AppBarWithOptionalBackButton
import app.keepsake.gallery.ui.component.common.EmptyState
import app.keepsake.gallery.ui.icons.KeepsakeIcons
import app.keepsake.gallery.utils.AppConstants

/**
 * Project: Keepsake
 * File: EncryptedFoldersGate
 *
 * Shows [content] only while the encrypted folders are open, and otherwise whatever is needed to
 * open them: setup, unlock, forgotten password. Locking takes [content] off the screen at once.
 *
 * A new recovery key asked for in [EncryptedFoldersSettingsSection] is also shown here, in place of
 * [content], so that section belongs inside a gate.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun EncryptedFoldersGate(onBack: () -> Unit, content: @Composable () -> Unit) {
    val viewModel: EncryptedFoldersAccessViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()
    val recoveryKey by viewModel.recoveryKeyToConfirm.collectAsState()
    val needsNewPassword by viewModel.needsNewPassword.collectAsState()
    val form by viewModel.form.collectAsState()

    // a card can be put back, or the key file restored, while the app is in the background
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    val fingerprintStart = remember { FingerprintStart() }
    LifecycleStartEffect(Unit) {
        // the time away ran out on this screen: the same as opening it again
        if (fingerprintStart.wasOpenOnLeaving && viewModel.state.value != EncryptedFolderState.Open) {
            fingerprintStart.isDue = true
        }
        onStopOrDispose { fingerprintStart.wasOpenOnLeaving = viewModel.state.value == EncryptedFolderState.Open }
    }
    SideEffect { if (state == EncryptedFolderState.Open) fingerprintStart.isDue = false }

    val shownKey = recoveryKey?.takeIf { it.isSetup || state == EncryptedFolderState.Open }
    when {
        shownKey != null -> RecoveryKeyScreen(
            recoveryKey = shownKey,
            form = form,
            onConfirm = viewModel::confirmRecoveryKey,
            onEdit = viewModel::clearProblem,
            onStop = viewModel::cancelRecoveryKey
        )
        needsNewPassword -> NewPasswordScreen(
            form = form,
            onSave = viewModel::setNewPassword,
            onBack = viewModel::cancelNewPassword
        )
        else -> when (val current = state) {
            EncryptedFolderState.Checking -> CheckingScreen()
            EncryptedFolderState.Open -> content()
            is EncryptedFolderState.NotSetUp -> SetupScreen(
                wasInterrupted = current.wasInterrupted,
                form = form,
                onSetUp = viewModel::setUp,
                onBack = onBack
            )
            EncryptedFolderState.Locked -> UnlockScreen(
                viewModel = viewModel,
                form = form,
                fingerprintStart = fingerprintStart,
                onBack = onBack
            )
            EncryptedFolderState.Unavailable -> BlockedScreen(
                icon = KeepsakeIcons.Folder,
                title = stringResource(R.string.encrypted_unavailable_title),
                body = stringResource(R.string.encrypted_unavailable_body),
                onCheckAgain = viewModel::refresh,
                onBack = onBack
            )
            EncryptedFolderState.NeedsKeyFile -> BlockedScreen(
                icon = KeepsakeIcons.Key,
                title = stringResource(R.string.encrypted_needs_key_title),
                body = stringResource(
                    R.string.encrypted_needs_key_body,
                    EncryptedFolder.KEY_FILE_NAME,
                    EncryptedFolder.DIR_NAME
                ),
                onCheckAgain = viewModel::refresh,
                onBack = onBack
            )
        }
    }
}

/**
 * Whether the unlock screen may open the fingerprint prompt by itself: once each time this screen is
 * opened, never after locking on purpose or after the prompt was closed.
 */
internal class FingerprintStart {
    var isDue = true
    var wasOpenOnLeaving = false
}

// the look at the disk is short, so a spinner would only flash
@Composable
private fun CheckingScreen() {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
}

@Composable
private fun BlockedScreen(
    icon: ImageVector,
    title: String,
    body: String,
    onCheckAgain: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            AppBarWithOptionalBackButton(title = stringResource(R.string.encrypted_folders), onBackClick = onBack)
        }
    ) { _ ->
        EmptyState(
            icon = icon,
            title = title,
            body = body,
            actionLabel = stringResource(R.string.encrypted_check_again),
            onAction = onCheckAgain,
            bottomPadding = AppConstants.BOTTOM_NAV_CONTENT_PADDING
        )
    }
}
