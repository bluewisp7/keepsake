package app.keepsake.gallery.data.encrypted

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import javax.crypto.SecretKey

/**
 * Project: Keepsake
 * File: EncryptedKeyFileCopies
 *
 * The two places a key file is kept: in the encrypted folder, where it counts, and a private copy
 * inside the app for the day the first one is lost or damaged. Losing both loses every file.
 *
 * The folder's file is the one that decides. It is written first, so a password change either
 * happened there or did not happen; the private copy only stands in when that file is missing or
 * provably damaged, never because a password doesn't open it. Otherwise an old password would come
 * back to life after an interrupted change.
 *
 * Private copies are named by key id, because each scan folder can have an encrypted folder of its
 * own, and carry a SHA-256, so a private copy that can be read is known to be good.
 *
 * Blocking, so never on the main thread. Never log a path or what was found.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
internal class EncryptedKeyFileCopies(private val privateFolder: () -> File) {

    enum class Finding {
        /** No key file, and nothing encrypted that would need one. */
        NOT_SET_UP,

        /** The same, but a setup was begun and never finished. */
        SETUP_INTERRUPTED,

        /** There is something a password can be tried on. */
        PRESENT,

        /** Encrypted items without any key file that could open them. */
        LOST
    }

    /** [isCertain] is false for a file that may belong to another folder, until its key opens an item here. */
    class Candidate(val bytes: ByteArray, val isCertain: Boolean)

    /** @throws IOException when the folder can't be read, which must never pass for an empty one */
    fun inspect(folder: File): Finding {
        val names = namesIn(folder)
        val main = readMain(folder, names)
        return when {
            main != null && !isUnusable(main) -> Finding.PRESENT
            names.any(::isItemName) -> if (standIns(folder, names).isEmpty()) Finding.LOST else Finding.PRESENT
            PARTIAL_NAME in names -> Finding.SETUP_INTERRUPTED
            else -> Finding.NOT_SET_UP
        }
    }

    /**
     * What to try a password on, best first.
     *
     * @throws EncryptedKeyFileException.UnsupportedVersion when a newer Keepsake wrote the folder's file
     */
    fun candidates(folder: File): List<Candidate> {
        val names = namesIn(folder)
        val main = readMain(folder, names)
        if (main == null || isUnusable(main)) {
            // without items there is no telling whose copy it would be, and nothing to lose
            if (names.none(::isItemName)) return emptyList()
            return standIns(folder, names).map { Candidate(it, isCertain = false) }
        }
        val best = privateCopies().firstNotNullOfOrNull { EncryptedKeyFile.repair(main, it) } ?: main
        return listOf(Candidate(best, isCertain = true))
    }

    /** The key id the folder's own file names, or null when there is no readable one. */
    fun keyIdIn(folder: File): String? =
        readMain(folder, namesIn(folder))?.takeUnless(::isUnusable)?.let { EncryptedKeyFile.keyIdOf(it) }

    fun hasItems(folder: File): Boolean = namesIn(folder).any(::isItemName)

    /** Whether [masterKey] belongs to this folder: one item it opens is proof, a damaged item is not. */
    fun opensAnItem(folder: File, masterKey: SecretKey): Boolean =
        namesIn(folder).filter(::isItemName).any { name ->
            try {
                EncryptedFileReader(File(folder, name), masterKey).close()
                true
            } catch (_: IOException) {
                false
            }
        }

    /** Writes [bytes] under the temporary name and gives back what the disk then holds. */
    fun stage(folder: File, bytes: ByteArray): ByteArray {
        if (!folder.isDirectory && !folder.mkdir()) throw IOException("Could not create the folder")
        val partial = File(folder, PARTIAL_NAME)
        writeFlushed(partial, bytes)
        return partial.readBytes().also { if (!it.contentEquals(bytes)) throw IOException("Written file differs") }
    }

    /**
     * Turns [bytes] into the folder's first key file.
     *
     * @throws KeyFileExistsException when there is a key file, or anything encrypted, already
     */
    fun install(folder: File, bytes: ByteArray) {
        stage(folder, bytes)
        if (inspect(folder) != Finding.SETUP_INTERRUPTED) throw KeyFileExistsException()
        val main = File(folder, EncryptedFolder.KEY_FILE_NAME)
        // unreadable and protecting nothing, but still not ours to delete
        if (main.exists()) Files.move(main.toPath(), freeNameBeside(main).toPath())
        // without REPLACE_EXISTING this fails rather than land on a file
        Files.move(File(folder, PARTIAL_NAME).toPath(), main.toPath())
        flushFolder(folder)
    }

    /** Puts a new version of the same key file in place. After a crash there is the old one or the new one. */
    fun replace(folder: File, bytes: ByteArray) {
        stage(folder, bytes)
        moveOver(File(folder, PARTIAL_NAME), File(folder, EncryptedFolder.KEY_FILE_NAME))
        flushFolder(folder)
    }

    fun discardStaged(folder: File) {
        File(folder, PARTIAL_NAME).delete()
        // only succeeds on an empty folder
        folder.delete()
    }

    /**
     * Makes both copies hold [bytes], which a password or recovery key just opened. Failing is fine:
     * a read-only card must still open, and the next unlock tries again.
     */
    fun makeEqual(folder: File, bytes: ByteArray) {
        runCatching {
            if (readMain(folder, namesIn(folder))?.contentEquals(bytes) != true) replace(folder, bytes)
        }
        savePrivately(bytes)
    }

    /** Returns false when it could not be kept. */
    fun savePrivately(bytes: ByteArray): Boolean = runCatching {
        val parent = privateFolder()
        if (!parent.isDirectory && !parent.mkdirs()) throw IOException("Could not create the folder")
        val target = File(parent, EncryptedKeyFile.keyIdOf(bytes) + PRIVATE_SUFFIX)
        val content = bytes + sha256(bytes)
        if (target.isFile && target.readBytes().contentEquals(content)) return true
        val partial = File(parent, target.name + EncryptedFolder.PARTIAL_SUFFIX)
        writeFlushed(partial, content)
        moveOver(partial, target)
    }.isSuccess

    private fun privateCopies(): List<ByteArray> =
        privateFolder().listFiles().orEmpty()
            .filter { it.name.endsWith(PRIVATE_SUFFIX) }
            .sortedByDescending { it.lastModified() }
            .mapNotNull { file ->
                val content = runCatching { file.readBytes() }.getOrNull() ?: return@mapNotNull null
                val bytes = content.copyOf(maxOf(0, content.size - SHA256_BYTES))
                val isIntact = MessageDigest.isEqual(sha256(bytes), content.copyOfRange(bytes.size, content.size))
                bytes.takeIf { isIntact && isReadable(it) }
            }

    // a crash while the folder's file was replaced can leave only the temporary one
    private fun standIns(folder: File, names: Set<String>): List<ByteArray> {
        val staged = if (PARTIAL_NAME in names) readSmall(File(folder, PARTIAL_NAME)) else null
        return privateCopies() + listOfNotNull(staged?.takeIf(::isReadable))
    }

    private fun readMain(folder: File, names: Set<String>): ByteArray? =
        if (EncryptedFolder.KEY_FILE_NAME in names) readSmall(File(folder, EncryptedFolder.KEY_FILE_NAME)) else null

    // anything this large is no key file, so there is no need to load it
    private fun readSmall(file: File): ByteArray = if (file.length() > MAX_BYTES) ByteArray(0) else file.readBytes()

    private fun isReadable(bytes: ByteArray): Boolean = try {
        EncryptedKeyFile.keyIdOf(bytes)
        true
    } catch (_: EncryptedKeyFileException) {
        false
    }

    // a file from a newer version is not unusable, only unknown: it must be left alone
    private fun isUnusable(bytes: ByteArray): Boolean = try {
        EncryptedKeyFile.keyIdOf(bytes)
        false
    } catch (_: EncryptedKeyFileException.UnsupportedVersion) {
        false
    } catch (_: EncryptedKeyFileException) {
        true
    }

    private fun namesIn(folder: File): Set<String> {
        folder.list()?.let { return it.toSet() }
        // not there is an answer, can't look is not
        if (folder.exists() || folder.parentFile?.list() == null) throw IOException("The folder can't be read")
        return emptySet()
    }

    private fun isItemName(name: String): Boolean = ITEM_SUFFIXES.any { name.endsWith(it, ignoreCase = true) }

    private fun freeNameBeside(file: File): File =
        generateSequence(1) { it + 1 }.map { File(file.parentFile, "${file.name}.unusable-$it") }.first { !it.exists() }

    private fun writeFlushed(file: File, bytes: ByteArray) = FileOutputStream(file).use {
        it.write(bytes)
        it.fd.sync()
    }

    private fun moveOver(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    // makes the rename itself survive a power cut, where the file system allows it
    private fun flushFolder(folder: File) {
        runCatching { FileChannel.open(folder.toPath(), StandardOpenOption.READ).use { it.force(true) } }
    }

    private fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

    private companion object {
        const val PARTIAL_NAME = EncryptedFolder.KEY_FILE_NAME + EncryptedFolder.PARTIAL_SUFFIX
        const val PRIVATE_SUFFIX = ".key"
        const val SHA256_BYTES = 32
        const val MAX_BYTES = 4096L
        val ITEM_SUFFIXES =
            listOf(EncryptedFolder.MEDIA_SUFFIX, EncryptedFolder.METADATA_SUFFIX, EncryptedFolder.THUMBNAIL_SUFFIX)
    }
}

/** Setting up again would cut off what the existing key opens. */
internal class KeyFileExistsException : IOException("There is a key file already")
