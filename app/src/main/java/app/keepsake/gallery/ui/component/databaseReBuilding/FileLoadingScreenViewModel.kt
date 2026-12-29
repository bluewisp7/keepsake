package app.keepsake.gallery.ui.component.databaseReBuilding

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.viewModelScope
import app.keepsake.gallery.R
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.LibraryBusyException
import app.keepsake.gallery.data.repository.ScanStep
import app.keepsake.gallery.data.repository.ScanFolderResolver
import app.keepsake.gallery.data.repository.ScanFolderStatus
import app.keepsake.gallery.data.repository.sync.SyncResult
import app.keepsake.gallery.ui.base.AndroidBaseViewModel
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.AppLog as Log
import app.keepsake.gallery.utils.FilePathUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltViewModel
class FileLoadingScreenViewModel @Inject constructor(
    private val fileRepository: FileRepository,
    private val scanFolderResolver: ScanFolderResolver,
    private val dataStore: DataStore<Preferences>,
    application: Application
) : AndroidBaseViewModel(application) {

    private val scanFolderPathKey = stringPreferencesKey(AppConstants.SCAN_FOLDER_PREFERENCE)

    // Expose progress from the repository
    val scanProgress: StateFlow<Int> = fileRepository.scanProgress
    val totalFiles: StateFlow<Int> = fileRepository.totalFiles
    /** What the running rebuild or sync is doing (null when idle), for the scan screens' status line. */
    val scanStep: StateFlow<ScanStep?> = fileRepository.scanStep

    // Whether a rebuild is running anywhere — not just one started by this ViewModel instance.
    // SettingsScreen and ScreenFileLoading each hold their own instance of this ViewModel, so
    // this is what lets ScreenFileLoading correctly disable its button/show progress for a
    // rebuild that Settings' instance kicked off (see FileRepository.isRebuilding for why).
    val isRebuilding: StateFlow<Boolean> = fileRepository.isRebuilding

    // Whether a sync is running anywhere (repository-wide, like isRebuilding)
    val isSyncing: StateFlow<Boolean> = fileRepository.isSyncing

    /** Files on disk that a sync would add, for the Menu's badge; see [checkForNewFiles]. */
    val newFilesFound: StateFlow<Int> = fileRepository.newFilesFound
    val isMovingEncryptedFiles: StateFlow<Boolean> = fileRepository.isMovingEncryptedFiles

    // One-shot summary or error text of the last sync, cleared by the screen after it shows it
    private val _syncMessage = MutableStateFlow<String?>(null)
    val syncMessage: StateFlow<String?> = _syncMessage

    // Set to the number of files a sync would remove when it wants confirmation first
    private val _pendingMassRemoval = MutableStateFlow<Int?>(null)
    val pendingMassRemoval: StateFlow<Int?> = _pendingMassRemoval

    fun clearSyncMessage() { _syncMessage.value = null }
    fun dismissMassRemoval() { _pendingMassRemoval.value = null }

    // Helper computed progress percentage
    private val _progressPercentage = MutableStateFlow(0)
    val progressPercentage: StateFlow<Int> = _progressPercentage

    // Set when a scan could not start because the scan folder is missing or out; null otherwise
    private val _folderProblem = MutableStateFlow<ScanFolderStatus?>(null)
    val folderProblem: StateFlow<ScanFolderStatus?> = _folderProblem

    // Path status for UI display
    private val _pathStatus = MutableStateFlow<String?>(null)
    val pathStatus: StateFlow<String?> = _pathStatus

    init {
        // Calculate percentage whenever progress or total changes
        viewModelScope.launch {
            fileRepository.scanProgress.collect { progress ->
                updateProgressPercentage(progress, fileRepository.totalFiles.value)
            }
        }

        viewModelScope.launch {
            fileRepository.totalFiles.collect { total ->
                updateProgressPercentage(fileRepository.scanProgress.value, total)
            }
        }

        // Check path status on initialization
        checkPathStatus()
    }

    private fun updateProgressPercentage(progress: Int, total: Int) {
        _progressPercentage.value = if (total > 0) {
            ((progress.toFloat() / total) * 100).toInt()
        } else {
            0
        }
    }

    /**
     * Checks the current path status and updates the UI state: [pathStatus] holds the folder's path
     * (or why there is none) and [folderProblem] whether a rebuild can start. Only checks the path
     * from settings, no automatic fallback. The screen calls it again when it comes back to the front,
     * so a drive plugged in meanwhile is picked up.
     */
    fun checkPathStatus() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val customUriString = dataStore.data.map { it[scanFolderPathKey] }.firstOrNull()
            if (customUriString != null) {
                val filePath = FilePathUtils.uriToFilePath(app, customUriString)
                _pathStatus.value = filePath ?: app.getString(R.string.scan_folder_path_failed)
            } else {
                _pathStatus.value = app.getString(R.string.scan_folder_not_set)
            }
            // only touch the problem while idle, so a check never hides one a running scan reported
            if (!isLoading.value) {
                _folderProblem.value = scanFolderResolver.getStatus().takeIf { it !is ScanFolderStatus.Available }
            }
            Log.d("FileLoadingScreenViewModel", "Path status updated")
        }
    }

    /**
     * Scan the hidden folder while managing the loading state and error handling.
     * Only uses the scan folder path from settings - no automatic fallback.
     * This is a complete database rebuild operation with legacy thumbnail cleanup.
     */
    fun scanHiddenFolder() {
        launchDataLoad(
            execution = {
                // a missing or unreachable folder is a state the screen explains, not an error
                val status = scanFolderResolver.getStatus()
                if (status !is ScanFolderStatus.Available) {
                    _folderProblem.value = status
                    return@launchDataLoad
                }
                _folderProblem.value = null
                val directoryPath = status.path

                Log.i("FileLoadingScreenViewModel", "Starting database rebuild")

                _pathStatus.value = directoryPath

                // Clears the existing database (keeps tags via backup/restore) and rescans the
                // selected path, as one operation guarded against a concurrent rebuild from
                // another screen's ViewModel instance (see FileRepository.rebuildDatabase).
                fileRepository.rebuildDatabase(directoryPath)

                Log.d("FileLoadingScreenViewModel", "Database rebuild completed")
            },
            onFailure = { e ->
                Log.e("FileLoadingScreenViewModel", "Error scanning folder: ${e.message}")
                checkPathStatus()
            }
        )
    }

    /**
     * Syncs new, removed and moved files from the scan folder without a rebuild. Needs a readable
     * scan folder from settings; asks first (see pendingMassRemoval) if it would drop most files.
     */
    /** Counts new files in the scan folder without changing anything; throttled in the repository. */
    fun checkForNewFiles() {
        viewModelScope.launch {
            val status = scanFolderResolver.getStatus()
            if (status is ScanFolderStatus.Available) fileRepository.checkForNewFiles(status.path)
        }
    }

    fun syncNewFiles(confirmMassRemoval: Boolean = false) {
        if (fileRepository.isRebuilding.value) return
        _pendingMassRemoval.value = null
        viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                val directoryPath = when (val status = scanFolderResolver.getStatus()) {
                    is ScanFolderStatus.Available -> status.path
                    ScanFolderStatus.NotSet -> throw IllegalStateException(app.getString(R.string.scan_folder_not_set))
                    ScanFolderStatus.Unavailable -> throw IllegalStateException(app.getString(R.string.scan_folder_unavailable))
                }
                val result = fileRepository.syncScanFolder(directoryPath, confirmMassRemoval)
                if (result.needsConfirmation) {
                    _pendingMassRemoval.value = result.removed
                } else {
                    _syncMessage.value = summarize(result)
                }
            } catch (_: LibraryBusyException) {
                _syncMessage.value = getApplication<Application>().getString(R.string.encrypted_blocks_scan)
            } catch (e: Exception) {
                Log.e("FileLoadingScreenViewModel", "Error syncing: ${e.message}")
                _syncMessage.value = getApplication<Application>().getString(R.string.sync_failed, e.message ?: "")
            }
        }
    }

    private fun summarize(r: SyncResult): String {
        val app = getApplication<Application>()
        val parts = buildList {
            if (r.added > 0) add(app.getString(R.string.sync_added, r.added))
            if (r.moved > 0) add(app.getString(R.string.sync_moved, r.moved))
            if (r.removed > 0) add(app.getString(R.string.sync_removed, r.removed))
            if (r.updated > 0) add(app.getString(R.string.sync_updated, r.updated))
            if (r.skippedUnreadable > 0) add(app.getString(R.string.sync_skipped_unreadable, r.skippedUnreadable))
        }
        return if (parts.isEmpty()) app.getString(R.string.sync_up_to_date) else parts.joinToString(" · ")
    }
}
