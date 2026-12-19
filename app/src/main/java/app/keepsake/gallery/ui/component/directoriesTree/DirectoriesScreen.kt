package app.keepsake.gallery.ui.component.directoriesTree

import app.keepsake.gallery.ui.component.common.BottomNavSnackbarHost
import app.keepsake.gallery.ui.component.common.DragSelectTargets
import app.keepsake.gallery.ui.component.common.rememberScrollDragToSelectModifier
import app.keepsake.gallery.ui.component.common.EmptyState
import androidx.compose.material.icons.outlined.FolderOff
import app.keepsake.gallery.ui.component.viewer.isViewableInViewer
import app.keepsake.gallery.ui.navigation.rememberViewerLauncher
import app.keepsake.gallery.ui.component.viewer.photosThenVideos
import app.keepsake.gallery.utils.AppConstants
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FabPosition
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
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
import app.keepsake.gallery.ui.component.common.rememberSelectionToolbarScrollBehavior
import app.keepsake.gallery.ui.component.directoriesGrid.DirectorySelectionActions
import app.keepsake.gallery.ui.component.directoriesGrid.DirectorySelectionToolbar
import app.keepsake.gallery.ui.component.common.rememberErrorSnackbarState
import app.keepsake.gallery.ui.navigation.handlers.SelectionBackHandler
import app.keepsake.gallery.ui.navigation.navigateToSlideshow
import app.keepsake.gallery.ui.navigation.toMediaUris
import app.keepsake.gallery.utils.FileOpenUtils
import app.keepsake.gallery.utils.FilePathUtils
import java.io.File

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
private const val logTag = "DirectoriesScreen"

