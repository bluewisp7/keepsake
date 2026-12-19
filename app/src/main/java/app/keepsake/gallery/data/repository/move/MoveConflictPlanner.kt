package app.keepsake.gallery.data.repository.move

import java.util.Locale

/**
 * Project: Keepsake
 *
 * Decides, before anything is moved, what happens to each item of a move whose name is already
 * taken in the destination folder. Pure, so the rules are unit tested without disk or Room; the
 * repositories carry out the resulting steps.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** One file or folder the user wants to move. [key] identifies it (its current path). */
data class MoveCandidate(
    val key: String,
    val name: String,
    val parentPath: String?,
    val isDirectory: Boolean
)

/** Something already in the destination folder (on disk or as a library row). */
data class DestinationEntry(val name: String, val isDirectory: Boolean)

enum class ConflictChoice { KEEP_BOTH, REPLACE, SKIP }

/**
 * [candidate]'s name is taken by [existingName] in the destination. [withIncoming] means an earlier
 * item of this same move takes it, not something that was there before.
 */
data class MoveClash(
    val candidate: MoveCandidate,
    val existingName: String,
    val existingIsDirectory: Boolean,
    val withIncoming: Boolean,
    val keepBothName: String
) {
    // only a file over a file that was already there: replacing a folder would delete a whole
    // subtree, and replacing an item of this same move would delete what the user is moving
    val allowsReplace: Boolean get() = !candidate.isDirectory && !existingIsDirectory && !withIncoming

    fun allows(choice: ConflictChoice): Boolean = choice != ConflictChoice.REPLACE || allowsReplace
}

sealed interface MoveStep {
    val key: String

    /** Move under [targetName]: the item's own name, or a free "name (n)" for keep both. */
    data class Move(override val key: String, val targetName: String) : MoveStep

    /** Delete the entry named [existingName] in the destination, then move the item in under its own name. */
    data class Replace(override val key: String, val existingName: String) : MoveStep

    data class Skip(override val key: String) : MoveStep
}

sealed interface MovePlan {
    /**
     * [clash] needs an answer. [clashesLeft] counts it and the clashes after it that have no answer
     * yet; [replaceableLeft] how many of those allow replace (for "apply to all").
     */
    data class NeedsDecision(val clash: MoveClash, val clashesLeft: Int, val replaceableLeft: Int) : MovePlan

    /** Every item has a step, in the order the candidates were given. Items already in the destination get none. */
    data class Ready(val steps: List<MoveStep>) : MovePlan
}

object MoveConflictPlanner {

    /**
     * Plans moving [candidates] into the folder at [destinationPath], which holds [destination].
     * [decisions] are the answers given so far, by candidate key; [defaultChoice] is an "apply to
     * all" answer, used for unanswered clashes that allow it. Call again with each new answer until
     * the result is [MovePlan.Ready].
     */
    fun plan(
        candidates: List<MoveCandidate>,
        destinationPath: String,
        destination: Collection<DestinationEntry>,
        decisions: Map<String, ConflictChoice>,
        defaultChoice: ConflictChoice? = null
    ): MovePlan {
        val firstPass = walk(candidates, destinationPath, destination, decisions, defaultChoice, fallback = null)
        val clash = firstPass.firstUndecided ?: return MovePlan.Ready(firstPass.steps)
        // what is still open, if every unanswered clash were answered "keep both" (always allowed)
        val preview = walk(candidates, destinationPath, destination, decisions, defaultChoice, ConflictChoice.KEEP_BOTH)
        return MovePlan.NeedsDecision(
            clash = clash,
            clashesLeft = preview.undecided.size,
            replaceableLeft = preview.undecided.count { it.allowsReplace }
        )
    }

    /**
     * The first "base (n).ext" not in [takenNames] (compared ignoring case, as shared storage does),
     * counting on from a " (n)" the name already ends with. Folders keep dots in their name.
     */
    fun nextFreeName(name: String, takenNames: Collection<String>, isDirectory: Boolean = false): String {
        val taken = takenNames.mapTo(HashSet()) { it.lowercase(Locale.ROOT) }
        val dot = if (isDirectory) -1 else name.lastIndexOf('.')
        // a leading dot (".nomedia") starts the name, it is not an extension
        val (stem, extension) = if (dot > 0) name.substring(0, dot) to name.substring(dot) else name to ""
        val numbered = NUMBER_SUFFIX.find(stem)
        val base = numbered?.let { stem.substring(0, it.range.first) } ?: stem
        var number = numbered?.groupValues?.get(1)?.toIntOrNull()?.plus(1) ?: 1
        while (true) {
            val candidate = "$base ($number)$extension"
            if (candidate.lowercase(Locale.ROOT) !in taken) return candidate
            number++
        }
    }

    private val NUMBER_SUFFIX = Regex(""" \((\d{1,9})\)$""")

    private class Occupant(val name: String, val isDirectory: Boolean, val incoming: Boolean)

    private class Walk(val steps: List<MoveStep>, val undecided: List<MoveClash>) {
        val firstUndecided: MoveClash? get() = undecided.firstOrNull()
    }

    // with fallback == null the walk stops at the first unanswered clash; otherwise it answers it
    // with fallback and goes on, collecting every unanswered clash
    private fun walk(
        candidates: List<MoveCandidate>,
        destinationPath: String,
        destination: Collection<DestinationEntry>,
        decisions: Map<String, ConflictChoice>,
        defaultChoice: ConflictChoice?,
        fallback: ConflictChoice?
    ): Walk {
        val occupied = HashMap<String, Occupant>()
        destination.forEach { occupied[it.name.lowercase(Locale.ROOT)] = Occupant(it.name, it.isDirectory, incoming = false) }
        val steps = mutableListOf<MoveStep>()
        val undecided = mutableListOf<MoveClash>()

        fun occupy(name: String, isDirectory: Boolean) {
            occupied[name.lowercase(Locale.ROOT)] = Occupant(name, isDirectory, incoming = true)
        }

        for (candidate in candidates) {
            // already there: nothing to move, and its name is in the destination list
            if (candidate.parentPath == destinationPath) continue

            val occupant = occupied[candidate.name.lowercase(Locale.ROOT)]
            if (occupant == null) {
                steps += MoveStep.Move(candidate.key, candidate.name)
                occupy(candidate.name, candidate.isDirectory)
                continue
            }

            val clash = MoveClash(
                candidate = candidate,
                existingName = occupant.name,
                existingIsDirectory = occupant.isDirectory,
                withIncoming = occupant.incoming,
                keepBothName = nextFreeName(candidate.name, occupied.values.map { it.name }, candidate.isDirectory)
            )
            var choice = decisions[candidate.key]?.takeIf(clash::allows)
                ?: defaultChoice?.takeIf(clash::allows)
            if (choice == null) {
                undecided += clash
                if (fallback == null) return Walk(steps, undecided)
                choice = fallback
            }

            when (choice) {
                ConflictChoice.KEEP_BOTH -> {
                    steps += MoveStep.Move(candidate.key, clash.keepBothName)
                    occupy(clash.keepBothName, candidate.isDirectory)
                }
                ConflictChoice.REPLACE -> {
                    steps += MoveStep.Replace(candidate.key, occupant.name)
                    occupy(candidate.name, candidate.isDirectory)
                }
                ConflictChoice.SKIP -> steps += MoveStep.Skip(candidate.key)
            }
        }
        return Walk(steps, undecided)
    }
}
