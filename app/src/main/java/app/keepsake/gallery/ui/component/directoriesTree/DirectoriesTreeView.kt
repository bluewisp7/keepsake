package app.keepsake.gallery.ui.component.directoriesTree

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.ui.component.common.DragSelectTargets
import app.keepsake.gallery.ui.component.common.dragSelectTarget
import app.keepsake.gallery.ui.component.common.items.DirectoryTreeItemCoil
import app.keepsake.gallery.utils.AppConstants.SUPPORTED_IMAGE_FORMATS
import app.keepsake.gallery.utils.AppConstants.SUPPORTED_VIDEO_FORMATS
import java.io.File

/**
 * Project: Keepsake
 *
 * One folder of the folder tree and, while it is open, its subfolders and its photos and videos.
 * A folder row shows a chevron, a folder icon, the name and what it holds; tapping it opens or
 * closes the folder, a long press (or the circle in selection mode) selects it. Each media
 * section has a header with its count, folds on tap and can select all its files at once.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun DirectoryTreeView(
    node: DirectoryEntity,
    directoriesTreeViewModel: DirectoriesTreeViewModel,
    selectedItems: List<FileEntity>,
    selectedDirectories: List<DirectoryEntity>,
    onFileClick: (FileEntity) -> Unit,
    // the screen's drag-to-select registry: a long press on a file starts a range selection there
    dragSelectTargets: DragSelectTargets,
    onDirectoryLongClick: (DirectoryEntity) -> Unit,
    onSelectChange: (FileEntity, Boolean) -> Unit,
    level: Int = 0,
    isSelectionModeActive: Boolean,
    onAddTagToFile: (FileEntity) -> Unit
) {
    val context = LocalContext.current
    val isExpanded = directoriesTreeViewModel.isDirectoryExpanded(node.uri)
    val isFolderSelected = selectedDirectories.contains(node)
    // files of a selected folder are not selectable one by one, so they are no drag targets either
    val fileTargets = dragSelectTargets.takeUnless { isFolderSelected }
    var isPhotosExpanded by remember { mutableStateOf(true) }
    var isVideosExpanded by remember { mutableStateOf(true) }

    // read from the ViewModel's snapshot map, so every refresh of an open folder shows up right away
    val filesWithTags = directoriesTreeViewModel.getFilesWithTagsForDirectory(node.uri)
    val photos = filesWithTags.filter { File(it.file.uri).extension.lowercase() in SUPPORTED_IMAGE_FORMATS }
    val videos = filesWithTags.filter { File(it.file.uri).extension.lowercase() in SUPPORTED_VIDEO_FORMATS }

    val childIndent = folderIndent(level + 1)

    Column(modifier = Modifier.fillMaxWidth()) {
        FolderRow(
            name = node.name,
            summary = folderSummary(
                folders = node.subDirectories.size,
                // file counts are known only once the folder is open (files load per open folder)
                photos = if (isExpanded) photos.size else 0,
                videos = if (isExpanded) videos.size else 0,
            ),
            indent = folderIndent(level),
            isExpanded = isExpanded,
            isSelected = isFolderSelected,
            isSelectionModeActive = isSelectionModeActive,
            onClick = { directoriesTreeViewModel.toggleDirectoryExpanded(node.uri) },
            onLongClick = { onDirectoryLongClick(node) },
            onSelectedChange = { directoriesTreeViewModel.toggleDirectorySelection(node, it) },
        )

        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                node.subDirectories.forEach { subDir ->
                    DirectoryTreeView(
                        node = subDir,
                        directoriesTreeViewModel = directoriesTreeViewModel,
                        selectedItems = selectedItems,
                        selectedDirectories = selectedDirectories,
                        onFileClick = onFileClick,
                        dragSelectTargets = dragSelectTargets,
                        onDirectoryLongClick = onDirectoryLongClick,
                        onSelectChange = onSelectChange,
                        level = level + 1,
                        isSelectionModeActive = isSelectionModeActive,
                        onAddTagToFile = onAddTagToFile
                    )
                }

                MediaSection(
                    label = stringResource(R.string.photos),
                    files = photos,
                    isVideo = false,
                    isSectionExpanded = isPhotosExpanded,
                    onToggleSection = { isPhotosExpanded = !isPhotosExpanded },
                    indent = childIndent,
                    selectedItems = selectedItems,
                    // files of a selected folder are covered by the folder's own selection
                    canSelectFiles = !isFolderSelected,
                    isSelectionModeActive = isSelectionModeActive,
                    fileTargets = fileTargets,
                    onFileClick = onFileClick,
                    onSelectChange = onSelectChange,
                    onAddTagToFile = onAddTagToFile,
                    context = context,
                )
                MediaSection(
                    label = stringResource(R.string.videos),
                    files = videos,
                    isVideo = true,
                    isSectionExpanded = isVideosExpanded,
                    onToggleSection = { isVideosExpanded = !isVideosExpanded },
                    indent = childIndent,
                    selectedItems = selectedItems,
                    canSelectFiles = !isFolderSelected,
                    isSelectionModeActive = isSelectionModeActive,
                    fileTargets = fileTargets,
                    onFileClick = onFileClick,
                    onSelectChange = onSelectChange,
                    onAddTagToFile = onAddTagToFile,
                    context = context,
                )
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
) {
    val chevronRotation by animateFloatAsState(if (isExpanded) 90f else 0f, label = "chevron")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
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

/** A folder's photos or videos: a header with the count, a select-all button, and the file rows. */
@Composable
private fun MediaSection(
    label: String,
    files: List<FileWithTags>,
    isVideo: Boolean,
    isSectionExpanded: Boolean,
    onToggleSection: () -> Unit,
    indent: Dp,
    selectedItems: List<FileEntity>,
    canSelectFiles: Boolean,
    isSelectionModeActive: Boolean,
    fileTargets: DragSelectTargets?,
    onFileClick: (FileEntity) -> Unit,
    onSelectChange: (FileEntity, Boolean) -> Unit,
    onAddTagToFile: (FileEntity) -> Unit,
    context: android.content.Context,
) {
    if (files.isEmpty()) return
    val allSelected = files.all { selectedItems.contains(it.file) }
    val chevronRotation by animateFloatAsState(if (isSectionExpanded) 90f else 0f, label = "sectionChevron")

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleSection)
            .padding(start = indent, end = TREE_EDGE_PADDING)
            .heightIn(min = 40.dp)
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = stringResource(
                when {
                    isVideo && isSectionExpanded -> R.string.collapse_videos
                    isVideo -> R.string.expand_videos
                    isSectionExpanded -> R.string.collapse_photos
                    else -> R.string.expand_photos
                }
            ),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp).rotate(chevronRotation)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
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
            TextButton(onClick = { files.forEach { onSelectChange(it.file, !allSelected) } }) {
                Text(
                    text = stringResource(if (allSelected) R.string.tree_deselect_all else R.string.select_all),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }

    AnimatedVisibility(
        visible = isSectionExpanded,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            files.forEach { fileWithTags ->
                val file = fileWithTags.file
                val isSelected = selectedItems.contains(file)
                DirectoryTreeItemCoil(
                    fileName = file.name,
                    fileId = file.fileId,
                    context = context,
                    isSelected = isSelected,
                    isSelectionModeActive = isSelectionModeActive && canSelectFiles,
                    onClick = {
                        if (isSelectionModeActive && canSelectFiles) onSelectChange(file, !isSelected)
                        else onFileClick(file)
                    },
                    // long press is handled by the screen's drag-to-select modifier
                    onLongClick = null,
                    onCheckedChange = { isChecked -> onSelectChange(file, isChecked) },
                    tags = fileWithTags.tags,
                    onAddTag = { onAddTagToFile(file) },
                    isVideo = isVideo,
                    startPadding = indent,
                    modifier = Modifier.dragSelectTarget(fileTargets, file)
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
