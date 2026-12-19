package app.keepsake.gallery.ui.component.settings.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.backup.TagBackupEntry
import app.keepsake.gallery.data.security.pin.PinManager
import app.keepsake.gallery.ui.component.settings.isValidBackupPin
import java.text.DateFormat
import java.util.Date

/**
 * Project: Keepsake
 * File: BackupConfirmationDialogs
 *
 * The tag backup dialog (optional PIN, remember it on this device), the restore chooser and
 * the restore PIN prompt. Never log a PIN.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

// digits only and, unlike the app lock PIN, no upper limit
@Composable
private fun BackupPinField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    enabled: Boolean,
    isError: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.all { c -> c in '0'..'9' }) onValueChange(it) },
        singleLine = true,
        enabled = enabled,
        isError = isError,
        label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun WorkingLine(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * Back up tags: leave the PIN empty for a plain backup. [savedPin] pre-fills both fields and
 * ticks "Remember"; [onConfirm] gets the PIN ("" for none) and whether to remember it.
 */
@Composable
fun BackupDialog(
    savedPin: String?,
    isWorking: Boolean,
    onConfirm: (pin: String, rememberPin: Boolean) -> Unit,
    onForgetSavedPin: () -> Unit,
    onCancel: () -> Unit,
) {
    var pin by remember(savedPin) { mutableStateOf(savedPin.orEmpty()) }
    var repeat by remember(savedPin) { mutableStateOf(savedPin.orEmpty()) }
    var rememberPin by remember(savedPin) { mutableStateOf(savedPin != null) }

    val tooShort = pin.isNotEmpty() && pin.length < PinManager.MIN_PIN_LENGTH
    val mismatch = repeat.isNotEmpty() && repeat != pin
    val canConfirm = !isWorking && (
        (pin.isEmpty() && repeat.isEmpty()) || (isValidBackupPin(pin) && pin == repeat)
    )

    AlertDialog(
        onDismissRequest = { if (!isWorking) onCancel() },
        title = { Text(stringResource(R.string.backup_dialog_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.backup_dialog_body))
                Spacer(Modifier.height(12.dp))
                BackupPinField(pin, { pin = it }, stringResource(R.string.backup_pin_label), !isWorking, tooShort)
                Spacer(Modifier.height(8.dp))
                BackupPinField(repeat, { repeat = it }, stringResource(R.string.pin_repeat_label), !isWorking, mismatch)
                when {
                    tooShort -> Text(
                        text = stringResource(R.string.backup_pin_too_short, PinManager.MIN_PIN_LENGTH),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    mismatch -> Text(
                        text = stringResource(R.string.pin_mismatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.backup_pin_hint, PinManager.MIN_PIN_LENGTH),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.backup_pin_warning),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = rememberPin && pin.isNotEmpty(),
                            enabled = !isWorking && pin.isNotEmpty(),
                            role = Role.Checkbox,
                            onValueChange = { rememberPin = it }
                        )
                ) {
                    Checkbox(
                        checked = rememberPin && pin.isNotEmpty(),
                        onCheckedChange = null,
                        enabled = !isWorking && pin.isNotEmpty()
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(stringResource(R.string.backup_remember_pin), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = stringResource(R.string.backup_remember_pin_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (savedPin != null) {
                    TextButton(onClick = onForgetSavedPin, enabled = !isWorking) {
                        Text(stringResource(R.string.backup_forget_saved_pin))
                    }
                }
                if (isWorking) {
                    Spacer(Modifier.height(8.dp))
                    WorkingLine(stringResource(R.string.backup_working))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canConfirm,
                onClick = { onConfirm(pin, rememberPin && pin.isNotEmpty()) }
            ) { Text(stringResource(R.string.backup_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !isWorking) { Text(stringResource(R.string.cancel)) }
        }
    )
}

/** Choose which backup replaces the current tags (newest first, preselected). */
@Composable
fun RestoreConfirmationDialog(
    backups: List<TagBackupEntry>,
    isWorking: Boolean,
    onConfirm: (TagBackupEntry) -> Unit,
    onCancel: () -> Unit,
) {
    var selected by remember(backups) { mutableIntStateOf(0) }
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }

    AlertDialog(
        onDismissRequest = { if (!isWorking) onCancel() },
        title = {
            Text(stringResource(R.string.restore_backup_dangerous), color = MaterialTheme.colorScheme.error)
        },
        text = {
            Column {
                Text(
                    stringResource(R.string.restore_backup_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.restore_choose_backup), style = MaterialTheme.typography.labelLarge)
                LazyColumn(
                    modifier = Modifier.heightIn(max = 240.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(backups) { index, backup ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = index == selected,
                                    enabled = !isWorking,
                                    role = Role.RadioButton,
                                    onClick = { selected = index }
                                )
                                .padding(vertical = 2.dp)
                        ) {
                            RadioButton(selected = index == selected, onClick = null, enabled = !isWorking)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    dateFormat.format(Date.from(backup.createdAt)),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = stringResource(
                                        when {
                                            backup.isLegacy -> R.string.restore_kind_legacy
                                            backup.isEncrypted -> R.string.restore_kind_pin
                                            else -> R.string.restore_kind_plain
                                        }
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.action_cannot_be_undone),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold
                )
                if (isWorking) {
                    Spacer(Modifier.height(8.dp))
                    WorkingLine(stringResource(R.string.restore_working))
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isWorking,
                onClick = { backups.getOrNull(selected)?.let(onConfirm) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) { Text(stringResource(R.string.restore_and_delete_current)) }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !isWorking) { Text(stringResource(R.string.cancel)) }
        }
    )
}

/** Asks for a protected backup's PIN; the tags change only if it opens the file. */
@Composable
fun RestorePinDialog(
    isWorking: Boolean,
    isWrongPin: Boolean,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!isWorking) onCancel() },
        title = { Text(stringResource(R.string.restore_pin_title)) },
        text = {
            Column {
                Text(stringResource(R.string.restore_pin_body))
                Spacer(Modifier.height(12.dp))
                BackupPinField(pin, { pin = it }, stringResource(R.string.restore_pin_label), !isWorking, isWrongPin)
                if (isWrongPin) {
                    Text(
                        text = stringResource(R.string.restore_wrong_pin),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (isWorking) {
                    Spacer(Modifier.height(8.dp))
                    WorkingLine(stringResource(R.string.restore_working))
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isWorking && pin.isNotEmpty(),
                onClick = { onSubmit(pin) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) { Text(stringResource(R.string.restore_and_delete_current)) }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !isWorking) { Text(stringResource(R.string.cancel)) }
        }
    )
}
