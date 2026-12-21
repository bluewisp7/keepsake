package app.keepsake.gallery.ui.component.settings

import androidx.compose.material3.ExperimentalMaterial3Api
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import app.keepsake.gallery.BuildConfig
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.common.AppBarWithoutActions
import app.keepsake.gallery.ui.component.common.GroupedChevron
import app.keepsake.gallery.ui.component.common.GroupedRow
import app.keepsake.gallery.ui.component.common.GroupedSection
import app.keepsake.gallery.ui.component.databaseReBuilding.FileLoadingScreenViewModel
import app.keepsake.gallery.ui.component.settings.dialogs.BackupDialog
import app.keepsake.gallery.ui.component.settings.dialogs.PreferredAppSelectionDialog
import app.keepsake.gallery.ui.component.settings.dialogs.RestoreConfirmationDialog
import app.keepsake.gallery.ui.component.settings.dialogs.RestorePinDialog
import app.keepsake.gallery.ui.component.settings.dialogs.SetPinDialog
import app.keepsake.gallery.ui.component.settings.dialogs.VerifyPinDialog
import app.keepsake.gallery.ui.component.settings.dialogs.ThemeSelectionDialog
import app.keepsake.gallery.ui.navigation.Screen
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.FileOpenUtils
import app.keepsake.gallery.utils.UiEvent
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@Composable
fun SettingsScreen(
    navController: NavHostController,
    viewModel: SettingsViewModel = hiltViewModel(),
    fileLoadingViewModel: FileLoadingScreenViewModel = hiltViewModel(),
    onThemeChanged: (String) -> Unit
) {
    val themePreference by viewModel.themePreference.collectAsState(initial = AppConstants.THEME_DARK)
    val backupDirectory by viewModel.backupDirectory.collectAsState(initial = null)
    val scanFolderPath by viewModel.scanFolderPath.collectAsState(initial = null)
    val isBiometricEnabled by viewModel.isBiometricEnabled.collectAsState()
    val isPinEnabled by viewModel.isPinEnabled.collectAsState()
    val isHideInRecentsEnabled by viewModel.isHideInRecentsEnabled.collectAsState(initial = false)
    val lockTimeout by viewModel.lockTimeout.collectAsState()
    val pinDialog by viewModel.pinDialog.collectAsState()
    // isRebuilding also needs to reflect a rebuild started via ScreenFileLoading's own instance
    // of this ViewModel — fileLoadingViewModel.isLoading alone only tracks a launch made through
    // this instance, not the shared repository state.
    val isLoadingLocally by fileLoadingViewModel.isLoading.collectAsState()
    val isRebuildingShared by fileLoadingViewModel.isRebuilding.collectAsState()
    val isRebuilding = isLoadingLocally || isRebuildingShared

    val backupDialog by viewModel.backupDialog.collectAsState()
    val restoreDialog by viewModel.restoreDialog.collectAsState()

    var showThemeDialog by remember { mutableStateOf(false) }
    var showPreferredImageAppDialog by remember { mutableStateOf(false) }
    var showPreferredVideoAppDialog by remember { mutableStateOf(false) }
    var showPreferredAudioAppDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var preferredImageApp by remember { mutableStateOf(FileOpenUtils.getLastOpenedApp(context, "image/jpeg")) }
    var preferredVideoApp by remember { mutableStateOf(FileOpenUtils.getLastOpenedApp(context, "video/mp4")) }
    var preferredAudioApp by remember { mutableStateOf(FileOpenUtils.getLastOpenedApp(context, "audio/mpeg")) }

    // Collect UiEvents for Toast
    LaunchedEffect(true) {
        viewModel.uiEvent.collectLatest { event ->
            when (event) {
                is UiEvent.ShowToast -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /**
     * Launcher to pick a backup directory.
     * Once user picks a directory, we take persistable permissions
     * so that the app can write to it.
     */
    val directoryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
            viewModel.setBackupDirectory(uri)
        }
    }

    /**
     * Launcher to pick a scan folder directory.
     * Once user picks a directory, we take persistable permissions
     * so that the app can read from it.
     */
    val scanFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
            viewModel.setScanFolderPath(uri)
        }
    }

    Scaffold(
        topBar = {
            AppBarWithoutActions(
                title = stringResource(R.string.settings),
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = AppConstants.BOTTOM_NAV_CONTENT_PADDING)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
            ThemeSection(
                themePreference = themePreference,
                onThemeClick = { showThemeDialog = true },
                preferredImageApp = preferredImageApp,
                onPreferredImageAppClick = { showPreferredImageAppDialog = true },
                preferredVideoApp = preferredVideoApp,
                onPreferredVideoAppClick = { showPreferredVideoAppDialog = true },
                preferredAudioApp = preferredAudioApp,
                onPreferredAudioAppClick = { showPreferredAudioAppDialog = true }
            )

            SecuritySection(
                isBiometricEnabled = isBiometricEnabled,
                isPinEnabled = isPinEnabled,
                onToggleBiometric = { viewModel.toggleBiometricAuth() },
                onTogglePin = { viewModel.onTogglePin() },
                onChangePin = { viewModel.onChangePin() },
                isHideInRecentsEnabled = isHideInRecentsEnabled,
                onHideInRecentsChange = { viewModel.setHideInRecentsEnabled(it) },
                lockTimeout = lockTimeout,
                onLockTimeoutChange = { viewModel.setLockTimeout(it) }
            )

            LibrarySection(
                scanFolderPath = scanFolderPath,
                onSelectScanFolder = { scanFolderPickerLauncher.launch(null) },
                isRebuilding = isRebuilding,
                onRebuildDatabase = { navController.navigate(Screen.FileLoading.route) }
            )

            TagBackupSection(
                backupDirectory = backupDirectory,
                onSelectBackupDirectory = { directoryPickerLauncher.launch(null) },
                onInitiateBackup = { viewModel.initiateBackup() },
                onInitiateRestore = { viewModel.initiateRestore() }
            )

            GroupedSection(header = stringResource(R.string.settings_section_about)) {
                GroupedRow(
                    title = stringResource(R.string.help_settings_row),
                    supportingText = stringResource(R.string.help_settings_row_desc),
                    icon = Icons.AutoMirrored.Outlined.HelpOutline,
                    onClick = { navController.navigate(Screen.Help.route) { launchSingleTop = true } },
                    trailing = { GroupedChevron() },
                )
            }

            }

            // App version
            Text(
                text = stringResource(R.string.version_label, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .padding(16.dp)
                    .align(Alignment.CenterHorizontally)
            )

            // PIN dialogs (set / change / verify-before-disable / verify-before-fingerprint)
            when (pinDialog) {
                SettingsViewModel.PinDialog.SET -> SetPinDialog(
                    requireCurrent = false,
                    onDismiss = { viewModel.dismissPinDialog() },
                    onConfirm = { _, newPin -> viewModel.setPin(newPin) }
                )
                SettingsViewModel.PinDialog.CHANGE -> SetPinDialog(
                    requireCurrent = true,
                    onDismiss = { viewModel.dismissPinDialog() },
                    onConfirm = { current, newPin -> viewModel.changePin(current, newPin) }
                )
                SettingsViewModel.PinDialog.DISABLE -> VerifyPinDialog(
                    title = stringResource(R.string.pin_disable_title),
                    onDismiss = { viewModel.dismissPinDialog() },
                    onVerify = { viewModel.disablePin(it) }
                )
                SettingsViewModel.PinDialog.SWITCH_TO_BIOMETRIC -> VerifyPinDialog(
                    title = stringResource(R.string.pin_switch_biometric_title),
                    onDismiss = { viewModel.dismissPinDialog() },
                    onVerify = { viewModel.switchToBiometric(it) }
                )
                null -> {}
            }

            // Show the Theme Selection dialog if flagged
            if (showThemeDialog) {
                ThemeSelectionDialog(
                    themePreference = themePreference,
                    onDismissRequest = { showThemeDialog = false },
                    onThemeSelected = { selectedTheme ->
                        scope.launch {
                            viewModel.changeTheme(selectedTheme)
                            onThemeChanged(selectedTheme)
                        }
                        showThemeDialog = false
                    }
                )
            }

            // Preferred app for images dialog
            if (showPreferredImageAppDialog) {
                PreferredAppSelectionDialog(
                    mimeType = "image/jpeg",
                    currentPackageName = preferredImageApp,
                    onAppSelected = { pkg ->
                        if (pkg == null) {
                            FileOpenUtils.clearPreferredApp(context, "image/jpeg")
                        } else {
                            FileOpenUtils.setPreferredApp(context, pkg, "image/jpeg")
                        }
                        preferredImageApp = pkg
                    },
                    onDismissRequest = { showPreferredImageAppDialog = false }
                )
            }

            // Preferred app for videos dialog
            if (showPreferredVideoAppDialog) {
                PreferredAppSelectionDialog(
                    mimeType = "video/mp4",
                    currentPackageName = preferredVideoApp,
                    onAppSelected = { pkg ->
                        if (pkg == null) {
                            FileOpenUtils.clearPreferredApp(context, "video/mp4")
                        } else {
                            FileOpenUtils.setPreferredApp(context, pkg, "video/mp4")
                        }
                        preferredVideoApp = pkg
                    },
                    onDismissRequest = { showPreferredVideoAppDialog = false }
                )
            }

            // Preferred app for audio dialog
            if (showPreferredAudioAppDialog) {
                PreferredAppSelectionDialog(
                    mimeType = "audio/mpeg",
                    currentPackageName = preferredAudioApp,
                    onAppSelected = { pkg ->
                        if (pkg == null) {
                            FileOpenUtils.clearPreferredApp(context, "audio/mpeg")
                        } else {
                            FileOpenUtils.setPreferredApp(context, pkg, "audio/mpeg")
                        }
                        preferredAudioApp = pkg
                    },
                    onDismissRequest = { showPreferredAudioAppDialog = false }
                )
            }
        }

        backupDialog?.let { dialog ->
            BackupDialog(
                savedPin = dialog.savedPin,
                isWorking = dialog.isWorking,
                onConfirm = { pin, rememberPin -> viewModel.confirmBackup(pin, rememberPin) },
                onForgetSavedPin = { viewModel.forgetSavedBackupPin() },
                onCancel = { viewModel.cancelBackup() }
            )
        }

        when (val dialog = restoreDialog) {
            is RestoreDialogState.ChooseBackup -> RestoreConfirmationDialog(
                backups = dialog.backups,
                isWorking = dialog.isWorking,
                onConfirm = { viewModel.confirmRestore(it) },
                onCancel = { viewModel.cancelRestore() }
            )
            is RestoreDialogState.EnterPin -> RestorePinDialog(
                isWorking = dialog.isWorking,
                isWrongPin = dialog.isWrongPin,
                onSubmit = { viewModel.submitRestorePin(it) },
                onCancel = { viewModel.cancelRestore() }
            )
            null -> Unit
        }
    }
}
