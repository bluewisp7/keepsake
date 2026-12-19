package app.keepsake.gallery.ui.component.help

/**
 * Project: Keepsake
 * File: HelpTopics
 *
 * Every Help page. To add one: write its strings in strings_help.xml, add a [HelpTopic] below in
 * the category it belongs to (the list order is the order on the Help home) and, if it needs a
 * new picture, a [HelpIllustration] entry with its composable. When a feature changes, update
 * its topic: the text must stay true to the app.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
object HelpTopics {

    val all: List<HelpTopic> = emptyList()

    fun byId(id: String): HelpTopic? = all.firstOrNull { it.id == id }
}
