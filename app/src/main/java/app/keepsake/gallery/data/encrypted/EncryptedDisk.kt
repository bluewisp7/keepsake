package app.keepsake.gallery.data.encrypted

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import javax.inject.Inject

/**
 * Project: Keepsake
 * File: EncryptedDisk
 *
 * Every change on disk made while files move into or out of the encrypted folder. Kept in one place
 * so that tests can stop between any two of them, as a crash or an empty battery would.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
open class EncryptedDisk @Inject constructor() {

    open fun freeSpace(folder: File): Long = folder.usableSpace

    /** Writes all of [target], replacing what it held, and returns once it has reached the disk. */
    open fun write(target: File, content: (OutputStream) -> Unit) {
        FileOutputStream(target).use { output ->
            content(output)
            output.fd.sync()
        }
    }

    /** Takes the name of [target] with an empty file. False when the name is taken, in one step. */
    open fun reserve(target: File): Boolean = target.createNewFile()

    /** Replaces an existing [target]. */
    open fun rename(source: File, target: File) {
        if (!source.renameTo(target)) throw IOException("Could not rename a file")
    }

    /** True when the file is gone afterwards, whoever deleted it. */
    open fun delete(file: File): Boolean = file.delete() || !file.exists()

    // some cards store times less exactly; a different time only means the file is hashed again
    open fun setLastModified(file: File, time: Long) {
        file.setLastModified(time)
    }

    /** Makes finished renames in [folder] last. Not every file system can, and none needs it to stay consistent. */
    open fun syncFolder(folder: File) {
        try {
            FileChannel.open(folder.toPath(), StandardOpenOption.READ).use { it.force(true) }
        } catch (_: IOException) {
        }
    }
}
