package app.keepsake.gallery.ui.viewmodel

/**
 * Project: Keepsake
 * File: TagsViewModel
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import androidx.lifecycle.viewModelScope
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.repository.RecentTagsRepository
import app.keepsake.gallery.data.repository.TagRepository
import app.keepsake.gallery.ui.base.BaseViewModel
import app.keepsake.gallery.utils.AppConstants
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TagsViewModel @Inject constructor(
    private val tagRepository: TagRepository,
    private val recentTagsRepository: RecentTagsRepository,
) : BaseViewModel() {

    // All tags — includes hidden. Used by Tag Manager.
    val allTags: StateFlow<List<TagEntity>> = tagRepository.getAllTags()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Only non-hidden tags. Used for AddTagDialog suggestions.
    val visibleTags: StateFlow<List<TagEntity>> = tagRepository.getVisibleTags()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Recent tag names, newest first (consumers compare case-insensitively).
    val recentTagNames: StateFlow<List<String>> = recentTagsRepository.recentTagNames
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Candidate pool for one-tap suggestions: recent tags first (names that no longer exist or are
    // hidden are dropped), then most-used to fill, distinct by tagId. The pool is deliberately larger
    // than the chip cap so the dialog can still fill its row after hiding already-added tags.
    val suggestedTags: StateFlow<List<TagEntity>> = combine(
        recentTagNames,
        visibleTags,
        tagRepository.getMostUsedVisibleTags(SUGGESTION_POOL_SIZE)
    ) { recentNames, visible, mostUsed ->
        val visibleByLowercaseName = visible.associateBy { it.tagName.lowercase() }
        val recent = recentNames.mapNotNull { visibleByLowercaseName[it.lowercase()] }
        (recent + mostUsed)
            .distinctBy { it.tagId }
            .take(SUGGESTION_POOL_SIZE)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Non-hidden tags every one of [fileIds] already carries (AddTagDialog's "already on" row). */
    suspend fun loadTagsCommonToFiles(fileIds: Set<String>): List<TagEntity> =
        if (fileIds.isEmpty()) emptyList() else tagRepository.getVisibleTagsCommonToFiles(fileIds)

    fun recordRecentTags(tagNames: List<String>) {
        viewModelScope.launch { recentTagsRepository.recordRecentTags(tagNames) }
    }

    private companion object {
        const val SUGGESTION_POOL_SIZE = AppConstants.MAX_RECENT_TAGS + AppConstants.MAX_SUGGESTED_TAG_CHIPS
    }

}