@Composable
fun DirectoriesScreen(
    directoriesTreeViewModel: DirectoriesTreeViewModel = hiltViewModel(),
    navController: NavController,
) {
    val openInViewer = rememberViewerLauncher()
    val directoryList by directoriesTreeViewModel.directoryList.collectAsState()
    val selectedFiles by directoriesTreeViewModel.selectedFiles.collectAsState()
    val selectedDirectories by directoriesTreeViewModel.selectedDirectories.collectAsState()
    val isLoading by directoriesTreeViewModel.isLoading.collectAsState()
    val context = LocalContext.current

    // UI states
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    var showDirectoryChooser by remember { mutableStateOf(false) }
    var showAddTagDialog by remember { mutableStateOf(false) }
    var showAddTagDialogForSingleFile by remember { mutableStateOf(false) }
    var fileForSingleTagAdd by remember { mutableStateOf<FileEntity?>(null) }

    var fileToRename by remember { mutableStateOf<FileEntity?>(null) }
    var directoryToRename by remember { mutableStateOf<DirectoryEntity?>(null) }
    val renameError by remember { mutableStateOf("") }

    val isSelectionModeActive = selectedFiles.isNotEmpty() || selectedDirectories.isNotEmpty()

    // Handle back button press when in selection mode
    SelectionBackHandler(
        isSelectionModeActive = isSelectionModeActive,
        onClearSelection = {
            directoriesTreeViewModel.clearSelection()
        }
    )

    // Surface delete/move/rename/tag failures instead of only logging them
    val errorMessage by directoriesTreeViewModel.errorMessage.collectAsState()
    val snackbarHostState = rememberErrorSnackbarState(errorMessage) {
        directoriesTreeViewModel.clearErrorMessage()
    }

    val toolbarScrollBehavior = rememberSelectionToolbarScrollBehavior()

    Scaffold(
        snackbarHost = { BottomNavSnackbarHost(snackbarHostState) },
        topBar = {
            AppBarWithOptionalBackButton(
                title = if (isSelectionModeActive) stringResource(R.string.bulk_selected_count, selectedFiles.size + selectedDirectories.size) else stringResource(R.string.directories),
                onBackClick = {
                    if (isSelectionModeActive) {
                        directoriesTreeViewModel.clearSelection()
                    } else {
                        navController.popBackStack()
                    }
                },
                actions = {
                    if (isSelectionModeActive) {
                        DirectorySelectionActions(onClearSelection = { directoriesTreeViewModel.clearSelection() })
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .nestedScroll(toolbarScrollBehavior)
        ) {
            val scrollState = rememberScrollState()
            val dragSelectTargets = remember { DragSelectTargets() }
            val dragToSelectModifier = rememberScrollDragToSelectModifier(
                scrollState = scrollState,
                targets = dragSelectTargets,
                onRangeSelectionStart = directoriesTreeViewModel::startRangeSelection,
                onRangeSelectionChange = directoriesTreeViewModel::updateRangeSelection,
                onRangeSelectionEnd = directoriesTreeViewModel::endRangeSelection,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(dragToSelectModifier)
                    .verticalScroll(scrollState)
                    .padding(bottom = AppConstants.BOTTOM_NAV_CONTENT_PADDING)
            ) {
                // Build directory tree - now handles nullable return
                // files are loaded per open folder by the ViewModel, so the tree is built from directories only
                val directoryTree = remember(directoryList) {
                    FilePathUtils.buildDirectoryTree(emptyList(), directoryList)
                }

                 // Only show directory tree if valid, otherwise show error message
                if (directoryTree != null) {
                    DirectoryTreeView(
                        node = directoryTree,
                        directoriesTreeViewModel = directoriesTreeViewModel,
                        selectedItems = selectedFiles,
                        selectedDirectories = selectedDirectories,
                        onFileClick = { file ->
                            val mimeType = FilePathUtils.getMimeType(File(file.uri))
                            if (isViewableInViewer(mimeType)) {
                                val folderFiles = directoriesTreeViewModel
                                    .getFilesWithTagsForDirectory(file.parentUri)
                                    .map { it.file }
                                openInViewer(photosThenVideos(folderFiles), file)
                            } else {
                                FileOpenUtils.openExternally(context, file.uri, mimeType)
                            }
                        },
                        dragSelectTargets = dragSelectTargets,
                        onDirectoryLongClick = { directory ->
                            directoriesTreeViewModel.toggleDirectorySelection(
                                directory,
                                !selectedDirectories.contains(directory)
                            )
                        },
                        onSelectChange = { file, isSelected ->
                            directoriesTreeViewModel.toggleFileSelection(file, isSelected)
                        },
                        isSelectionModeActive = isSelectionModeActive,
                        onAddTagToFile = { file ->
                            fileForSingleTagAdd = file
                            showAddTagDialogForSingleFile = true
                        }
                    )
                } else {
                    // no folder rows yet (nothing scanned, or an empty scan folder)
                    EmptyState(
                        icon = Icons.Outlined.FolderOff,
                        title = stringResource(R.string.folders_empty_title),
                        body = stringResource(R.string.folders_empty_body),
                        // inside a vertical scroll, so fillMaxSize cannot centre it; push it down instead
                        modifier = Modifier.padding(top = 120.dp)
                    )
                }
            }

            // Display the loading screen when isLoading is true
            if (isLoading) {
                LoadingDialog()
            }
        }

        if (showRenameDialog) {
            // Handle renaming multiple files
            if (selectedFiles.size > 1 && fileToRename != null) {
                RenameFileDialog(
                    oldFileName = stringResource(R.string.multiple_files),
                    onDismiss = { showRenameDialog = false },
                    onRenameConfirm = { baseNewName ->
                        directoriesTreeViewModel.renameFilesWithChecks(baseNewName)
                        directoriesTreeViewModel.clearSelection()
                        showRenameDialog = false
                    },
                    textFieldString = ""
                )
            }
            // Handle renaming a single file
            else if (selectedFiles.size == 1 && fileToRename != null) {
                val selectedFileToRename = selectedFiles.first()
                val fileExtension = selectedFileToRename.name.substringAfterLast('.', "")
                RenameFileDialog(
                    oldFileName = selectedFileToRename.name,
                    onDismiss = { showRenameDialog = false },
                    onRenameConfirm = { newName ->
                        directoriesTreeViewModel.renameFilesWithChecks(newName)
                        directoriesTreeViewModel.clearSelection()
                        showRenameDialog = false
                    },
                    textFieldString = ".$fileExtension"
                )
            }
            // Handle renaming a single directory
            else if (selectedDirectories.size == 1) {
                val selectedDirectoryToRename = selectedDirectories.first()
                RenameFileDialog(
                    oldFileName = selectedDirectoryToRename.name,
                    onDismiss = { showRenameDialog = false },
                    onRenameConfirm = { newName ->
                        directoriesTreeViewModel.renameDirectoryWithChecks(
                            selectedDirectoryToRename,
                            newName
                        )
                        directoriesTreeViewModel.clearSelection()
                        showRenameDialog = false
                    },
                    textFieldString = ""
                )
            }

            if (renameError.isNotEmpty()) {
                Text(text = renameError, color = MaterialTheme.colorScheme.error)
            }
        }

        if (showDeleteConfirmation) {
            // Confirmation dialog for deletion
            ConfirmationDialog(
                title = stringResource(R.string.delete),
                message = stringResource(R.string.are_you_sure_delete),
                onConfirm = {
                    if (selectedFiles.isNotEmpty()) {
                        directoriesTreeViewModel.deleteSelectedFiles()
                    } else if (selectedDirectories.isNotEmpty()) {
                        directoriesTreeViewModel.deleteSelectedDirectories()
                    }
                    showDeleteConfirmation = false
                },
                onDismiss = { showDeleteConfirmation = false }
            )
        }

        if (showDirectoryChooser) {
            // Show directory chooser dialog for moving files/directories
            DirectoryChooserDialog(
                directories = directoryList,
                onDismissRequest = { showDirectoryChooser = false },
                onDirectorySelect = { selectedDirectory ->
                    if (selectedFiles.isNotEmpty()) {
                        directoriesTreeViewModel.moveSelectedFiles(selectedDirectory.uri)
                    } else if (selectedDirectories.isNotEmpty()) {
                        directoriesTreeViewModel.moveSelectedDirectories(selectedDirectory.uri)
                    }
                    showDirectoryChooser = false
                }
            )
        }
        MoveConflictDialogHost(directoriesTreeViewModel)

        if (showAddTagDialog) {
            AddTagDialog(
                onDismiss = { showAddTagDialog = false },
                // a folder selection tags whatever the folders hold, so there is no fixed file set to show
                targetFileIds = if (selectedDirectories.isNotEmpty()) emptySet()
                else selectedFiles.mapTo(HashSet()) { it.fileId },
                onConfirm = { tagNames ->
                    if (selectedDirectories.isNotEmpty()) {
                        directoriesTreeViewModel.addTagToSelectedDirectories(tagNames)
                    } else {
                        directoriesTreeViewModel.addTagToSelectedFiles(tagNames)
                    }
                    showAddTagDialog = false
                }
            )
        }

        if (showAddTagDialogForSingleFile) {
            AddTagDialog(
                onDismiss = {
                    showAddTagDialogForSingleFile = false
                    fileForSingleTagAdd = null
                },
                targetFileIds = setOfNotNull(fileForSingleTagAdd?.fileId),
                onConfirm = { tagNames ->
                    fileForSingleTagAdd?.let { file ->
                        directoriesTreeViewModel.addTagToSingleFile(file, tagNames)
                    }
                    showAddTagDialogForSingleFile = false
                    fileForSingleTagAdd = null
                }
            )
        }
    }
}
