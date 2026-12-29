package app.keepsake.gallery.ui.component.encrypted

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.common.AppBarWithOptionalBackButton
import app.keepsake.gallery.ui.component.common.BottomNavSnackbarHost
import app.keepsake.gallery.ui.component.common.EmptyState
import app.keepsake.gallery.ui.component.common.SelectionToolbar
import app.keepsake.gallery.ui.component.common.SelectionToolbarAction
import app.keepsake.gallery.ui.component.common.dialogs.ConfirmationDialog
import app.keepsake.gallery.ui.component.common.dialogs.RenameFileDialog
import app.keepsake.gallery.ui.component.common.rememberErrorSnackbarState
import app.keepsake.gallery.ui.component.common.rememberSelectionToolbarScrollBehavior
import app.keepsake.gallery.ui.component.encrypted.access.EncryptedFoldersGate
import app.keepsake.gallery.ui.component.encrypted.access.EncryptedFoldersSettingsSection
import app.keepsake.gallery.ui.component.viewer.rememberViewerController
import app.keepsake.gallery.ui.icons.KeepsakeIcons
import app.keepsake.gallery.utils.AppConstants

/**
 * Project: Keepsake
 * File: EncryptedFoldersScreen
 *
 * Browses the encrypted folders and moves files in and out. [EncryptedFoldersGate] shows setup or
 * unlock instead of it while the folders are not open. A selection handed over by a library screen
 * (navigateToEncrypt) is confirmed here, once they are open.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun EncryptedFoldersScreen(
    onBack: () -> Unit,
    /** Goes back to where a selection came from that was not encrypted after all. */
    onEncryptCancelled: (EncryptRequest) -> Unit,
    // outside the gate, so a request that was never unlocked is dropped with the screen
    viewModel: EncryptedFoldersViewModel = hiltViewModel()
) {
    val encryptRequest by viewModel.encryptRequest.collectAsState()
    val leave = { viewModel.cancelEncryptRequest()?.let(onEncryptCancelled) ?: onBack() }
    // while the folders are locked back gives up the request; once open the dialog takes care of it
    BackHandler(enabled = encryptRequest != null, onBack = leave)
    EncryptedFoldersGate(onBack = leave) {
        // in here, so locking also ends the settings page
        var isShowingSettings by remember { mutableStateOf(false) }
        if (isShowingSettings) {
            EncryptedFoldersSettings(onBack = { isShowingSettings = false })
        } else {
            OpenEncryptedFolders(viewModel, leave, onShowSettings = { isShowingSettings = true })
        }
    }
}

private enum class OpenDialog { Rename, MoveToFolder, MoveBack, Delete, DeleteOriginals }

@Composable
private fun EncryptedFoldersSettings(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Scaffold(
        topBar = {
            AppBarWithOptionalBackButton(title = stringResource(R.string.encrypted_settings), onBackClick = onBack)
        }
    ) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp)
                .padding(bottom = AppConstants.BOTTOM_NAV_CONTENT_PADDING)
        ) {
            EncryptedFoldersSettingsSection()
        }
    }
}

