package app.keepsake.gallery.data.enums

/**
 * Project: Keepsake
 * File: SortOrder.kt
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

enum class SortOrder(
    val field: String,
    val isAscending: Boolean
) {
    CREATED_TIME_NEWEST("createdTime", false),
    CREATED_TIME_OLDEST("createdTime", true),
    MODIFIED_TIME_NEWEST("modifiedTime", false),
    MODIFIED_TIME_OLDEST("modifiedTime", true),
    NAME_ASCENDING("name", true),
    NAME_DESCENDING("name", false),
    SIZE_LARGEST("size", false),
    SIZE_SMALLEST("size", true);
}
