package app.keepsake.gallery.ui.component.folders

import app.keepsake.gallery.data.repository.LibraryFiles
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.AppStrings
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.ui.base.BaseFileSelectionViewModel
import app.keepsake.gallery.ui.component.viewer.ViewerController
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.ui.base.applyRangeSelection
import app.keepsake.gallery.ui.base.observeOpenFolders
import app.keepsake.gallery.ui.component.common.FolderRows
import app.keepsake.gallery.ui.component.common.MediaSection
import app.keepsake.gallery.ui.component.common.buildFolderRows
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import app.keepsake.gallery.utils.dataOrDefaults
import app.keepsake.gallery.utils.editOrLog
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class FoldersViewModel internal constructor(
    fileRepository: FileRepository,
    directoryRepository: DirectoryRepository,
    tagRepository: TagRepository,
    libraryFiles: LibraryFiles,
    appStrings: AppStrings,
    viewerController: ViewerController,
    private val dataStore: DataStore<Preferences>,
    ioDispatcher: CoroutineDispatcher,
    rowsDispatcher: CoroutineDispatcher
) : BaseFileSelectionViewModel(fileRepository, directoryRepository, tagRepository, libraryFiles, appStrings, ioDispatcher) {

    // the dispatchers are a seam for tests (its init loads at once); Hilt uses these
    @Inject constructor(
        fileRepository: FileRepository,
        directoryRepository: DirectoryRepository,
        tagRepository: TagRepository,
        libraryFiles: LibraryFiles,
    appStrings: AppStrings,
        viewerController: ViewerController,
        dataStore: DataStore<Preferences>
    ) : this(
        fileRepository, directoryRepository, tagRepository, libraryFiles, appStrings, viewerController, dataStore,
        Dispatchers.IO, Dispatchers.Default
    )

    private val gridViewKey = booleanPreferencesKey(AppConstants.FOLDERS_GRID_VIEW)

    /** Grid or list; null until the stored choice is read, so neither is drawn only to be swapped. */
    val isGridView: StateFlow<Boolean?> = dataStore.dataOrDefaults(logTag).map { it[gridViewKey] ?: true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setGridView(enabled: Boolean) {
        viewModelScope.launch { dataStore.editOrLog(logTag) { it[gridViewKey] = enabled } }
    }

    // sections the user folded; kept here because rows scrolled away lose their state
    private val foldedSections = MutableStateFlow<Set<MediaSection>>(emptySet())

    /** The screen's rows, built off the main thread; null until the first list is ready. */
    val rows: StateFlow<FolderRows?> =
        combine(observeOpenFolders(), foldedSections, isGridView.filterNotNull(), ::Triple)
        .conflate()
        .map { (openFolders, folded, isGrid) -> buildFolderRows(openFolders, folded, isGrid) }
        .flowOn(rowsDispatcher)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun toggleSectionFolded(section: MediaSection) {
        foldedSections.update { if (section in it) it - section else it + section }
    }

    /** Selects or deselects [files] in one step, leaving the rest of the selection as it is. */
    fun setFilesSelected(files: List<FileEntity>, isSelected: Boolean) =
        selectAllFiles(applyRangeSelection(selectedFiles.value, files, isSelected))

    init {
        fetchDirectories()
        reloadAfterViewerChanges(viewerController)
        reloadAfterEncryptedMoves()
    }

    // every change reloads the directory list and the contents of all open folders
    override fun onAfterFileOperation() = refreshDirectoryViews()
    override fun onAfterDirOperation() = refreshDirectoryViews()
    override fun onAfterTagOperation() = refreshDirectoryViews()
}

private const val logTag = "FoldersViewModel"
