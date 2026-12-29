package app.keepsake.gallery.ui.component.databaseReBuilding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.keepsake.gallery.R
import app.keepsake.gallery.data.repository.ScanFolderStatus
import app.keepsake.gallery.ui.component.common.AppBarWithoutActions
import app.keepsake.gallery.ui.component.common.GroupedShape
import app.keepsake.gallery.ui.component.common.ScanProgress
import app.keepsake.gallery.ui.icons.KeepsakeIcons
import app.keepsake.gallery.utils.AppConstants

/**
 * Project: Keepsake
 *
 * The rebuild screen, in the first-run style: header with what a rebuild does, a tip that tags are
 * kept, the scan folder, then the one button and its inline progress. Nothing starts a rebuild
 * except that button; the Menu and Settings only navigate here.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Composable
fun ScreenFileLoading(
    // when set, the screen closes itself once a rebuild it saw running has ended (Menu entry only)
    onRebuildFinished: (() -> Unit)? = null,
    viewModel: FileLoadingScreenViewModel = hiltViewModel()
) {
    val isLoading by viewModel.isLoading.collectAsState()
    // isRebuilding comes from the shared repository, so a rebuild started elsewhere (first run)
    // still shows as running here; isLoading alone only covers this instance's own launch.
    val isRebuilding by viewModel.isRebuilding.collectAsState()
    // a sync ("Scan for changes") holds the same repository flag; it is not this screen's rebuild,
    // so it only blocks the button and never shows as progress or ends in "done"
    val isSyncing by viewModel.isSyncing.collectAsState()
    val isMovingEncryptedFiles by viewModel.isMovingEncryptedFiles.collectAsState()
    val isBusy = (isLoading || isRebuilding) && !isSyncing
    val progress by viewModel.scanProgress.collectAsState()
    val total by viewModel.totalFiles.collectAsState()
    val scanStep by viewModel.scanStep.collectAsState()
    val percentage by viewModel.progressPercentage.collectAsState()
    val pathStatus by viewModel.pathStatus.collectAsState()
    val folderProblem by viewModel.folderProblem.collectAsState()
    val failed by viewModel.operationFailed.collectAsState()

    // saveable, so a rebuild that ended while another tab was open still closes the screen on return
    var sawRebuildRunning by rememberSaveable { mutableStateOf(false) }
    // file count of a rebuild that ended while this screen was up; -1 while there is none to show
    var doneCount by rememberSaveable { mutableIntStateOf(-1) }
    LaunchedEffect(isBusy) {
        if (isBusy) {
            sawRebuildRunning = true
            doneCount = -1
        } else if (sawRebuildRunning) {
            sawRebuildRunning = false
            viewModel.checkPathStatus()
            // a failed or refused rebuild keeps the screen open, so its reason stays readable
            if (!viewModel.operationFailed.value && viewModel.folderProblem.value == null) {
                if (onRebuildFinished != null) onRebuildFinished() else doneCount = viewModel.scanProgress.value
            }
        }
    }

    // the folder may come back (card or drive plugged in) while the app is in the background
    LifecycleResumeEffect(Unit) {
        if (!isBusy) viewModel.checkPathStatus()
        onPauseOrDispose { }
    }

    Scaffold(
        topBar = { AppBarWithoutActions(title = stringResource(R.string.rebuild_database)) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    // the scaffold does not inset for the bottom nav bar
                    .padding(bottom = AppConstants.BOTTOM_NAV_CONTENT_PADDING),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Header()
                TagsKeptTip()
                FolderCard(pathStatus = pathStatus, problem = folderProblem)

                Button(
                    onClick = {
                        viewModel.clearOperationFailed()
                        doneCount = -1
                        viewModel.scanHiddenFolder()
                    },
                    enabled = !isBusy && !isSyncing && !isMovingEncryptedFiles && folderProblem == null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                ) {
                    Text(stringResource(R.string.rebuild_database))
                }

                AnimatedVisibility(
                    visible = isBusy,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    ScanProgress(progress = progress, total = total, percentage = percentage, step = scanStep)
                }

                if (isMovingEncryptedFiles) {
                    StatusLine(text = stringResource(R.string.encrypted_blocks_scan), isError = false)
                } else if (!isBusy && doneCount >= 0) {
                    StatusLine(
                        text = pluralStringResource(R.plurals.rebuild_done, doneCount, doneCount),
                        isError = false
                    )
                } else if (!isBusy && failed) {
                    StatusLine(text = stringResource(R.string.rebuild_failed), isError = true)
                }

                Text(
                    text = stringResource(R.string.rebuild_sync_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun Header() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(64.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
        ) {
            Icon(
                imageVector = KeepsakeIcons.Rebuild,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.rebuild_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.rebuild_intro),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun TagsKeptTip() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = KeepsakeIcons.Tags,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.rebuild_tags_kept_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = stringResource(R.string.rebuild_tags_kept),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        }
    }
}

/** The scan folder's path, or why there is none, in error colour when a rebuild cannot start. */
@Composable
private fun FolderCard(pathStatus: String?, problem: ScanFolderStatus?) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = GroupedShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape)
            ) {
                Icon(
                    imageVector = KeepsakeIcons.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.scan_folder),
                    style = MaterialTheme.typography.titleSmall
                )
                // not set: the status text already says so, shown once in error colour
                if (problem != ScanFolderStatus.NotSet && pathStatus != null) {
                    Text(
                        text = pathStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (problem != null) {
                    Text(
                        text = stringResource(
                            if (problem == ScanFolderStatus.NotSet) R.string.scan_folder_not_set
                            else R.string.scan_folder_unavailable
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusLine(text: String, isError: Boolean) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 4.dp)
    ) {
        if (!isError) {
            Icon(
                imageVector = KeepsakeIcons.Done,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}
