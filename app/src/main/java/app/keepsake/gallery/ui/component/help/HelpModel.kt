package app.keepsake.gallery.ui.component.help

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import app.keepsake.gallery.R

/**
 * Project: Keepsake
 * File: HelpModel
 *
 * The Help screen's content as data: a topic is a list of blocks, every text a string resource,
 * so a new page is one more [HelpTopic] in HelpTopics and its strings in strings_help.xml.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** The groups of the Help home, in the order they are shown. */
enum class HelpCategory(@StringRes val titleRes: Int) {
    TAGS(R.string.help_category_tags),
    VIEWING(R.string.help_category_viewing),
    LIBRARY(R.string.help_category_library),
    PRIVACY(R.string.help_category_privacy),
    ABOUT(R.string.help_category_about),
}

/**
 * One page of Help. [id] is the `help/{topicId}` route argument, so it must stay stable and
 * unique (HelpTopicsTest checks it).
 */
data class HelpTopic(
    val id: String,
    @StringRes val titleRes: Int,
    @StringRes val summaryRes: Int,
    val icon: ImageVector,
    val category: HelpCategory,
    val blocks: List<HelpBlock>,
)

/** A piece of a topic page, top to bottom. */
sealed interface HelpBlock {
    /** A small section title inside the page. */
    data class Heading(@StringRes val textRes: Int) : HelpBlock

    /** A short paragraph of body text. */
    data class Paragraph(@StringRes val textRes: Int) : HelpBlock

    /** A tonal callout, like the first-run screen's tip card; [titleRes] is optional. */
    data class Tip(@StringRes val textRes: Int, @StringRes val titleRes: Int? = null) : HelpBlock

    /** A drawn picture (see HelpIllustrations) with a one-line caption under it. */
    data class Illustration(val kind: HelpIllustration, @StringRes val captionRes: Int) : HelpBlock

    /** Numbered steps, one string each. */
    data class Steps(val stepRes: List<Int>) : HelpBlock

    /** One version of the changelog as a card; [notesRes] is its `whats_new_<versionCode>` string. */
    data class Release(
        val versionName: String,
        @StringRes val dateRes: Int,
        @StringRes val notesRes: Int,
    ) : HelpBlock
}

/** Every string resource a block shows, in reading order; used by search and by the tests. */
val HelpBlock.textResources: List<Int>
    get() = when (this) {
        is HelpBlock.Heading -> listOf(textRes)
        is HelpBlock.Paragraph -> listOf(textRes)
        is HelpBlock.Tip -> listOfNotNull(titleRes, textRes)
        is HelpBlock.Illustration -> listOf(captionRes)
        is HelpBlock.Steps -> stepRes
        is HelpBlock.Release -> listOf(dateRes, notesRes)
    }

/** Every string resource of a topic: title, summary and all its blocks. */
val HelpTopic.textResources: List<Int>
    get() = listOf(titleRes, summaryRes) + blocks.flatMap { it.textResources }
