package app.keepsake.gallery.ui.component.encrypted.access

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.keepsake.gallery.R
import app.keepsake.gallery.data.encrypted.EncryptedFolderResult
import app.keepsake.gallery.ui.icons.KeepsakeIcons
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Project: Keepsake
 * File: UnlockScreens
 *
 * Opening the encrypted folders with the password, a fingerprint or the recovery key.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
internal fun UnlockScreen(
    viewModel: EncryptedFoldersAccessViewModel,
    form: EncryptedAccessForm,
    fingerprintStart: FingerprintStart,
    onBack: () -> Unit,
) {
    var isForgotten by rememberSaveable { mutableStateOf(false) }
    if (isForgotten) {
        val close = {
            viewModel.clearProblem()
            isForgotten = false
        }
        BackHandler(onBack = close)
        ForgottenPasswordScreen(form = form, onRecover = viewModel::unlockWithRecoveryKey, onBack = close)
        return
    }

    val activity = LocalActivity.current as? FragmentActivity
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(activity, lifecycle, form.isFingerprintOn) {
        if (activity == null || !form.isFingerprintOn) return@LaunchedEffect
        // the system refuses a prompt before the screen has settled
        lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
        if (!fingerprintStart.isDue) return@LaunchedEffect
        fingerprintStart.isDue = false
        scope.launch { viewModel.unlockWithFingerprint(activity) }
    }
    PasswordScreen(
        form = form,
        onUnlock = viewModel::unlock,
        onFingerprint = activity
            ?.takeIf { form.isFingerprintOn }
            ?.let { { scope.launch { viewModel.unlockWithFingerprint(it) } } },
        onForgotten = {
            viewModel.clearProblem()
            isForgotten = true
        },
        onBack = onBack
    )
}

@Composable
private fun PasswordScreen(
    form: EncryptedAccessForm,
    onUnlock: (CharArray) -> Unit,
    onFingerprint: (() -> Unit)?,
    onForgotten: () -> Unit,
    onBack: () -> Unit,
) {
    val password = rememberSecretState()
    val canUnlock = password.text.isNotEmpty() && form.waitSeconds == 0L && !form.isWorking
    fun submit() {
        if (canUnlock) onUnlock(password.copySecret())
    }
    LaunchedEffect(form.problem) {
        if (form.problem is EncryptedFolderResult.WrongPassword) password.clearText()
    }

    AccessPage(onBack = onBack) {
        AccessHeader(
            icon = KeepsakeIcons.Lock,
            title = stringResource(R.string.encrypted_unlock_title),
            body = stringResource(R.string.encrypted_unlock_body)
        )
        PasswordField(
            state = password,
            label = stringResource(R.string.encrypted_password),
            enabled = !form.isWorking,
            problem = form.problemText(),
            imeAction = ImeAction.Done,
            onDone = ::submit
        )
        AccessButton(
            text = stringResource(R.string.encrypted_unlock),
            enabled = canUnlock,
            isWorking = form.isWorking,
            onClick = ::submit
        )
        if (onFingerprint != null) {
            OutlinedButton(onClick = onFingerprint, enabled = !form.isWorking, modifier = Modifier.fillMaxWidth()) {
                Icon(KeepsakeIcons.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.encrypted_unlock_fingerprint))
            }
        }
        TextButton(onClick = onForgotten, enabled = !form.isWorking, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.encrypted_unlock_forgot))
        }
    }
}

@Composable
private fun ForgottenPasswordScreen(
    form: EncryptedAccessForm,
    onRecover: (CharArray) -> Unit,
    onBack: () -> Unit,
) {
    val recoveryKey = rememberSecretState()
    val canRecover = recoveryKey.text.isNotBlank() && !form.isWorking
    fun submit() {
        if (canRecover) onRecover(recoveryKey.copySecret())
    }

    AccessPage(onBack = onBack) {
        AccessHeader(
            icon = KeepsakeIcons.RecoveryKey,
            title = stringResource(R.string.encrypted_forgot_title),
            body = stringResource(R.string.encrypted_forgot_body)
        )
        RecoveryKeyField(
            state = recoveryKey,
            label = stringResource(R.string.encrypted_forgot_key),
            enabled = !form.isWorking,
            isWholeKey = true,
            // a recovery key never has to wait
            problem = form.copy(waitSeconds = 0).problemText(),
            imeAction = ImeAction.Done,
            onDone = ::submit
        )
        AccessButton(
            text = stringResource(R.string.encrypted_continue),
            enabled = canRecover,
            isWorking = form.isWorking,
            onClick = ::submit
        )
    }
}

/** After the recovery key was accepted. */
@Composable
internal fun NewPasswordScreen(
    form: EncryptedAccessForm,
    onSave: (CharArray) -> Unit,
    onBack: () -> Unit,
) {
    val password = rememberSecretState()
    val repeated = rememberSecretState()
    fun submit() = onSave(password.copySecret())
    BackHandler(enabled = !form.isWorking, onBack = onBack)

    AccessPage(onBack = { if (!form.isWorking) onBack() }) {
        AccessHeader(
            icon = KeepsakeIcons.Key,
            title = stringResource(R.string.encrypted_new_password_title),
            body = stringResource(R.string.encrypted_new_password_body)
        )
        NewPasswordFields(
            password = password,
            repeated = repeated,
            label = stringResource(R.string.encrypted_password_new),
            enabled = !form.isWorking,
            onReady = ::submit
        )
        form.copy(waitSeconds = 0).problemText()?.let { ProblemText(it) }
        AccessButton(
            text = stringResource(R.string.encrypted_new_password_save),
            enabled = isNewPasswordReady(password, repeated),
            isWorking = form.isWorking,
            onClick = ::submit
        )
    }
}
