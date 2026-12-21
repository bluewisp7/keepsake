package app.keepsake.gallery.ui.component.directoriesGrid

import app.keepsake.gallery.ui.component.common.DragSelectTargets
import app.keepsake.gallery.ui.component.common.dragSelectTarget
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.ui.component.common.items.FileGridItemCoil
import app.keepsake.gallery.utils.AppConstants
import java.io.File

/**
 * Project: Keepsake
 * File: DirectoryTreeItemWithGridContent
 *
 * Recursively renders a directory tree; expanded directories show their files
 * (photos, then videos) in a grid below the directory header.
 * Extracted from DirectoriesGridScreen (IMPROVEMENTS.md #6 — oversized screen files).
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DirectoryTreeItemWithGridContent(
    directory: DirectoryEntity,
    directoryList: List<DirectoryEntity>,
    expandedState: Map<String, Boolean>,
    selectedDirectories: List<DirectoryEntity>,
    selectedFiles: List<FileEntity>,
    isSelectionModeActive: Boolean,
    onDirectoryClick: (DirectoryEntity, Boolean) -> Unit,
    onDirectoryLongClick: (DirectoryEntity) -> Unit,
    onFileClick: (FileEntity) -> Unit,
    // the screen's drag-to-select registry: a long press on a file starts a range selection there
    dragSelectTargets: DragSelectTargets,
    onFileCheckChange: (FileEntity, Boolean) -> Unit,
    onDirectoryCheckChange: (DirectoryEntity, Boolean) -> Unit,
    level: Int = 0,
    viewModel: DirectoriesGridViewModel
) {
    val context = LocalContext.current
    val isExpanded = expandedState.getOrDefault(directory.uri, false)

    // Directory header
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (level * 16).dp)
            .background(if (isExpanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
            .combinedClickable(
                onClick = { onDirectoryClick(directory, isExpanded) },
                onLongClick = { onDirectoryLongClick(directory) }
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isExpanded) Icons.Default.ArrowDropDown else Icons.Default.KeyboardArrowUp,
            contentDescription = stringResource(if (isExpanded) R.string.collapse else R.string.expand),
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
                        checked = selectedDirectories.contains(directory),
                        onCheckedChange = { isChecked ->
                            onDirectoryCheckChange(directory, isChecked)
                        },
                        colors = CheckboxDefaults.colors(
                            checkedColor = MaterialTheme.colorScheme.primary,
                            uncheckedColor = if (isExpanded) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        )
                    )
                }
            }
        }
    }

    // If directory is expanded, show subdirectories and files in a grid
    if (isExpanded) {
        // First, show subdirectories
        val subDirectories = directoryList
            .filter { it.parentUri == directory.uri }
            .sortedBy { it.name.lowercase() }
        subDirectories.forEach { subDir ->
            DirectoryTreeItemWithGridContent(
                directory = subDir,
                directoryList = directoryList,
                expandedState = expandedState,
                selectedDirectories = selectedDirectories,
                selectedFiles = selectedFiles,
                isSelectionModeActive = isSelectionModeActive,
                onDirectoryClick = onDirectoryClick,
                onDirectoryLongClick = onDirectoryLongClick,
                onFileClick = onFileClick,
                dragSelectTargets = dragSelectTargets,
                onFileCheckChange = onFileCheckChange,
                onDirectoryCheckChange = onDirectoryCheckChange,
                level = level + 1,
                viewModel = viewModel
            )
        }

        // Then, show files in a grid
        // null while the folder's files are still loading, so "no files" is not flashed for a moment
        val filesWithTags = viewModel.directoryFilesMap[directory.uri]

        if (filesWithTags == null) {
            // still loading
        } else if (filesWithTags.isNotEmpty()) {
            // Header for files section - Now full width alignment instead of indented
            Text(
                text = stringResource(R.string.files),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 4.dp, start = 16.dp, end = 16.dp)
            )

            // Separate the files into photos, videos, and audio (anything outside these three
            // — none currently, but defensively — would otherwise be silently dropped here)
            val photos = filesWithTags.filter {
                val extension = File(it.file.uri).extension.lowercase()
                extension in AppConstants.SUPPORTED_IMAGE_FORMATS
            }

            val videos = filesWithTags.filter {
                val extension = File(it.file.uri).extension.lowercase()
                extension in AppConstants.SUPPORTED_VIDEO_FORMATS
            }

            val audios = filesWithTags.filter {
                val extension = File(it.file.uri).extension.lowercase()
                extension in AppConstants.SUPPORTED_AUDIO_FORMATS
            }

            // Combine the lists with photos first, then videos, then audio
            val orderedFiles = photos + videos + audios

            // Show files in a grid-like layout using Row and Column instead of LazyVerticalGrid
            // This avoids nesting scrollable components
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                // Calculate how many items per row based on screen size (using 120dp as target size)
                val itemsPerRow = 3 // Using a fixed number for simplicity

                // Group files into rows
                orderedFiles.chunked(itemsPerRow).forEach { rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 1.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        rowItems.forEach { fileWithTags ->
                            val file = fileWithTags.file
                            Box(modifier = Modifier.weight(1f).dragSelectTarget(dragSelectTargets, file)) {
                                FileGridItemCoil(
                                    file = file,
                                    context = context,
                                    isSelected = selectedFiles.contains(file),
                                    isSelectionModeActive = isSelectionModeActive,
                                    onClick = { onFileClick(file) },
                                    // long press is handled by the screen's drag-to-select modifier
                                    onLongClick = null,
                                    onCheckedChange = { isChecked ->
                                        onFileCheckChange(file, isChecked)
                                    }
                                )
                            }
                        }

                        // Add empty spaces if needed to fill the row
                        val emptySpaces = itemsPerRow - rowItems.size
                        if (emptySpaces > 0) {
                            repeat(emptySpaces) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        } else {
            Text(
                text = stringResource(R.string.no_files_in_directory),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 8.dp, bottom = 8.dp)
            )
        }
    }
}
