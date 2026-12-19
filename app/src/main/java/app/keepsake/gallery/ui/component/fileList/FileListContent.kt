package app.keepsake.gallery.ui.component.fileList

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoLibrary
import app.keepsake.gallery.ui.component.common.EmptyState
import app.keepsake.gallery.utils.AppConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.ui.component.common.PagingLoadingOverlay
import app.keepsake.gallery.ui.component.common.dialogs.LoadingDialog
import app.keepsake.gallery.ui.component.common.rememberGridDragToSelectModifier
import app.keepsake.gallery.ui.component.common.rememberListDragToSelectModifier
import app.keepsake.gallery.ui.component.common.rememberLazyGridFastScrollModifier
import app.keepsake.gallery.ui.component.common.rememberLazyListFastScrollModifier
import app.keepsake.gallery.ui.component.common.items.FileGridItemCoil
import app.keepsake.gallery.ui.component.common.items.FileListItemCoil
import app.keepsake.gallery.ui.component.viewer.isViewableInViewer
import app.keepsake.gallery.utils.FileOpenUtils
import app.keepsake.gallery.utils.FilePathUtils
import app.keepsake.gallery.utils.PagingVisibility
import java.io.File

/**
 * Project: Keepsake
 * File: FileListContent
 *
 * The paginated file grid/list itself, including load-state footers.
 * Extracted from FileListScreen (IMPROVEMENTS.md #6 — oversized screen files).
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun FileListContent(
    fileList: LazyPagingItems<FileWithTags>,
    // every file the grid shows, in its order (see FileListViewModel.allFiles); may lag the grid briefly
    allFiles: List<FileEntity>,
    isGridView: Boolean,
    gridState: LazyGridState,
    listState: LazyListState,
    selectedFiles: List<FileEntity>,
    isSelectionModeActive: Boolean,
    onRangeSelectionStart: (anchor: FileEntity) -> Unit,
    onRangeSelectionChange: (rangeFiles: List<FileEntity>) -> Unit,
    onRangeSelectionEnd: () -> Unit,
    onToggleFileSelection: (FileEntity, Boolean) -> Unit,
    onOpenInViewer: (FileEntity) -> Unit,
    onTagClick: (TagEntity) -> Unit,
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

    val isLoading = fileList.loadState.refresh is LoadState.Loading
    // only blocks the first load: with placeholders a fast-scroll jump also refreshes, and the
    // full-size scrim would then squash the grid out from under the dragged thumb
    if (isLoading && fileList.itemCount == 0) {
        LoadingDialog()
    }

    // a finished first load with nothing in it (endOfPaginationReached tells it from the initial
    // not-yet-loaded state): say how files get here instead of a blank page
    if (fileList.loadState.refresh is LoadState.NotLoading &&
        fileList.loadState.append.endOfPaginationReached &&
        fileList.itemCount == 0
    ) {
        EmptyState(
            icon = Icons.Outlined.PhotoLibrary,
            title = stringResource(R.string.library_empty_title),
            body = stringResource(R.string.library_empty_body),
            bottomPadding = AppConstants.BOTTOM_NAV_CONTENT_PADDING,
            modifier = modifier,
        )
        return
    }

    // rows in view that are still placeholders (peek never triggers a load): what a fast-scroll jump
    // leaves behind until its page arrives
    val isWaitingForPage = {
        val visibleIndices = if (isGridView) {
            gridState.layoutInfo.visibleItemsInfo.map { it.index }
        } else {
            listState.layoutInfo.visibleItemsInfo.map { it.index }
        }
        PagingVisibility.hasUnloadedItem(visibleIndices, fileList.itemCount) { fileList.peek(it) != null }
    }

    Box(modifier = modifier.fillMaxSize()) {
    if (isGridView) {
        val fastScrollModifier = rememberLazyGridFastScrollModifier(gridState)
        val dragToSelectModifier = rememberGridDragToSelectModifier(
            state = gridState,
            onRangeSelectionStart = { anchorIndex ->
                val anchorFile = fileList.fileAt(anchorIndex, allFiles)
                anchorFile?.let(onRangeSelectionStart)
                anchorFile != null
            },
            onRangeSelectionChange = { anchorIndex, currentIndex ->
                onRangeSelectionChange(fileList.filesBetween(anchorIndex, currentIndex, allFiles))
            },
            onRangeSelectionEnd = onRangeSelectionEnd,
        )

        // Display items in a grid
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 100.dp),
            modifier = Modifier.fillMaxSize().then(fastScrollModifier).then(dragToSelectModifier),
            state = gridState,
            contentPadding = PaddingValues(bottom = AppConstants.BOTTOM_NAV_CONTENT_PADDING),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(fileList.itemCount) { index ->
                val fileWithTags = fileList[index]
                if (fileWithTags == null) {
                    Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceContainerHigh))
                    return@items
                }
                val mimeType = FilePathUtils.getMimeType(File(fileWithTags.file.uri))

                // UI Item for each FileWithTags in grid view
                FileGridItemCoil(
                    file = fileWithTags.file,
                    context = context,
                    isSelected = selectedFiles.contains(fileWithTags.file),
                    isSelectionModeActive = isSelectionModeActive,
                    onClick = { handleFileClick(fileWithTags.file, mimeType) },
                    // long press is handled by the grid's drag-to-select modifier
                    onLongClick = null,
                    onCheckedChange = { isChecked ->
                        onToggleFileSelection(fileWithTags.file, isChecked)
                    },
                )
            }

            // Handle load states
            fileList.apply {
                when {
                    loadState.append is LoadState.Error -> {
                        item {
                            Text(
                                text = stringResource(R.string.error_loading_more_files),
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                    loadState.append is LoadState.Loading -> {
                        item { LoadingDialog() }
                    }
                    loadState.prepend is LoadState.Error -> {
                        item {
                            Text(
                                text = stringResource(R.string.error_loading_more_files),
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                    loadState.prepend is LoadState.Loading -> {
                        item { LoadingDialog() }
                    }
                }
            }
        }
    } else {
        val dragToSelectModifier = rememberListDragToSelectModifier(
            state = listState,
            onRangeSelectionStart = { anchorIndex ->
                val anchorFile = fileList.fileAt(anchorIndex, allFiles)
                anchorFile?.let(onRangeSelectionStart)
                anchorFile != null
            },
            onRangeSelectionChange = { anchorIndex, currentIndex ->
                onRangeSelectionChange(fileList.filesBetween(anchorIndex, currentIndex, allFiles))
            },
            onRangeSelectionEnd = onRangeSelectionEnd,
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
            // Display paginated items
            items(fileList.itemCount) { index ->
                val fileWithTags = fileList[index]
                if (fileWithTags == null) {
                    Box(modifier = Modifier.fillMaxWidth().height(AppConstants.FILE_LIST_PLACEHOLDER_HEIGHT).background(MaterialTheme.colorScheme.surfaceContainerHigh))
                    return@items
                }
                val mimeType = FilePathUtils.getMimeType(File(fileWithTags.file.uri))

                // UI Item for each FileWithTags
                FileListItemCoil(
                    file = fileWithTags.file,
                    context = context,
                    isSelected = selectedFiles.contains(fileWithTags.file),
                    isSelectionModeActive = isSelectionModeActive,
                    onClick = { handleFileClick(fileWithTags.file, mimeType) },
                    // long press is handled by the list's drag-to-select modifier
                    onLongClick = null,
                    onCheckedChange = { isChecked ->
                        onToggleFileSelection(fileWithTags.file, isChecked)
                    },
                    tags = fileWithTags.tags,
                    onTagClick = onTagClick,
                    onTagLongClick = { },
                    onAddTag = { onAddTagForFile(fileWithTags.file) }
                )
            }

            fileList.apply {
                when {
                    loadState.append is LoadState.Error -> {
                        item {
                            Text(
                                text = stringResource(R.string.error_loading_more_files),
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                    loadState.append is LoadState.Loading -> {
                        item { LoadingDialog() }
                    }
                    loadState.prepend is LoadState.Error -> {
                        item {
                            Text(
                                text = stringResource(R.string.error_loading_files),
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                    loadState.prepend is LoadState.Loading -> {
                        item { LoadingDialog() }
                    }
                }
            }
        }
    }
    PagingLoadingOverlay(isWaiting = isWaitingForPage, modifier = Modifier.fillMaxSize())
    }
}

// Index lookups for drag-to-select. [allFiles] has the grid's order, so it covers rows that are
// still placeholders; while it doesn't match the grid's size (first query, or a change in flight)
// they fall back to the loaded rows. peek, not get: get() would make paging load the page around
// every index a selection drag touches.
private fun LazyPagingItems<FileWithTags>.fileAt(index: Int, allFiles: List<FileEntity>): FileEntity? = when {
    index !in 0 until itemCount -> null
    allFiles.size == itemCount -> allFiles[index]
    else -> peek(index)?.file
}

/** Files from [fromIndex] to [toIndex] inclusive, in either order; footer indices past the files are ignored. */
private fun LazyPagingItems<FileWithTags>.filesBetween(
    fromIndex: Int,
    toIndex: Int,
    allFiles: List<FileEntity>
): List<FileEntity> {
    val firstIndex = minOf(fromIndex, toIndex).coerceAtLeast(0)
    val lastIndex = maxOf(fromIndex, toIndex).coerceAtMost(itemCount - 1)
    if (firstIndex > lastIndex) return emptyList()
    if (allFiles.size == itemCount) return allFiles.subList(firstIndex, lastIndex + 1).toList()
    return (firstIndex..lastIndex).mapNotNull { peek(it)?.file }
}
