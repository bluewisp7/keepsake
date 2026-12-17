package app.keepsake.gallery.ui.component.tags.tagger

import app.keepsake.gallery.ui.component.viewer.isViewableInViewer
import app.keepsake.gallery.ui.navigation.rememberViewerLauncher
import app.keepsake.gallery.ui.component.viewer.ViewerThumbnailScale
import app.keepsake.gallery.ui.component.viewer.viewerThumbnail
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.common.AppBarWithOptionalBackButton
import app.keepsake.gallery.ui.component.common.dialogs.AddTagDialog
import app.keepsake.gallery.ui.component.common.dialogs.ConfirmationDialog
import app.keepsake.gallery.ui.component.common.dialogs.FilterDialog
import app.keepsake.gallery.ui.component.common.dialogs.RemoveTagDialog
import app.keepsake.gallery.ui.component.common.items.AddTagChip
import app.keepsake.gallery.ui.component.common.items.ClickableChip
import app.keepsake.gallery.ui.component.common.items.VideoIndicatorBadge
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.FileOpenUtils
import app.keepsake.gallery.utils.FilePathUtils
import java.io.File
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.FabPosition
import androidx.compose.material3.SnackbarHost
import androidx.compose.ui.input.nestedscroll.nestedScroll
import app.keepsake.gallery.ui.component.common.SelectionToolbar
import app.keepsake.gallery.ui.component.common.SelectionToolbarAction
import app.keepsake.gallery.ui.component.common.rememberSelectionToolbarScrollBehavior
import app.keepsake.gallery.ui.component.common.rememberErrorSnackbarState
import app.keepsake.gallery.ui.navigation.handlers.SelectionBackHandler
import app.keepsake.gallery.ui.navigation.navigateToSlideshow
import app.keepsake.gallery.ui.navigation.toMediaUris
import app.keepsake.gallery.data.database.entity.TagEntity
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.automirrored.filled.LabelOff

