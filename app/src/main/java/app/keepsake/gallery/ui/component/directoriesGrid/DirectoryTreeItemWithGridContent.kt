package app.keepsake.gallery.ui.component.directoriesGrid

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.ui.component.common.FOLDER_GRID_COLUMNS
import app.keepsake.gallery.ui.component.common.FolderEntry
import app.keepsake.gallery.ui.component.common.items.FileGridItemCoil

/**
 * Project: Keepsake
 * File: DirectoryTreeItemWithGridContent
 *
 * Rows of the folder grid screen (see FolderEntry): the folder header, the "Files" title, a line of
 * file cells and the "no files" line. DirectoriesGridScreen puts them in one lazy list.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderGridHeader(
    directory: DirectoryEntity,
    level: Int,
    isExpanded: Boolean,
    isSelected: Boolean,
    isSelectionModeActive: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (level * 16).dp)
            .background(if (isExpanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isExpanded) Icons.Default.ArrowDropDown else Icons.Default.KeyboardArrowUp,
            contentDescription = if (isExpanded) "Collapse" else "Expand",
            tint = if (isExpanded) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
        )

        Spacer(modifier = Modifier.width(8.dp))

        Icon(
            imageVector = Icons.Default.Folder,
            contentDescription = null, // the folder name sits next to it
            tint = if (isExpanded) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
        )

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = directory.name,
            color = if (isExpanded) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        // Reserved at a fixed size regardless of selection mode, so entering/leaving selection
        // mode never reflows the icons/text above — the checkbox just appears/disappears inside
        // space that was already accounted for. A too-long name is truncated by the Text's own
        // ellipsis above rather than ever encroaching on this slot. Checkbox's default 48dp
        // minimum touch target is disabled here so this slot (and the row it sizes) can stay
        // compact — the row only needs to fit the checkbox and text, not a full touch target.
        Box(
            modifier = Modifier.size(24.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isSelectionModeActive) {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = onCheckedChange,
                        colors = CheckboxDefaults.colors(
                            checkedColor = MaterialTheme.colorScheme.primary,
                            uncheckedColor = if (isExpanded) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun FolderGridFilesTitle() {
    Text(
        text = stringResource(R.string.files),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp, start = 16.dp, end = 16.dp)
    )
}

@Composable
fun FolderGridNoFiles() {
    Text(
        text = stringResource(R.string.no_files_in_directory),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp)
    )
}

/** One line of file cells; a short last line keeps the cell size of the full ones. */
@Composable
fun FolderGridFileRow(
    row: FolderEntry.FileRow,
    selectedFiles: Set<FileEntity>,
    isSelectionModeActive: Boolean,
    onFileClick: (FileEntity) -> Unit,
    onFileCheckChange: (FileEntity, Boolean) -> Unit,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (row.isFirst) 9.dp else 1.dp, bottom = if (row.isLast) 9.dp else 1.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        row.files.forEach { file ->
            key(file.fileId) {
                Box(modifier = Modifier.weight(1f)) {
                    FileGridItemCoil(
                        file = file,
                        context = context,
                        isSelected = file in selectedFiles,
                        isSelectionModeActive = isSelectionModeActive,
                        onClick = { onFileClick(file) },
                        // long press is handled by the screen's drag-to-select modifier
                        onLongClick = null,
                        onCheckedChange = { isChecked -> onFileCheckChange(file, isChecked) }
                    )
                }
            }
        }
        repeat(FOLDER_GRID_COLUMNS - row.files.size) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}
