package app.keepsake.gallery.ui.component.folders

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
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
import app.keepsake.gallery.utils.FileOpenUtils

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
                imageVector = if (isGridView) Icons.AutoMirrored.Filled.List else Icons.Default.Apps,
                contentDescription = stringResource(
                    if (isGridView) R.string.switch_to_list_view else R.string.switch_to_grid_view
                )
            )
        }
    }
    if (isSelectionModeActive) IconButton(onClick = onClearSelection) {
        Icon(
            imageVector = Icons.Default.Close,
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
) {
    // the slideshow only ever played files, so it is offered when no folder is selected
    val canPlay = selectedDirectories.isEmpty() && selectedFiles.isNotEmpty()
    // a rename gives files one base name or one folder its name; for any other mix it would leave
    // part of the selection out
    val canRename = canPlay || (selectedDirectories.size == 1 && selectedFiles.isEmpty())
    val context = LocalContext.current
    SelectionToolbar(
        visible = isSelectionModeActive,
        scrollBehavior = scrollBehavior,
        playSelected = if (canPlay) {
            SelectionToolbarAction(stringResource(R.string.play_selected), Icons.Default.PlayArrow, onSlideshowClick)
        } else null,
        actions = listOf(
            SelectionToolbarAction(stringResource(R.string.add_tag), Icons.AutoMirrored.Filled.Label, onAddTagClick),
            SelectionToolbarAction(stringResource(R.string.move), Icons.Default.DriveFileMove, onMoveClick),
            SelectionToolbarAction(stringResource(R.string.delete), Icons.Default.Delete, onDeleteClick),
        ),
        overflowActions = listOfNotNull(
            // a folder cannot be shared, so share is offered for files only, like play
            if (canPlay) {
                SelectionToolbarAction(stringResource(R.string.share), Icons.Default.Share) {
                    FileOpenUtils.shareFiles(context, selectedFiles.map { it.uri })
                }
            } else null,
            if (canRename) {
                SelectionToolbarAction(stringResource(R.string.rename), Icons.Default.Edit, onRenameClick)
            } else null,
        ),
    )
}
