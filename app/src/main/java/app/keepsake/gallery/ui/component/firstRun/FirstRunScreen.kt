package app.keepsake.gallery.ui.component.firstRun

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import app.keepsake.gallery.R
import app.keepsake.gallery.data.repository.ScanFolderStatus
import app.keepsake.gallery.ui.component.common.ScanProgress
import app.keepsake.gallery.ui.component.databaseReBuilding.FileLoadingScreenViewModel

/**
 * Replaces the app until a scan folder is chosen and reachable, the all-files permission is granted
 * and the first scan ran. The scan itself is the existing rebuild (FileLoadingScreenViewModel).
 *
 * The screen has no app bars or bottom navigation, so it pads only for the system bars. The steps
 * are numbered cards: done steps show a check, the first open step is the highlighted one, and
 * steps that cannot start yet are dimmed. The scan's progress shows inside its own card so the
 * page does not grow below the fold while scanning.
 */
@Composable
fun FirstRunScreen(
    state: FirstRunState,
    onRetry: () -> Unit,
    onFolderPicked: (String) -> Unit,
    scanViewModel: FileLoadingScreenViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val isLoading by scanViewModel.isLoading.collectAsState()
    val isRebuilding by scanViewModel.isRebuilding.collectAsState()
    val progress by scanViewModel.scanProgress.collectAsState()
    val total by scanViewModel.totalFiles.collectAsState()
    val scanStep by scanViewModel.scanStep.collectAsState()
    val percentage by scanViewModel.progressPercentage.collectAsState()
    val isScanning = isLoading || isRebuilding

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) onFolderPicked(uri.toString())
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.folderUnavailable) {
                Header(
                    title = stringResource(R.string.first_run_folder_missing_title),
                    body = stringResource(R.string.first_run_folder_missing_body)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(onClick = onRetry) { Text(stringResource(R.string.first_run_try_again)) }
                    OutlinedButton(onClick = { folderPicker.launch(null) }) {
                        Text(stringResource(R.string.first_run_change_folder))
                    }
                }
            } else {
                Header(
                    title = stringResource(R.string.first_run_title),
                    body = stringResource(R.string.first_run_intro)
                )
                HiddenFolderTip()

                val folderChosen = state.folder != ScanFolderStatus.NotSet
                // the first step that is not done yet is the one to act on
                val currentStep = when {
                    !folderChosen -> 1
                    !state.allFilesGranted -> 2
                    else -> 3
                }

                StepCard(
                    number = 1,
                    title = stringResource(R.string.first_run_step_folder),
                    body = stringResource(R.string.first_run_step_folder_body),
                    done = folderChosen,
                    current = currentStep == 1,
                    actionLabel = stringResource(
                        if (folderChosen) R.string.first_run_change_folder else R.string.first_run_choose_folder
                    ),
                    onAction = { folderPicker.launch(null) },
                    actionEnabled = !isScanning
                )
                StepCard(
                    number = 2,
                    title = stringResource(R.string.first_run_step_permission),
                    body = stringResource(R.string.first_run_step_permission_body),
                    done = state.allFilesGranted,
                    current = currentStep == 2,
                    actionLabel = stringResource(R.string.first_run_open_settings),
                    onAction = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    },
                    // once granted there is nothing left to do here
                    actionEnabled = !state.allFilesGranted,
                    hideActionWhenDone = true
                )
                StepCard(
                    number = 3,
                    title = stringResource(R.string.first_run_step_scan),
                    body = stringResource(R.string.first_run_step_scan_body),
                    done = false,
                    current = currentStep == 3,
                    actionLabel = stringResource(R.string.first_run_start_scan),
                    onAction = { scanViewModel.scanHiddenFolder() },
                    actionEnabled = state.canStartScan && !isScanning
                ) {
                    AnimatedVisibility(
                        visible = isScanning,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        ScanProgress(progress = progress, total = total, percentage = percentage, step = scanStep)
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(title: String, body: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
    ) {
        // the adaptive foreground has empty margins around its 66dp safe zone, so it reads smaller than its size
        Image(
            painter = painterResource(id = R.mipmap.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(96.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun HiddenFolderTip() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.VisibilityOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.first_run_dot_tip_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = stringResource(R.string.first_run_dot_tip),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        }
    }
}

@Composable
private fun StepCard(
    number: Int,
    title: String,
    body: String,
    done: Boolean,
    current: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    actionEnabled: Boolean,
    hideActionWhenDone: Boolean = false,
    extra: @Composable () -> Unit = {},
) {
    val containerColor by animateColorAsState(
        when {
            done -> MaterialTheme.colorScheme.secondaryContainer
            current -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainer
        },
        label = "stepContainer"
    )
    // a step that cannot start yet is dimmed, so the eye goes to the current one
    val locked = !done && !current
    // a done card sits on the (light in both themes) secondary container, so its text and
    // button take that container's own content colour instead of the surface colours
    val onDone = MaterialTheme.colorScheme.onSecondaryContainer
    val bodyColor = if (done) onDone.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (locked) 0.6f else 1f),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            StepBadge(number = number, done = done, current = current)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = bodyColor
                )
                if (!(done && hideActionWhenDone)) {
                    Spacer(Modifier.height(2.dp))
                    if (current && !done) {
                        Button(onClick = onAction, enabled = actionEnabled) { Text(actionLabel) }
                    } else {
                        OutlinedButton(
                            onClick = onAction,
                            enabled = actionEnabled,
                            colors = if (done) ButtonDefaults.outlinedButtonColors(contentColor = onDone) else ButtonDefaults.outlinedButtonColors(),
                            border = if (done) BorderStroke(1.dp, onDone.copy(alpha = 0.5f)) else ButtonDefaults.outlinedButtonBorder(actionEnabled)
                        ) { Text(actionLabel) }
                    }
                }
                extra()
            }
        }
    }
}

@Composable
private fun StepBadge(number: Int, done: Boolean, current: Boolean) {
    val background = when {
        done -> MaterialTheme.colorScheme.primary
        current -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val content = when {
        done -> MaterialTheme.colorScheme.onPrimary
        current -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(32.dp)
            .background(background, CircleShape)
    ) {
        if (done) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = stringResource(R.string.first_run_step_done),
                tint = content,
                modifier = Modifier.size(18.dp)
            )
        } else {
            Text(text = number.toString(), style = MaterialTheme.typography.labelLarge, color = content)
        }
    }
}
