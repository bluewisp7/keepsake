package app.keepsake.gallery.ui.component.encrypted.access

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.encrypted.RecoveryKeyToConfirm
import app.keepsake.gallery.ui.icons.KeepsakeIcons

/**
 * Project: Keepsake
 * File: SetupScreens
 *
 * Choosing the password of the encrypted folders, then saving and confirming the recovery key.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
internal fun SetupScreen(
    wasInterrupted: Boolean,
    form: EncryptedAccessForm,
    onSetUp: (CharArray) -> Unit,
    onBack: () -> Unit,
) {
    val password = rememberSecretState()
    val repeated = rememberSecretState()
    fun submit() = onSetUp(password.copySecret())

    AccessPage(onBack = onBack) {
        AccessHeader(
            icon = KeepsakeIcons.Lock,
            title = stringResource(R.string.encrypted_setup_title),
            body = stringResource(R.string.encrypted_setup_body)
        )
        if (wasInterrupted) {
            AccessCard(icon = KeepsakeIcons.RecoveryKey, text = stringResource(R.string.encrypted_setup_interrupted))
        }
        AccessCard(
            icon = KeepsakeIcons.Key,
            title = stringResource(R.string.encrypted_setup_warning_title),
            text = stringResource(R.string.encrypted_setup_warning),
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        )
        NewPasswordFields(
            password = password,
            repeated = repeated,
            label = stringResource(R.string.encrypted_password),
            enabled = !form.isWorking,
            onReady = ::submit
        )
        // a wait left over from an earlier vault has no meaning here
        form.copy(waitSeconds = 0).problemText()?.let { ProblemText(it) }
        AccessButton(
            text = stringResource(R.string.encrypted_continue),
            enabled = isNewPasswordReady(password, repeated),
            isWorking = form.isWorking,
            onClick = ::submit
        )
    }
}

@Composable
internal fun RecoveryKeyScreen(
    recoveryKey: RecoveryKeyToConfirm,
    form: EncryptedAccessForm,
    onConfirm: (List<CharArray>) -> Unit,
    onEdit: () -> Unit,
    onStop: () -> Unit,
) {
    var isChecking by remember(recoveryKey) { mutableStateOf(false) }
    var isStopping by remember(recoveryKey) { mutableStateOf(false) }

    fun goBack() {
        if (isChecking) {
            onEdit()
            isChecking = false
        } else {
            isStopping = true
        }
    }
    BackHandler(enabled = !form.isWorking) { goBack() }

    // the screen turning off by itself would throw the key away while it is copied by hand
    AccessPage(onBack = { if (!form.isWorking) goBack() }) {
        if (isChecking) {
            CheckRecoveryKey(recoveryKey, form, onConfirm, onShowAgain = ::goBack)
        } else {
            ShowRecoveryKey(recoveryKey, onSaved = { isChecking = true })
        }
    }

    if (isStopping) {
        StopDialog(
            isSetup = recoveryKey.isSetup,
            onStop = {
                isStopping = false
                onStop()
            },
            onDismiss = { isStopping = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShowRecoveryKey(recoveryKey: RecoveryKeyToConfirm, onSaved: () -> Unit) {
    val context = LocalContext.current
    var isCopying by remember { mutableStateOf(false) }
    // kept, because the key itself is wiped a moment before this screen goes away
    val groups = remember(recoveryKey) {
        List(RecoveryKeyToConfirm.GROUP_COUNT) { String(RecoveryKeyToConfirm.group(recoveryKey.key, it)) }
    }

    AccessHeader(
        icon = KeepsakeIcons.RecoveryKey,
        title = stringResource(R.string.encrypted_recovery_title),
        body = stringResource(
            if (recoveryKey.isSetup) R.string.encrypted_recovery_body else R.string.encrypted_recovery_replace_body
        )
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .keepScreenOn()
    ) {
        groups.forEachIndexed { index, group -> RecoveryKeyGroup(number = index + 1, text = group) }
    }
    Text(
        text = stringResource(R.string.encrypted_recovery_time),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    AccessButton(
        text = stringResource(R.string.encrypted_recovery_saved),
        enabled = true,
        isWorking = false,
        onClick = onSaved
    )
    OutlinedButton(onClick = { isCopying = true }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.encrypted_recovery_copy))
    }

    if (isCopying) {
        AlertDialog(
            onDismissRequest = { isCopying = false },
            title = { Text(stringResource(R.string.encrypted_recovery_copy_title)) },
            text = { Text(stringResource(R.string.encrypted_recovery_copy_body)) },
            confirmButton = {
                TextButton(onClick = {
                    isCopying = false
                    copyAsSensitive(context, groups.joinToString("-"))
                }) { Text(stringResource(R.string.encrypted_recovery_copy)) }
            },
            dismissButton = {
                TextButton(onClick = { isCopying = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun RecoveryKeyGroup(number: Int, text: String) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Text(
                text = number.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = text,
                style = MaterialTheme.typography.titleLarge,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun CheckRecoveryKey(
    recoveryKey: RecoveryKeyToConfirm,
    form: EncryptedAccessForm,
    onConfirm: (List<CharArray>) -> Unit,
    onShowAgain: () -> Unit,
) {
    val fields = recoveryKey.askedGroups.map { rememberSecretState() }
    val isComplete = fields.all { it.text.trim().length == RecoveryKeyToConfirm.GROUP_SIZE }
    fun submit() {
        if (isComplete) onConfirm(fields.map { it.copySecret() })
    }

    AccessHeader(
        icon = KeepsakeIcons.RecoveryKey,
        title = stringResource(R.string.encrypted_recovery_check_title),
        body = stringResource(R.string.encrypted_recovery_check_body)
    )
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.keepScreenOn()
    ) {
        recoveryKey.askedGroups.forEachIndexed { index, group ->
            val isLast = index == recoveryKey.askedGroups.lastIndex
            RecoveryKeyField(
                state = fields[index],
                label = stringResource(R.string.encrypted_recovery_group, group + 1),
                enabled = !form.isWorking,
                imeAction = if (isLast) ImeAction.Done else ImeAction.Next,
                onDone = if (isLast) ::submit else null
            )
        }
    }
    form.copy(waitSeconds = 0).problemText()?.let { ProblemText(it) }
    AccessButton(
        text = stringResource(R.string.encrypted_recovery_confirm),
        enabled = isComplete,
        isWorking = form.isWorking,
        onClick = ::submit
    )
    TextButton(onClick = onShowAgain, enabled = !form.isWorking, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.encrypted_recovery_show_again))
    }
}

@Composable
private fun StopDialog(isSetup: Boolean, onStop: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (isSetup) R.string.encrypted_recovery_stop_setup_title
                    else R.string.encrypted_recovery_stop_replace_title
                )
            )
        },
        text = {
            Text(
                stringResource(
                    if (isSetup) R.string.encrypted_recovery_stop_setup_body
                    else R.string.encrypted_recovery_stop_replace_body
                )
            )
        },
        confirmButton = {
            TextButton(onClick = onStop) {
                Text(
                    stringResource(
                        if (isSetup) R.string.encrypted_recovery_stop else R.string.encrypted_recovery_keep_old
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

// marked sensitive, so the system's clipboard preview shows dots instead of the key
private fun copyAsSensitive(context: Context, text: String) {
    val clip = ClipData.newPlainText("", text)
    clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}