@Composable
private fun OpenEncryptedFolders(
    viewModel: EncryptedFoldersViewModel,
    onBack: () -> Unit,
    onShowSettings: () -> Unit
) {
    val view by viewModel.view.collectAsState()
    val selectedIds by viewModel.selectedIds.collectAsState()
    val folderPaths by viewModel.folderPaths.collectAsState()
    val progress by viewModel.progress.collectAsState()
    val unreadableCount by viewModel.unreadableCount.collectAsState()
    val leftoverOriginals by viewModel.leftoverOriginals.collectAsState()
    val encryptRequest by viewModel.encryptRequest.collectAsState()
    val report by viewModel.report.collectAsState()
    val message by viewModel.message.collectAsState()
    val snackbarHostState = rememberErrorSnackbarState(message, viewModel::clearMessage)
    val viewerController = rememberViewerController()
    val toolbarScrollBehavior = rememberSelectionToolbarScrollBehavior()
    var openDialog by remember { mutableStateOf<OpenDialog?>(null) }

    val path = view?.folderPath.orEmpty()
    val isSelecting = selectedIds.isNotEmpty()
    val singleSelected = view?.contents?.files?.singleOrNull { selectedIds.size == 1 && it.id in selectedIds }
    val isMoving = progress != null

    BackHandler(enabled = isSelecting || path.isNotEmpty()) {
        if (isSelecting) viewModel.clearSelection() else viewModel.openParentFolder()
    }
    // a long move would otherwise be cut short by the screen turning off and locking the folders
    KeepScreenOn(isMoving)

    Scaffold(
        snackbarHost = { BottomNavSnackbarHost(snackbarHostState) },
        topBar = {
            AppBarWithOptionalBackButton(
                title = when {
                    isSelecting -> stringResource(R.string.bulk_selected_count, selectedIds.size)
                    path.isNotEmpty() -> path.substringAfterLast('/')
                    else -> stringResource(R.string.encrypted_folders)
                },
                onBackClick = {
                    if (isSelecting) viewModel.clearSelection() else if (!viewModel.openParentFolder()) onBack()
                },
                actions = {
                    IconButton(onClick = onShowSettings) {
                        Icon(KeepsakeIcons.Settings, contentDescription = stringResource(R.string.encrypted_settings))
                    }
                    IconButton(onClick = viewModel::lockNow) {
                        Icon(KeepsakeIcons.Lock, contentDescription = stringResource(R.string.encrypted_lock_now))
                    }
                }
            )
        },
        floatingActionButtonPosition = FabPosition.Center,
        floatingActionButton = {
            SelectionToolbar(
                visible = isSelecting && !isMoving,
                scrollBehavior = toolbarScrollBehavior,
                actions = listOf(
                    SelectionToolbarAction(stringResource(R.string.encrypted_move_back), KeepsakeIcons.Decrypt) {
                        openDialog = OpenDialog.MoveBack
                    },
                    SelectionToolbarAction(stringResource(R.string.move), KeepsakeIcons.FolderMove) {
                        openDialog = OpenDialog.MoveToFolder
                    },
                    SelectionToolbarAction(stringResource(R.string.delete), KeepsakeIcons.Delete) {
                        openDialog = OpenDialog.Delete
                    },
                ),
                overflowActions = listOfNotNull(
                    singleSelected?.let {
                        SelectionToolbarAction(stringResource(R.string.rename), KeepsakeIcons.Rename) {
                            openDialog = OpenDialog.Rename
                        }
                    },
                    SelectionToolbarAction(
                        stringResource(R.string.select_all), KeepsakeIcons.SelectAll, viewModel::selectAllInView
                    ),
                ),
            )
        }
    ) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .nestedScroll(toolbarScrollBehavior)
        ) {
            progress?.let { EncryptedMoveProgress(it) }
            if (!isMoving && leftoverOriginals.isNotEmpty()) {
                LeftoverOriginalsCard(leftoverOriginals.size) { openDialog = OpenDialog.DeleteOriginals }
            }
            if (unreadableCount > 0) UnreadableItemsCard(unreadableCount)

            val contents = view?.contents
            if (contents?.isEmpty == true) {
                EmptyState(
                    icon = KeepsakeIcons.FolderEncrypted,
                    title = stringResource(R.string.encrypted_empty_title),
                    body = stringResource(R.string.encrypted_empty_body),
                    bottomPadding = AppConstants.BOTTOM_NAV_CONTENT_PADDING,
                )
            } else if (contents != null) key(path) {
                EncryptedFolderGrid(
                    contents = contents,
                    gridState = rememberLazyGridState(),
                    selectedIds = selectedIds,
                    idsInFolder = viewModel::idsInFolder,
                    onFolderClick = { viewModel.openFolder(it.path) },
                    onFileClick = { viewModel.viewerListFor(it)?.let(viewerController::open) },
                    onSelectedChange = viewModel::setSelected,
                    onSelectionReplace = viewModel::replaceSelection,
                )
            }
        }
    }

    encryptRequest?.let { request ->
        EncryptDialog(
            request = request,
            folders = folderPaths,
            onConfirm = viewModel::confirmEncryptRequest,
            onDismiss = onBack
        )
    }
    report?.let { EncryptedMoveReportDialog(it, onDismiss = viewModel::clearReport) }

    val closeDialog = { openDialog = null }
    when (openDialog) {
        OpenDialog.Rename -> singleSelected?.let { item ->
            RenameFileDialog(
                oldFileName = item.metadata.name,
                textFieldString = item.metadata.name.substringBeforeLast('.'),
                onDismiss = closeDialog,
                onRenameConfirm = {
                    viewModel.rename(item, it)
                    closeDialog()
                }
            )
        }
        OpenDialog.MoveToFolder -> EncryptedFolderChooserDialog(
            title = stringResource(R.string.encrypted_choose_folder),
            initialFolder = path,
            folders = folderPaths,
            confirmLabel = stringResource(R.string.move),
            onConfirm = {
                viewModel.moveSelectionToFolder(it)
                closeDialog()
            },
            onDismiss = closeDialog
        )
        OpenDialog.MoveBack -> ConfirmationDialog(
            title = stringResource(R.string.encrypted_move_back),
            message = pluralStringResource(R.plurals.encrypted_move_back_message, selectedIds.size, selectedIds.size),
            confirmLabel = stringResource(R.string.encrypted_move_back_confirm),
            onConfirm = viewModel::moveSelectionBackToLibrary,
            onDismiss = closeDialog
        )
        OpenDialog.Delete -> ConfirmationDialog(
            title = stringResource(R.string.encrypted_delete_title),
            message = pluralStringResource(R.plurals.encrypted_delete_message, selectedIds.size, selectedIds.size),
            confirmLabel = stringResource(R.string.delete),
            onConfirm = viewModel::deleteSelection,
            onDismiss = closeDialog
        )
        OpenDialog.DeleteOriginals -> ConfirmationDialog(
            title = stringResource(R.string.encrypted_leftovers_title),
            message = stringResource(R.string.encrypted_leftovers_message),
            confirmLabel = stringResource(R.string.encrypted_leftovers_action),
            onConfirm = viewModel::deleteLeftoverOriginals,
            onDismiss = closeDialog
        )
        null -> Unit
    }
}

@Composable
private fun KeepScreenOn(isOn: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, isOn) {
        val wasOn = view.keepScreenOn
        if (isOn) view.keepScreenOn = true
        onDispose { view.keepScreenOn = wasOn }
    }
}
