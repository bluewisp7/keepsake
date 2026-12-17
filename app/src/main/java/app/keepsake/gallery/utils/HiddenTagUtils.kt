package app.keepsake.gallery.utils

/**
 * Project: Keepsake
 * File: HiddenTagUtils
 *
 * A tag is considered hidden when its name (trimmed, case-insensitive) matches:
 *   "hidden"          — the default hidden group
 *   "hidden1"–"hidden9" — numbered independent hidden groups
 *   "hidden_*"        — free-form named hidden groups
 *
 * License:
 * This code is licensed under MIT License.
 */

private val HIDDEN_PATTERN = Regex("^hidden(_.*|[1-9])?$", RegexOption.IGNORE_CASE)

fun String.matchesHiddenPattern(): Boolean = HIDDEN_PATTERN.matches(this.trim())
