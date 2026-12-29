package app.keepsake.gallery.ui.component.folders

import app.keepsake.gallery.ui.component.common.BottomNavSnackbarHost
import app.keepsake.gallery.ui.component.common.LockEncryptedButton
import app.keepsake.gallery.ui.component.common.MoveBackToLibraryDialog
import app.keepsake.gallery.ui.component.common.OnEncryptedFoldersLocked
import app.keepsake.gallery.ui.component.common.openOutsideViewer
import app.keepsake.gallery.ui.component.common.rememberFolderDragToSelectModifier
import app.keepsake.gallery.ui.component.common.EmptyState
import app.keepsake.gallery.ui.component.common.FOLDER_GRID_COLUMNS
import app.keepsake.gallery.ui.component.viewer.isViewableInViewer
import app.keepsake.gallery.ui.icons.KeepsakeIcons
import app.keepsake.gallery.ui.navigation.rememberViewerLauncher
import app.keepsake.gallery.ui.component.viewer.photosThenVideos
import app.keepsake.gallery.utils.AppConstants
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.ui.component.common.AppBarWithOptionalBackButton
import app.keepsake.gallery.ui.component.common.dialogs.AddTagDialog
import app.keepsake.gallery.ui.component.common.dialogs.DeleteConfirmationDialog
import app.keepsake.gallery.ui.component.common.dialogs.DirectoryChooserDialog
import app.keepsake.gallery.ui.component.common.dialogs.MoveConflictDialogHost
import app.keepsake.gallery.ui.component.common.dialogs.LoadingDialog
import app.keepsake.gallery.ui.component.common.dialogs.RenameFileDialog
import app.keepsake.gallery.ui.component.common.rememberSelectionToolbarScrollBehavior
import app.keepsake.gallery.ui.component.common.rememberErrorSnackbarState
import app.keepsake.gallery.ui.navigation.handlers.SelectionBackHandler
import app.keepsake.gallery.ui.navigation.navigateToEncrypt
import app.keepsake.gallery.ui.navigation.navigateToSlideshow
import app.keepsake.gallery.ui.navigation.toMediaUris
import app.keepsake.gallery.utils.actualMimeType
import app.keepsake.gallery.utils.isEncrypted
import app.keepsake.gallery.utils.plainFiles

