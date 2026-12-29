package app.keepsake.gallery.ui.component.tags.tagger

import app.keepsake.gallery.utils.dataOrDefaults
import app.keepsake.gallery.utils.editOrLog
import app.keepsake.gallery.utils.AppStrings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.lifecycle.viewModelScope
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.ui.base.BaseFileSelectionViewModel
import app.keepsake.gallery.utils.AppConstants
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.utils.AppLog as Log
import app.keepsake.gallery.utils.FilePathUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Project: Keepsake
 * File: TaggerViewModel
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

@HiltViewModel
class TaggerViewModel internal constructor(
    fileRepository: FileRepository,
    directoryRepository: DirectoryRepository,
    tagRepository: TagRepository,
    appStrings: AppStrings,
    private val dataStore: DataStore<Preferences>,
    ioDispatcher: CoroutineDispatcher
) : BaseFileSelectionViewModel(fileRepository, directoryRepository, tagRepository, appStrings, ioDispatcher) {

    // ioDispatcher is a seam for tests (its init loads at once); Hilt uses this one
    @Inject constructor(
        fileRepository: FileRepository,
        directoryRepository: DirectoryRepository,
        tagRepository: TagRepository,
        appStrings: AppStrings,
        dataStore: DataStore<Preferences>
    ) : this(fileRepository, directoryRepository, tagRepository, appStrings, dataStore, Dispatchers.IO)

    private val TAG = "TaggerViewModel"

    // The files the one-file view steps through, in the same order: the grid mode shows exactly these.
    private val _files = MutableStateFlow<List<FileEntity>>(emptyList())
    val files: StateFlow<List<FileEntity>> = _files.asStateFlow()

    private val gridViewKey = booleanPreferencesKey(AppConstants.TAGGER_GRID_VIEW)

    /** Grid or one-file view; null until the stored choice is read, so neither is drawn only to be swapped. */
    val isGridView: StateFlow<Boolean?> = dataStore.dataOrDefaults(TAG)
        .map { it[gridViewKey] ?: false }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setGridView(enabled: Boolean) {
        viewModelScope.launch { dataStore.editOrLog(TAG) { it[gridViewKey] = enabled } }
    }

    /** Shows [fileId] in the one-file view, keeping next/previous in step with the list. */
    fun openFile(fileId: String) {
        val index = fileIds.indexOf(fileId)
        if (index < 0) return
        currentIndex = index
        loadFileById(fileId)
    }

    // grid-mode tag and delete actions come from the base; reload so filters (e.g. only untagged) apply again
    override fun onAfterTagOperation() = loadAllFileIds()
    override fun onAfterFileOperation() = loadAllFileIds()

    private val _currentFile = MutableStateFlow<FileWithTags?>(null)
    val currentFile: StateFlow<FileWithTags?> = _currentFile

    private val fileIds = mutableListOf<String>()
    private var currentIndex = 0

    // Added state variables for filters
    private val _showPhotos = MutableStateFlow(true)
    val showPhotos: StateFlow<Boolean> = _showPhotos

    private val _showVideos = MutableStateFlow(true)
    val showVideos: StateFlow<Boolean> = _showVideos

    private val _onlyUntagged = MutableStateFlow(false)
    val onlyUntagged: StateFlow<Boolean> = _onlyUntagged

    // Wanted-tags filter: when non-empty, only files carrying at least one of these
    // tags/categories stay in the tagger's rotation (Filter Files dialog). Ignored
    // while onlyUntagged is on, since an untagged file can never match a tag.
    private val _filterTagNames = MutableStateFlow<List<String>>(emptyList())
    val filterTagNames: StateFlow<List<String>> = _filterTagNames

    // Visible tags with files, for the filter dialog's tag picker.
    val allTags: StateFlow<List<TagEntity>> = tagRepository.getVisibleTagsWithFiles()
        .map { tags -> tags.sortedBy { it.tagName } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        // Fetch all file IDs when the ViewModel is initialized
        loadAllFileIds()
        reloadAfterEncryptedMoves()
    }

    private fun loadAllFileIds() {
        launchDataLoad(
            execution = {
                val baseFiles = if (_onlyUntagged.value) {
                    fileRepository.getAllUntaggedFiles()
                } else {
                    fileRepository.getAllFilesExcludingHidden()
                }
                // Filter files based on the photo/video filters
                val mimeFiltered = baseFiles.filter { file ->
                    val mimeType = FilePathUtils.getMimeType(File(file.uri))
                    (_showPhotos.value && mimeType.startsWith("image")) ||
                            (_showVideos.value && mimeType.startsWith("video"))
                }
                // Wanted-tags filter (skipped for untagged-only, which can never match a tag).
                // OR-matched: a file needs at least one of the wanted tags/categories.
                val wantedTags = _filterTagNames.value
                if (wantedTags.isEmpty() || _onlyUntagged.value) {
                    mimeFiltered
                } else {
                    val matchingIds = tagRepository.searchFilesByTags(
                        includeTerms = wantedTags,
                        matchAllIncluded = false
                    ).map { it.fileId }.toSet()
                    mimeFiltered.filter { it.fileId in matchingIds }
                }
            },
            onSuccess = { filteredFiles ->
                // Clear and update fileIds list
                fileIds.clear()
                fileIds.addAll(filteredFiles.map { it.fileId })
                _files.value = filteredFiles

                // Reset currentIndex if necessary
                if (currentIndex >= fileIds.size) {
                    currentIndex = 0
                }

                if (fileIds.isNotEmpty()) {
                    loadFileById(fileIds[currentIndex])
                } else {
                    _currentFile.value = null
                }
            },
            onFailure = { e ->
                Log.e(TAG, "Error loading file IDs: ${e.message}")
                _currentFile.value = null
            }
        )
    }

    private fun loadFileById(fileId: String) {
        launchDataLoad(
            execution = {
                fileRepository.getFileWithTagsById(fileId)
            },
            onSuccess = { fileWithTags ->
                _currentFile.value = fileWithTags
            },
            onFailure = { e ->
                Log.e(TAG, "Error loading file: ${e.message}")
                _currentFile.value = null
            }
        )
    }

    fun nextFile() {
        launchDataLoad(
            execution = {
                if (fileIds.isNotEmpty()) {
                    currentIndex = (currentIndex + 1) % fileIds.size
                    fileRepository.getFileWithTagsById(fileIds[currentIndex])
                } else null
            },
            onSuccess = { fileWithTags ->
                _currentFile.value = fileWithTags
            },
            onFailure = { e ->
                Log.e(TAG, "Error loading next file: ${e.message}")
            }
        )
    }

    fun previousFile() {
        launchDataLoad(
            execution = {
                if (fileIds.isNotEmpty()) {
                    currentIndex = if (currentIndex - 1 < 0) fileIds.size - 1 else currentIndex - 1
                    fileRepository.getFileWithTagsById(fileIds[currentIndex])
                } else null
            },
            onSuccess = { fileWithTags ->
                _currentFile.value = fileWithTags
            },
            onFailure = { e ->
                Log.e(TAG, "Error loading previous file: ${e.message}")
            }
        )
    }

    fun randomFile() {
        launchDataLoad(
            execution = {
                if (fileIds.isNotEmpty()) {
                    currentIndex = (fileIds.indices).random()
                    fileRepository.getFileWithTagsById(fileIds[currentIndex])
                } else null
            },
            onSuccess = { fileWithTags ->
                _currentFile.value = fileWithTags
            },
            onFailure = { e ->
                Log.e(TAG, "Error loading random file: ${e.message}")
            }
        )
    }

    /**
     * Adds multiple tags to the current file.
     *
     * @param tagNames The list of tag names to add.
     */
    fun addTagsToCurrentFile(tagNames: List<String>) {
        currentFile.value?.let { fileWithTags ->
            launchDataLoad(
                execution = {
                    tagNames.forEach { tagName ->
                        tagRepository.addTagToFile(fileWithTags.file.fileId, tagName)
                    }
                    // Fetch the updated file with tags
                    fileRepository.getFileWithTagsById(fileWithTags.file.fileId)
                },
                onSuccess = { updatedFileWithTags ->
                    _currentFile.value = updatedFileWithTags
                },
                onFailure = { e ->
                    Log.e(TAG, "Error adding tags: ${e.message}")
                }
            )
        }
    }

    fun removeTagFromCurrentFile(tag: TagEntity) {
        currentFile.value?.let { fileWithTags ->
            launchDataLoad(
                execution = {
                    tagRepository.removeTagFromFile(
                        fileWithTags.file.fileId,
                        tag.tagId
                    )
                    fileRepository.getFileWithTagsById(fileWithTags.file.fileId)
                },
                onSuccess = { updatedFileWithTags ->
                    _currentFile.value = updatedFileWithTags
                },
                onFailure = { e ->
                    Log.e(TAG, "Error removing tag: ${e.message}")
                }
            )
        }
    }

    /**
     * Deletes the currently displayed file
     */
    fun deleteCurrentFile() {
        currentFile.value?.let { fileWithTags ->
            launchDataLoad(
                execution = {
                    // Delete the file using the FileRepository
                    val remainingCopy = fileRepository.deleteFile(fileWithTags.file)

                    // Remove the deleted fileId from our list
                    fileIds.remove(fileWithTags.file.fileId)
                    _files.value = _files.value.filterNot { it.fileId == fileWithTags.file.fileId }

                    // Load the next file if available
                    val nextFile = if (fileIds.isNotEmpty()) {
                        // Adjust currentIndex if needed
                        if (currentIndex >= fileIds.size) {
                            currentIndex = 0
                        }
                        fileRepository.getFileWithTagsById(fileIds[currentIndex])
                    } else {
                        null
                    }
                    nextFile to remainingCopy
                },
                onSuccess = { (nextFileWithTags, remainingCopy) ->
                    reportRemainingCopies(listOfNotNull(remainingCopy))
                    _currentFile.value = nextFileWithTags

                    // If all files have been deleted, refresh the fileIds list
                    if (fileIds.isEmpty()) {
                        loadAllFileIds()
                    }
                },
                onFailure = { e ->
                    Log.e(TAG, "Error deleting file: ${e.message}")
                }
            )
        }
    }

    // Added method to update filters
    fun updateFilters(
        showPhotos: Boolean,
        showVideos: Boolean,
        onlyUntagged: Boolean = false,
        filterTagNames: List<String> = emptyList()
    ) {
        _showPhotos.value = showPhotos
        _showVideos.value = showVideos
        _onlyUntagged.value = onlyUntagged
        _filterTagNames.value = filterTagNames
        // Reload files based on new filters
        currentIndex = 0 // Reset index to start from the beginning
        loadAllFileIds()
    }
}
