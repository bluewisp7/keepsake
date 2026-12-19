package app.keepsake.gallery.ui.component.help

import java.text.Normalizer
import java.util.Locale

/**
 * Project: Keepsake
 * File: HelpSearch
 *
 * Filters Help topics by a typed query. Pure: strings come through [resolve], so the tests can
 * pass a map instead of Android resources.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
object HelpSearch {

    /**
     * Topics whose title, summary or body hold every word of [query] (case and accents ignored,
     * any order). A query word matches the start of a word in the text, so "pin" finds "PIN" and
     * "pinch" but not "typing". Topics whose title holds every word come first, then those whose
     * summary does, then body-only matches; the order within each rank is the topics' own.
     * A blank query returns [topics] unchanged.
     */
    fun filter(topics: List<HelpTopic>, query: String, resolve: (Int) -> String): List<HelpTopic> {
        val words = tokens(query)
        if (words.isEmpty()) return topics
        return topics
            .mapNotNull { topic ->
                val title = tokens(resolve(topic.titleRes))
                val summary = tokens(resolve(topic.summaryRes))
                val all = topic.textResources.flatMap { tokens(resolve(it)) }
                when {
                    title.hasAll(words) -> topic to 0
                    summary.hasAll(words) -> topic to 1
                    all.hasAll(words) -> topic to 2
                    else -> null
                }
            }
            .sortedBy { it.second }
            .map { it.first }
    }

    private fun tokens(text: String): List<String> = normalize(text).split(NON_WORD).filter { it.isNotEmpty() }

    private fun List<String>.hasAll(words: List<String>): Boolean =
        words.all { word -> any { token -> token.startsWith(word) } }

    // "Café  Tags" -> "cafe tags": strips accents and collapses whitespace
    internal fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(DIACRITICS, "")
            .lowercase(Locale.ROOT)
            .replace(WHITESPACE, " ")
            .trim()

    private val DIACRITICS = Regex("\\p{Mn}+")
    private val WHITESPACE = Regex("\\s+")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
}
