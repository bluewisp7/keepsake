package app.keepsake.gallery.ui.component.directoriesTree

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.ui.component.common.FolderEntry
import app.keepsake.gallery.ui.component.common.MediaSection
import app.keepsake.gallery.ui.component.common.items.DirectoryTreeItemCoil
import app.keepsake.gallery.utils.AppConstants

/**
 * Project: Keepsake
 *
 * The folder tree as one lazy list (see FolderEntry): folders and, under an open one, its
 * subfolders and its photos and videos. A folder row shows a chevron, a folder icon, the name and
 * what it holds; tapping it opens or closes the folder, a long press (or the circle in selection
 * mode) selects it. Each media section has a header with its count, folds on tap and can select
 * all its files at once.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun DirectoryTreeView(
    entries: List<FolderEntry>,
    listState: LazyListState,
    selectedFiles: Set<FileEntity>,
    selectedDirectories: List<DirectoryEntity>,
    isSelectionModeActive: Boolean,
    onFolderClick: (DirectoryEntity) -> Unit,
    onFolderSelectedChange: (DirectoryEntity, Boolean) -> Unit,
    onSectionClick: (MediaSection) -> Unit,
    onFileClick: (FileEntity) -> Unit,
    onFilesSelectedChange: (List<FileEntity>, Boolean) -> Unit,
    onAddTagToFile: (FileEntity) -> Unit,
    // a long press on a file is detected here (drag-to-select), not by the rows
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // files of a selected folder are covered by the folder's own selection
    val selectedDirectoryUris = remember(selectedDirectories) { selectedDirectories.mapTo(HashSet()) { it.uri } }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(bottom = AppConstants.BOTTOM_NAV_CONTENT_PADDING)
    ) {
        items(entries, key = { it.key }, contentType = { it::class }) { entry ->
            when (entry) {
                is FolderEntry.Folder -> {
                    val isSelected = entry.directory in selectedDirectories
                    FolderRow(
                        name = entry.directory.name,
                        summary = folderSummary(entry.subfolderCount, entry.photoCount, entry.videoCount),
                        indent = folderIndent(entry.level),
                        isExpanded = entry.isExpanded,
                        isSelected = isSelected,
                        isSelectionModeActive = isSelectionModeActive,
                        onClick = { onFolderClick(entry.directory) },
                        onLongClick = { onFolderSelectedChange(entry.directory, !isSelected) },
                        onSelectedChange = { onFolderSelectedChange(entry.directory, it) },
                        modifier = Modifier.animateItem(),
                    )
                }
                is FolderEntry.SectionHeader -> SectionHeaderRow(
                    header = entry,
                    selectedFiles = selectedFiles,
                    canSelectFiles = entry.section.directoryUri !in selectedDirectoryUris,
                    onClick = { onSectionClick(entry.section) },
                    onFilesSelectedChange = onFilesSelectedChange,
                    modifier = Modifier.animateItem(),
                )
                is FolderEntry.FileLine -> {
                    val file = entry.fileWithTags.file
                    val isSelected = file in selectedFiles
                    val canSelect = isSelectionModeActive && entry.section.directoryUri !in selectedDirectoryUris
                    DirectoryTreeItemCoil(
                        fileName = file.name,
                        fileId = file.fileId,
                        context = context,
                        isSelected = isSelected,
                        isSelectionModeActive = canSelect,
                        onClick = {
                            if (canSelect) onFilesSelectedChange(listOf(file), !isSelected) else onFileClick(file)
                        },
                        // long press is handled by the screen's drag-to-select modifier
                        onLongClick = null,
                        onCheckedChange = { isChecked -> onFilesSelectedChange(listOf(file), isChecked) },
                        tags = entry.fileWithTags.tags,
                        onAddTag = { onAddTagToFile(file) },
                        isVideo = entry.section.isVideo,
                        startPadding = folderIndent(entry.level),
                        modifier = Modifier.animateItem().padding(top = if (entry.isFirst) 0.dp else 2.dp)
                    )
                }
                // rows of the folder grid screen only
                is FolderEntry.FilesHeader, is FolderEntry.FileRow, is FolderEntry.NoFiles -> Unit
            }
        }
    }
}

/** Start padding of a row at tree depth [level]. */
private fun folderIndent(level: Int): Dp = TREE_EDGE_PADDING + TREE_LEVEL_INDENT * level

/** "3 folders · 12 photos · 2 videos", leaving out what is zero; null when there is nothing to say. */
@Composable
private fun folderSummary(folders: Int, photos: Int, videos: Int): String? {
    val parts = buildList {
        if (folders > 0) add(pluralStringResource(R.plurals.tree_folder_count, folders, folders))
        if (photos > 0) add(pluralStringResource(R.plurals.tree_photo_count, photos, photos))
        if (videos > 0) add(pluralStringResource(R.plurals.tree_video_count, videos, videos))
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderRow(
    name: String,
    summary: String?,
    indent: Dp,
    isExpanded: Boolean,
    isSelected: Boolean,
    isSelectionModeActive: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onSelectedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val chevronRotation by animateFloatAsState(if (isExpanded) 90f else 0f, label = "chevron")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .heightIn(min = 56.dp)
            .padding(start = indent, end = TREE_EDGE_PADDING, top = 6.dp, bottom = 6.dp)
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = stringResource(if (isExpanded) R.string.collapse else R.string.expand),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp).rotate(chevronRotation)
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = if (isExpanded) Icons.Filled.FolderOpen else Icons.Filled.Folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (summary != null) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (isSelectionModeActive) {
            Spacer(Modifier.width(8.dp))
            RowSelectionCircle(isSelected = isSelected, onCheckedChange = onSelectedChange)
        }
    }
}

/** Title of a folder's photos or videos: the count, a fold chevron and a select-all button. */
@Composable
private fun SectionHeaderRow(
    header: FolderEntry.SectionHeader,
    selectedFiles: Set<FileEntity>,
    canSelectFiles: Boolean,
    onClick: () -> Unit,
    onFilesSelectedChange: (List<FileEntity>, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val files = header.sectionFiles
    val allSelected = remember(files, selectedFiles) { files.all { it in selectedFiles } }
    val chevronRotation by animateFloatAsState(if (header.isExpanded) 90f else 0f, label = "sectionChevron")

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = folderIndent(header.level), end = TREE_EDGE_PADDING)
            .heightIn(min = 40.dp)
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = stringResource(
                when {
                    header.section.isVideo && header.isExpanded -> R.string.collapse_videos
                    header.section.isVideo -> R.string.expand_videos
                    header.isExpanded -> R.string.collapse_photos
                    else -> R.string.expand_photos
                }
            ),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp).rotate(chevronRotation)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(if (header.section.isVideo) R.string.videos else R.string.photos),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = files.size.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.outline
        )
        Spacer(Modifier.weight(1f))
        if (canSelectFiles) {
            TextButton(onClick = { onFilesSelectedChange(files, !allSelected) }) {
                Text(
                    text = stringResource(if (allSelected) R.string.tree_deselect_all else R.string.select_all),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

/** Selection circle for a folder row: an outlined ring, or a filled primary circle with a check. */
@Composable
private fun RowSelectionCircle(isSelected: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
            .border(
                BorderStroke(1.5.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                CircleShape
            )
            .clickable { onCheckedChange(!isSelected) }
    ) {
        if (isSelected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

private val TREE_EDGE_PADDING = 12.dp
private val TREE_LEVEL_INDENT = 20.dp
