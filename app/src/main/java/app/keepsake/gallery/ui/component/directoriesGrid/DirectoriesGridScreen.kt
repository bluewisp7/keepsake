package app.keepsake.gallery.ui.component.directoriesGrid

import app.keepsake.gallery.ui.component.common.BottomNavSnackbarHost
import app.keepsake.gallery.ui.component.common.FOLDER_GRID_COLUMNS
import app.keepsake.gallery.ui.component.common.FolderEntry
import app.keepsake.gallery.ui.component.common.rememberFolderDragToSelectModifier
import app.keepsake.gallery.ui.component.viewer.isViewableInViewer
import app.keepsake.gallery.ui.navigation.rememberViewerLauncher
import app.keepsake.gallery.ui.component.viewer.photosThenVideos
import app.keepsake.gallery.utils.AppConstants
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
@Composable
fun DirectoriesGridScreen(
    directoriesGridViewModel: DirectoriesGridViewModel = hiltViewModel(),
    navController: NavController,
) {
    val openInViewer = rememberViewerLauncher()
    val context = LocalContext.current

    val directoryList by directoriesGridViewModel.directoryList.collectAsState()
    val entries by directoriesGridViewModel.entries.collectAsState()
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
            // one lazy list for the whole tree: only the rows on screen are composed
            val listState = rememberLazyListState()
            val selectedFileSet = remember(selectedFiles) { selectedFiles.toHashSet() }
            val rows = entries.orEmpty()
            val dragToSelectModifier = rememberFolderDragToSelectModifier(
                state = listState,
                entries = rows,
                filesPerRow = FOLDER_GRID_COLUMNS,
                onRangeSelectionStart = directoriesGridViewModel::startRangeSelection,
                onRangeSelectionChange = directoriesGridViewModel::updateRangeSelection,
                onRangeSelectionEnd = directoriesGridViewModel::endRangeSelection,
            )
            fun handleFileClick(file: FileEntity) {
                if (isSelectionModeActive) {
                    directoriesGridViewModel.toggleFileSelection(file, !selectedFiles.contains(file))
                    return
                }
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
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .then(dragToSelectModifier),
                contentPadding = PaddingValues(bottom = AppConstants.BOTTOM_NAV_CONTENT_PADDING)
            ) {
                items(rows, key = { it.key }, contentType = { it::class }) { entry ->
                    when (entry) {
                        is FolderEntry.Folder -> FolderGridHeader(
                            directory = entry.directory,
                            level = entry.level,
                            isExpanded = entry.isExpanded,
                            isSelected = entry.directory in selectedDirectories,
                            isSelectionModeActive = isSelectionModeActive,
                            onClick = { directoriesGridViewModel.toggleDirectoryExpanded(entry.directory.uri) },
                            onLongClick = {
                                directoriesGridViewModel.toggleDirectorySelection(
                                    entry.directory, entry.directory !in selectedDirectories
                                )
                            },
                            onCheckedChange = { directoriesGridViewModel.toggleDirectorySelection(entry.directory, it) },
                        )
                        is FolderEntry.FilesHeader -> FolderGridFilesTitle()
                        is FolderEntry.FileRow -> FolderGridFileRow(
                            row = entry,
                            selectedFiles = selectedFileSet,
                            isSelectionModeActive = isSelectionModeActive,
                            onFileClick = ::handleFileClick,
                            onFileCheckChange = directoriesGridViewModel::toggleFileSelection,
                        )
                        is FolderEntry.NoFiles -> FolderGridNoFiles()
                        // rows of the folder tree screen only
                        is FolderEntry.SectionHeader, is FolderEntry.FileLine -> Unit
                    }
                }
                if (entries?.isEmpty() == true) {
                    item {
                        Text(
                            text = stringResource(R.string.no_directories_found),
                            modifier = Modifier.padding(16.dp)
                        )
                    }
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