/**
 * Project: Keepsake
 * File: FoldersScreen
 *
 * The folders of the library, each opening in place to its subfolders and files. The top bar switches
 * the files between grid and list; open folders, selection and place stay (KeepPlaceOnViewSwitch).
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun FoldersScreen(
    foldersViewModel: FoldersViewModel = hiltViewModel(),
    navController: NavController,
) {
    val openInViewer = rememberViewerLauncher()
    val directoryList by foldersViewModel.directoryList.collectAsState()
    val rows by foldersViewModel.rows.collectAsState()
    val isGridView by foldersViewModel.isGridView.collectAsState()
    val selectedFiles by foldersViewModel.selectedFiles.collectAsState()
    val selectedDirectories by foldersViewModel.selectedDirectories.collectAsState()
    val isLoading by foldersViewModel.isLoading.collectAsState()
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

    val encryptedCount = remember(selectedFiles) { selectedFiles.count { it.isEncrypted } }
    var showMoveBackDialog by remember { mutableStateOf(false) }
    OnEncryptedFoldersLocked {
        showAddTagDialog = false
        showAddTagDialogForSingleFile = false
        fileForSingleTagAdd = null
        showDeleteConfirmation = false
        showMoveBackDialog = false
    }

    // Handle back button press when in selection mode
    SelectionBackHandler(
        isSelectionModeActive = isSelectionModeActive,
        onClearSelection = {
            foldersViewModel.clearSelection()
        }
    )

    // Surface delete/move/rename/tag failures instead of only logging them
    val errorMessage by foldersViewModel.errorMessage.collectAsState()
    val snackbarHostState = rememberErrorSnackbarState(errorMessage) {
        foldersViewModel.clearErrorMessage()
    }

    val toolbarScrollBehavior = rememberSelectionToolbarScrollBehavior()

    Scaffold(
        snackbarHost = { BottomNavSnackbarHost(snackbarHostState) },
        topBar = {
            AppBarWithOptionalBackButton(
                title = if (isSelectionModeActive) stringResource(R.string.bulk_selected_count, selectedFiles.size + selectedDirectories.size) else stringResource(R.string.folders),
                onBackClick = {
                    if (isSelectionModeActive) {
                        foldersViewModel.clearSelection()
                    } else {
                        navController.popBackStack()
                    }
                },
                actions = {
                    LockEncryptedButton()
                    FolderSelectionActions(
                        isGridView = isGridView,
                        onToggleGridView = { isGridView?.let { foldersViewModel.setGridView(!it) } },
                        isSelectionModeActive = isSelectionModeActive,
                        onClearSelection = { foldersViewModel.clearSelection() },
                    )
                }
            )
        },
        floatingActionButtonPosition = FabPosition.Center,
        floatingActionButton = {
            FolderSelectionToolbar(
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
                onAddTagClick = { showAddTagDialog = true },
                onEncryptClick = {
                    navController.navigateToEncrypt(selectedFiles.plainFiles(), selectedDirectories)
                    foldersViewModel.clearSelection()
                },
                onMoveBackClick = { showMoveBackDialog = true }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .nestedScroll(toolbarScrollBehavior)
        ) {
            val entries = rows?.entries
            if (entries?.isEmpty() == true) {
                // no folder rows yet (nothing scanned, or an empty scan folder)
                EmptyState(
                    icon = KeepsakeIcons.Folder,
                    title = stringResource(R.string.folders_empty_title),
                    body = stringResource(R.string.folders_empty_body),
                    bottomPadding = AppConstants.BOTTOM_NAV_CONTENT_PADDING,
                )
            } else {
                val listState = rememberLazyListState()
                KeepPlaceOnViewSwitch(rows, listState, selection = selectedFiles to selectedDirectories)
                val selectedFileSet = remember(selectedFiles) { selectedFiles.toHashSet() }
                val dragToSelectModifier = rememberFolderDragToSelectModifier(
                    state = listState,
                    entries = entries.orEmpty(),
                    filesPerRow = if (rows?.isGrid == true) FOLDER_GRID_COLUMNS else 1,
                    selectedDirectoryUris = remember(selectedDirectories) {
                        selectedDirectories.mapTo(HashSet()) { it.uri }
                    },
                    onRangeSelectionStart = foldersViewModel::startRangeSelection,
                    onRangeSelectionChange = foldersViewModel::updateRangeSelection,
                    onRangeSelectionEnd = foldersViewModel::endRangeSelection,
                )
                FolderListView(
                    entries = entries.orEmpty(),
                    listState = listState,
                    selectedFiles = selectedFileSet,
                    selectedDirectories = selectedDirectories,
                    isSelectionModeActive = isSelectionModeActive,
                    onFolderClick = { foldersViewModel.toggleDirectoryExpanded(it.uri) },
                    onFolderSelectedChange = foldersViewModel::toggleDirectorySelection,
                    onSectionClick = foldersViewModel::toggleSectionFolded,
                    onFileClick = { file ->
                        if (isViewableInViewer(file.actualMimeType)) {
                            val folderFiles = foldersViewModel
                                .getFilesWithTagsForDirectory(file.parentUri)
                                .map { it.file }
                            openInViewer(photosThenVideos(folderFiles), file)
                        } else {
                            openOutsideViewer(context, file)
                        }
                    },
                    onFilesSelectedChange = foldersViewModel::setFilesSelected,
                    onAddTagToFile = { file ->
                        fileForSingleTagAdd = file
                        showAddTagDialogForSingleFile = true
                    },
                    modifier = Modifier.fillMaxSize().then(dragToSelectModifier)
                )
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
                        foldersViewModel.renameFilesWithChecks(baseNewName)
                        foldersViewModel.clearSelection()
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
                        foldersViewModel.renameFilesWithChecks(newName)
                        foldersViewModel.clearSelection()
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
                        foldersViewModel.renameDirectoryWithChecks(
                            selectedDirectoryToRename,
                            newName
                        )
                        foldersViewModel.clearSelection()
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
            DeleteConfirmationDialog(
                fileCount = selectedFiles.size,
                folderCount = selectedDirectories.size,
                encryptedCount = encryptedCount,
                onConfirm = {
                    foldersViewModel.deleteSelection()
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
                    foldersViewModel.moveSelection(selectedDirectory.uri)
                    showDirectoryChooser = false
                }
            )
        }
        MoveConflictDialogHost(foldersViewModel)

        if (showMoveBackDialog) {
            MoveBackToLibraryDialog(
                fileCount = selectedFiles.size,
                onConfirm = foldersViewModel::moveSelectionBackToLibrary,
                onDismiss = { showMoveBackDialog = false }
            )
        }

        if (showAddTagDialog) {
            AddTagDialog(
                onDismiss = { showAddTagDialog = false },
                // a folder selection tags whatever the folders hold, so there is no fixed file set to show
                targetFileIds = if (selectedDirectories.isNotEmpty()) emptySet()
                else selectedFiles.mapTo(HashSet()) { it.fileId },
                onConfirm = { tagNames ->
                    foldersViewModel.addTagToSelection(tagNames)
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
                        foldersViewModel.addTagToSingleFile(file, tagNames)
                    }
                    showAddTagDialogForSingleFile = false
                    fileForSingleTagAdd = null
                }
            )
        }
    }
}
