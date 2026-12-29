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
}
