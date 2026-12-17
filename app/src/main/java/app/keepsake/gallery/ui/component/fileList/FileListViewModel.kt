package app.keepsake.gallery.ui.component.fileList

import app.keepsake.gallery.utils.AppStrings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.data.enums.SortOrder
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.ui.base.BaseFileSelectionViewModel
import app.keepsake.gallery.utils.AppConstants
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FileListViewModel @Inject constructor(
    fileRepository: FileRepository,
    directoryRepository: DirectoryRepository,
    tagRepository: TagRepository,
    appStrings: AppStrings,
    private val dataStore: DataStore<Preferences>
) : BaseFileSelectionViewModel(fileRepository, directoryRepository, tagRepository, appStrings) {

    private val gridViewKey = booleanPreferencesKey(AppConstants.FILE_LIST_GRID_VIEW)

    val isGridView: Flow<Boolean> = dataStore.data.map { it[gridViewKey] ?: false }

    fun setGridView(enabled: Boolean) {
        viewModelScope.launch { dataStore.edit { it[gridViewKey] = enabled } }
    }

    // Persisted; the queries wait for the stored value so they never run with the default first.
    private val sortOrderKey = stringPreferencesKey("file_list_sort_order")

    private val _sortOrder: Flow<SortOrder> = dataStore.data
        .map { prefs ->
            SortOrder.entries.firstOrNull { it.name == prefs[sortOrderKey] }
                ?: SortOrder.CREATED_TIME_NEWEST
        }
        .distinctUntilChanged()

    val sortOrder: StateFlow<SortOrder> = _sortOrder
        .stateIn(viewModelScope, SharingStarted.Eagerly, SortOrder.CREATED_TIME_NEWEST)

    val fileList: Flow<PagingData<FileWithTags>> = _sortOrder
        .flatMapLatest { sortOrder ->
            fileRepository.getFileWithTagsListExcludingHidden(sortOrder)
        }
        .cachedIn(viewModelScope)

    /**
     * Every file the list shows, in the same order — for select all, the viewer and drag ranges,
     * which must reach files paging hasn't loaded yet. Empty until the first query returns.
     */
    val allFiles: StateFlow<List<FileEntity>> = _sortOrder
        .flatMapLatest { sortOrder -> fileRepository.observeFilesExcludingHidden(sortOrder) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_SHARING_TIMEOUT_MS), emptyList())

    fun setSortOrder(sortOrder: SortOrder) {
        viewModelScope.launch { dataStore.edit { it[sortOrderKey] = sortOrder.name } }
    }

    // After adding tags, scroll the list back to the tagged item.
    override fun addTagToSelectedFiles(tagNames: List<String>) {
        viewModelScope.launch {
            val firstSelectedId = selectedFiles.value.firstOrNull()?.fileId
            tagNames.forEach { tag ->
                selectedFiles.value.forEach { file -> tagRepository.addTagToFile(file.fileId, tag) }
            }
            clearSelection()
            firstSelectedId?.let { setScrollToFileId(it) }
        }
    }

    override fun addTagToSingleFile(file: FileEntity, tagNames: List<String>) {
        viewModelScope.launch {
            tagNames.forEach { tagRepository.addTagToFile(file.fileId, it) }
            setScrollToFileId(file.fileId)
        }
    }
}

private const val STOP_SHARING_TIMEOUT_MS = 5_000L