/**
 * Project: Keepsake
 * File: TaggerScreen
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaggerScreen(
    navController: NavHostController,
    taggerViewModel: TaggerViewModel = hiltViewModel()
) {
    val openInViewer = rememberViewerLauncher()
    val currentFile by taggerViewModel.currentFile.collectAsState()
    val showPhotosFilter by taggerViewModel.showPhotos.collectAsState()
    val showVideosFilter by taggerViewModel.showVideos.collectAsState()
    val onlyUntaggedFilter by taggerViewModel.onlyUntagged.collectAsState()
    val filterTagNames by taggerViewModel.filterTagNames.collectAsState()
    val allTags by taggerViewModel.allTags.collectAsState()
    val isGridView by taggerViewModel.isGridView.collectAsState()
    val files by taggerViewModel.files.collectAsState()
    val selectedFiles by taggerViewModel.selectedFiles.collectAsState()
    val isSelectionModeActive = selectedFiles.isNotEmpty()
    val context = LocalContext.current

    // a file opened from the grid goes back to the grid on back
    var openedFromGrid by remember { mutableStateOf(false) }
    var showBulkAddTagDialog by remember { mutableStateOf(false) }
    var showBulkDeleteConfirmation by remember { mutableStateOf(false) }
    // tags on the selected files, loaded when Remove tag is tapped; non-null shows the dialog
    var bulkRemovableTags by remember { mutableStateOf<List<TagEntity>?>(null) }
    val coroutineScope = rememberCoroutineScope()
    SelectionBackHandler(
        isSelectionModeActive = isSelectionModeActive,
        onClearSelection = { taggerViewModel.clearSelection() }
    )
    BackHandler(enabled = openedFromGrid && !isGridView) {
        openedFromGrid = false
        taggerViewModel.setGridView(true)
    }
    val toolbarScrollBehavior = rememberSelectionToolbarScrollBehavior()
    val errorMessage by taggerViewModel.errorMessage.collectAsState()
    val snackbarHostState = rememberErrorSnackbarState(errorMessage) {
        taggerViewModel.clearErrorMessage()
    }

    /* ---------- local UI state ---------- */
    var showAddTagDialog      by remember { mutableStateOf(false) }
    var showRemoveTagDialog   by remember { mutableStateOf(false) }
    var showFilterDialog      by remember { mutableStateOf(false) }
    var showAppDialog         by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    var selectedFileParentUri by remember { mutableStateOf<String?>(null) }
    var selectedFileName      by remember { mutableStateOf<String?>(null) }
    var selectedMimeType      by remember { mutableStateOf<String?>(null) }

    /* ---------- scaffold ---------- */
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            AppBarWithOptionalBackButton(
                title = if (isSelectionModeActive) {
                    stringResource(R.string.bulk_selected_count, selectedFiles.size)
                } else {
                    stringResource(R.string.tagger_label)
                },
                onBackClick = { navController.popBackStack() },
                actions = {
                    if (isSelectionModeActive) {
                        IconButton(onClick = { taggerViewModel.clearSelection() }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.deselect_all)
                            )
                        }
                        return@AppBarWithOptionalBackButton
                    }
                    IconButton(onClick = {
                        openedFromGrid = false
                        taggerViewModel.setGridView(!isGridView)
                    }) {
                        Icon(
                            imageVector = if (isGridView) Icons.Default.Image else Icons.Default.Apps,
                            contentDescription = if (isGridView) {
                                stringResource(R.string.tagger_single_view)
                            } else {
                                stringResource(R.string.switch_to_grid_view)
                            }
                        )
                    }
                    // Add delete button to app bar (one-file view only; the grid deletes a selection)
                    if (!isGridView) IconButton(
                        onClick = {
                            if (currentFile != null) {
                                showDeleteConfirmation = true
                            }
                        },
                        enabled = currentFile != null
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.delete_file)
                        )
                    }

                    IconButton(onClick = { showFilterDialog = true }) {
                        Icon(
                            imageVector = Icons.Filled.Menu,
                            contentDescription = stringResource(R.string.filter)
                        )
                    }
                }
            )
        },
        floatingActionButtonPosition = FabPosition.Center,
        floatingActionButton = {
            SelectionToolbar(
                visible = isGridView && isSelectionModeActive,
                scrollBehavior = toolbarScrollBehavior,
                playSelected = SelectionToolbarAction(stringResource(R.string.play_selected), Icons.Default.PlayArrow) {
                    navController.navigateToSlideshow(selectedFiles.toMediaUris())
                },
                actions = listOf(
                    SelectionToolbarAction(stringResource(R.string.add_tag), Icons.AutoMirrored.Filled.Label) { showBulkAddTagDialog = true },
                    SelectionToolbarAction(stringResource(R.string.remove_tag), Icons.AutoMirrored.Filled.LabelOff) {
                        coroutineScope.launch { bulkRemovableTags = taggerViewModel.tagsOfSelectedFiles() }
                    },
                    SelectionToolbarAction(stringResource(R.string.delete), Icons.Default.Delete) { showBulkDeleteConfirmation = true },
                ),
                overflowActions = listOf(
                    SelectionToolbarAction(stringResource(R.string.select_all), Icons.Default.SelectAll) {
                        taggerViewModel.selectAllFiles(files)
                    },
                ),
            )
        }
    ) { innerPadding ->
        if (isGridView) {
            TaggerGrid(
                files = files,
                selectedFiles = selectedFiles,
                isSelectionModeActive = isSelectionModeActive,
                onOpenFile = { file ->
                    taggerViewModel.openFile(file.fileId)
                    openedFromGrid = true
                    taggerViewModel.setGridView(false)
                },
                onToggleFileSelection = taggerViewModel::toggleFileSelection,
                onRangeSelectionStart = taggerViewModel::startRangeSelection,
                onRangeSelectionChange = taggerViewModel::updateRangeSelection,
                onRangeSelectionEnd = taggerViewModel::endRangeSelection,
                modifier = Modifier
                    .padding(innerPadding)
                    .nestedScroll(toolbarScrollBehavior)
            )
            return@Scaffold
        }

        /* ---------- main layout ---------- */
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)          // space for top app-bar
        ) {
            /* ----- tags and picture column ----- */
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 56.dp)        // space for buttons (approx height)
            ) {
                /* ----- existing tags at the very top ----- */
                currentFile?.let { fileWithTags ->
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        fileWithTags.tags.forEach { tag ->
                            ClickableChip(
                                text = tag.tagName,
                                onClick = { /* tap-on-tag action (optional) */ },
                                onLongClick = { showRemoveTagDialog = true }
                            )
                        }

                        // Add tag chip next to existing tags
                        AddTagChip(
                            onClick = { showAddTagDialog = true }
                        )
                    }
                }

                /* ----- file preview area ----- */
                Box(
                    modifier = Modifier
                        .weight(1f)                 // take remaining height
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    currentFile?.let { fileWithTags ->
                        // Try to display HD image first, fallback to thumbnail
                        val originalFile = File(fileWithTags.file.uri)

                        // Updated to use fileId-based WebP thumbnails
                        val thumbnailFile = File(
                            context.filesDir,
                            "${AppConstants.THUMBNAIL_DIRECTORY}/${fileWithTags.file.fileId}-thumbnail.webp"
                        )

                        // Use original image if it exists and is an image, otherwise use thumbnail
                        val imageSource = if (originalFile.exists() &&
                            FilePathUtils.getMimeType(originalFile).startsWith("image")) {
                            originalFile.absolutePath
                        } else if (thumbnailFile.exists()) {
                            thumbnailFile.absolutePath
                        } else {
                            null
                        }

                        if (imageSource != null) {
                            AsyncImage(
                                model = imageSource,
                                contentDescription = stringResource(R.string.thumbnail_of, fileWithTags.file.name),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(
                                        // the viewer opens out of (and closes into) the full image;
                                        // the square thumbnail fallback keeps the fade instead
                                        if (imageSource == originalFile.absolutePath) {
                                            Modifier.viewerThumbnail(fileWithTags.file.fileId, ViewerThumbnailScale.FitMedia)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .clickable {
                                        val mimeType = FilePathUtils.getMimeType(File(fileWithTags.file.uri))
                                        val lastOpenedApp = FileOpenUtils.getLastOpenedApp(context, mimeType)
                                        if (isViewableInViewer(mimeType)) {
                                            // the Tagger shows one file at a time, so the viewer opens on it alone
                                            openInViewer(listOf(fileWithTags.file), fileWithTags.file)
                                        } else if (!lastOpenedApp.isNullOrEmpty()) {
                                            FileOpenUtils.openFileWithApp(
                                                context,
                                                fileWithTags.file.uri,
                                                lastOpenedApp,
                                                mimeType
                                            )
                                        } else {
                                            selectedFileParentUri = fileWithTags.file.parentUri
                                            selectedFileName      = fileWithTags.file.name
                                            selectedMimeType      = mimeType
                                            showAppDialog         = true
                                        }
                                    },
                                contentScale = ContentScale.Fit
                            )
                            if (fileWithTags.file.mimeType.startsWith("video")) {
                                VideoIndicatorBadge()
                            }
                        } else {
                            Text(
                                text = stringResource(R.string.no_thumbnail_available),
                                modifier = Modifier.padding(16.dp),
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center
                            )
                        }
                    } ?: run {
                        Text(
                            text = stringResource(R.string.no_file_selected),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            /* ----- FAB (quick add-tag access) + prev / random / next buttons, stacked at bottom ----- */
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                // Quick access to the same add-tag flow as the chip at the top of the screen.
                if (currentFile != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 16.dp, bottom = 8.dp)
                    ) {
                        FloatingActionButton(
                            onClick = { showAddTagDialog = true },
                            modifier = Modifier.align(Alignment.CenterEnd)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = stringResource(R.string.add_tag)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 40.dp)        // space for bottom navigation bar
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Button(onClick = taggerViewModel::previousFile) {
                        Text(stringResource(R.string.previous))
                    }
                    Button(onClick = taggerViewModel::randomFile) {
                        Text(stringResource(R.string.random))
                    }
                    Button(onClick = taggerViewModel::nextFile) {
                        Text(stringResource(R.string.next))
                    }
                }
            }
        }
    }

    // Dialogs
    if (showAddTagDialog) {
        AddTagDialog(
            onDismiss = { showAddTagDialog = false },
            excludeTagNames = currentFile?.tags?.map { it.tagName }?.toSet().orEmpty(),
            onConfirm = { tags ->
                taggerViewModel.addTagsToCurrentFile(tags)
                showAddTagDialog = false
            }
        )
    }

    if (showRemoveTagDialog) {
        currentFile?.let { file ->
            RemoveTagDialog(
                tags = file.tags,
                onDismiss = { showRemoveTagDialog = false },
                onConfirm = { tag, _ ->
                    taggerViewModel.removeTagFromCurrentFile(tag)
                    showRemoveTagDialog = false
                }
            )
        }
    }

    if (showBulkAddTagDialog) {
        AddTagDialog(
            onDismiss = { showBulkAddTagDialog = false },
            onConfirm = { tags ->
                taggerViewModel.addTagToSelectedFiles(tags)
                showBulkAddTagDialog = false
            }
        )
    }

    bulkRemovableTags?.let { tags ->
        RemoveTagDialog(
            tags = tags,
            onDismiss = { bulkRemovableTags = null },
            onConfirm = { tag, deleteEntirely ->
                if (deleteEntirely) {
                    taggerViewModel.deleteTagEntirely(tag)
                    taggerViewModel.clearSelection()
                } else {
                    taggerViewModel.removeTagFromSelectedFiles(tag)
                }
                bulkRemovableTags = null
            }
        )
    }

    if (showBulkDeleteConfirmation) {
        ConfirmationDialog(
            title = stringResource(R.string.delete),
            message = stringResource(R.string.are_you_sure_delete),
            onConfirm = {
                taggerViewModel.deleteSelectedFiles()
                showBulkDeleteConfirmation = false
            },
            onDismiss = { showBulkDeleteConfirmation = false }
        )
    }

    // Delete confirmation dialog
    if (showDeleteConfirmation) {
        ConfirmationDialog(
            title = stringResource(R.string.delete_file_title),
            message = stringResource(R.string.delete_file_confirm),
            onConfirm = {
                taggerViewModel.deleteCurrentFile()
                showDeleteConfirmation = false
            },
            onDismiss = {
                showDeleteConfirmation = false
            }
        )
    }

    // Filter Dialog
    if (showFilterDialog) {
        FilterDialog(
            initialPhotoFilter = showPhotosFilter,
            initialVideoFilter = showVideosFilter,
            initialUntaggedOnlyFilter = onlyUntaggedFilter,
            allTags = allTags,
            initialFilterTagNames = filterTagNames,
            onDismiss = { showFilterDialog = false },
            onApply = { showPhotos, showVideos, untaggedOnly, tagNames ->
                taggerViewModel.updateFilters(showPhotos, showVideos, untaggedOnly, tagNames)
                showFilterDialog = false
            }
        )
    }
}
