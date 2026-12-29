package app.keepsake.gallery.ui.component.fileList

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.platform.LocalContext
import app.keepsake.gallery.ui.component.common.BottomNavSnackbarHost
import app.keepsake.gallery.ui.component.common.LockEncryptedButton
import app.keepsake.gallery.ui.component.common.MoveBackToLibraryDialog
import app.keepsake.gallery.ui.component.common.OnEncryptedFoldersLocked
import app.keepsake.gallery.ui.icons.KeepsakeIcons
import app.keepsake.gallery.utils.FileOpenUtils
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.paging.compose.collectAsLazyPagingItems
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.ui.component.common.AppBarWithOptionalBackButton
import app.keepsake.gallery.ui.component.common.SelectionToolbar
import app.keepsake.gallery.ui.component.common.SelectionToolbarAction
import app.keepsake.gallery.ui.component.common.rememberSelectionToolbarScrollBehavior
import app.keepsake.gallery.ui.component.common.rememberErrorSnackbarState
import app.keepsake.gallery.ui.component.common.dialogs.AddTagDialog
import app.keepsake.gallery.ui.component.common.dialogs.DeleteConfirmationDialog
import app.keepsake.gallery.ui.component.common.dialogs.DirectoryChooserDialog
import app.keepsake.gallery.ui.component.common.dialogs.MoveConflictDialogHost
import app.keepsake.gallery.ui.navigation.Screen
import app.keepsake.gallery.ui.navigation.handlers.SelectionBackHandler
import app.keepsake.gallery.ui.navigation.navigateToEncrypt
import app.keepsake.gallery.ui.navigation.navigateToSlideshow
import app.keepsake.gallery.ui.navigation.rememberViewerLauncher
import app.keepsake.gallery.ui.component.viewer.FollowViewerScroll
import app.keepsake.gallery.ui.navigation.toMediaUris
import app.keepsake.gallery.ui.component.common.dialogs.RemoveTagDialog
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.utils.isEncrypted
import app.keepsake.gallery.utils.listId
import app.keepsake.gallery.utils.plainFiles
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

/**
 * Composable function to display the list of files with tag chips.
 */
