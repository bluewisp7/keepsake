package app.keepsake.gallery.ui.component.common.dialogs

/**
 * Project: Keepsake
 * File: MoveConflictDialog
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.repository.move.ConflictChoice
import app.keepsake.gallery.ui.base.BaseFileSelectionViewModel
import app.keepsake.gallery.ui.base.MoveConflictPrompt

/** Shows [viewModel]'s current move name clash, if any. Every screen that offers Move hosts one. */
@Composable
fun MoveConflictDialogHost(viewModel: BaseFileSelectionViewModel) {
    val prompt by viewModel.moveConflict.collectAsState()
    prompt?.let {
        MoveConflictDialog(
            prompt = it,
            onChoice = viewModel::resolveMoveConflict,
            onCancel = viewModel::cancelMove
        )
    }
}

/**
 * Asks what to do with one item whose name is taken in the destination: keep both, replace (files
 * over files only, behind a second confirmation that names what is deleted), skip, or cancel the
 * whole move. "Apply to all" shows only when more than one clash is left.
 */
@Composable
fun MoveConflictDialog(
    prompt: MoveConflictPrompt,
    onChoice: (choice: ConflictChoice, applyToAll: Boolean) -> Unit,
    onCancel: () -> Unit
) {
    // keyed on the clash, so the next question starts unticked and not on the confirmation
    var applyToAll by remember(prompt) { mutableStateOf(false) }
    var confirmingReplace by remember(prompt) { mutableStateOf(false) }
    val clash = prompt.clash

    if (confirmingReplace) {
        ReplaceConfirmation(
            prompt = prompt,
            applyToAll = applyToAll,
            onConfirm = { onChoice(ConflictChoice.REPLACE, applyToAll) },
            onBack = { confirmingReplace = false }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.move_conflict_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val message = when {
                    clash.withIncoming -> stringResource(R.string.move_conflict_incoming, clash.candidate.name)
                    clash.existingIsDirectory ->
                        stringResource(R.string.move_conflict_folder_exists, clash.existingName, prompt.destinationName)
                    else -> stringResource(R.string.move_conflict_file_exists, clash.existingName, prompt.destinationName)
                }
                Text(message)
                if (clash.candidate.isDirectory || clash.existingIsDirectory) {
                    Text(
                        stringResource(R.string.move_conflict_no_replace_folders),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FilledTonalButton(
                    onClick = { onChoice(ConflictChoice.KEEP_BOTH, applyToAll) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.move_conflict_keep_both))
                }
                if (!applyToAll) {
                    Text(
                        stringResource(R.string.move_conflict_keep_both_hint, clash.keepBothName),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (clash.allowsReplace) {
                    OutlinedButton(
                        onClick = { confirmingReplace = true },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text(stringResource(R.string.move_conflict_replace))
                    }
                }
                OutlinedButton(
                    onClick = { onChoice(ConflictChoice.SKIP, applyToAll) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.move_conflict_skip))
                }

                if (prompt.clashesLeft > 1) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = applyToAll, role = Role.Checkbox, onValueChange = { applyToAll = it })
                    ) {
                        Checkbox(checked = applyToAll, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
                        Text(pluralStringResource(R.plurals.move_conflict_apply_to_all, prompt.clashesLeft, prompt.clashesLeft))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.move_conflict_cancel))
            }
        }
    )
}

@Composable
private fun ReplaceConfirmation(
    prompt: MoveConflictPrompt,
    applyToAll: Boolean,
    onConfirm: () -> Unit,
    onBack: () -> Unit
) {
    val replacingSeveral = applyToAll && prompt.replaceableLeft > 1
    AlertDialog(
        onDismissRequest = onBack,
        title = {
            Text(
                if (replacingSeveral) {
                    pluralStringResource(R.plurals.move_conflict_replace_all_title, prompt.replaceableLeft, prompt.replaceableLeft)
                } else {
                    stringResource(R.string.move_conflict_replace_title, prompt.clash.existingName)
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (replacingSeveral) {
                    Text(
                        pluralStringResource(
                            R.plurals.move_conflict_replace_all_message,
                            prompt.replaceableLeft,
                            prompt.replaceableLeft,
                            prompt.destinationName
                        )
                    )
                } else {
                    Text(stringResource(R.string.move_conflict_replace_message, prompt.clash.existingName, prompt.destinationName))
                    if (prompt.tagsLostByReplacing > 0) {
                        Text(
                            pluralStringResource(
                                R.plurals.move_conflict_replace_tags,
                                prompt.tagsLostByReplacing,
                                prompt.tagsLostByReplacing
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text(stringResource(R.string.move_conflict_replace))
            }
        },
        dismissButton = {
            TextButton(onClick = onBack) {
                Text(stringResource(R.string.back))
            }
        }
    )
}
