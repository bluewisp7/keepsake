package app.keepsake.gallery.ui.component.tags.search

import app.keepsake.gallery.data.repository.LibraryFiles
import app.keepsake.gallery.utils.dataOrDefaults
import app.keepsake.gallery.utils.editOrLog
import app.keepsake.gallery.utils.AppStrings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.repository.SavedSearch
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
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
    libraryFiles: LibraryFiles,
    appStrings: AppStrings,
    private val savedStateHandle: SavedStateHandle,
    private val dataStore: DataStore<Preferences>,
    viewerController: ViewerController,
    private val savedSearchHandOver: SavedSearchHandOver
) : BaseFileSelectionViewModel(fileRepository, directoryRepository, tagRepository, libraryFiles, appStrings) {

    private val gridViewKey = booleanPreferencesKey(AppConstants.FILE_LIST_GRID_VIEW)

    /** Grid or list; null until the stored choice is read, so neither is drawn only to be swapped. */
    val isGridView: StateFlow<Boolean?> = dataStore.dataOrDefaults(logTag).map { it[gridViewKey] ?: false }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setGridView(enabled: Boolean) {
        viewModelScope.launch { dataStore.editOrLog(logTag) { it[gridViewKey] = enabled } }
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
            val stored = dataStore.dataOrDefaults(logTag).first()[randomOrderKey] ?: false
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

    val tagPanelSortOrder: StateFlow<TagPanelSortOrder> = dataStore.dataOrDefaults(logTag)
        .map { preferences ->
            TagPanelSortOrder.entries.firstOrNull { it.name == preferences[tagPanelSortKey] }
                ?: TagPanelSortOrder.NAME_ASC
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, TagPanelSortOrder.NAME_ASC)

    fun setTagPanelSortOrder(order: TagPanelSortOrder) {
        viewModelScope.launch { dataStore.editOrLog(logTag) { it[tagPanelSortKey] = order.name } }
    }

    val tagFileCounts: StateFlow<Map<Long, Int>> = libraryFiles.fileCountPerTag()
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

    private var searchJob: Job? = null

    fun toggleSearchMode() {
        _isExclusiveSearch.value = !_isExclusiveSearch.value
        searchFilesByTags(currentTagNames())
    }

    fun toggleSortOrder() {
        val random = !_isRandomOrder.value
        applyRandomOrder(random)
        viewModelScope.launch { dataStore.editOrLog(logTag) { it[randomOrderKey] = random } }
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
     *
     * A new search replaces the running one, so an older, slower search cannot overwrite its results.
     */
    fun searchFilesByTags(rawTerms: List<String>) {
        searchJob?.cancel()
        val (includeTerms, excludeTerms) = splitIncludeExcludeTerms(rawTerms)
        if (includeTerms.isEmpty()) {
            _searchResults.value = emptyList()
            return
        }
        searchJob = viewModelScope.launch {
            try {
                val files = libraryFiles.searchFilesByTags(
                    includeTerms = includeTerms,
                    excludeTerms = excludeTerms,
                    matchAllIncluded = _isExclusiveSearch.value
                )
                _searchResults.value = if (_isRandomOrder.value) files.shuffled()
                                       else files.sortedByDescending { it.modifiedTime }
                Log.d(logTag, "Found ${files.size} files for +$includeTerms -$excludeTerms")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(logTag, "Error searching files: ${e.message}", e)
                _searchResults.value = emptyList()
            }
        }
    }

    // ====== Saved searches ======

    private val _queryVersion = MutableStateFlow(0)

    /** Bumped when the query is replaced from outside the search bar (a saved search), so the bar reloads its text. */
    val queryVersion: StateFlow<Int> = _queryVersion

    /** The current query as a saved search would store it; null while it has no include term. */
    fun currentSavedSearchQuery(): SavedSearchQuery? {
        val (includeTerms, excludeTerms) = splitIncludeExcludeTerms(currentTagNames())
        if (includeTerms.isEmpty()) return null
        return SavedSearchQuery(includeTerms, excludeTerms, _isExclusiveSearch.value)
    }

    /** Replaces the query, AND/OR mode included, with [search] and runs it. */
    fun applySavedSearch(search: SavedSearch) {
        clearSelection()
        _isExclusiveSearch.value = search.matchAll
        val terms = search.includeTerms + search.excludeTerms.map { "-$it" }
        searchQuery = terms.joinToString(", ")
        searchFilesByTags(terms)
        _queryVersion.value++
    }

    // ====== Selection ======

    fun selectAllFiles() = selectAllFiles(_searchResults.value)

    // ====== Tag operations — re-run search after each change ======

    // adding tags re-runs the search through onAfterTagOperation(), then scrolls back to the tagged file
    override fun onFilesTagged(firstFileId: String) = setScrollToFileId(firstFileId)

    // tag add/remove and deleteTagEntirely re-run search via onAfterTagOperation().
    override fun onAfterTagOperation() {
        searchFilesByTags(currentTagNames())
        bumpTagsRefreshToken()
    }

    override fun removeFromView(isGone: (FileEntity) -> Boolean) {
        super.removeFromView(isGone)
        if (_searchResults.value.any(isGone)) _searchResults.value = _searchResults.value.filterNot(isGone)
    }

    // deleteSelectedFiles and moveSelectedFiles re-run search via onAfterFileOperation().
    override fun onAfterFileOperation() = searchFilesByTags(currentTagNames())

    // declared after every property the hooks use, so they are initialised before a change arrives
    init {
        reloadAfterViewerChanges(viewerController)
        reloadAfterEncryptedMoves()
        viewModelScope.launch {
            savedSearchHandOver.pending.filterNotNull().collect {
                savedSearchHandOver.take()?.let(::applySavedSearch)
            }
        }
    }

    // ====== Helpers ======

    private fun currentTagNames(): List<String> =
        searchQuery.split(",").map { it.trim() }.filter { it.isNotEmpty() }
}
