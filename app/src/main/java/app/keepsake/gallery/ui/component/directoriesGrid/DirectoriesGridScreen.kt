package app.keepsake.gallery.ui.component.directoriesGrid

import app.keepsake.gallery.ui.component.common.BottomNavSnackbarHost
import app.keepsake.gallery.ui.component.common.DragSelectTargets
import app.keepsake.gallery.ui.component.common.rememberScrollDragToSelectModifier
import app.keepsake.gallery.ui.component.viewer.isViewableInViewer
import app.keepsake.gallery.ui.navigation.rememberViewerLauncher
import app.keepsake.gallery.ui.component.viewer.photosThenVideos
import app.keepsake.gallery.utils.AppConstants
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.ui.component.common.AppBarWithOptionalBackButton
import app.keepsake.gallery.ui.component.common.dialogs.AddTagDialog
import app.keepsake.gallery.ui.component.common.dialogs.ConfirmationDialog
import app.keepsake.gallery.ui.component.common.dialogs.DirectoryChooserDialog
import app.keepsake.gallery.ui.component.common.dialogs.MoveConflictDialogHost
import app.keepsake.gallery.ui.component.common.dialogs.LoadingDialog
import app.keepsake.gallery.ui.component.common.dialogs.RenameFileDialog
import app.keepsake.gallery.ui.component.common.rememberErrorSnackbarState
import app.keepsake.gallery.ui.component.common.rememberSelectionToolbarScrollBehavior
import app.keepsake.gallery.ui.navigation.handlers.SelectionBackHandler
import app.keepsake.gallery.ui.navigation.navigateToSlideshow
import app.keepsake.gallery.ui.navigation.toMediaUris
import app.keepsake.gallery.utils.FileOpenUtils
import app.keepsake.gallery.utils.FilePathUtils
import java.io.File

