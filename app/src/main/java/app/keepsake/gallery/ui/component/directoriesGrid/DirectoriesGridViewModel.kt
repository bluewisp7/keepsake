package app.keepsake.gallery.ui.component.directoriesGrid

import app.keepsake.gallery.utils.AppStrings
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.ui.base.BaseFileSelectionViewModel
import app.keepsake.gallery.ui.component.viewer.ViewerController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class DirectoriesGridViewModel @Inject constructor(
    fileRepository: FileRepository,
    directoryRepository: DirectoryRepository,
    tagRepository: TagRepository,
    appStrings: AppStrings,
    viewerController: ViewerController
) : BaseFileSelectionViewModel(fileRepository, directoryRepository, tagRepository, appStrings) {

    init {
        fetchDirectories()
        reloadAfterViewerChanges(viewerController)
    }

    // every change reloads the directory list and the contents of all open folders
    override fun onAfterFileOperation() = refreshDirectoryViews()
    override fun onAfterDirOperation() = refreshDirectoryViews()
    override fun onAfterTagOperation() = refreshDirectoryViews()
}
