package app.keepsake.gallery.ui.component.tags.search

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.layout.padding
import app.keepsake.gallery.ui.component.common.EmptyState
import app.keepsake.gallery.utils.AppConstants
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.ui.component.common.items.FileGridItemCoil
import app.keepsake.gallery.ui.component.common.rememberGridDragToSelectModifier
import app.keepsake.gallery.ui.component.common.rememberListDragToSelectModifier
import app.keepsake.gallery.ui.component.common.rememberLazyGridFastScrollModifier
import app.keepsake.gallery.ui.component.common.rememberLazyListFastScrollModifier
import app.keepsake.gallery.ui.component.common.items.FileListItemCoil
import app.keepsake.gallery.ui.component.viewer.isViewableInViewer
import app.keepsake.gallery.utils.FileOpenUtils
import app.keepsake.gallery.utils.FilePathUtils
import java.io.File

/**
 * Project: Keepsake
 * File: TagSearchResultsGrid
 *
 * The tag-search results area: empty state, the "no search yet" placeholder, and
 * the paginated grid/list of matching files (both view modes, click/select
 * handling, and — list view only — per-file tag chips).
 * Extracted from TagsSearchScreen (IMPROVEMENTS.md #6 — oversized screen files).
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun TagSearchResultsGrid(
    hasActiveSearch: Boolean,
    searchResults: List<FileEntity>,
    isGridView: Boolean,
    gridState: LazyGridState,
    listState: LazyListState,
    selectedFiles: List<FileEntity>,
    isSelectionModeActive: Boolean,
    onRangeSelectionStart: (anchor: FileEntity) -> Unit,
    onRangeSelectionChange: (rangeFiles: List<FileEntity>) -> Unit,
    onRangeSelectionEnd: () -> Unit,
    isExclusiveSearch: Boolean,
    tagsRefreshToken: Int,
    onToggleFileSelection: (FileEntity, Boolean) -> Unit,
    onOpenInViewer: (FileEntity) -> Unit,
    getFileWithTags: suspend (fileId: String) -> FileWithTags?,
    onTagClick: (TagEntity) -> Unit,
    onTagLongClick: (file: FileEntity, tags: List<TagEntity>) -> Unit,
    onAddTagForFile: (FileEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    fun handleFileClick(file: FileEntity, mimeType: String) {
        if (isSelectionModeActive) {
            onToggleFileSelection(file, !selectedFiles.contains(file))
        } else if (isViewableInViewer(mimeType)) {
            onOpenInViewer(file)
        } else {
            FileOpenUtils.openExternally(context, file.uri, mimeType)
        }
    }

    Box(modifier = modifier) {
        if (hasActiveSearch) {
            if (searchResults.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = stringResource(R.string.no_results_found))
                }
            } else {
                if (isGridView) {
                    val fastScrollModifier = rememberLazyGridFastScrollModifier(gridState)
                    val dragToSelectModifier = rememberGridDragToSelectModifier(
                        state = gridState,
                        onRangeSelectionStart = { anchorIndex ->
                            val anchorFile = searchResults.getOrNull(anchorIndex)
                            anchorFile?.let(onRangeSelectionStart)
                            anchorFile != null
                        },
                        onRangeSelectionChange = { anchorIndex, currentIndex ->
                            val firstIndex = minOf(anchorIndex, currentIndex).coerceAtLeast(0)
                            val lastIndex = maxOf(anchorIndex, currentIndex).coerceAtMost(searchResults.lastIndex)
                            onRangeSelectionChange(searchResults.slice(firstIndex..lastIndex))
                        },
                        onRangeSelectionEnd = onRangeSelectionEnd,
                    )

                    // Display items in a grid
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 100.dp),
                        state = gridState,
                        modifier = Modifier.fillMaxSize().then(fastScrollModifier).then(dragToSelectModifier),
                        contentPadding = PaddingValues(bottom = AppConstants.BOTTOM_NAV_CONTENT_PADDING),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        items(
                            searchResults,
                            key = { file -> "${file.parentUri}_${file.name}" }) { file ->
                            val mimeType = FilePathUtils.getMimeType(File(file.uri))

                            FileGridItemCoil(
                                file = file,
                                context = context,
                                isSelected = selectedFiles.contains(file),
                                isSelectionModeActive = isSelectionModeActive,
                                onClick = { handleFileClick(file, mimeType) },
                                // long press is handled by the grid's drag-to-select modifier
                                onLongClick = null,
                                onCheckedChange = { isChecked ->
                                    onToggleFileSelection(file, isChecked)
                                },
                            )
                        }
                    }
                } else {
                    val dragToSelectModifier = rememberListDragToSelectModifier(
                        state = listState,
                        onRangeSelectionStart = { anchorIndex ->
                            val anchorFile = searchResults.getOrNull(anchorIndex)
                            anchorFile?.let(onRangeSelectionStart)
                            anchorFile != null
                        },
                        onRangeSelectionChange = { anchorIndex, currentIndex ->
                            val firstIndex = minOf(anchorIndex, currentIndex).coerceAtLeast(0)
                            val lastIndex = maxOf(anchorIndex, currentIndex).coerceAtMost(searchResults.lastIndex)
                            onRangeSelectionChange(searchResults.slice(firstIndex..lastIndex))
                        },
                        onRangeSelectionEnd = onRangeSelectionEnd,
                        // the right half holds the tag chips, whose long press removes a tag
                        startsOnLeftHalfOnly = true,
                    )

                    // Display items in a list
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize()
                            .then(rememberLazyListFastScrollModifier(listState))
                            .then(dragToSelectModifier),
                        contentPadding = PaddingValues(bottom = AppConstants.BOTTOM_NAV_CONTENT_PADDING),
                    ) {
                        items(
                            searchResults,
                            key = { file -> "${file.parentUri}_${file.name}" }) { file ->
                            val mimeType = FilePathUtils.getMimeType(File(file.uri))

                            // Fetch tags based on fileId. Keyed on tagsRefreshToken too — file.fileId
                            // alone never changes after a tag add/remove, so without this the item
                            // would keep showing its pre-edit tags until the screen recomposed fresh.
                            val fileWithTags by produceState<FileWithTags?>(null, file.fileId, tagsRefreshToken) {
                                value = getFileWithTags(file.fileId)
                            }

                            FileListItemCoil(
                                file = file,
                                context = context,
                                isSelected = selectedFiles.contains(file),
                                isSelectionModeActive = isSelectionModeActive,
                                onClick = { handleFileClick(file, mimeType) },
                                // long press is handled by the list's drag-to-select modifier
                                onLongClick = null,
                                onCheckedChange = { isChecked ->
                                    onToggleFileSelection(file, isChecked)
                                },
                                tags = fileWithTags?.tags ?: emptyList(),
                                onTagClick = onTagClick,
                                onTagLongClick = {
                                    onTagLongClick(file, fileWithTags?.tags ?: emptyList())
                                },
                                onAddTag = { onAddTagForFile(file) }
                            )
                        }
                    }
                }
            }
        } else {
            // instructions before anything is searched
            EmptyState(
                icon = Icons.Filled.Search,
                title = stringResource(R.string.search_by_tags),
                body = stringResource(R.string.tag_search_empty_body),
                bottomPadding = AppConstants.BOTTOM_NAV_CONTENT_PADDING,
            ) {
                Text(
                    text = stringResource(
                        if (isExclusiveSearch) R.string.tag_search_mode_and else R.string.tag_search_mode_or
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    text = stringResource(R.string.tag_search_exclude_hint),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
