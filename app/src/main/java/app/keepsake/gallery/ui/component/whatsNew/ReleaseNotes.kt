package app.keepsake.gallery.ui.component.whatsNew

/**
 * Project: Keepsake
 * File: ReleaseNotes
 *
 * Splits a `whats_new_<versionCode>` text into its groups. Pure, so it is unit-tested.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** One group of changes; [title] is null for entries that come before any group title. */
data class ReleaseNotesGroup(val title: String?, val entries: List<String>)

private const val ENTRY_PREFIX = "•"

/** A line starting with a bullet is an entry; any other line is the title of the entries after it. */
fun parseReleaseNotes(text: String): List<ReleaseNotesGroup> {
    val groups = mutableListOf<Pair<String?, MutableList<String>>>()
    text.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
        if (line.startsWith(ENTRY_PREFIX)) {
            if (groups.isEmpty()) groups += null to mutableListOf()
            groups.last().second += line.removePrefix(ENTRY_PREFIX).trim()
        } else {
            groups += line to mutableListOf()
        }
    }
    return groups.filter { it.second.isNotEmpty() }.map { (title, entries) -> ReleaseNotesGroup(title, entries) }
}
