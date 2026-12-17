package app.keepsake.gallery.ui.component.tags.search

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.ui.component.common.dialogs.AddTagDialog
import app.keepsake.gallery.ui.component.common.dialogs.ConfirmationDialog
import app.keepsake.gallery.ui.component.common.dialogs.DirectoryChooserDialog
import app.keepsake.gallery.ui.component.common.dialogs.RemoveTagDialog
import app.keepsake.gallery.ui.component.common.dialogs.SelectAppDialog
import app.keepsake.gallery.utils.FileOpenUtils

/**
 * Project: Keepsake
 * File: TagSearchDialogs
 *
 * All the modal dialogs used by TagsSearchScreen (open-with, add tag, remove tag,
 * move, delete confirmation), each gated by its own `show*` flag.
 * Extracted from TagsSearchScreen (IMPROVEMENTS.md #6 — oversized screen files).
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun TagSearchDialogs(
    showAppDialog: Boolean,
    selectedFileUri: String,
    selectedMimeType: String,
    onAppDialogDismiss: () -> Unit,

    showAddTagDialog: Boolean,
    onAddTagDialogDismiss: () -> Unit,
    onAddTagsConfirm: (List<String>) -> Unit,

    showAddTagDialogForSingleFile: Boolean,
    onAddTagForSingleFileDismiss: () -> Unit,
    onAddTagForSingleFileConfirm: (List<String>) -> Unit,

    showRemoveTagDialog: Boolean,
    tagToRemoveFromFile: FileEntity?,
    tagsForCurrentFile: List<TagEntity>,
    onRemoveTagDialogDismiss: () -> Unit,
    onRemoveTagConfirm: (TagEntity, deleteEntirely: Boolean) -> Unit,

    showDirectoryChooser: Boolean,
    directoryList: List<DirectoryEntity>,
    onDirectoryChooserDismiss: () -> Unit,
    onDirectorySelected: (DirectoryEntity) -> Unit,

    showDeleteConfirmation: Boolean,
    onDeleteDialogDismiss: () -> Unit,
    onDeleteConfirm: () -> Unit,
) {
    val context = LocalContext.current

    if (showAppDialog) {
        SelectAppDialog(
            fileUri = selectedFileUri,
            mimeType = selectedMimeType,
            onAppSelected = { packageName ->
                FileOpenUtils.openFileWithApp(context, selectedFileUri, packageName, selectedMimeType)
            },
            onDismissRequest = onAppDialogDismiss
        )
    }

    if (showAddTagDialog) {
        AddTagDialog(
            onDismiss = onAddTagDialogDismiss,
            onConfirm = onAddTagsConfirm
        )
    }

    if (showAddTagDialogForSingleFile) {
        AddTagDialog(
            onDismiss = onAddTagForSingleFileDismiss,
            onConfirm = onAddTagForSingleFileConfirm
        )
    }

    if (showRemoveTagDialog && tagToRemoveFromFile != null) {
        RemoveTagDialog(
            tags = tagsForCurrentFile,
            onDismiss = onRemoveTagDialogDismiss,
            onConfirm = onRemoveTagConfirm
        )
    }

    if (showDirectoryChooser) {
        DirectoryChooserDialog(
            directories = directoryList,
            onDismissRequest = onDirectoryChooserDismiss,
            onDirectorySelect = onDirectorySelected
        )
    }

    if (showDeleteConfirmation) {
        ConfirmationDialog(
            title = stringResource(R.string.delete),
            message = stringResource(R.string.are_you_sure_delete),
            onConfirm = onDeleteConfirm,
            onDismiss = onDeleteDialogDismiss
        )
    }
}
