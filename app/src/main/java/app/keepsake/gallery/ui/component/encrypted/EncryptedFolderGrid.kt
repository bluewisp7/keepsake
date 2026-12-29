package app.keepsake.gallery.ui.component.encrypted

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.encrypted.EncryptedItem
import app.keepsake.gallery.ui.component.common.items.FileNameText
import app.keepsake.gallery.ui.component.common.items.SelectionIndicator
import app.keepsake.gallery.ui.component.common.items.VideoIndicatorBadge
import app.keepsake.gallery.ui.component.common.rememberGridDragToSelectModifier
import app.keepsake.gallery.ui.component.viewer.EncryptedThumbnail
import app.keepsake.gallery.ui.component.viewer.viewerThumbnail
import app.keepsake.gallery.ui.icons.KeepsakeIcons
import app.keepsake.gallery.utils.AppConstants

/**
 * Project: Keepsake
 * File: EncryptedFolderGrid
 *
 * One encrypted folder: its subfolders as full-width rows, then its files in the same grid as
 * the library. A long press selects, dragging on selects a range; a folder stands for
 * every file in it.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun EncryptedFolderGrid(
    contents: EncryptedFolderContents<EncryptedItem>,
    gridState: LazyGridState,
    selectedIds: Set<String>,
    idsInFolder: (String) -> List<String>,
    onFolderClick: (EncryptedSubfolder) -> Unit,
    onFileClick: (EncryptedItem) -> Unit,
    onSelectedChange: (Collection<String>, Boolean) -> Unit,
    onSelectionReplace: (Set<String>) -> Unit,
) {
    val isSelecting = selectedIds.isNotEmpty()
    val currentContents by rememberUpdatedState(contents)
    val currentSelection by rememberUpdatedState(selectedIds)

    // grid indices: the folders first, then the files
    fun idsAt(index: Int): List<String> {
        val folders = currentContents.subfolders
        folders.getOrNull(index)?.let { return idsInFolder(it.path) }
        return listOfNotNull(currentContents.files.getOrNull(index - folders.size)?.id)
    }

    var selectionBefore by remember { mutableStateOf(emptySet<String>()) }
    var isAdding by remember { mutableStateOf(true) }
    fun selectRange(anchor: Int, current: Int) {
        val range = (minOf(anchor, current)..maxOf(anchor, current)).flatMapTo(HashSet(), ::idsAt)
        onSelectionReplace(if (isAdding) selectionBefore + range else selectionBefore - range)
    }
    val dragToSelect = rememberGridDragToSelectModifier(
        state = gridState,
        onRangeSelectionStart = { anchor ->
            val ids = idsAt(anchor)
            selectionBefore = currentSelection
            isAdding = !currentSelection.containsAll(ids)
            if (ids.isNotEmpty()) selectRange(anchor, anchor)
            ids.isNotEmpty()
        },
        onRangeSelectionChange = ::selectRange,
        onRangeSelectionEnd = {},
    )

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 100.dp),
        state = gridState,
        contentPadding = PaddingValues(bottom = AppConstants.BOTTOM_NAV_CONTENT_PADDING),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.fillMaxSize().then(dragToSelect)
    ) {
        items(
            contents.subfolders,
            key = { "folder:" + it.path },
            span = { GridItemSpan(maxLineSpan) },
            contentType = { "folder" }
        ) { folder ->
            val ids = remember(folder, contents) { idsInFolder(folder.path) }
            val isSelected = isSelecting && selectedIds.containsAll(ids)
            FolderRow(
                folder = folder,
                isSelected = isSelected,
                onClick = { if (isSelecting) onSelectedChange(ids, !isSelected) else onFolderClick(folder) }
            )
        }
        items(contents.files, key = { it.id }, contentType = { "file" }) { item ->
            val isSelected = item.id in selectedIds
            FileCell(
                item = item,
                isSelected = isSelected,
                isSelecting = isSelecting,
                onClick = { if (isSelecting) onSelectedChange(listOf(item.id), !isSelected) else onFileClick(item) },
                onSelectedChange = { onSelectedChange(listOf(item.id), it) }
            )
        }
    }
}

@Composable
private fun FolderRow(folder: EncryptedSubfolder, isSelected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isSelected) colors.secondaryContainer else colors.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Icon(
            imageVector = if (isSelected) KeepsakeIcons.Check else KeepsakeIcons.FolderEncrypted,
            contentDescription = null,
            tint = if (isSelected) colors.onSecondaryContainer else colors.primary,
            modifier = Modifier.size(28.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(folder.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                pluralStringResource(R.plurals.encrypted_file_count, folder.fileCount, folder.fileCount),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FileCell(
    item: EncryptedItem,
    isSelected: Boolean,
    isSelecting: Boolean,
    onClick: () -> Unit,
    onSelectedChange: (Boolean) -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
    ) {
        if (item.hasThumbnail) {
            EncryptedThumbnail(
                id = item.id,
                contentDescription = stringResource(R.string.thumbnail_of, item.metadata.name),
                modifier = Modifier.fillMaxSize().viewerThumbnail(viewerIdOf(item.id))
            )
        } else if (item.isViewable) {
            Icon(
                imageVector = if (item.isVideo) KeepsakeIcons.Video else KeepsakeIcons.Photo,
                contentDescription = item.metadata.name,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center).size(28.dp)
            )
        } else {
            // nothing to see, so the name has to tell the files apart
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 8.dp)
            ) {
                Icon(
                    imageVector = if (item.isAudio) KeepsakeIcons.Audio else KeepsakeIcons.File,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp)
                )
                FileNameText(
                    name = item.metadata.name,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )
            }
        }
        if (item.isVideo) VideoIndicatorBadge()
        if (isSelecting) SelectionIndicator(isSelected = isSelected, onCheckedChange = onSelectedChange)
    }
}
