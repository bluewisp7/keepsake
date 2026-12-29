package app.keepsake.gallery.data.repository

import app.keepsake.gallery.data.encrypted.EncryptedFolder
import java.io.File

/**
 * Project: Keepsake
 *
 * Keeps the normal library out of the encrypted folder: the scan never lists it, and folder
 * operations neither land in it nor delete it. It is recognised by name at any depth, because the
 * user can pick a parent of an earlier scan folder. Names compare ignoring case, as shared storage does.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
internal fun isEncryptedFolderName(name: String): Boolean =
    name.equals(EncryptedFolder.DIR_NAME, ignoreCase = true)

private fun File.isEncryptedFolder(): Boolean = isEncryptedFolderName(name) && isDirectory

/** True for the encrypted folder itself and everything inside it. */
internal fun isInEncryptedFolder(path: String): Boolean =
    path.split(File.separatorChar).any(::isEncryptedFolderName)

/** What a scan sees in this folder, or null when it cannot be listed. Every walk must use it, or sync and rebuild disagree. */
internal fun File.listForScan(): List<File>? = listFiles()?.filterNot { it.isEncryptedFolder() }

/** True when this folder is the encrypted folder, lies inside it, or has it somewhere beneath. Lists the whole subtree. */
internal fun File.holdsEncryptedFolder(): Boolean =
    isInEncryptedFolder(absolutePath) || walkTopDown().any { it.isEncryptedFolder() }

internal fun requireNameNotReserved(name: String) {
    if (isEncryptedFolderName(name)) throw ReservedNameException(name)
}

/** The name belongs to the encrypted folder. */
class ReservedNameException(val reservedName: String) : IllegalArgumentException("This name is reserved")

/** Deleting this folder would destroy encrypted files, which the library does not show. */
class HoldsEncryptedFilesException : IllegalStateException("The folder holds encrypted files")