@Composable
fun FileListScreen(
    fileListViewModel: FileListViewModel = hiltViewModel(),
    navController: NavController,
) {
    // Collect the paginated list of FileWithTags from the ViewModel
    val fileList = fileListViewModel.fileList.collectAsLazyPagingItems()
    val allFiles by fileListViewModel.allFiles.collectAsState()
    val openInViewer = rememberViewerLauncher()
    val selectedFiles by fileListViewModel.selectedFiles.collectAsState()
    val context = LocalContext.current
    var showAddTagDialog by remember { mutableStateOf(false) }
    var showAddTagDialogForSingleFile by remember { mutableStateOf(false) }
    var fileForSingleTagAdd by remember { mutableStateOf<FileEntity?>(null) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    // tags on the selected files, loaded when Remove tag is tapped; non-null shows the dialog
    var bulkRemovableTags by remember { mutableStateOf<List<TagEntity>?>(null) }
    val coroutineScope = rememberCoroutineScope()
    var showDirectoryChooser by remember { mutableStateOf(false) }
    val isSelectionModeActive by remember {
        derivedStateOf { selectedFiles.isNotEmpty() }
    }

    val encryptedCount = remember(selectedFiles) { selectedFiles.count { it.isEncrypted } }
    val hasEncrypted = encryptedCount > 0
    val allEncrypted = hasEncrypted && encryptedCount == selectedFiles.size
    var showMoveBackDialog by remember { mutableStateOf(false) }
    OnEncryptedFoldersLocked {
        showAddTagDialog = false
        showAddTagDialogForSingleFile = false
        fileForSingleTagAdd = null
        showDeleteConfirmation = false
        showMoveBackDialog = false
        bulkRemovableTags = null
    }

    // Handle back button press when in selection mode
    SelectionBackHandler(
        isSelectionModeActive = isSelectionModeActive,
        onClearSelection = {
            fileListViewModel.clearSelection()
        }
    )

    // View mode from DataStore (persists across navigation and app restarts)
    // null until the stored choice is read; nothing is listed before that
    val storedGridView by fileListViewModel.isGridView.collectAsState()
    val isGridView = storedGridView

    // Remember states for LazyColumn and LazyVerticalGrid with scroll restoration
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = fileListViewModel.scrollIndex,
        initialFirstVisibleItemScrollOffset = fileListViewModel.scrollOffset
    )
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = fileListViewModel.gridScrollIndex,
        initialFirstVisibleItemScrollOffset = fileListViewModel.gridScrollOffset
    )

    // Save scroll position when leaving or when list/grid changes
    LaunchedEffect(listState, gridState, isGridView) {
        if (isGridView == null) return@LaunchedEffect
        snapshotFlow {
            if (isGridView) {
                gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
            } else {
                listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
            }
        }.collect { (index, offset) ->
            if (isGridView) {
                fileListViewModel.gridScrollIndex = index
                fileListViewModel.gridScrollOffset = offset
            } else {
                fileListViewModel.scrollIndex = index
                fileListViewModel.scrollOffset = offset
            }
        }
    }

    // Scroll to tagged item after add-tag operation (keeps tagged item visible)
    val scrollToFileId by fileListViewModel.scrollToFileId.collectAsState()
    LaunchedEffect(scrollToFileId, fileList.itemCount, allFiles, isGridView) {
        if (isGridView == null) return@LaunchedEffect
        scrollToFileId?.let { fileId ->
            // the full list has the grid's order, so it finds the file even where paging hasn't loaded;
            // until it matches the grid (first query, or a change in flight) fall back to loaded rows
            val index = if (allFiles.size == fileList.itemCount) {
                allFiles.indexOfFirst { it.listId == fileId }
            } else {
                (0 until fileList.itemCount).firstOrNull { fileList.peek(it)?.file?.listId == fileId } ?: -1
            }
            if (index >= 0) {
                if (isGridView) {
                    // Grid: scroll to ~2 rows above so item appears in upper area (not cut off at top)
                    val scrollIndex = (index - 9).coerceAtLeast(0)
                    gridState.animateScrollToItem(scrollIndex)
                } else {
                    listState.animateScrollToItem(index)
                }
            }
            fileListViewModel.clearScrollToFileId()
        }
    }

    // while the viewer pages through the files, keep the one in view on screen behind it
    FollowViewerScroll(isGridView = isGridView == true, gridState = gridState, listState = listState) { fileId ->
        if (allFiles.size == fileList.itemCount) {
            allFiles.indexOfFirst { it.listId == fileId }
        } else {
            (0 until fileList.itemCount).firstOrNull { fileList.peek(it)?.file?.listId == fileId } ?: -1
        }
    }

    val directoryList by fileListViewModel.directoryList.collectAsState()

    LaunchedEffect(showDirectoryChooser) {
        if (showDirectoryChooser) {
            fileListViewModel.loadDirectories()
        }
    }

    // Surface delete/move/rename/tag failures instead of only logging them
    val errorMessage by fileListViewModel.errorMessage.collectAsState()
    val snackbarHostState = rememberErrorSnackbarState(errorMessage) {
        fileListViewModel.clearErrorMessage()
    }

    val toolbarScrollBehavior = rememberSelectionToolbarScrollBehavior()

    Scaffold(
        snackbarHost = { BottomNavSnackbarHost(snackbarHostState) },
        topBar = {
            AppBarWithOptionalBackButton(
                title = if (isSelectionModeActive) stringResource(R.string.bulk_selected_count, selectedFiles.size) else stringResource(R.string.newest),
                onBackClick = null,
                actions = {
                    LockEncryptedButton()
                    FileListToolbarActions(
                        onSortOrderSelected = { fileListViewModel.setSortOrder(it) },
                        isGridView = isGridView,
                        onToggleGridView = { isGridView?.let { fileListViewModel.setGridView(!it) } },
                        isSelectionModeActive = isSelectionModeActive,
                        onClearSelection = { fileListViewModel.clearSelection() },
                    )
                }
            )
        },
        floatingActionButtonPosition = FabPosition.Center,
        floatingActionButton = {
            SelectionToolbar(
                visible = isSelectionModeActive,
                scrollBehavior = toolbarScrollBehavior,
                // selects everything and plays it; back returns with all still selected
                playAll = SelectionToolbarAction(stringResource(R.string.play_all), KeepsakeIcons.Slideshow) {
                    fileListViewModel.selectAllFiles(allFiles)
                    // the list is every non-hidden file, which is exactly what the arg-less
                    // all-media slideshow plays, so no uri list goes through the route
                    navController.navigate(Screen.SlideshowAll.route)
                },
                playSelected = SelectionToolbarAction(stringResource(R.string.play_selected), KeepsakeIcons.Play) {
                    navController.navigateToSlideshow(selectedFiles.toMediaUris())
                },
                actions = listOfNotNull(
                    SelectionToolbarAction(stringResource(R.string.add_tag), KeepsakeIcons.TagAdd) { showAddTagDialog = true },
                    SelectionToolbarAction(stringResource(R.string.remove_tag), KeepsakeIcons.TagRemove) {
                        coroutineScope.launch { bulkRemovableTags = fileListViewModel.tagsOfSelectedFiles() }
                    },
                    if (hasEncrypted) null
                    else SelectionToolbarAction(stringResource(R.string.move), KeepsakeIcons.FolderMove) { showDirectoryChooser = true },
                    SelectionToolbarAction(stringResource(R.string.delete), KeepsakeIcons.Delete) { showDeleteConfirmation = true },
                ),
                overflowActions = listOfNotNull(
                    // an encrypted file has no path another app could be given
                    if (hasEncrypted) null
                    else SelectionToolbarAction(stringResource(R.string.share), KeepsakeIcons.Share) {
                        FileOpenUtils.shareFiles(context, selectedFiles.map { it.uri })
                    },
                    if (allEncrypted) {
                        SelectionToolbarAction(stringResource(R.string.encrypted_move_back), KeepsakeIcons.Library) {
                            showMoveBackDialog = true
                        }
                    } else {
                        SelectionToolbarAction(stringResource(R.string.encrypt), KeepsakeIcons.FolderEncrypted) {
                            navController.navigateToEncrypt(selectedFiles.plainFiles())
                            fileListViewModel.clearSelection()
                        }
                    },
                    // every file, not just the paged window
                    SelectionToolbarAction(stringResource(R.string.select_all), KeepsakeIcons.SelectAll) {
                        fileListViewModel.selectAllFiles(allFiles)
                    },
                ),
            )
        },
        content = { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .nestedScroll(toolbarScrollBehavior),
                verticalArrangement = Arrangement.Top
            ) {
                if (isGridView != null) {
                    FileListContent(
                        fileList = fileList,
                        allFiles = allFiles,
                        isGridView = isGridView,
                        gridState = gridState,
                        listState = listState,
                        selectedFiles = selectedFiles,
                        isSelectionModeActive = isSelectionModeActive,
                        onRangeSelectionStart = fileListViewModel::startRangeSelection,
                        onRangeSelectionChange = fileListViewModel::updateRangeSelection,
                        onRangeSelectionEnd = fileListViewModel::endRangeSelection,
                        onToggleFileSelection = { file, isChecked ->
                            fileListViewModel.toggleFileSelection(file, isChecked)
                        },
                        onOpenInViewer = { file ->
                            openInViewer(allFiles.ifEmpty { fileList.itemSnapshotList.items.map { it.file } }, file)
                        },
                        onTagClick = { tag ->
                            navController.navigate(Screen.Tags.createRoute(initialTag = tag.tagName)) {
                                popUpTo(Screen.FileList.route) { inclusive = true }
                            }
                        },
                        onAddTagForFile = { file ->
                            fileForSingleTagAdd = file
                            showAddTagDialogForSingleFile = true
                        }
                    )
                }
            }
        }
    )

    // Dialogs and other UI components

    if (showAddTagDialog) {
        AddTagDialog(
            onDismiss = { showAddTagDialog = false },
            targetFileIds = selectedFiles.mapTo(HashSet()) { it.fileId },
            onConfirm = { tagName ->
                fileListViewModel.addTagToSelectedFiles(tagName)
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
                    fileListViewModel.addTagToSingleFile(file, tagNames)
                }
                showAddTagDialogForSingleFile = false
                fileForSingleTagAdd = null
            }
        )
    }

    if (showDirectoryChooser) {
        DirectoryChooserDialog(
            directories = directoryList,
            onDismissRequest = { showDirectoryChooser = false },
            onDirectorySelect = { directory ->
                fileListViewModel.moveSelectedFiles(directory.uri)
                showDirectoryChooser = false
            }
        )
    }
    MoveConflictDialogHost(fileListViewModel)

    if (showMoveBackDialog) {
        MoveBackToLibraryDialog(
            fileCount = selectedFiles.size,
            onConfirm = fileListViewModel::moveSelectionBackToLibrary,
            onDismiss = { showMoveBackDialog = false }
        )
    }

    bulkRemovableTags?.let { tags ->
        RemoveTagDialog(
            tags = tags,
            onDismiss = { bulkRemovableTags = null },
            onConfirm = { tag, deleteEntirely ->
                if (deleteEntirely) {
                    fileListViewModel.deleteTagEntirely(tag)
                    fileListViewModel.clearSelection()
                } else {
                    fileListViewModel.removeTagFromSelectedFiles(tag)
                }
                bulkRemovableTags = null
            }
        )
    }

    if (showDeleteConfirmation) {
        DeleteConfirmationDialog(
            fileCount = selectedFiles.size,
            encryptedCount = encryptedCount,
            onConfirm = {
                fileListViewModel.deleteSelectedFiles()
            },
            onDismiss = { showDeleteConfirmation = false }
        )
    }
}
