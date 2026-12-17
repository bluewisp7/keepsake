package app.keepsake.gallery.utils

/**
 * Project: Keepsake
 * File: TagSearchQueryUtils
 *
 * Search-by-tags query terms are comma-separated tag/category names (see
 * TagSearchBar). Any term prefixed with "-" (e.g. "-Dogs", "- Dogs") excludes
 * matches instead of requiring them — see TagRepository.searchFilesByTags.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** True if [term] (already trimmed) is an exclusion, e.g. "-Dogs". */
fun isExcludeTerm(term: String): Boolean = term.startsWith("-")

/** Strips a leading "-" (and any space right after it) from an exclusion term. */
fun excludeTermName(term: String): String = term.removePrefix("-").trim()

/**
 * Splits raw, comma-separated search terms (each already trimmed, "-"-prefixed
 * ones meaning exclude) into (includeNames, excludeNames).
 */
fun splitIncludeExcludeTerms(terms: List<String>): Pair<List<String>, List<String>> {
    val include = mutableListOf<String>()
    val exclude = mutableListOf<String>()
    terms.forEach { term ->
        if (isExcludeTerm(term)) {
            val name = excludeTermName(term)
            if (name.isNotEmpty()) exclude.add(name)
        } else if (term.isNotEmpty()) {
            include.add(term)
        }
    }
    return include to exclude
}
