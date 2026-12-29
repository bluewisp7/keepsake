package app.keepsake.gallery.data.encrypted

/**
 * Project: Keepsake
 * File: EncryptedFolder
 *
 * Names on disk of the encrypted folder, which sits at the root of the scan folder. The scan skips
 * it, so nothing inside ever gets a row in Room.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
object EncryptedFolder {
    const val DIR_NAME = ".keepsake-encrypted"
    const val KEY_FILE_NAME = "vault.key"

    const val MEDIA_SUFFIX = ".data"
    const val METADATA_SUFFIX = ".meta"
    const val THUMBNAIL_SUFFIX = ".thumb"

    /** Being written. Never a finished file, so a leftover one can go. */
    const val PARTIAL_SUFFIX = ".part"

    /**
     * What an item's [METADATA_SUFFIX] file is renamed to when the item is removed on purpose. It
     * tells such content from content whose description somebody deleted, which must be kept.
     */
    const val REMOVED_SUFFIX = ".removed"

    private val ID_PATTERN = Regex("[0-9a-f]{${EncryptedFileFormat.ID_BYTES * 2}}")

    /** True for the ids we make; anything else could point outside the folder. */
    fun isItemId(id: String): Boolean = ID_PATTERN.matches(id)
}
