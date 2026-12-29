package app.keepsake.gallery.ui.component.tags.search

import app.keepsake.gallery.ui.component.common.LockEncryptedButton
import app.keepsake.gallery.ui.component.common.MoveBackToLibraryDialog
import app.keepsake.gallery.ui.component.common.OnEncryptedFoldersLocked
import app.keepsake.gallery.ui.component.common.dialogs.MoveConflictDialogHost
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import app.keepsake.gallery.ui.component.common.BottomNavSnackbarHost
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.ui.component.common.AppBarWithOptionalBackButton
import app.keepsake.gallery.ui.component.common.SelectionToolbar
import app.keepsake.gallery.ui.component.common.rememberSelectionToolbarScrollBehavior
import app.keepsake.gallery.ui.component.common.SelectionToolbarAction
import app.keepsake.gallery.ui.component.common.rememberErrorSnackbarState
import app.keepsake.gallery.ui.icons.KeepsakeIcons
import app.keepsake.gallery.ui.navigation.handlers.SelectionBackHandler
import app.keepsake.gallery.ui.navigation.navigateToEncrypt
import app.keepsake.gallery.ui.navigation.navigateToSlideshow
import app.keepsake.gallery.ui.navigation.rememberViewerLauncher
import app.keepsake.gallery.ui.component.viewer.FollowViewerScroll
import app.keepsake.gallery.ui.navigation.toMediaUris
import app.keepsake.gallery.data.repository.SaveSearchResult
import app.keepsake.gallery.data.repository.SavedSearch
import app.keepsake.gallery.data.repository.SavedSearches
import app.keepsake.gallery.utils.FileOpenUtils
import app.keepsake.gallery.utils.isEncrypted
import app.keepsake.gallery.utils.listId
import app.keepsake.gallery.utils.plainFiles
import app.keepsake.gallery.utils.splitIncludeExcludeTerms

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagsSearchScreen(
    tagsSearchScreenViewModel: TagsSearchScreenViewModel = hiltViewModel(),
    savedSearchesViewModel: SavedSearchesViewModel = hiltViewModel(),
    navController: NavController,
    initialTag: String = ""
) {
    val context = LocalContext.current
    val searchResults by tagsSearchScreenViewModel.searchResults.collectAsState()
    val openInViewer = rememberViewerLauncher()
    val allTags by tagsSearchScreenViewModel.allTags.collectAsState()
    val panelTags by tagsSearchScreenViewModel.panelTags.collectAsState()
    val tagPanelSortOrder by tagsSearchScreenViewModel.tagPanelSortOrder.collectAsState()
    val tagFileCounts by tagsSearchScreenViewModel.tagFileCounts.collectAsState()
    val isExclusiveSearch by tagsSearchScreenViewModel.isExclusiveSearch.collectAsState()
    val isRandomOrder by tagsSearchScreenViewModel.isRandomOrder.collectAsState()
    val tagsRefreshToken by tagsSearchScreenViewModel.tagsRefreshToken.collectAsState()

    // UI states
    // null until the stored choice is read; nothing is listed before that
    val storedGridView by tagsSearchScreenViewModel.isGridView.collectAsState()
    val isGridView = storedGridView
    val selectedFiles by tagsSearchScreenViewModel.selectedFiles.collectAsState()
    // Use ViewModel's searchQuery as source of truth — it persists via SavedStateHandle when navigating away (e.g. to slideshow)
    val textFieldValue = remember {
        mutableStateOf(TextFieldValue(tagsSearchScreenViewModel.searchQuery))
    }
    val isSelectionModeActive by remember {
        derivedStateOf { selectedFiles.isNotEmpty() }
    }

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = tagsSearchScreenViewModel.scrollIndex,
        initialFirstVisibleItemScrollOffset = tagsSearchScreenViewModel.scrollOffset
    )
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = tagsSearchScreenViewModel.gridScrollIndex,
        initialFirstVisibleItemScrollOffset = tagsSearchScreenViewModel.gridScrollOffset
    )
    val directoryList by tagsSearchScreenViewModel.directoryList.collectAsState()

    // Save scroll position when list/grid changes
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
                tagsSearchScreenViewModel.gridScrollIndex = index
                tagsSearchScreenViewModel.gridScrollOffset = offset
            } else {
                tagsSearchScreenViewModel.scrollIndex = index
                tagsSearchScreenViewModel.scrollOffset = offset
            }
        }
    }

    // Scroll to tagged item after add-tag operation (keeps tagged item visible)
    val scrollToFileId by tagsSearchScreenViewModel.scrollToFileId.collectAsState()
    LaunchedEffect(scrollToFileId, searchResults, isGridView) {
        if (isGridView == null) return@LaunchedEffect
        scrollToFileId?.let { fileId ->
            val index = searchResults.indexOfFirst { it.listId == fileId }
            if (index >= 0) {
                if (isGridView) {
                    // Grid: scroll to ~2 rows above so item appears in upper area (not cut off at top)
                    val scrollIndex = (index - 9).coerceAtLeast(0)
                    gridState.animateScrollToItem(scrollIndex)
                } else {
                    listState.animateScrollToItem(index)
                }
            }
            tagsSearchScreenViewModel.clearScrollToFileId()
        }
    }

    // while the viewer pages through the results, keep the one in view on screen behind it
    FollowViewerScroll(isGridView = isGridView == true, gridState = gridState, listState = listState) { fileId ->
        searchResults.indexOfFirst { it.listId == fileId }
    }

    // Handle back button press when in selection mode
    SelectionBackHandler(
        isSelectionModeActive = isSelectionModeActive,
        onClearSelection = {
            tagsSearchScreenViewModel.clearSelection()
        }
    )

    // UI states for dialogs
    var showAddTagDialog by remember { mutableStateOf(false) }
    var showAddTagDialogForSingleFile by remember { mutableStateOf(false) }
    var fileForSingleTagAdd by remember { mutableStateOf<FileEntity?>(null) }
    var showRemoveTagDialog by remember { mutableStateOf(false) }
    var tagToRemoveFromFile by remember { mutableStateOf<FileEntity?>(null) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    var showDirectoryChooser by remember { mutableStateOf(false) }
    var tagsForCurrentFile by remember { mutableStateOf<List<TagEntity>>(emptyList()) }
    val encryptedCount = remember(selectedFiles) { selectedFiles.count { it.isEncrypted } }
    val hasEncrypted = encryptedCount > 0
    val allEncrypted = hasEncrypted && encryptedCount == selectedFiles.size
    var showMoveBackDialog by remember { mutableStateOf(false) }
    OnEncryptedFoldersLocked {
        showAddTagDialog = false
        showAddTagDialogForSingleFile = false
        fileForSingleTagAdd = null
        showRemoveTagDialog = false
        tagToRemoveFromFile = null
        showDeleteConfirmation = false
        showMoveBackDialog = false
    }

    LaunchedEffect(showDirectoryChooser) {
        if (showDirectoryChooser) {
            tagsSearchScreenViewModel.loadDirectories()
        }
    }

    // Initialize search query with initialTag only when search is empty (avoids overwriting when returning from slideshow)
    // Treat literal placeholder "initialTag" as empty — can occur when nav route passes placeholder instead of value
    LaunchedEffect(initialTag) {
        val effectiveTag = if (initialTag == "initialTag") "" else initialTag
        if (effectiveTag.isNotEmpty() && tagsSearchScreenViewModel.searchQuery.isEmpty()) {
            tagsSearchScreenViewModel.setInitialTag(effectiveTag)
            textFieldValue.value = TextFieldValue(
                text = effectiveTag,
                selection = TextRange(effectiveTag.length)
            )
        }
    }

    // Surface delete/move/rename/tag failures instead of only logging them
    val errorMessage by tagsSearchScreenViewModel.errorMessage.collectAsState()
    val snackbarHostState = rememberErrorSnackbarState(errorMessage) {
        tagsSearchScreenViewModel.clearErrorMessage()
    }

    // a saved search replaced the query (from the Menu or the saved-searches dialog): show it in the bar
    val queryVersion by tagsSearchScreenViewModel.queryVersion.collectAsState()
    LaunchedEffect(queryVersion) {
        if (queryVersion > 0) {
            val text = tagsSearchScreenViewModel.searchQuery
            textFieldValue.value = TextFieldValue(text = text, selection = TextRange(text.length))
        }
    }

    val savedSearches by savedSearchesViewModel.savedSearches.collectAsState()
    var saveSearchQuery by remember { mutableStateOf<SavedSearchQuery?>(null) }
    var showManageSavedSearches by remember { mutableStateOf(false) }
    var savedSearchToRename by remember { mutableStateOf<SavedSearch?>(null) }
    var savedSearchToDelete by remember { mutableStateOf<SavedSearch?>(null) }
    val canSaveSearch = splitIncludeExcludeTerms(
        textFieldValue.value.text.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    ).first.isNotEmpty()

    val saveResult by savedSearchesViewModel.saveResult.collectAsState()
    LaunchedEffect(saveResult) {
        val resources = context.resources
        val message = when (saveResult) {
            SaveSearchResult.Saved -> resources.getString(R.string.saved_search_saved)
            SaveSearchResult.Replaced -> resources.getString(R.string.saved_search_replaced)
            SaveSearchResult.LimitReached -> resources.getQuantityString(
                R.plurals.saved_search_limit, SavedSearches.MAX_SAVED_SEARCHES, SavedSearches.MAX_SAVED_SEARCHES
            )
            null -> return@LaunchedEffect
        }
        savedSearchesViewModel.clearSaveResult()
        snackbarHostState.showSnackbar(message)
    }

    // Adds a tag to the search bar (used by both the available-tags panel and
    // tapping a tag chip on a search result).
    fun addTagToSearchBar(tag: TagEntity, exclude: Boolean = false) {
        tagsSearchScreenViewModel.addTagToSearchBar(tag.tagName, exclude)
        val newText = tagsSearchScreenViewModel.searchQuery
        textFieldValue.value = TextFieldValue(text = newText, selection = TextRange(newText.length))
    }

    val toolbarScrollBehavior = rememberSelectionToolbarScrollBehavior()

    Scaffold(
        snackbarHost = { BottomNavSnackbarHost(snackbarHostState) },
        topBar = {
            AppBarWithOptionalBackButton(
                title = if (isSelectionModeActive) stringResource(R.string.bulk_selected_count, selectedFiles.size) else stringResource(R.string.search_title),
                onBackClick = null,
                actions = {
                    LockEncryptedButton()
                    TagSearchTopBarActions(
                        isExclusiveSearch = isExclusiveSearch,
                        onToggleSearchMode = { tagsSearchScreenViewModel.toggleSearchMode() },
                        isRandomOrder = isRandomOrder,
                        onToggleSortOrder = { tagsSearchScreenViewModel.toggleSortOrder() },
                        isGridView = isGridView,
                        onToggleGridView = { isGridView?.let { tagsSearchScreenViewModel.setGridView(!it) } },
                        isSelectionModeActive = isSelectionModeActive,
                        onClearSelection = { tagsSearchScreenViewModel.clearSelection() },
                        canSaveSearch = canSaveSearch,
                        onSaveSearch = { saveSearchQuery = tagsSearchScreenViewModel.currentSavedSearchQuery() },
                        hasSavedSearches = savedSearches.isNotEmpty(),
                        onManageSavedSearches = { showManageSavedSearches = true },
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
                    tagsSearchScreenViewModel.selectAllFiles()
                    navController.navigateToSlideshow(searchResults.toMediaUris())
                },
                playSelected = SelectionToolbarAction(stringResource(R.string.play_selected), KeepsakeIcons.Play) {
                    navController.navigateToSlideshow(selectedFiles.toMediaUris())
                },
                actions = listOfNotNull(
                    SelectionToolbarAction(stringResource(R.string.add_tag), KeepsakeIcons.TagAdd) { showAddTagDialog = true },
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
                            tagsSearchScreenViewModel.clearSelection()
                        }
                    },
                    SelectionToolbarAction(stringResource(R.string.select_all), KeepsakeIcons.SelectAll) {
                        tagsSearchScreenViewModel.selectAllFiles()
                    },
                ),
            )
        },
        content = { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .nestedScroll(toolbarScrollBehavior)
            ) {
                // Search bar with suggestions
                TagSearchBar(
                    textFieldValue = textFieldValue.value,
                    onTextFieldValueChange = { textFieldValue.value = it },
                    allTags = allTags,
                    onSearchQueryChange = { tagsSearchScreenViewModel.updateSearchQuery(it) },
                    onClearSearch = {
                        tagsSearchScreenViewModel.updateSearchQuery("")
                        tagsSearchScreenViewModel.searchFilesByTags(emptyList())
                    }
                )

                // available tags (tap to include, long press to exclude) and saved searches
                SearchPanel(
                    allTags = panelTags,
                    sortOrder = tagPanelSortOrder,
                    fileCounts = tagFileCounts,
                    onSortOrderChange = tagsSearchScreenViewModel::setTagPanelSortOrder,
                    onTagClick = { addTagToSearchBar(it) },
                    onTagLongClick = { addTagToSearchBar(it, exclude = true) },
                    savedSearches = savedSearches,
                    onOpenSavedSearch = savedSearchesViewModel::open,
                    onRenameSavedSearch = { savedSearchToRename = it },
                    onDeleteSavedSearch = { savedSearchToDelete = it }
                )

                // Display search results
                if (isGridView != null) {
                    TagSearchResultsGrid(
                        hasActiveSearch = tagsSearchScreenViewModel.searchQuery.isNotEmpty(),
                        searchResults = searchResults,
                        isGridView = isGridView,
                        gridState = gridState,
                        listState = listState,
                        selectedFiles = selectedFiles,
                        isSelectionModeActive = isSelectionModeActive,
                        onRangeSelectionStart = tagsSearchScreenViewModel::startRangeSelection,
                        onRangeSelectionChange = tagsSearchScreenViewModel::updateRangeSelection,
                        onRangeSelectionEnd = tagsSearchScreenViewModel::endRangeSelection,
                        tagsRefreshToken = tagsRefreshToken,
                        onToggleFileSelection = { file, isChecked ->
                            tagsSearchScreenViewModel.toggleFileSelection(file, isChecked)
                        },
                        onOpenInViewer = { file -> openInViewer(searchResults, file) },
                        getFileWithTags = tagsSearchScreenViewModel::getFileWithTags,
                        onTagClick = { addTagToSearchBar(it) },
                        onTagLongClick = { file, tags ->
                            tagToRemoveFromFile = file
                            tagsForCurrentFile = tags
                            showRemoveTagDialog = true
                        },
                        onAddTagForFile = { file ->
                            fileForSingleTagAdd = file
                            showAddTagDialogForSingleFile = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    )

    // Dialogs
    TagSearchDialogs(

        showAddTagDialog = showAddTagDialog,
        selectedFileIds = selectedFiles.mapTo(HashSet()) { it.fileId },
        onAddTagDialogDismiss = { showAddTagDialog = false },
        onAddTagsConfirm = { tagNames ->
            tagsSearchScreenViewModel.addTagToSelectedFiles(tagNames)
            showAddTagDialog = false
        },

        showAddTagDialogForSingleFile = showAddTagDialogForSingleFile,
        singleFileId = fileForSingleTagAdd?.fileId,
        onAddTagForSingleFileDismiss = {
            showAddTagDialogForSingleFile = false
            fileForSingleTagAdd = null
        },
        onAddTagForSingleFileConfirm = { tagNames ->
            fileForSingleTagAdd?.let { file ->
                tagsSearchScreenViewModel.addTagToSingleFile(file, tagNames)
            }
            showAddTagDialogForSingleFile = false
            fileForSingleTagAdd = null
        },

        showRemoveTagDialog = showRemoveTagDialog,
        tagToRemoveFromFile = tagToRemoveFromFile,
        tagsForCurrentFile = tagsForCurrentFile,
        onRemoveTagDialogDismiss = {
            showRemoveTagDialog = false
            tagToRemoveFromFile = null
        },
        onRemoveTagConfirm = { tag, deleteEntirely ->
            if (deleteEntirely) {
                tagsSearchScreenViewModel.deleteTagEntirely(tag)
            } else {
                tagToRemoveFromFile?.let { file ->
                    tagsSearchScreenViewModel.removeTagFromFile(file, tag)
                }
            }
            showRemoveTagDialog = false
            tagToRemoveFromFile = null
        },

        showDirectoryChooser = showDirectoryChooser,
        directoryList = directoryList,
        onDirectoryChooserDismiss = { showDirectoryChooser = false },
        onDirectorySelected = { directory ->
            tagsSearchScreenViewModel.moveSelectedFiles(directory.uri)
            showDirectoryChooser = false
        },

        showDeleteConfirmation = showDeleteConfirmation,
        selectedFileCount = selectedFiles.size,
        selectedEncryptedCount = encryptedCount,
        onDeleteDialogDismiss = { showDeleteConfirmation = false },
        onDeleteConfirm = { tagsSearchScreenViewModel.deleteSelectedFiles() }
    )
    MoveConflictDialogHost(tagsSearchScreenViewModel)

    if (showMoveBackDialog) {
        MoveBackToLibraryDialog(
            fileCount = selectedFiles.size,
            onConfirm = tagsSearchScreenViewModel::moveSelectionBackToLibrary,
            onDismiss = { showMoveBackDialog = false }
        )
    }

    saveSearchQuery?.let { query ->
        SavedSearchNameDialog(
            title = stringResource(R.string.save_search),
            initialName = SavedSearches.defaultName(query.includeTerms, query.excludeTerms) {
                context.getString(R.string.saved_search_excluded_term, it)
            },
            confirmLabel = stringResource(R.string.save),
            existingNames = savedSearches.map { it.name },
            onConfirm = { name ->
                savedSearchesViewModel.save(name, query)
                saveSearchQuery = null
            },
            onDismiss = { saveSearchQuery = null },
        )
    }
    if (showManageSavedSearches && savedSearches.isNotEmpty()) {
        ManageSavedSearchesDialog(
            searches = savedSearches,
            onOpen = { search ->
                showManageSavedSearches = false
                savedSearchesViewModel.open(search)
            },
            onRename = { savedSearchToRename = it },
            onDelete = { savedSearchToDelete = it },
            onDismiss = { showManageSavedSearches = false },
        )
    }
    SavedSearchEditDialogs(
        renaming = savedSearchToRename,
        deleting = savedSearchToDelete,
        onRename = savedSearchesViewModel::rename,
        onDelete = savedSearchesViewModel::delete,
        onDismissRename = { savedSearchToRename = null },
        onDismissDelete = { savedSearchToDelete = null },
    )
}
