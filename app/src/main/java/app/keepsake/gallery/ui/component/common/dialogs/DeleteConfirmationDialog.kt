package app.keepsake.gallery.ui.component.common.dialogs

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.keepsake.gallery.R

/**
 * Project: Keepsake
 * File: DeleteConfirmationDialog
 *
 * Asks before a selection is deleted: how many files and folders go, that a folder goes with
 * everything in it, and that it cannot be undone.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun DeleteConfirmationDialog(
    fileCount: Int,
    folderCount: Int = 0,
    /** How many of the files are encrypted; they are gone for good, with no other copy to fall back on. */
    encryptedCount: Int = 0,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val title: String
    val message: String
    when {
        folderCount == 0 -> {
            title = pluralStringResource(R.plurals.delete_files_title, fileCount, fileCount)
            message = pluralStringResource(R.plurals.delete_files_message, fileCount)
        }
        fileCount == 0 -> {
            title = pluralStringResource(R.plurals.delete_folders_title, folderCount, folderCount)
            message = pluralStringResource(R.plurals.delete_folders_message, folderCount)
        }
        else -> {
            title = stringResource(
                R.string.delete_folders_and_files_title,
                pluralStringResource(R.plurals.tree_folder_count, folderCount, folderCount),
                pluralStringResource(R.plurals.tag_manager_file_count, fileCount, fileCount)
            )
            message = pluralStringResource(R.plurals.delete_folders_and_files_message, folderCount)
        }
    }
    ConfirmationDialog(
        title = title,
        message = when {
            encryptedCount == 0 -> message
            encryptedCount == fileCount && folderCount == 0 -> pluralStringResource(R.plurals.encrypted_delete_message, fileCount, fileCount)
            else -> message + "\n\n" + pluralStringResource(R.plurals.encrypted_among_deleted, encryptedCount, encryptedCount)
        },
        confirmLabel = stringResource(R.string.delete),
        onConfirm = onConfirm,
        onDismiss = onDismiss
    )
}
