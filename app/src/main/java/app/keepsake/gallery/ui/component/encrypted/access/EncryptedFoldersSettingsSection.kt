package app.keepsake.gallery.ui.component.encrypted.access

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.common.GroupedChevron
import app.keepsake.gallery.ui.component.common.GroupedDivider
import app.keepsake.gallery.ui.component.common.GroupedRow
import app.keepsake.gallery.ui.component.common.GroupedSection
import app.keepsake.gallery.ui.component.common.GroupedSwitch
import app.keepsake.gallery.ui.icons.KeepsakeIcons
import kotlinx.coroutines.launch

private enum class AccessDialog { CHANGE_PASSWORD, NEW_RECOVERY_KEY }

/**
 * Project: Keepsake
 * File: EncryptedFoldersSettingsSection
 *
 * Password, recovery key, fingerprint, showing in the lists and "Lock now" of the open encrypted folders, with their
 * dialogs. Goes inside the content of an [EncryptedFoldersGate], on the same navigation entry; the
 * caller gives the 16dp side margins.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun EncryptedFoldersSettingsSection(modifier: Modifier = Modifier) {
    val viewModel: EncryptedFoldersAccessViewModel = hiltViewModel()
    val form by viewModel.form.collectAsState()
    val showsEncrypted by viewModel.showsEncrypted.collectAsState()
    val activity = LocalActivity.current as? FragmentActivity
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf<AccessDialog?>(null) }

    fun open(which: AccessDialog) {
        viewModel.clearProblem()
        dialog = which
    }

    fun close() {
        viewModel.clearProblem()
        dialog = null
    }

    fun toggleFingerprint() {
        if (form.isFingerprintOn) {
            viewModel.turnOffFingerprint()
        } else if (activity != null) {
            scope.launch { viewModel.turnOnFingerprint(activity) }
        }
    }

    GroupedSection(header = stringResource(R.string.encrypted_folders), modifier = modifier) {
        GroupedRow(
            title = stringResource(R.string.encrypted_change_password),
            icon = KeepsakeIcons.Key,
            onClick = { open(AccessDialog.CHANGE_PASSWORD) },
            trailing = { GroupedChevron() }
        )
        GroupedDivider()
        GroupedRow(
            title = stringResource(R.string.encrypted_new_recovery_key),
            supportingText = stringResource(R.string.encrypted_new_recovery_key_desc),
            icon = KeepsakeIcons.RecoveryKey,
            onClick = { open(AccessDialog.NEW_RECOVERY_KEY) },
            trailing = { GroupedChevron() }
        )
        if (form.isFingerprintSupported) {
            GroupedDivider()
            GroupedRow(
                title = stringResource(R.string.encrypted_fingerprint),
                supportingText = form.notice ?: stringResource(R.string.encrypted_fingerprint_desc),
                icon = KeepsakeIcons.Fingerprint,
                onClick = ::toggleFingerprint,
                trailing = { GroupedSwitch(form.isFingerprintOn) { toggleFingerprint() } }
            )
        }
        showsEncrypted?.let { isShown ->
            GroupedDivider()
            GroupedRow(
                title = stringResource(R.string.encrypted_show_in_library),
                supportingText = stringResource(R.string.encrypted_show_in_library_desc),
                icon = KeepsakeIcons.Library,
                onClick = { viewModel.setShowsEncrypted(!isShown) },
                trailing = { GroupedSwitch(isShown, viewModel::setShowsEncrypted) }
            )
        }
        GroupedDivider()
        GroupedRow(
            title = stringResource(R.string.encrypted_lock_now),
            supportingText = stringResource(R.string.encrypted_lock_now_desc),
            icon = KeepsakeIcons.Lock,
            onClick = viewModel::lockNow
        )
    }

    when (dialog) {
        AccessDialog.CHANGE_PASSWORD -> ChangePasswordDialog(
            form = form,
            onChange = { current, new -> viewModel.changePassword(current, new, onDone = ::close) },
            onDismiss = ::close
        )
        AccessDialog.NEW_RECOVERY_KEY -> NewRecoveryKeyDialog(
            form = form,
            onConfirm = { password -> viewModel.replaceRecoveryKey(password, onDone = ::close) },
            onDismiss = ::close
        )
        null -> Unit
    }
}

@Composable
private fun ChangePasswordDialog(
    form: EncryptedAccessForm,
    onChange: (current: CharArray, new: CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    val current = rememberSecretState()
    val password = rememberSecretState()
    val repeated = rememberSecretState()
    val canChange = current.text.isNotEmpty() && isNewPasswordReady(password, repeated) &&
        form.waitSeconds == 0L && !form.isWorking
    fun submit() {
        if (canChange) onChange(current.copySecret(), password.copySecret())
    }

    SecretDialog(
        title = stringResource(R.string.encrypted_change_password),
        form = form,
        canConfirm = canChange,
        onConfirm = ::submit,
        onDismiss = onDismiss
    ) {
        PasswordField(
            state = current,
            label = stringResource(R.string.encrypted_password_current),
            enabled = !form.isWorking,
            problem = form.problemText()
        )
        NewPasswordFields(
            password = password,
            repeated = repeated,
            label = stringResource(R.string.encrypted_password_new),
            enabled = !form.isWorking,
            onReady = ::submit
        )
    }
}

@Composable
private fun NewRecoveryKeyDialog(
    form: EncryptedAccessForm,
    onConfirm: (CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    val password = rememberSecretState()
    val canConfirm = password.text.isNotEmpty() && form.waitSeconds == 0L && !form.isWorking
    fun submit() {
        if (canConfirm) onConfirm(password.copySecret())
    }

    SecretDialog(
        title = stringResource(R.string.encrypted_new_recovery_key),
        form = form,
        canConfirm = canConfirm,
        onConfirm = ::submit,
        onDismiss = onDismiss
    ) {
        Text(stringResource(R.string.encrypted_new_recovery_key_dialog))
        PasswordField(
            state = password,
            label = stringResource(R.string.encrypted_password),
            enabled = !form.isWorking,
            problem = form.problemText(),
            imeAction = ImeAction.Done,
            onDone = ::submit
        )
    }
}

@Composable
private fun SecretDialog(
    title: String,
    form: EncryptedAccessForm,
    canConfirm: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!form.isWorking) onDismiss() },
        title = { Text(title) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                content()
                if (form.isWorking) {
                    Text(stringResource(R.string.encrypted_working), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = canConfirm, onClick = onConfirm) { Text(stringResource(R.string.confirm)) }
        },
        dismissButton = {
            TextButton(enabled = !form.isWorking, onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
