package app.keepsake.gallery.ui.component.tags.search

import app.keepsake.gallery.utils.AppStrings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.repository.DirectoryRepository
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.ui.base.BaseFileSelectionViewModel
import app.keepsake.gallery.ui.component.viewer.ViewerController
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.AppLog as Log
import app.keepsake.gallery.utils.splitIncludeExcludeTerms
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val logTag = "TagsSearchViewModel"
private const val SAVED_SEARCH_QUERY_KEY = "search_query"

@HiltViewModel
class TagsSearchScreenViewModel @Inject constructor(
    fileRepository: FileRepository,
    directoryRepository: DirectoryRepository,
    tagRepository: TagRepository,
    appStrings: AppStrings,
    private val savedStateHandle: SavedStateHandle,
    private val dataStore: DataStore<Preferences>,
    viewerController: ViewerController
) : BaseFileSelectionViewModel(fileRepository, directoryRepository, tagRepository, appStrings) {

    private val gridViewKey = booleanPreferencesKey(AppConstants.FILE_LIST_GRID_VIEW)

    val isGridView: Flow<Boolean> = dataStore.data.map { it[gridViewKey] ?: false }

    fun setGridView(enabled: Boolean) {
        viewModelScope.launch { dataStore.edit { it[gridViewKey] = enabled } }
    }

    // Search query persisted in SavedStateHandle so it survives navigation back from slideshow.
    var searchQuery: String
        get() = savedStateHandle.get<String>(SAVED_SEARCH_QUERY_KEY) ?: ""
        set(value) { savedStateHandle.set(SAVED_SEARCH_QUERY_KEY, value) }

    private val _searchResults = MutableStateFlow<List<FileEntity>>(emptyList())
    val searchResults: StateFlow<List<FileEntity>> = _searchResults

    private val _isExclusiveSearch = MutableStateFlow(false)
    val isExclusiveSearch: StateFlow<Boolean> = _isExclusiveSearch

    // Random vs newest-first result order; persisted
    private val randomOrderKey = booleanPreferencesKey("tag_search_random_order")
    private val _isRandomOrder = MutableStateFlow(false)
    val isRandomOrder: StateFlow<Boolean> = _isRandomOrder

    init {
        viewModelScope.launch {
            val stored = dataStore.data.first()[randomOrderKey] ?: false
            if (stored != _isRandomOrder.value) applyRandomOrder(stored)
        }
    }

    private fun applyRandomOrder(random: Boolean) {
        _isRandomOrder.value = random
        val current = _searchResults.value
        if (current.isNotEmpty()) {
            _searchResults.value = if (random) current.shuffled()
                                   else current.sortedByDescending { it.modifiedTime }
        }
    }

    // Bumped on every tag add/remove so TagSearchResultsGrid's per-item produceState(fileId) —
    // keyed only on fileId, which never changes — knows to re-fetch that file's tags instead of
    // keeping the pre-edit snapshot until the screen is recomposed from scratch (e.g. on reload).
    private val _tagsRefreshToken = MutableStateFlow(0)
    val tagsRefreshToken: StateFlow<Int> = _tagsRefreshToken

    private fun bumpTagsRefreshToken() {
        _tagsRefreshToken.value++
    }

    // Visible (non-hidden) tags with files — shown in the available-tags panel and autocomplete.
    val allTags: StateFlow<List<TagEntity>> = tagRepository.getVisibleTagsWithFiles()
        .map { tags -> tags.sortedBy { it.tagName } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Available-tags panel ordering and per-tag file counts (the counts also drive the count sorts).
    private val tagPanelSortKey = stringPreferencesKey(AppConstants.TAG_PANEL_SORT_PREFERENCE)

    val tagPanelSortOrder: StateFlow<TagPanelSortOrder> = dataStore.data
        .map { preferences ->
            TagPanelSortOrder.entries.firstOrNull { it.name == preferences[tagPanelSortKey] }
                ?: TagPanelSortOrder.NAME_ASC
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, TagPanelSortOrder.NAME_ASC)

    fun setTagPanelSortOrder(order: TagPanelSortOrder) {
        viewModelScope.launch { dataStore.edit { it[tagPanelSortKey] = order.name } }
    }

    val tagFileCounts: StateFlow<Map<Long, Int>> = tagRepository.getFileCountPerTag()
        .map { counts -> counts.associate { it.tagId to it.fileCount } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val panelTags: StateFlow<List<TagEntity>> =
        combine(allTags, tagFileCounts, tagPanelSortOrder) { tags, counts, order ->
            when (order) {
                TagPanelSortOrder.NAME_ASC -> tags.sortedBy { it.tagName.lowercase() }
                TagPanelSortOrder.NAME_DESC -> tags.sortedByDescending { it.tagName.lowercase() }
                TagPanelSortOrder.MOST_FILES ->
                    tags.sortedWith(compareByDescending<TagEntity> { counts[it.tagId] ?: 0 }.thenBy { it.tagName.lowercase() })
                TagPanelSortOrder.FEWEST_FILES ->
                    tags.sortedWith(compareBy<TagEntity> { counts[it.tagId] ?: 0 }.thenBy { it.tagName.lowercase() })
                // tagId is auto-increment, so a higher id means created later
                TagPanelSortOrder.NEWEST_CREATED -> tags.sortedByDescending { it.tagId }
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // ====== Search ======

    fun toggleSearchMode() {
        _isExclusiveSearch.value = !_isExclusiveSearch.value
        searchFilesByTags(currentTagNames())
    }

    fun toggleSortOrder() {
        val random = !_isRandomOrder.value
        applyRandomOrder(random)
        viewModelScope.launch { dataStore.edit { it[randomOrderKey] = random } }
    }

    fun setInitialTag(tagName: String) = addTagToSearchBar(tagName)

    /**
     * Adds/removes [tagName] in the search query. [exclude] = true adds it as a
     * "-tagName" exclusion instead of a plain match; toggling either form off is
     * exact-match, and picking the opposite form for a tag already present swaps
     * it rather than leaving both (e.g. "Dogs" -> long-press -> "-Dogs").
     */
    fun addTagToSearchBar(tagName: String, exclude: Boolean = false) {
        val current = searchQuery.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
        val targetToken = if (exclude) "-$tagName" else tagName
        val oppositeToken = if (exclude) tagName else "-$tagName"
        when {
            current.contains(targetToken) -> {
                current.remove(targetToken)
                Log.d(logTag, "Removed tag '$targetToken' from search query.")
            }
            current.contains(oppositeToken) -> {
                current.remove(oppositeToken)
                current.add(targetToken)
                Log.d(logTag, "Swapped '$oppositeToken' for '$targetToken' in search query.")
            }
            else -> {
                current.add(targetToken)
                Log.d(logTag, "Added tag '$targetToken' to search query.")
            }
        }
        searchQuery = current.joinToString(", ")
        searchFilesByTags(current)
    }

    fun updateSearchQuery(query: String) {
        searchQuery = query
        searchFilesByTags(query.split(",").map { it.trim() }.filter { it.isNotEmpty() })
    }

    /**
     * [rawTerms] are the comma-separated search-bar tokens, each possibly prefixed
     * with "-" to exclude that tag/category instead of requiring it — see
     * splitIncludeExcludeTerms and TagRepository.searchFilesByTags.
     */
    fun searchFilesByTags(rawTerms: List<String>) {
        viewModelScope.launch {
            val (includeTerms, excludeTerms) = splitIncludeExcludeTerms(rawTerms)
            if (includeTerms.isEmpty()) {
                _searchResults.value = emptyList()
                return@launch
            }
            try {
                val files = tagRepository.searchFilesByTags(
                    includeTerms = includeTerms,
                    excludeTerms = excludeTerms,
                    matchAllIncluded = _isExclusiveSearch.value
                )
                _searchResults.value = if (_isRandomOrder.value) files.shuffled()
                                       else files.sortedByDescending { it.modifiedTime }
                Log.d(logTag, "Found ${files.size} files for +$includeTerms -$excludeTerms")
            } catch (e: Exception) {
                Log.e(logTag, "Error searching files: ${e.message}", e)
                _searchResults.value = emptyList()
            }
        }
    }

    // ====== Selection ======

    fun selectAllFiles() = selectAllFiles(_searchResults.value)

    // ====== Tag operations — re-run search after each change ======

    override fun addTagToSelectedFiles(tagNames: List<String>) {
        viewModelScope.launch {
            val firstSelectedId = selectedFiles.value.firstOrNull()?.fileId
            tagNames.forEach { tag ->
                selectedFiles.value.forEach { file -> tagRepository.addTagToFile(file.fileId, tag) }
            }
            clearSelection()
            searchFilesByTags(currentTagNames())
            bumpTagsRefreshToken()
            firstSelectedId?.let { setScrollToFileId(it) }
        }
    }

    override fun addTagToSingleFile(file: FileEntity, tagNames: List<String>) {
        viewModelScope.launch {
            tagNames.forEach { tagRepository.addTagToFile(file.fileId, it) }
            searchFilesByTags(currentTagNames())
            bumpTagsRefreshToken()
            setScrollToFileId(file.fileId)
        }
    }

    // deleteTagEntirely and removeTagFromFile re-run search via onAfterTagOperation().
    override fun onAfterTagOperation() {
        searchFilesByTags(currentTagNames())
        bumpTagsRefreshToken()
    }

    // deleteSelectedFiles and moveSelectedFiles re-run search via onAfterFileOperation().
    override fun onAfterFileOperation() = searchFilesByTags(currentTagNames())

    // declared after every property the hooks use, so they are initialised before a change arrives
    init {
        reloadAfterViewerChanges(viewerController)
    }

    // ====== Helpers ======

    private fun currentTagNames(): List<String> =
        searchQuery.split(",").map { it.trim() }.filter { it.isNotEmpty() }
}
