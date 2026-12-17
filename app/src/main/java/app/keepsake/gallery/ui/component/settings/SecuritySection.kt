package app.keepsake.gallery.ui.component.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.keepsake.gallery.R
import app.keepsake.gallery.data.security.biometric.LockTimeout
import app.keepsake.gallery.ui.component.common.GroupedChevron
import app.keepsake.gallery.ui.component.common.GroupedDivider
import app.keepsake.gallery.ui.component.common.GroupedRow
import app.keepsake.gallery.ui.component.common.GroupedSection
import app.keepsake.gallery.ui.component.common.GroupedSwitch
import app.keepsake.gallery.ui.component.common.dropdown_menus.CompactDropdownMenuItem

/**
 * Project: Keepsake
 * File: SecuritySection
 *
 * Unlock method: biometric or PIN (mutually exclusive, enforced by AuthRepository).
 * Extracted from SettingsScreen (IMPROVEMENTS.md #6 — oversized screen files).
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun SecuritySection(
    isBiometricEnabled: Boolean,
    isPinEnabled: Boolean,
    onToggleBiometric: () -> Unit,
    onTogglePin: () -> Unit,
    onChangePin: () -> Unit,
    isSecureScreenEnabled: Boolean,
    onSecureScreenChange: (Boolean) -> Unit,
    lockTimeout: LockTimeout,
    onLockTimeoutChange: (LockTimeout) -> Unit,
) {
    // the lock timeout row (and its sentence) only exists while an unlock method is on
    val footer = if (isBiometricEnabled || isPinEnabled) {
        stringResource(R.string.settings_lock_timeout_footer) + " " + stringResource(R.string.settings_privacy_screen_footer)
    } else {
        stringResource(R.string.settings_privacy_screen_footer)
    }
    GroupedSection(header = stringResource(R.string.settings_section_security), footer = footer) {
        GroupedRow(
            title = stringResource(R.string.biometric_unlock),
            supportingText = stringResource(R.string.biometric_unlock_desc),
            icon = Icons.Default.Fingerprint,
            onClick = onToggleBiometric,
            trailing = { GroupedSwitch(isBiometricEnabled) { onToggleBiometric() } },
        )
        GroupedDivider()
        GroupedRow(
            title = stringResource(R.string.pin_code),
            supportingText = stringResource(R.string.pin_code_desc),
            icon = Icons.Default.Lock,
            onClick = onTogglePin,
            trailing = { GroupedSwitch(isPinEnabled) { onTogglePin() } },
        )
        if (isPinEnabled) {
            GroupedDivider()
            GroupedRow(
                title = stringResource(R.string.pin_change_title),
                icon = Icons.Default.Key,
                onClick = onChangePin,
                trailing = { GroupedChevron() },
            )
        }
        if (isBiometricEnabled || isPinEnabled) {
            GroupedDivider()
            LockTimeoutRow(lockTimeout = lockTimeout, onLockTimeoutChange = onLockTimeoutChange)
        }
        GroupedDivider()
        GroupedRow(
            title = stringResource(R.string.secure_screen),
            icon = Icons.Default.VisibilityOff,
            onClick = { onSecureScreenChange(!isSecureScreenEnabled) },
            trailing = { GroupedSwitch(isSecureScreenEnabled, onSecureScreenChange) },
        )
    }
}

@Composable
private fun LockTimeoutRow(
    lockTimeout: LockTimeout,
    onLockTimeoutChange: (LockTimeout) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        GroupedRow(
            title = stringResource(R.string.lock_timeout),
            supportingText = stringResource(R.string.lock_timeout_desc),
            icon = Icons.Default.Timer,
            onClick = { expanded = true },
            trailing = {
                Text(
                    text = stringResource(lockTimeout.labelRes()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            LockTimeout.entries.forEach { option ->
                CompactDropdownMenuItem(
                    text = { Text(stringResource(option.labelRes())) },
                    onClick = {
                        expanded = false
                        onLockTimeoutChange(option)
                    }
                )
            }
        }
    }
}

@StringRes
private fun LockTimeout.labelRes(): Int = when (this) {
    LockTimeout.IMMEDIATELY -> R.string.lock_timeout_immediately
    LockTimeout.ONE_MINUTE -> R.string.lock_timeout_1_min
    LockTimeout.FIVE_MINUTES -> R.string.lock_timeout_5_min
    LockTimeout.FIFTEEN_MINUTES -> R.string.lock_timeout_15_min
    LockTimeout.THIRTY_MINUTES -> R.string.lock_timeout_30_min
}
