package app.keepsake.gallery.ui.component.directoriesTree

import app.keepsake.gallery.utils.AppStrings
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.ui.base.BaseFileSelectionViewModel
import app.keepsake.gallery.ui.component.viewer.ViewerController
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.ui.base.applyRangeSelection
import app.keepsake.gallery.ui.base.observeOpenFolders
import app.keepsake.gallery.ui.component.common.FolderEntry
import app.keepsake.gallery.ui.component.common.MediaSection
import app.keepsake.gallery.ui.component.common.buildFolderTreeEntries
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

@HiltViewModel
class DirectoriesTreeViewModel internal constructor(
    fileRepository: FileRepository,
    directoryRepository: DirectoryRepository,
    tagRepository: TagRepository,
    appStrings: AppStrings,
    viewerController: ViewerController,
    ioDispatcher: CoroutineDispatcher,
    rowsDispatcher: CoroutineDispatcher
) : BaseFileSelectionViewModel(fileRepository, directoryRepository, tagRepository, appStrings, ioDispatcher) {

    // the dispatchers are a seam for tests (its init loads at once); Hilt uses these
    @Inject constructor(
        fileRepository: FileRepository,
        directoryRepository: DirectoryRepository,
        tagRepository: TagRepository,
        appStrings: AppStrings,
        viewerController: ViewerController
    ) : this(
        fileRepository, directoryRepository, tagRepository, appStrings, viewerController,
        Dispatchers.IO, Dispatchers.Default
    )

    // Used by the Remove Tag dialog to show tags common to the current selection.
    private val _commonTags = MutableStateFlow<List<TagEntity>>(emptyList())
    val commonTags: StateFlow<List<TagEntity>> = _commonTags.asStateFlow()

    // photo and video sections the user folded; kept here because rows scrolled away lose their state
    private val foldedSections = MutableStateFlow<Set<MediaSection>>(emptySet())

    /** The screen's rows, built off the main thread; null until the first list is ready. */
    val entries: StateFlow<List<FolderEntry>?> = combine(observeOpenFolders(), foldedSections, ::Pair)
        .conflate()
        .map { (openFolders, folded) -> buildFolderTreeEntries(openFolders, folded) }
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
    }

    // every change reloads the directory list and the contents of all open folders
    override fun onAfterFileOperation() = refreshDirectoryViews()
    override fun onAfterDirOperation() = refreshDirectoryViews()
    override fun onAfterTagOperation() = refreshDirectoryViews()
}
