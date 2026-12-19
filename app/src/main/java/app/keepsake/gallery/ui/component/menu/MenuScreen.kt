package app.keepsake.gallery.ui.component.menu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.Scaffold
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Badge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.MutableStateFlow
import app.keepsake.gallery.ui.component.common.BottomNavSnackbarHost
import app.keepsake.gallery.ui.component.common.rememberSteadyScanStep
import app.keepsake.gallery.ui.component.common.scanStepText
import app.keepsake.gallery.ui.component.common.dialogs.ConfirmationDialog
import app.keepsake.gallery.ui.component.databaseReBuilding.FileLoadingScreenViewModel
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.common.AppBarWithoutActions
import app.keepsake.gallery.ui.component.common.GroupedChevron
import app.keepsake.gallery.ui.component.common.GroupedDivider
import app.keepsake.gallery.ui.component.common.GroupedRow
import app.keepsake.gallery.ui.component.common.GroupedSection
import app.keepsake.gallery.ui.component.common.GroupedSectionHeader
import app.keepsake.gallery.ui.navigation.Screen
import app.keepsake.gallery.ui.navigation.navigateToSavedSearch
import app.keepsake.gallery.utils.AppConstants
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

/** SavedStateHandle key the rebuild screen sets on the Menu's back stack entry when it finishes. */
const val LIBRARY_REBUILT_KEY = "library_rebuilt"

