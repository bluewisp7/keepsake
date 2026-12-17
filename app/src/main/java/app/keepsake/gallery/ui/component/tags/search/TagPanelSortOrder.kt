package app.keepsake.gallery.ui.component.tags.search

import androidx.annotation.StringRes
import app.keepsake.gallery.R

/**
 * Project: Keepsake
 * File: TagPanelSortOrder
 *
 * Ordering of the Available Tags panel in Search by Tags. The choice is persisted in DataStore
 * by its enum name, so renaming an entry resets users to the default.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
enum class TagPanelSortOrder(@StringRes val labelRes: Int, val showsFileCount: Boolean = false) {
    NAME_ASC(R.string.sort_name_asc),
    NAME_DESC(R.string.sort_name_desc),
    MOST_FILES(R.string.sort_count_desc, showsFileCount = true),
    FEWEST_FILES(R.string.sort_count_asc, showsFileCount = true),
    NEWEST_CREATED(R.string.sort_newest_created)
}
