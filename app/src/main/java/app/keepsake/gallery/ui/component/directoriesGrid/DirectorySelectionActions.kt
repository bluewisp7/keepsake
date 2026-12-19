package app.keepsake.gallery.ui.component.directoriesGrid

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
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
 * File: DirectorySelectionActions
 *
 * Selection UI shared by the directories grid and tree: [DirectorySelectionActions] is the
 * top-bar deselect-all, [DirectorySelectionToolbar] the floating toolbar with the actions.
 * Directories selected: add tag, move, delete, rename (overflow). Only files selected: the same
 * plus play selected (slideshow) in the FAB slot and share in the overflow.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun DirectorySelectionActions(onClearSelection: () -> Unit) {
    IconButton(onClick = onClearSelection) {
        Icon(
            imageVector = Icons.Default.Close,
            contentDescription = stringResource(R.string.deselect_all)
        )
    }
}

@Composable
fun DirectorySelectionToolbar(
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
            SelectionToolbarAction(stringResource(R.string.rename), Icons.Default.Edit, onRenameClick),
        ),
    )
}
