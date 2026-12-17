package app.keepsake.gallery.ui.component.directoriesTree

import app.keepsake.gallery.utils.AppStrings
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.ui.base.BaseFileSelectionViewModel
import app.keepsake.gallery.ui.component.viewer.ViewerController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@HiltViewModel
class DirectoriesTreeViewModel @Inject constructor(
    fileRepository: FileRepository,
    directoryRepository: DirectoryRepository,
    tagRepository: TagRepository,
    appStrings: AppStrings,
    viewerController: ViewerController
) : BaseFileSelectionViewModel(fileRepository, directoryRepository, tagRepository, appStrings) {

    // Used by the Remove Tag dialog to show tags common to the current selection.
    private val _commonTags = MutableStateFlow<List<TagEntity>>(emptyList())
    val commonTags: StateFlow<List<TagEntity>> = _commonTags.asStateFlow()

    init {
        fetchDirectories()
        reloadAfterViewerChanges(viewerController)
    }

    // every change reloads the directory list and the contents of all open folders
    override fun onAfterFileOperation() = refreshDirectoryViews()
    override fun onAfterDirOperation() = refreshDirectoryViews()
    override fun onAfterTagOperation() = refreshDirectoryViews()
}
