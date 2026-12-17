package app.keepsake.gallery.ui.component.directoriesTree

import app.keepsake.gallery.ui.component.common.DragSelectTargets
import app.keepsake.gallery.ui.component.common.dragSelectTarget
import app.keepsake.gallery.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.ui.component.common.items.DirectoryTreeItemCoil
import app.keepsake.gallery.utils.AppConstants.SUPPORTED_IMAGE_FORMATS
import app.keepsake.gallery.utils.AppConstants.SUPPORTED_VIDEO_FORMATS
import java.io.File

/**
 * Project: Keepsake
 * File: DirectoryTreeView
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

private const val logTag = "DirectoryTreeView"

@OptIn(ExperimentalFoundationApi::class)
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
    // files of a selected folder are not selectable one by one, so they are no drag targets either
    val fileTargets = dragSelectTargets.takeUnless { selectedDirectories.contains(node) }
    var isPhotosExpanded by remember { mutableStateOf(true) }
    var isVideosExpanded by remember { mutableStateOf(true) }

    // read from the ViewModel's snapshot map, so every refresh of an open folder shows up right away
    val filesWithTags = directoriesTreeViewModel.getFilesWithTagsForDirectory(node.uri)

    val photos = filesWithTags.filter { File(it.file.uri).extension.lowercase() in SUPPORTED_IMAGE_FORMATS }
    val videos = filesWithTags.filter { File(it.file.uri).extension.lowercase() in SUPPORTED_VIDEO_FORMATS }

    val arePhotosChecked = photos.all { selectedItems.contains(it.file) }
    val areVideosChecked = videos.all { selectedItems.contains(it.file) }

    Column(
        modifier = Modifier
            .padding(start = (level * 16).dp)
            .fillMaxWidth()
            .padding(8.dp)
            .background(if (isExpanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
    ) {
        // Directory Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                directoriesTreeViewModel.toggleDirectoryExpanded(node.uri)
            }) {
                Icon(
                    imageVector = if (isExpanded) Icons.Filled.ArrowDropDown else Icons.Filled.KeyboardArrowUp,
                    contentDescription = stringResource(if (isExpanded) R.string.collapse else R.string.expand),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = node.name,
                color = if (isExpanded) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .combinedClickable(
                        onClick = {
                            directoriesTreeViewModel.toggleDirectoryExpanded(node.uri)
                        },
                        onLongClick = { onDirectoryLongClick(node) }
                    )
                    .padding(8.dp)
            )
            if (isSelectionModeActive) {
                Checkbox(
                    checked = selectedDirectories.contains(node),
                    onCheckedChange = { isChecked ->
                        directoriesTreeViewModel.toggleDirectorySelection(node, isChecked)
                    }
                )
            }
        }

        if (isExpanded) {
            // Subdirectories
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

            // Photos Section
            if (photos.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { isPhotosExpanded = !isPhotosExpanded }) {
                        Icon(
                            imageVector = if (isPhotosExpanded) Icons.Filled.ArrowDropDown else Icons.Filled.KeyboardArrowUp,
                            contentDescription = stringResource(if (isPhotosExpanded) R.string.collapse_photos else R.string.expand_photos),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = stringResource(if (isPhotosExpanded) R.string.collapse_photos else R.string.expand_photos),
                        modifier = Modifier
                            .clickable { isPhotosExpanded = !isPhotosExpanded }
                            .padding(8.dp),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Checkbox(
                        checked = arePhotosChecked,
                        onCheckedChange = { isChecked ->
                            photos.forEach { fileWithTags ->
                                onSelectChange(fileWithTags.file, isChecked)
                            }
                        },
                        colors = CheckboxDefaults.colors(
                            checkedColor = MaterialTheme.colorScheme.onSurface,
                            uncheckedColor = MaterialTheme.colorScheme.onSurface,
                            checkmarkColor = MaterialTheme.colorScheme.surface
                        )
                    )
                }

                if (isPhotosExpanded) {
                    photos.forEach { fileWithTags ->
                        DirectoryTreeItemCoil(
                            fileName = fileWithTags.file.name,
                            fileId = fileWithTags.file.fileId,
                            context = context,
                            isSelected = selectedItems.contains(fileWithTags.file),
                            isSelectionModeActive = isSelectionModeActive && !selectedDirectories.contains(node),
                            onClick = {
                                if (isSelectionModeActive && !selectedDirectories.contains(node)) {
                                    onSelectChange(fileWithTags.file, !selectedItems.contains(fileWithTags.file))
                                } else {
                                    onFileClick(fileWithTags.file)
                                }
                            },
                            // long press is handled by the screen's drag-to-select modifier
                            onLongClick = null,
                            onCheckedChange = { isChecked -> onSelectChange(fileWithTags.file, isChecked) },
                            tags = fileWithTags.tags,
                            onAddTag = { onAddTagToFile(fileWithTags.file) },
                            isVideo = false,
                            modifier = Modifier.dragSelectTarget(fileTargets, fileWithTags.file)
                        )
                    }
                }
            }

            // Videos Section
            if (videos.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { isVideosExpanded = !isVideosExpanded }) {
                        Icon(
                            imageVector = if (isVideosExpanded) Icons.Filled.ArrowDropDown else Icons.Filled.KeyboardArrowUp,
                            contentDescription = stringResource(if (isVideosExpanded) R.string.collapse_videos else R.string.expand_videos),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(if (isVideosExpanded) R.string.collapse_videos else R.string.expand_videos),
                        modifier = Modifier
                            .clickable { isVideosExpanded = !isVideosExpanded }
                            .padding(8.dp),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Checkbox(
                        checked = areVideosChecked,
                        onCheckedChange = { isChecked ->
                            videos.forEach { fileWithTags ->
                                onSelectChange(fileWithTags.file, isChecked)
                            }
                        },
                        colors = CheckboxDefaults.colors(
                            checkedColor = MaterialTheme.colorScheme.onSurface,
                            uncheckedColor = MaterialTheme.colorScheme.onSurface,
                            checkmarkColor = MaterialTheme.colorScheme.surface
                        )
                    )
                }

                if (isVideosExpanded) {
                    videos.forEach { fileWithTags ->
                        DirectoryTreeItemCoil(
                            fileName = fileWithTags.file.name,
                            fileId = fileWithTags.file.fileId,
                            context = context,
                            isSelected = selectedItems.contains(fileWithTags.file),
                            isSelectionModeActive = isSelectionModeActive && !selectedDirectories.contains(node),
                            onClick = {
                                if (isSelectionModeActive && !selectedDirectories.contains(node)) {
                                    onSelectChange(fileWithTags.file, !selectedItems.contains(fileWithTags.file))
                                } else {
                                    onFileClick(fileWithTags.file)
                                }
                            },
                            // long press is handled by the screen's drag-to-select modifier
                            onLongClick = null,
                            onCheckedChange = { isChecked -> onSelectChange(fileWithTags.file, isChecked) },
                            tags = fileWithTags.tags,
                            onAddTag = { onAddTagToFile(fileWithTags.file) },
                            isVideo = true,
                            modifier = Modifier.dragSelectTarget(fileTargets, fileWithTags.file)
                        )
                    }
                }
            }
        }
    }
}
