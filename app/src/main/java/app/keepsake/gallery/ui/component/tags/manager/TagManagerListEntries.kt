package app.keepsake.gallery.ui.component.tags.manager

import app.keepsake.gallery.data.database.entity.TagEntity

/**
 * Project: Keepsake
 * File: TagManagerListEntries
 *
 * What the Tag Manager's list shows, in order: groups (category tags) first, then plain tags, each
 * kept in the order the filter, search and sort produced. Pure, so the layout rules can be tested.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

enum class TagManagerSection { GROUPS, TAGS }

/** Where a row sits in its section: the ends of a section get the large outer corners. */
enum class TagRowPosition { ONLY, FIRST, MIDDLE, LAST }

sealed class TagManagerListEntry {
    abstract val key: Any

    data class Header(val section: TagManagerSection) : TagManagerListEntry() {
        override val key: Any get() = "header_${section.name}"
    }

    data class Row(val tag: TagEntity, val position: TagRowPosition) : TagManagerListEntry() {
        override val key: Any get() = tag.tagId
    }
}

/**
 * Splits [tags] (already filtered and sorted) into a groups section and a tags section. Headers are
 * shown only when both sections have rows; with one kind only, the list is one card without a header.
 */
fun buildTagManagerEntries(tags: List<TagEntity>): List<TagManagerListEntry> {
    val (groups, plainTags) = tags.partition { it.isCategory }
    val showHeaders = groups.isNotEmpty() && plainTags.isNotEmpty()
    return buildList {
        listOf(TagManagerSection.GROUPS to groups, TagManagerSection.TAGS to plainTags).forEach { (section, rows) ->
            if (rows.isEmpty()) return@forEach
            if (showHeaders) add(TagManagerListEntry.Header(section))
            rows.forEachIndexed { index, tag ->
                add(TagManagerListEntry.Row(tag, rowPosition(index, rows.size)))
            }
        }
    }
}

/** The tag ids of the rows between list indices [fromIndex] and [toIndex] (either order), headers skipped. */
fun List<TagManagerListEntry>.tagIdsBetween(fromIndex: Int, toIndex: Int): List<Long> {
    if (isEmpty()) return emptyList()
    val first = minOf(fromIndex, toIndex).coerceAtLeast(0)
    val last = maxOf(fromIndex, toIndex).coerceAtMost(lastIndex)
    if (first > last) return emptyList()
    return slice(first..last).filterIsInstance<TagManagerListEntry.Row>().map { it.tag.tagId }
}

/**
 * Which of [paletteSize] badge colours a tag gets: derived from its name, so a tag keeps its colour
 * across starts, sorts and renames that only change letter case.
 */
fun tagBadgeColorIndex(tagName: String, paletteSize: Int): Int =
    Math.floorMod(tagName.lowercase().hashCode(), paletteSize)

private fun rowPosition(index: Int, count: Int): TagRowPosition = when {
    count == 1 -> TagRowPosition.ONLY
    index == 0 -> TagRowPosition.FIRST
    index == count - 1 -> TagRowPosition.LAST
    else -> TagRowPosition.MIDDLE
}
