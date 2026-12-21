package app.keepsake.gallery.ui.component.directoriesGrid

import app.keepsake.gallery.utils.AppStrings
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.ui.base.BaseFileSelectionViewModel
import app.keepsake.gallery.ui.component.viewer.ViewerController
import app.keepsake.gallery.ui.base.observeOpenFolders
import app.keepsake.gallery.ui.component.common.FolderEntry
import app.keepsake.gallery.ui.component.common.buildFolderGridEntries
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class DirectoriesGridViewModel @Inject constructor(
    fileRepository: FileRepository,
    directoryRepository: DirectoryRepository,
    tagRepository: TagRepository,
    appStrings: AppStrings,
    viewerController: ViewerController
) : BaseFileSelectionViewModel(fileRepository, directoryRepository, tagRepository, appStrings) {

    /** The screen's rows, built off the main thread; null until the first list is ready. */
    val entries: StateFlow<List<FolderEntry>?> = observeOpenFolders()
        .conflate()
        .map { buildFolderGridEntries(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        fetchDirectories()
        reloadAfterViewerChanges(viewerController)
    }

    // every change reloads the directory list and the contents of all open folders
    override fun onAfterFileOperation() = refreshDirectoryViews()
    override fun onAfterDirOperation() = refreshDirectoryViews()
    override fun onAfterTagOperation() = refreshDirectoryViews()
}
