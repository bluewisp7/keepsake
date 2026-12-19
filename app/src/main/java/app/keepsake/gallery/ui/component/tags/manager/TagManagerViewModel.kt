package app.keepsake.gallery.ui.component.tags.manager

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.viewModelScope
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.database.entity.TagGroupCrossRef
import app.keepsake.gallery.data.repository.RecentTagsRepository
import app.keepsake.gallery.data.repository.SavedSearchRepository
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.ui.base.BaseViewModel
import app.keepsake.gallery.utils.AppConstants
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class TagFilter { ALL, HIDDEN, UNUSED }
enum class TagSortOrder { NAME_ASC, NAME_DESC, COUNT_DESC, COUNT_ASC }

@HiltViewModel
class TagManagerViewModel @Inject constructor(
    private val tagRepository: TagRepository,
    private val recentTagsRepository: RecentTagsRepository,
    private val savedSearchRepository: SavedSearchRepository,
    private val dataStore: DataStore<Preferences>
) : BaseViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _activeFilter = MutableStateFlow(TagFilter.ALL)
    val activeFilter: StateFlow<TagFilter> = _activeFilter

    // Persisted sort order; the list waits for the stored value
    private val sortOrderKey = stringPreferencesKey("tag_manager_sort_order")
    private val _sortOrder: Flow<TagSortOrder> = dataStore.data
        .map { prefs -> TagSortOrder.entries.firstOrNull { it.name == prefs[sortOrderKey] } ?: TagSortOrder.NAME_ASC }
        .distinctUntilChanged()
    val sortOrder: StateFlow<TagSortOrder> = _sortOrder
        .stateIn(viewModelScope, SharingStarted.Eagerly, TagSortOrder.NAME_ASC)

    /** All tags (including hidden). Source of truth for the manager. */
    private val allTagsFlow = tagRepository.getAllTags()

    /** Every tag, ignoring the manager's filter/search — pickers (merge, category members) need the full set. */
    val allTags: StateFlow<List<TagEntity>> = allTagsFlow
        .map { tags -> tags.sortedBy { it.tagName.lowercase() } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Per-tag file counts from the cross-ref table. */
    val fileCountPerTag: StateFlow<Map<Long, Int>> = tagRepository.getFileCountPerTag()
        .combine(allTagsFlow) { counts, _ ->
            counts.associate { it.tagId to it.fileCount }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** The list shown in the UI — filtered by active filter/search query, then sorted. */
    val filteredTags: StateFlow<List<TagEntity>> =
        combine(allTagsFlow, fileCountPerTag, _searchQuery, _activeFilter, _sortOrder) {
                all, counts, query, filter, sort ->
            val base = when (filter) {
                TagFilter.ALL -> all
                TagFilter.HIDDEN -> all.filter { it.isHidden }
                TagFilter.UNUSED -> all.filter { (counts[it.tagId] ?: 0) == 0 }
            }
            val searched = if (query.isBlank()) base
                           else base.filter { it.tagName.contains(query.trim(), ignoreCase = true) }
            when (sort) {
                TagSortOrder.NAME_ASC -> searched.sortedBy { it.tagName.lowercase() }
                TagSortOrder.NAME_DESC -> searched.sortedByDescending { it.tagName.lowercase() }
                TagSortOrder.COUNT_DESC -> searched.sortedByDescending { counts[it.tagId] ?: 0 }
                TagSortOrder.COUNT_ASC -> searched.sortedBy { counts[it.tagId] ?: 0 }
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun setSearchQuery(query: String) { _searchQuery.value = query }
    fun setFilter(filter: TagFilter) { _activeFilter.value = filter }
    fun setSortOrder(order: TagSortOrder) {
        viewModelScope.launch { dataStore.edit { it[sortOrderKey] = order.name } }
    }

    fun deleteTag(tag: TagEntity) {
        viewModelScope.launch { tagRepository.deleteTagEntirely(tag) }
    }

    fun renameTag(tagId: Long, newName: String) {
        viewModelScope.launch {
            val oldName = allTags.value.firstOrNull { it.tagId == tagId }?.tagName
            tagRepository.renameTag(tagId, newName)
            // saved searches name their tags, so they follow the rename
            if (oldName != null) savedSearchRepository.renameTerm(oldName, newName)
        }
    }

    fun mergeTags(sourceTagId: Long, targetTagId: Long) {
        viewModelScope.launch { tagRepository.mergeTags(sourceTagId, targetTagId) }
    }

    fun deleteTags(tags: List<TagEntity>) {
        viewModelScope.launch { tags.forEach { tagRepository.deleteTagEntirely(it) } }
    }

    /** Merges every source into [targetTagId] one after another; the target itself is skipped. */
    fun mergeTagsInto(sourceTagIds: List<Long>, targetTagId: Long) {
        viewModelScope.launch {
            sourceTagIds.filter { it != targetTagId }.forEach { tagRepository.mergeTags(it, targetTagId) }
        }
    }

    // ── Tag categories ───────────────────────────────────────────────────────

    /** All tags flagged as a category, for the "group into…" picker. */
    val categories: StateFlow<List<TagEntity>> = tagRepository.getCategoryTags()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * Categories offered as quick picks: most recently grouped-into first (DataStore history),
     * then newest-created (highest tagId) to fill — categories made before the history existed
     * have no recorded recency.
     */
    val quickCategories: StateFlow<List<TagEntity>> =
        combine(categories, recentTagsRepository.recentCategoryNames) { all, recentNames ->
            val byName = all.associateBy { it.tagName.lowercase() }
            val recent = recentNames.mapNotNull { byName[it.lowercase()] }
            (recent + all.sortedByDescending { it.tagId })
                .distinctBy { it.tagId }
                .take(AppConstants.QUICK_CATEGORY_COUNT)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Every (category, member) pair, so dialogs can show which categories a tag already sits in. */
    val categoryMemberships: StateFlow<List<TagGroupCrossRef>> = tagRepository.getAllCategoryMemberships()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Per-category member counts, shown next to the folder indicator. */
    val memberCountPerCategory: StateFlow<Map<Long, Int>> = tagRepository.getMemberCountPerCategory()
        .map { counts -> counts.associate { it.categoryTagId to it.memberCount } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _groupError = MutableStateFlow<String?>(null)
    val groupError: StateFlow<String?> = _groupError

    fun clearGroupError() {
        _groupError.value = null
    }

    /** Members of [categoryTagId], sorted by name — collected live by the members dialog. */
    fun getCategoryMembers(categoryTagId: Long): Flow<List<TagEntity>> =
        tagRepository.getCategoryMembers(categoryTagId)

    /**
     * Groups [tag] under a category named [categoryName], creating the category
     * tag if it doesn't exist yet (or promoting an existing plain tag with that
     * name). Surfaces a cycle/self-membership failure via [groupError].
     */
    fun groupTagIntoCategory(tag: TagEntity, categoryName: String) {
        viewModelScope.launch {
            try {
                val category = tagRepository.getOrCreateCategoryTag(categoryName)
                tagRepository.addTagToCategory(category.tagId, tag.tagId)
                recentTagsRepository.recordRecentCategory(category.tagName)
            } catch (e: IllegalArgumentException) {
                _groupError.value = e.message
            }
        }
    }

    /**
     * Groups every tag in [tags] under one category named [categoryName]. A tag that can't join
     * (the category itself, or a cycle) is skipped; the first failure is surfaced via [groupError].
     */
    fun groupTagsIntoCategory(tags: List<TagEntity>, categoryName: String) {
        viewModelScope.launch {
            val category = tagRepository.getOrCreateCategoryTag(categoryName)
            var firstError: String? = null
            tags.forEach { tag ->
                try {
                    tagRepository.addTagToCategory(category.tagId, tag.tagId)
                } catch (e: IllegalArgumentException) {
                    if (firstError == null) firstError = e.message
                }
            }
            recentTagsRepository.recordRecentCategory(category.tagName)
            firstError?.let { _groupError.value = it }
        }
    }

    fun removeTagFromCategory(categoryTagId: Long, memberTagId: Long) {
        viewModelScope.launch { tagRepository.removeTagFromCategory(categoryTagId, memberTagId) }
    }
}
