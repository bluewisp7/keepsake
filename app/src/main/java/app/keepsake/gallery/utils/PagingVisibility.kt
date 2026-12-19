package app.keepsake.gallery.utils

/**
 * Project: Keepsake
 * File: PagingVisibility
 *
 * Pure helper for paged lists with placeholders: tells whether any row in the viewport is still
 * waiting for its page, which is what a fast-scroll jump leaves behind.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
object PagingVisibility {

    /**
     * True when at least one of the [visibleIndices] is inside the list ([itemCount]) but not loaded.
     * Indices past [itemCount] (footer items) are ignored; an empty viewport waits for nothing.
     * [isLoaded] must not trigger a load (use peek, not get).
     */
    fun hasUnloadedItem(visibleIndices: Iterable<Int>, itemCount: Int, isLoaded: (Int) -> Boolean): Boolean =
        visibleIndices.any { it in 0 until itemCount && !isLoaded(it) }
}