/**
 * A screen that shows directories in a tree structure with files displayed in a grid layout
 * when a directory is expanded.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DirectoriesGridScreen(
    directoriesGridViewModel: DirectoriesGridViewModel = hiltViewModel(),
    navController: NavController,
) {
    val openInViewer = rememberViewerLauncher()
    val context = LocalContext.current

    val directoryList by directoriesGridViewModel.directoryList.collectAsState()
    val selectedFiles by directoriesGridViewModel.selectedFiles.collectAsState()
    val selectedDirectories by directoriesGridViewModel.selectedDirectories.collectAsState()
    val isLoading by directoriesGridViewModel.isLoading.collectAsState()
    val isSelectionModeActive = selectedFiles.isNotEmpty() || selectedDirectories.isNotEmpty()

    // Handle back button press when in selection mode
    SelectionBackHandler(
        isSelectionModeActive = isSelectionModeActive,
        onClearSelection = {
            directoriesGridViewModel.clearSelection()
        }
    )

    // UI states
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    var showDirectoryChooser by remember { mutableStateOf(false) }
    var showAddTagDialog by remember { mutableStateOf(false) }
    var fileToRename by remember { mutableStateOf<FileEntity?>(null) }
    var directoryToRename by remember { mutableStateOf<DirectoryEntity?>(null) }

    // Surface delete/move/rename/tag failures instead of only logging them
    val errorMessage by directoriesGridViewModel.errorMessage.collectAsState()
    val snackbarHostState = rememberErrorSnackbarState(errorMessage) {
        directoriesGridViewModel.clearErrorMessage()
    }

    val toolbarScrollBehavior = rememberSelectionToolbarScrollBehavior()

    Scaffold(
        snackbarHost = { BottomNavSnackbarHost(snackbarHostState) },
        topBar = {
            AppBarWithOptionalBackButton(
                title = if (isSelectionModeActive) stringResource(R.string.bulk_selected_count, selectedFiles.size + selectedDirectories.size) else stringResource(R.string.directories_grid),
                onBackClick = {
                    if (isSelectionModeActive) {
                        directoriesGridViewModel.clearSelection()
                    } else {
                        navController.popBackStack()
                    }
                },
                actions = {
                    if (isSelectionModeActive) {
                        DirectorySelectionActions(onClearSelection = { directoriesGridViewModel.clearSelection() })
                    }
                }
            )
        },
        floatingActionButtonPosition = FabPosition.Center,
        floatingActionButton = {
            DirectorySelectionToolbar(
                isSelectionModeActive = isSelectionModeActive,
                scrollBehavior = toolbarScrollBehavior,
                selectedDirectories = selectedDirectories,
                selectedFiles = selectedFiles,
                onRenameClick = {
                    if (selectedDirectories.isNotEmpty()) {
                        directoryToRename = selectedDirectories.firstOrNull()
                        if (directoryToRename != null) {
                            showRenameDialog = true
                        }
                    } else {
                        fileToRename = selectedFiles.firstOrNull()
                        showRenameDialog = true
                    }
                },
                onDeleteClick = { showDeleteConfirmation = true },
                onMoveClick = { showDirectoryChooser = true },
                onSlideshowClick = {
                    navController.navigateToSlideshow(selectedFiles.toMediaUris())
                },
                onAddTagClick = { showAddTagDialog = true }
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .nestedScroll(toolbarScrollBehavior)
        ) {
            // Directory tree with grid view for expanded directories
            val scrollState = rememberScrollState()
            val dragSelectTargets = remember { DragSelectTargets() }
            val dragToSelectModifier = rememberScrollDragToSelectModifier(
                scrollState = scrollState,
                targets = dragSelectTargets,
                onRangeSelectionStart = directoriesGridViewModel::startRangeSelection,
                onRangeSelectionChange = directoriesGridViewModel::updateRangeSelection,
                onRangeSelectionEnd = directoriesGridViewModel::endRangeSelection,
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(dragToSelectModifier)
                    .verticalScroll(scrollState)
                    .padding(bottom = AppConstants.BOTTOM_NAV_CONTENT_PADDING)
            ) {
                // Find root dynamically: the directory whose parentUri is not any other directory's uri
                val directoryUris = directoryList.map { it.uri }.toSet()
                val rootDirectory = directoryList.find { it.parentUri == null || !directoryUris.contains(it.parentUri) }

                if (rootDirectory != null) {
                    DirectoryTreeItemWithGridContent(
                        directory = rootDirectory,
                        directoryList = directoryList,
                        expandedState = directoriesGridViewModel.expandedStateMap,
                        selectedDirectories = selectedDirectories,
                        selectedFiles = selectedFiles,
                        isSelectionModeActive = isSelectionModeActive,
                        onDirectoryClick = { dir, _ ->
                            directoriesGridViewModel.toggleDirectoryExpanded(dir.uri)
                        },
                        onDirectoryLongClick = { dir ->
                            directoriesGridViewModel.toggleDirectorySelection(dir, !selectedDirectories.contains(dir))
                        },
                        onFileClick = { file ->
                            if (isSelectionModeActive) {
                                directoriesGridViewModel.toggleFileSelection(file, !selectedFiles.contains(file))
                            } else {
                                val mimeType = FilePathUtils.getMimeType(File(file.uri))
                                if (isViewableInViewer(mimeType)) {
                                    val folderFiles = directoriesGridViewModel
                                        .getFilesWithTagsForDirectory(file.parentUri)
                                        .map { it.file }
                                    openInViewer(photosThenVideos(folderFiles), file)
                                } else {
                                    FileOpenUtils.openExternally(context, file.uri, mimeType)
                                }
                            }
                        },
                        dragSelectTargets = dragSelectTargets,
                        onFileCheckChange = { file, isChecked ->
                            directoriesGridViewModel.toggleFileSelection(file, isChecked)
                        },
                        onDirectoryCheckChange = { dir, isChecked ->
                            directoriesGridViewModel.toggleDirectorySelection(dir, isChecked)
                        },
                        level = 0,
                        viewModel = directoriesGridViewModel
                    )
                } else {
                    Text(
                        text = stringResource(R.string.no_directories_found),
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            if (isLoading) {
                LoadingDialog()
            }
        }
    }

    // Rename dialog logic
    if (showRenameDialog) {
        if (selectedFiles.size > 1 && fileToRename != null) {
            RenameFileDialog(
                oldFileName = stringResource(R.string.multiple_files),
                onDismiss = { showRenameDialog = false },
                onRenameConfirm = { baseNewName ->
                    directoriesGridViewModel.renameFilesWithChecks(baseNewName)
                    directoriesGridViewModel.clearSelection()
                    showRenameDialog = false
                },
                textFieldString = ""
            )
        } else if (selectedFiles.size == 1 && fileToRename != null) {
            val selectedFileToRename = selectedFiles.first()
            val fileExtension = selectedFileToRename.name.substringAfterLast('.', "")
            RenameFileDialog(
                oldFileName = selectedFileToRename.name,
                onDismiss = { showRenameDialog = false },
                onRenameConfirm = { newName ->
                    directoriesGridViewModel.renameFilesWithChecks(newName)
                    directoriesGridViewModel.clearSelection()
                    showRenameDialog = false
                },
                textFieldString = ".$fileExtension"
            )
        } else if (selectedDirectories.size == 1) {
            val selectedDirectoryToRename = selectedDirectories.first()
            RenameFileDialog(
                oldFileName = selectedDirectoryToRename.name,
                onDismiss = { showRenameDialog = false },
                onRenameConfirm = { newName ->
                    directoriesGridViewModel.renameDirectoryWithChecks(selectedDirectoryToRename, newName)
                    directoriesGridViewModel.clearSelection()
                    showRenameDialog = false
                },
                textFieldString = ""
            )
        }
    }

    // Confirmation dialog for deletion
    if (showDeleteConfirmation) {
        ConfirmationDialog(
            title = stringResource(R.string.delete),
            message = stringResource(R.string.are_you_sure_delete),
            onConfirm = {
                if (selectedFiles.isNotEmpty()) {
                    directoriesGridViewModel.deleteSelectedFiles()
                } else if (selectedDirectories.isNotEmpty()) {
                    directoriesGridViewModel.deleteSelectedDirectories()
                }
                showDeleteConfirmation = false
            },
            onDismiss = { showDeleteConfirmation = false }
        )
    }

    // Directory chooser for moving
    if (showDirectoryChooser) {
        DirectoryChooserDialog(
            directories = directoryList,
            onDismissRequest = { showDirectoryChooser = false },
            onDirectorySelect = { selectedDir ->
                if (selectedFiles.isNotEmpty()) {
                    directoriesGridViewModel.moveSelectedFiles(selectedDir.uri)
                } else if (selectedDirectories.isNotEmpty()) {
                    directoriesGridViewModel.moveSelectedDirectories(selectedDir.uri)
                }
                showDirectoryChooser = false
            }
        )
    }
    MoveConflictDialogHost(directoriesGridViewModel)

    // Add Tag Dialog
    if (showAddTagDialog) {
        AddTagDialog(
            onDismiss = { showAddTagDialog = false },
            // a folder selection tags whatever the folders hold, so there is no fixed file set to show
            targetFileIds = if (selectedDirectories.isNotEmpty()) emptySet()
            else selectedFiles.mapTo(HashSet()) { it.fileId },
            onConfirm = { tagNames ->
                if (selectedDirectories.isNotEmpty()) {
                    directoriesGridViewModel.addTagToSelectedDirectories(tagNames)
                } else {
                    directoriesGridViewModel.addTagToSelectedFiles(tagNames)
                }
                showAddTagDialog = false
            }
        )
    }
}
