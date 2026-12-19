package app.keepsake.gallery.data.repository

import app.keepsake.gallery.data.database.entity.FileTagLink
import app.keepsake.gallery.data.database.entity.TagEntity

/**
 * Project: Keepsake
 * File: CommonTags
 *
 * Pure part of "which tags do these files all carry", used by the add-tag dialog to show what the
 * target files already have. TagRepository feeds it from Room in chunks.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** Tags carried by every one of [fileIds], given every [links] row for those files; sorted by name. */
fun commonTagsOf(fileIds: Collection<String>, links: List<FileTagLink>): List<TagEntity> {
    val wantedIds = fileIds.toSet()
    if (wantedIds.isEmpty()) return emptyList()
    return links
        .filter { it.fileId in wantedIds }
        .groupBy { it.tag.tagId }
        .filterValues { tagLinks -> tagLinks.mapTo(HashSet()) { it.fileId }.size == wantedIds.size }
        .map { (_, tagLinks) -> tagLinks.first().tag }
        .sortedBy { it.tagName.lowercase() }
}

/** Tags of [first] that are also in [second] (by tagId), keeping [first]'s order. */
fun intersectTags(first: List<TagEntity>, second: List<TagEntity>): List<TagEntity> {
    val secondIds = second.mapTo(HashSet()) { it.tagId }
    return first.filter { it.tagId in secondIds }
}
