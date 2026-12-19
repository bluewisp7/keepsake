package app.keepsake.gallery.ui.base

import app.keepsake.gallery.data.repository.move.MoveClash

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/**
 * A name clash in a move, as the conflict dialog shows it. [clashesLeft] counts this clash and the
 * unanswered ones after it, [replaceableLeft] how many of those allow replace, and
 * [tagsLostByReplacing] the tags the existing file would take with it if replaced.
 */
data class MoveConflictPrompt(
    val clash: MoveClash,
    val destinationName: String,
    val clashesLeft: Int,
    val replaceableLeft: Int,
    val tagsLostByReplacing: Int
)
