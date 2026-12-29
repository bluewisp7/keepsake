package app.keepsake.gallery.ui.component.encrypted.access

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.keepsake.gallery.R
import app.keepsake.gallery.data.encrypted.EncryptedKeyFile
import app.keepsake.gallery.ui.icons.KeepsakeIcons

/**
 * Project: Keepsake
 * File: PasswordFields
 *
 * Fields for the password and recovery key of the encrypted folders. What is typed is never saved
 * with the screen, and is cleared when the field goes away or the app is left.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

// remember, never rememberSaveable: saved state is written outside the app's memory
@Composable
internal fun rememberSecretState(): TextFieldState {
    val state = remember { TextFieldState() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { state.clearText() }
    DisposableEffect(state) { onDispose { state.clearText() } }
    return state
}

/** For the functions that wipe what they are given. */
internal fun TextFieldState.copySecret(): CharArray = text.toCharArrayCopy()

@Composable
internal fun PasswordField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    problem: String? = null,
    imeAction: ImeAction = ImeAction.Next,
    onDone: (() -> Unit)? = null,
) {
    var isShown by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { isShown = false }
    OutlinedSecureTextField(
        state = state,
        enabled = enabled,
        isError = problem != null,
        label = { Text(label) },
        supportingText = problem?.let { { ProblemText(it) } },
        textObfuscationMode = if (isShown) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        trailingIcon = {
            IconButton(onClick = { isShown = !isShown }) {
                Icon(
                    imageVector = if (isShown) KeepsakeIcons.Hidden else KeepsakeIcons.Visible,
                    contentDescription = stringResource(
                        if (isShown) R.string.encrypted_password_hide else R.string.encrypted_password_show
                    )
                )
            }
        },
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = imeAction
        ),
        onKeyboardAction = onDone?.let { done -> KeyboardActionHandler { done() } },
        modifier = modifier.fillMaxWidth()
    )
}

/** A new password typed twice, with advice. [onReady] runs on the keyboard's done key. */
@Composable
internal fun NewPasswordFields(
    password: TextFieldState,
    repeated: TextFieldState,
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    firstFieldModifier: Modifier = Modifier,
    onReady: () -> Unit,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PasswordField(password, label, firstFieldModifier, enabled)
        PasswordAdvice(password.text)
        PasswordField(
            state = repeated,
            label = stringResource(R.string.encrypted_password_repeat),
            enabled = enabled,
            // no complaint while the start still matches
            problem = stringResource(R.string.encrypted_password_mismatch)
                .takeIf { !password.text.startsWith(repeated.text) },
            imeAction = ImeAction.Done,
            onDone = { if (isNewPasswordReady(password, repeated)) onReady() }
        )
    }
}

internal fun isNewPasswordReady(password: TextFieldState, repeated: TextFieldState): Boolean =
    password.text.contentEquals(repeated.text) && PasswordStrength.of(password.text) != PasswordStrength.TOO_SHORT

@Composable
private fun PasswordAdvice(password: CharSequence) {
    val text = when (PasswordStrength.of(password)) {
        PasswordStrength.TOO_SHORT ->
            stringResource(R.string.encrypted_strength_too_short, EncryptedKeyFile.MIN_PASSWORD_LENGTH)
        PasswordStrength.WEAK -> stringResource(R.string.encrypted_strength_weak)
        PasswordStrength.FAIR -> stringResource(R.string.encrypted_strength_fair)
        PasswordStrength.GOOD -> stringResource(R.string.encrypted_strength_good)
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** For a recovery key or a part of one: readable while typed, but nothing a keyboard should learn. */
@Composable
internal fun RecoveryKeyField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isWholeKey: Boolean = false,
    problem: String? = null,
    imeAction: ImeAction = ImeAction.Next,
    onDone: (() -> Unit)? = null,
) {
    OutlinedTextField(
        state = state,
        enabled = enabled,
        isError = problem != null,
        label = { Text(label) },
        supportingText = problem?.let { { ProblemText(it) } },
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = imeAction
        ),
        onKeyboardAction = onDone?.let { done -> KeyboardActionHandler { done() } },
        lineLimits = if (isWholeKey) TextFieldLineLimits.MultiLine(1, 3) else TextFieldLineLimits.SingleLine,
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
internal fun ProblemText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}
