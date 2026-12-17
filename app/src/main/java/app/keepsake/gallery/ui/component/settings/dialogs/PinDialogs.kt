package app.keepsake.gallery.ui.component.settings.dialogs

/**
 * Project: Keepsake
 * File: PinDialogs
 *
 * Dialogs for setting, changing and verifying the app PIN. Never log a PIN.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.security.pin.PinManager

@Composable
private fun PinField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    isError: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = {
            if (it.length <= PinManager.MAX_PIN_LENGTH && it.all { c -> c in '0'..'9' }) {
                onValueChange(it)
            }
        },
        singleLine = true,
        isError = isError,
        label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth()
    )
}

/**
 * Choose a new PIN (entered twice). With [requireCurrent] the current PIN is asked first, for
 * changing an existing PIN. [onConfirm] gets (currentPin, newPin) and returns false when the
 * current PIN was wrong.
 */
@Composable
fun SetPinDialog(
    requireCurrent: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (currentPin: String, newPin: String) -> Boolean
) {
    var current by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var wrongCurrent by remember { mutableStateOf(false) }

    val tooShort = newPin.isNotEmpty() && newPin.length < PinManager.MIN_PIN_LENGTH
    val mismatch = repeat.isNotEmpty() && repeat != newPin
    val canConfirm = PinManager.isValidPin(newPin) && newPin == repeat &&
        (!requireCurrent || current.isNotEmpty())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (requireCurrent) R.string.pin_change_title else R.string.pin_set_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.pin_set_hint, PinManager.MIN_PIN_LENGTH),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                if (requireCurrent) {
                    PinField(current, { current = it; wrongCurrent = false },
                        stringResource(R.string.pin_current_label), wrongCurrent)
                    Spacer(Modifier.height(8.dp))
                }
                PinField(newPin, { newPin = it }, stringResource(R.string.pin_new_label), tooShort)
                Spacer(Modifier.height(8.dp))
                PinField(repeat, { repeat = it }, stringResource(R.string.pin_repeat_label), mismatch)
                if (mismatch) {
                    Text(
                        text = stringResource(R.string.pin_mismatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (wrongCurrent) {
                    Text(
                        text = stringResource(R.string.pin_wrong),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.pin_no_recovery),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = canConfirm,
                onClick = { if (!onConfirm(current, newPin)) wrongCurrent = true }
            ) { Text(stringResource(R.string.confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

/** Asks for the current PIN before a protected change. [onVerify] returns false if it was wrong. */
@Composable
fun VerifyPinDialog(
    title: String,
    onDismiss: () -> Unit,
    onVerify: (String) -> Boolean
) {
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                PinField(pin, { pin = it; wrong = false }, stringResource(R.string.pin_current_label), wrong)
                if (wrong) {
                    Text(
                        text = stringResource(R.string.pin_wrong),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = pin.isNotEmpty(),
                onClick = { if (!onVerify(pin)) { wrong = true; pin = "" } }
            ) { Text(stringResource(R.string.confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
