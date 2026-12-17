package app.keepsake.gallery.ui.component.firstRun

import android.os.Environment
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.keepsake.gallery.data.database.dao.FileDao
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.ScanFolderResolver
import app.keepsake.gallery.utils.AppConstants
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Feeds the first-run gate in MainScreen: is a folder chosen and reachable, is the permission granted, was it scanned. */
@HiltViewModel
class FirstRunViewModel @Inject constructor(
    private val scanFolderResolver: ScanFolderResolver,
    private val fileRepository: FileRepository,
    private val dataStore: DataStore<Preferences>,
    fileDao: FileDao,
) : ViewModel() {

    private val firstScanDoneKey = booleanPreferencesKey(AppConstants.FIRST_SCAN_DONE_PREFERENCE)

    private val _state = MutableStateFlow(FirstRunState())
    val state: StateFlow<FirstRunState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            fileDao.observeHasFiles().collect { hasFiles -> _state.update { it.copy(libraryHasFiles = hasFiles) } }
        }
        viewModelScope.launch {
            // the first scan counts as done when a rebuild that was running ends
            var wasRebuilding = false
            fileRepository.isRebuilding.collect { rebuilding ->
                if (wasRebuilding && !rebuilding) {
                    dataStore.edit { it[firstScanDoneKey] = true }
                    refresh()
                }
                wasRebuilding = rebuilding
            }
        }
        refresh()
    }

    /** Looks again at the folder, the permission and the first-scan flag; call it when the app comes back. */
    fun refresh() {
        viewModelScope.launch {
            val folder = scanFolderResolver.getStatus()
            val granted = withContext(Dispatchers.IO) { Environment.isExternalStorageManager() }
            val scanned = dataStore.data.map { it[firstScanDoneKey] }.firstOrNull() ?: false
            _state.update { it.copy(checked = true, folder = folder, allFilesGranted = granted, firstScanDone = scanned) }
        }
    }

    fun onFolderPicked(uri: String) {
        viewModelScope.launch {
            scanFolderResolver.setScanFolderUri(uri)
            // a new folder is a new library: the first scan has to run again
            dataStore.edit { it[firstScanDoneKey] = false }
            refresh()
        }
    }
}
