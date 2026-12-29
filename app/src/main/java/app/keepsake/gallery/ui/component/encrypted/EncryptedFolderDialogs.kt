package app.keepsake.gallery.ui.component.encrypted

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.encrypted.EncryptedItemMetadata
import app.keepsake.gallery.data.repository.EncryptedBatchProgress
import app.keepsake.gallery.data.repository.NotMovedReason
import app.keepsake.gallery.ui.component.common.items.FileNameText
import app.keepsake.gallery.ui.icons.KeepsakeIcons

/**
 * Project: Keepsake
 * File: EncryptedFolderDialogs
 *
 * What the Encrypted folders screen asks and reports: the confirmation before files are encrypted,
 * the folder to put them in, the progress of a move, and what stayed behind.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun EncryptDialog(
    request: EncryptRequest,
    folders: List<String>,
    onConfirm: (folder: String) -> Unit,
    onDismiss: () -> Unit
) {
    EncryptedFolderChooserDialog(
        title = when {
            request.directories.isEmpty() ->
                pluralStringResource(R.plurals.encrypt_files_title, request.files.size, request.files.size)
            request.files.isEmpty() ->
                pluralStringResource(R.plurals.encrypt_folders_title, request.directories.size, request.directories.size)
            else -> stringResource(R.string.encrypt_selection_title)
        },
        message = stringResource(R.string.encrypt_message) +
            if (request.directories.isEmpty()) "" else "\n\n" + stringResource(R.string.encrypt_folders_note),
        initialFolder = "",
        folders = folders,
        confirmLabel = stringResource(R.string.encrypt),
        onConfirm = onConfirm,
        onDismiss = onDismiss
    )
}

/** Names one of the encrypted folders: a new one by typing, an existing one by tapping it. */
@Composable
fun EncryptedFolderChooserDialog(
    title: String,
    initialFolder: String,
    folders: List<String>,
    confirmLabel: String,
    onConfirm: (folder: String) -> Unit,
    onDismiss: () -> Unit,
    message: String? = null
) {
    var typed by remember { mutableStateOf(initialFolder) }
    val folder = typed.split('/').map(String::trim).filter(String::isNotEmpty).joinToString("/")
    val isValid = EncryptedItemMetadata.isValidFolder(folder)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (message != null) Text(message)
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text(stringResource(R.string.encrypted_folder_label)) },
                    supportingText = {
                        Text(
                            stringResource(
                                if (isValid) R.string.encrypted_folder_hint else R.string.encrypted_invalid_name
                            )
                        )
                    },
                    isError = !isValid,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(Modifier.heightIn(max = 180.dp)) {
                    items(folders, key = { it }) { existing ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth().clickable { typed = existing }.padding(vertical = 10.dp)
                        ) {
                            Icon(KeepsakeIcons.FolderEncrypted, contentDescription = null, modifier = Modifier.size(20.dp))
                            Text(existing)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(folder) }, enabled = isValid) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
fun EncryptedMoveProgress(progress: EncryptedBatchProgress) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(16.dp)
    ) {
        Text(
            stringResource(R.string.encrypted_progress, progress.filesDone, progress.filesTotal),
            style = MaterialTheme.typography.bodyMedium
        )
        LinearProgressIndicator(
            progress = {
                if (progress.bytesTotal > 0) (progress.bytesDone.toFloat() / progress.bytesTotal).coerceIn(0f, 1f) else 0f
            },
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            stringResource(R.string.encrypted_progress_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun LeftoverOriginalsCard(count: Int, onDelete: () -> Unit) {
    NoticeCard(pluralStringResource(R.plurals.encrypted_leftovers, count, count)) {
        TextButton(onClick = onDelete) { Text(stringResource(R.string.encrypted_leftovers_action)) }
    }
}

@Composable
fun UnreadableItemsCard(count: Int) {
    NoticeCard(pluralStringResource(R.plurals.encrypted_unreadable, count, count))
}

@Composable
private fun NoticeCard(text: String, action: @Composable () -> Unit = {}) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            action()
        }
    }
}

@Composable
fun EncryptedMoveReportDialog(report: EncryptedFoldersViewModel.Report, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(report.summary) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.heightIn(max = 360.dp)) {
                if (report.readableCopies > 0) item {
                    Text(
                        pluralStringResource(
                            R.plurals.encrypted_readable_copies, report.readableCopies, report.readableCopies
                        )
                    )
                }
                if (report.notMoved.isNotEmpty()) item {
                    val count = report.notMoved.size
                    Text(pluralStringResource(R.plurals.encrypted_not_moved, count, count))
                }
                items(report.notMoved) { file ->
                    Column {
                        FileNameText(file.name)
                        Text(
                            stringResource(reasonText(file.reason)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } }
    )
}

@StringRes
private fun reasonText(reason: NotMovedReason): Int = when (reason) {
    NotMovedReason.NOT_PHOTO_OR_VIDEO -> R.string.encrypted_reason_type
    NotMovedReason.INVALID_NAME -> R.string.encrypted_reason_name
    NotMovedReason.MISSING -> R.string.encrypted_reason_missing
    NotMovedReason.CHANGED -> R.string.encrypted_reason_changed
    NotMovedReason.NO_SPACE -> R.string.encrypted_reason_space
    NotMovedReason.DAMAGED -> R.string.encrypted_reason_damaged
    NotMovedReason.COULD_NOT_DELETE -> R.string.encrypted_reason_not_deleted
    NotMovedReason.FAILED -> R.string.encrypted_reason_failed
}
