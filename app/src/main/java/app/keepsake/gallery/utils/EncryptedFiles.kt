package app.keepsake.gallery.utils

import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.encrypted.EncryptedMediaUri
import java.io.File

/**
 * Project: Keepsake
 * File: EncryptedFiles
 *
 * What the file lists need to know about an encrypted file among plain ones (see LibraryFiles):
 * it has no path, so nothing that opens, moves, renames or shares a path may be given one.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** The item's id in the encrypted folder, or null for an ordinary file. */
val FileEntity.encryptedId: String? get() = EncryptedMediaUri.idOf(uri)

val FileEntity.isEncrypted: Boolean get() = encryptedId != null

/**
 * Tells the files of a list apart. The fileId alone does not: a plain file and an encrypted copy
 * with the same content share it, because their tags are the same.
 */
val FileEntity.listId: String get() = if (isEncrypted) uri else fileId

/** The type of the file; a plain one's comes from its path, an encrypted one has only what was stored. */
val FileEntity.actualMimeType: String get() = if (isEncrypted) mimeType else FilePathUtils.getMimeType(File(uri))

fun Collection<FileEntity>.plainFiles(): List<FileEntity> = filterNot { it.isEncrypted }
