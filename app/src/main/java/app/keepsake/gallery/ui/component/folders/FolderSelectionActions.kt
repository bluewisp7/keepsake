package app.keepsake.gallery.ui.component.folders

import androidx.compose.material3.FloatingToolbarScrollBehavior
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.ui.component.common.SelectionToolbar
import app.keepsake.gallery.ui.component.common.SelectionToolbarAction
import app.keepsake.gallery.ui.icons.KeepsakeIcons
import app.keepsake.gallery.utils.FileOpenUtils
import app.keepsake.gallery.utils.isEncrypted

/**
 * Project: Keepsake
 * File: FolderSelectionActions
 *
 * Top bar and selection UI of the Folders screen: [FolderSelectionActions] is the
 * grid/list switch and the deselect-all, [FolderSelectionToolbar] the floating toolbar with the actions.
 * Add tag, move and delete act on everything selected. Only files selected: also play selected
 * (slideshow) in the FAB slot and share in the overflow. Rename (overflow) is for files, or for
 * one folder on its own.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun FolderSelectionActions(
    // null until the stored choice is read: the button keeps its place without an icon
    isGridView: Boolean?,
    onToggleGridView: () -> Unit,
    isSelectionModeActive: Boolean,
    onClearSelection: () -> Unit,
) {
    IconButton(onClick = onToggleGridView, enabled = isGridView != null) {
        if (isGridView != null) {
            Icon(
                imageVector = if (isGridView) KeepsakeIcons.List else KeepsakeIcons.Grid,
                contentDescription = stringResource(
                    if (isGridView) R.string.switch_to_list_view else R.string.switch_to_grid_view
                )
            )
        }
    }
    if (isSelectionModeActive) IconButton(onClick = onClearSelection) {
        Icon(
            imageVector = KeepsakeIcons.Close,
            contentDescription = stringResource(R.string.deselect_all)
        )
    }
}

@Composable
fun FolderSelectionToolbar(
    isSelectionModeActive: Boolean,
    scrollBehavior: FloatingToolbarScrollBehavior,
    selectedDirectories: List<DirectoryEntity>,
    selectedFiles: List<FileEntity>,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onMoveClick: () -> Unit,
    onSlideshowClick: () -> Unit,
    onAddTagClick: () -> Unit,
    onEncryptClick: () -> Unit,
    onMoveBackClick: () -> Unit,
) {
    // the slideshow only ever played files, so it is offered when no folder is selected
    val canPlay = selectedDirectories.isEmpty() && selectedFiles.isNotEmpty()
    // a rename gives files one base name or one folder its name; for any other mix it would leave
    // part of the selection out
    // encrypted files can't be moved, renamed or shared while they are
    val hasEncrypted = selectedFiles.any { it.isEncrypted }
    val allEncrypted = canPlay && selectedFiles.all { it.isEncrypted }
    val canRename = (canPlay && !hasEncrypted) || (selectedDirectories.size == 1 && selectedFiles.isEmpty())
    val context = LocalContext.current
    SelectionToolbar(
        visible = isSelectionModeActive,
        scrollBehavior = scrollBehavior,
        playSelected = if (canPlay) {
            SelectionToolbarAction(stringResource(R.string.play_selected), KeepsakeIcons.Play, onSlideshowClick)
        } else null,
        actions = listOfNotNull(
            SelectionToolbarAction(stringResource(R.string.add_tag), KeepsakeIcons.TagAdd, onAddTagClick),
            if (hasEncrypted) null
            else SelectionToolbarAction(stringResource(R.string.move), KeepsakeIcons.FolderMove, onMoveClick),
            SelectionToolbarAction(stringResource(R.string.delete), KeepsakeIcons.Delete, onDeleteClick),
        ),
        overflowActions = listOfNotNull(
            // a folder cannot be shared, so share is offered for files only, like play
            if (canPlay && !hasEncrypted) {
                SelectionToolbarAction(stringResource(R.string.share), KeepsakeIcons.Share) {
                    FileOpenUtils.shareFiles(context, selectedFiles.map { it.uri })
                }
            } else null,
            if (allEncrypted) {
                SelectionToolbarAction(stringResource(R.string.encrypted_move_back), KeepsakeIcons.Library, onMoveBackClick)
            } else {
                SelectionToolbarAction(stringResource(R.string.encrypt), KeepsakeIcons.FolderEncrypted, onEncryptClick)
            },
            if (canRename) {
                SelectionToolbarAction(stringResource(R.string.rename), KeepsakeIcons.Rename, onRenameClick)
            } else null,
        ),
    )
}