@Composable
fun MenuScreen(
    navController: NavHostController,
    // the Menu's own back stack entry state; the rebuild screen sets LIBRARY_REBUILT_KEY on it
    savedStateHandle: SavedStateHandle? = null,
    fileLoadingViewModel: FileLoadingScreenViewModel = hiltViewModel()
) {
    val isLoadingLocally by fileLoadingViewModel.isLoading.collectAsState()
    val isRebuildingShared by fileLoadingViewModel.isRebuilding.collectAsState()
    val isRebuilding = isLoadingLocally || isRebuildingShared
    val isSyncing by fileLoadingViewModel.isSyncing.collectAsState()
    val syncProgress by fileLoadingViewModel.progressPercentage.collectAsState()
    val syncTotal by fileLoadingViewModel.totalFiles.collectAsState()
    val syncStep by fileLoadingViewModel.scanStep.collectAsState()
    // while a sync runs, its row says what it is doing instead of what it is for
    val shownSyncStep = rememberSteadyScanStep(if (isSyncing) syncStep else null)
    val syncMessage by fileLoadingViewModel.syncMessage.collectAsState()
    val newFilesFound by fileLoadingViewModel.newFilesFound.collectAsState()
    // each time the Menu shows: a stat-only look for files a sync would add (throttled)
    LifecycleResumeEffect(Unit) {
        fileLoadingViewModel.checkForNewFiles()
        onPauseOrDispose { }
    }
    val pendingMassRemoval by fileLoadingViewModel.pendingMassRemoval.collectAsState()
    var showSyncDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    // set when the rebuild screen closed itself after a rebuild; cleared once the snackbar is up
    val libraryRebuilt by remember(savedStateHandle) {
        savedStateHandle?.getStateFlow(LIBRARY_REBUILT_KEY, false) ?: MutableStateFlow(false)
    }.collectAsState()
    val rebuiltMessage = stringResource(R.string.library_rebuilt)
    LaunchedEffect(libraryRebuilt) {
        if (libraryRebuilt) {
            savedStateHandle?.set(LIBRARY_REBUILT_KEY, false)
            snackbarHostState.showSnackbar(rebuiltMessage)
        }
    }

    LaunchedEffect(syncMessage) {
        syncMessage?.let {
            snackbarHostState.showSnackbar(it)
            fileLoadingViewModel.clearSyncMessage()
        }
    }

    if (showSyncDialog) {
        ConfirmationDialog(
            title = stringResource(R.string.sync_new_files),
            message = stringResource(R.string.sync_new_files_confirm),
            onConfirm = {
                showSyncDialog = false
                if (!isRebuilding && !isSyncing) fileLoadingViewModel.syncNewFiles()
            },
            onDismiss = { showSyncDialog = false }
        )
    }

    pendingMassRemoval?.let { count ->
        ConfirmationDialog(
            title = stringResource(R.string.sync_new_files),
            message = stringResource(R.string.sync_mass_removal_confirm, count),
            onConfirm = { fileLoadingViewModel.syncNewFiles(confirmMassRemoval = true) },
            onDismiss = { fileLoadingViewModel.dismissMassRemoval() }
        )
    }

    Scaffold(
        snackbarHost = { BottomNavSnackbarHost(snackbarHostState) },
        topBar = {
            AppBarWithoutActions(
                title = stringResource(R.string.menu)
            )
        }
    ) { innerPadding ->
        val navigate: (String) -> Unit = { route -> navController.navigate(route) }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
                // the scaffold does not inset for the bottom nav bar
                .padding(bottom = AppConstants.BOTTOM_NAV_CONTENT_PADDING),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MenuHeroCard(
                label = stringResource(R.string.slideshow_all),
                supportingText = stringResource(R.string.menu_slideshow_all_desc),
                icon = Icons.Filled.PlayArrow,
                onClick = { navigate(Screen.SlideshowAll.route) },
            )

            GroupedSectionHeader(stringResource(R.string.menu_section_browse))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MenuDestinationCard(
                    stringResource(R.string.directories_grid), Icons.Filled.GridView,
                    { navigate(Screen.DirectoriesGrid.route) }, Modifier.weight(1f),
                )
                MenuDestinationCard(
                    stringResource(R.string.directories_tree), Icons.Filled.FolderOpen,
                    { navigate(Screen.Directories.route) }, Modifier.weight(1f),
                )
            }

            GroupedSectionHeader(stringResource(R.string.menu_section_tags))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MenuDestinationCard(
                    stringResource(R.string.file_tagger), Icons.AutoMirrored.Filled.Label,
                    { navigate(Screen.Tagger.route) }, Modifier.weight(1f),
                )
                MenuDestinationCard(
                    stringResource(R.string.tag_manager), Icons.Filled.Sell,
                    { navigate(Screen.TagManager.route) }, Modifier.weight(1f),
                )
            }

            SavedSearchesMenuSection(onOpenSavedSearch = { navController.navigateToSavedSearch() })

            GroupedSectionHeader(stringResource(R.string.menu_section_maintenance))
            GroupedSection(header = null, footer = stringResource(R.string.menu_maintenance_footer)) {
                GroupedRow(
                    title = stringResource(if (isSyncing) R.string.sync_in_progress else R.string.sync_new_files),
                    supportingText = shownSyncStep?.let { scanStepText(it) }
                        ?: if (newFilesFound > 0) {
                            pluralStringResource(R.plurals.menu_new_files_found, newFilesFound, newFilesFound)
                        } else {
                            stringResource(R.string.menu_sync_desc)
                        },
                    icon = Icons.Filled.Sync,
                    onClick = { showSyncDialog = true },
                    enabled = !isSyncing && !isRebuilding,
                    progress = if (!isSyncing) null else if (syncTotal > 0) syncProgress / 100f else -1f,
                    trailing = {
                        if (newFilesFound > 0 && !isSyncing) {
                            NewFilesBadge(newFilesFound)
                            Spacer(Modifier.width(8.dp))
                        }
                        GroupedChevron()
                    },
                    // room for the longest step line and the bar, so the card does not jump while scanning
                    supportingLines = 2,
                    reserveProgressSpace = true,
                )
                GroupedDivider()
                GroupedRow(
                    title = stringResource(R.string.rebuild_database),
                    supportingText = stringResource(R.string.menu_rebuild_desc),
                    icon = Icons.Filled.Build,
                    onClick = { navController.navigate(Screen.FileLoadingFromMenu.route) },
                    // stays enabled during a rebuild, so its screen (and progress) can be reopened
                    enabled = !isSyncing,
                    trailing = { GroupedChevron() },
                )
            }
        }
    }
}

/** The small count bubble on the scan row when the scan folder holds files the library doesn't. */
@Composable
private fun NewFilesBadge(count: Int) {
    val label = pluralStringResource(R.plurals.menu_new_files_found, count, count)
    Badge(
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier.semantics { contentDescription = label },
    ) {
        Text(if (count > AppConstants.NEW_FILES_BADGE_MAX) "${AppConstants.NEW_FILES_BADGE_MAX}+" else count.toString())
    }
}
