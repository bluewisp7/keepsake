package app.keepsake.gallery.utils

/**
 * Project: Keepsake
 * File: FileNameEllipsis
 *
 * Shortens a file name in the middle so its extension stays readable:
 * "holiday_at_the_lake_2024.mp4" becomes "holiday_at...mp4" instead of
 * "holiday_at_the_lake...". Pure, so it is unit-tested; FileNameText does the measuring.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
object FileNameEllipsis {

    const val ELLIPSIS = "..."

    /** Longest extension treated as one; anything longer is just part of the name. */
    private const val MAX_EXTENSION_LENGTH = 5

    /** The extension without its dot, or null when the name has none (or a dot file like ".nomedia"). */
    fun extensionOf(name: String): String? {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return null
        if (name.lastIndexOf('/') > dot) return null
        val ext = name.substring(dot + 1)
        return ext.takeIf { it.length <= MAX_EXTENSION_LENGTH && it.all(Char::isLetterOrDigit) }
    }

    /** The first [keep] characters, the ellipsis, then the extension (if any). */
    fun shorten(name: String, keep: Int): String {
        val ext = extensionOf(name)
        val headLimit = if (ext != null) name.length - ext.length - 1 else name.length
        val head = name.take(keep.coerceIn(0, headLimit))
        return head + ELLIPSIS + (ext ?: "")
    }

    /**
     * [name] itself when [fits] accepts it, otherwise the shortened form with the most
     * leading characters that still fits (binary search, so only a few measurements).
     */
    fun ellipsize(name: String, fits: (String) -> Boolean): String {
        if (fits(name)) return name
        var low = 0
        var high = name.length - 1
        var best = 0
        while (low <= high) {
            val mid = (low + high) / 2
            if (fits(shorten(name, mid))) {
                best = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return shorten(name, best)
    }
}
