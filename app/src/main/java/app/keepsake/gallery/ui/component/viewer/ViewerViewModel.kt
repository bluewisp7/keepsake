package app.keepsake.gallery.ui.component.viewer

import app.keepsake.gallery.data.repository.LibraryFiles
import app.keepsake.gallery.utils.AppStrings
import androidx.lifecycle.viewModelScope
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.ui.base.BaseFileSelectionViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Project: Keepsake
 * File: ViewerViewModel
 *
 * Delete and add-tag for the item in view. Both go through [BaseFileSelectionViewModel] (the file
 * is selected alone first), so they share its repository calls and errorMessage handling with the
 * grid screens. Afterwards the viewer drops a deleted item and tells the screens behind it to
 * reload (see [ViewerController.fileChanges]).
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@HiltViewModel
class ViewerViewModel @Inject constructor(
    fileRepository: FileRepository,
    directoryRepository: DirectoryRepository,
    tagRepository: TagRepository,
    libraryFiles: LibraryFiles,
    appStrings: AppStrings,
    private val viewerController: ViewerController
) : BaseFileSelectionViewModel(fileRepository, directoryRepository, tagRepository, libraryFiles, appStrings) {

    private class PendingDelete(val file: FileEntity, val item: ViewerItem)

    private var pendingDelete: PendingDelete? = null

    fun delete(item: ViewerItem) {
        viewModelScope.launch {
            val file = libraryFiles.getFileWithTags(item.contentId, item.uri)?.file ?: return@launch
            clearSelection()
            toggleFileSelection(file, isSelected = true)
            pendingDelete = PendingDelete(file, item)
            deleteSelectedFiles()
        }
    }

    fun addTags(item: ViewerItem, tagNames: List<String>) {
        if (tagNames.isEmpty()) return
        viewModelScope.launch {
            val file = libraryFiles.getFileWithTags(item.contentId, item.uri)?.file ?: return@launch
            addTagToSingleFile(file, tagNames)
        }
    }

    // also called after a failed delete, so the item is dropped only if its row is really gone or
    // moved to another identical copy, which is not the file that was in view
    override fun onAfterFileOperation() {
        val deleted = pendingDelete ?: return
        pendingDelete = null
        viewModelScope.launch {
            val remainingUri = getFileWithTags(deleted.file)?.file?.uri
            if (remainingUri != deleted.file.uri) viewerController.removeItem(deleted.item.fileId)
            viewerController.notifyFileChange(ViewerFileChange.Deleted)
        }
    }

    // deleting the last item closes the viewer and its snackbar with it
    override fun showNotice(message: String) = viewerController.showNotice(message)

    override fun onAfterTagOperation() {
        viewerController.notifyFileChange(ViewerFileChange.Tagged)
    }
}
