package app.keepsake.gallery.data.encrypted

import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import javax.crypto.SecretKey

/** One encrypted photo or video. */
data class EncryptedItem(val id: String, val metadata: EncryptedItemMetadata, val hasThumbnail: Boolean)

/** What [EncryptedFolderStore.add] can't read from the file itself. */
class NewEncryptedItem(
    val name: String,
    val folder: String,
    val originalFolder: String,
    val mimeType: String,
    val fileId: String,
    val addedTime: Long,
    val width: Int? = null,
    val height: Int? = null,
    val durationMs: Long? = null
)

/**
 * Project: Keepsake
 * File: EncryptedFolderStore
 *
 * The items on disk in the encrypted folder. Plain java.io, no Android and no database.
 *
 * An item exists exactly while its .meta file does: it is the last file written and the first one
 * taken away. The rules that keep files from getting lost:
 * - [add] never touches the source. It returns only after the encrypted copy was read back from
 *   disk and matched, so only then may a caller delete the source.
 * - [restore] never touches the item and never overwrites a file. It too returns only after the
 *   plain copy was read back.
 * - Content without a description is kept, see [cleanUp].
 *
 * Not safe for changes from several threads at once; EncryptedItemRepository runs one at a time.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
class EncryptedFolderStore(
    val folder: File,
    private val masterKey: SecretKey,
    private val disk: EncryptedDisk = EncryptedDisk()
) {

    /** [unreadableCount]: items whose description is damaged or whose content is missing. */
    class Listing(val items: List<EncryptedItem>, val unreadableCount: Int)

    /** Every item, in no particular order. Reads only the descriptions. */
    fun list(): Listing {
        val names = fileNames()
        val ids = names.itemIds(EncryptedFolder.METADATA_SUFFIX)
        // thousands of small files: opening them one after another is what takes the time
        val items = ids.parallelStream().map { id ->
            if (id + EncryptedFolder.MEDIA_SUFFIX !in names) return@map emptyList()
            try {
                listOf(EncryptedItem(id, readMetadata(id), id + EncryptedFolder.THUMBNAIL_SUFFIX in names))
            } catch (_: IOException) {
                emptyList()
            }
        }.toList().flatten()
        return Listing(items, ids.size - items.size)
    }

    /** @throws EncryptedFileException when the item is damaged, FileNotFoundException when there is none. */
    fun readMetadata(id: String): EncryptedItemMetadata = readMetadata(id, EncryptedFolder.METADATA_SUFFIX)

    /** The item's thumbnail, or null when it has none or it is damaged. */
    fun readThumbnail(id: String): ByteArray? = try {
        open(id, EncryptedFolder.THUMBNAIL_SUFFIX, EncryptedFileKind.THUMBNAIL).use { it.readAll() }
    } catch (_: IOException) {
        null
    }

    /**
     * Encrypts a copy of [source] and checks it. [onBytes] gets the size of every piece handled, in
     * all twice the size of the file: once written, once read back.
     *
     * @throws IllegalArgumentException when [item] holds a name or folder that can't be stored
     * @throws NotEnoughSpaceException before anything is written
     * @throws SourceChangedException when [source] was written to meanwhile
     */
    fun add(
        source: File,
        item: NewEncryptedItem,
        thumbnail: ByteArray?,
        onBytes: (Int) -> Unit = {}
    ): EncryptedItem {
        if (!source.isFile) throw FileNotFoundException("The file is not there")
        val size = source.length()
        val modifiedTime = source.lastModified()
        // made before the work starts, so an unusable name is refused right away
        val draft = EncryptedItemMetadata(
            name = item.name,
            folder = item.folder,
            originalFolder = item.originalFolder,
            mimeType = item.mimeType,
            size = size,
            modifiedTime = modifiedTime,
            addedTime = item.addedTime,
            fileId = item.fileId,
            sha256 = "0".repeat(64),
            width = item.width,
            height = item.height,
            durationMs = item.durationMs
        )
        requireSpace(folder, EncryptedFileFormat.encryptedSize(size) + (thumbnail?.size ?: 0))

        val id = EncryptedFileFormat.newId()
        val hexId = id.toHexId()
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            disk.write(partial(hexId, EncryptedFolder.MEDIA_SUFFIX)) { output ->
                FileInputStream(source).use { input ->
                    val counted = CountingInput(input, digest, onBytes)
                    EncryptedFileFormat.encrypt(counted, size, output, masterKey, EncryptedFileKind.MEDIA, id)
                }
            }
            val sha256 = digest.digest().toHexId()
            val written = openPartial(hexId, EncryptedFolder.MEDIA_SUFFIX, EncryptedFileKind.MEDIA)
                .use { sha256Of(it.stream(), onBytes) }
            if (written != sha256) throw IOException("The encrypted copy differs from the file")

            val metadata = draft.copy(sha256 = sha256)
            thumbnail?.let { writePartial(id, EncryptedFolder.THUMBNAIL_SUFFIX, EncryptedFileKind.THUMBNAIL, it) }
            writePartial(id, EncryptedFolder.METADATA_SUFFIX, EncryptedFileKind.METADATA, metadata.encode())
            if (source.length() != size || source.lastModified() != modifiedTime) throw SourceChangedException()

            // the content only gets its name after the thumbnail, so cleanUp has just the last step to make up for
            if (thumbnail != null) finishPartial(hexId, EncryptedFolder.THUMBNAIL_SUFFIX)
            finishPartial(hexId, EncryptedFolder.MEDIA_SUFFIX)
            finishPartial(hexId, EncryptedFolder.METADATA_SUFFIX)
            disk.syncFolder(folder)
            return EncryptedItem(hexId, metadata, hasThumbnail = thumbnail != null)
        } catch (e: Exception) {
            discardUnfinished(hexId)
            val hasChanged = source.exists() && (source.length() != size || source.lastModified() != modifiedTime)
            throw if (hasChanged) SourceChangedException() else e
        }
    }

    /**
     * Writes the plain file to [destination], checks it and gives it back its modified time. The
     * item stays; [remove] it once the plain file is known to the library.
     *
     * @throws DestinationTakenException when something has that name, also when it appeared meanwhile
     * @throws NotEnoughSpaceException before anything is written
     */
    fun restore(id: String, destination: File, onBytes: (Int) -> Unit = {}) {
        val metadata = readMetadata(id)
        val parent = destination.absoluteFile.parentFile
        if (parent?.isDirectory != true) throw FileNotFoundException("The destination folder is not there")
        // named after the item, so another try reuses what an interrupted one left
        val temporary = File(parent, RESTORING_PREFIX + id + EncryptedFolder.PARTIAL_SUFFIX)

        if (destination.exists()) {
            // the empty file is ours when the finished copy still waits beside it: a restore was
            // interrupted between taking the name and filling it
            val isOurs = destination.isFile && destination.length() == 0L && metadata.size > 0 &&
                hasContent(temporary, metadata)
            if (!isOurs) throw DestinationTakenException()
            disk.rename(temporary, destination)
            disk.syncFolder(parent)
            return
        }

        requireSpace(parent, metadata.size)
        var isNameReserved = false
        try {
            open(id, EncryptedFolder.MEDIA_SUFFIX, EncryptedFileKind.MEDIA).use { reader ->
                disk.write(temporary) { output ->
                    CountingInput(reader.stream(), null, onBytes).copyTo(output, BUFFER_BYTES)
                }
            }
            if (sha256Of(FileInputStream(temporary), onBytes) != metadata.sha256) {
                throw EncryptedFileException.WrongKeyOrDamaged()
            }
            disk.setLastModified(temporary, metadata.modifiedTime)
            // a rename silently replaces whatever has the name, so the name is taken first
            isNameReserved = disk.reserve(destination)
            if (!isNameReserved) throw DestinationTakenException()
            disk.rename(temporary, destination)
        } catch (e: Exception) {
            disk.delete(temporary)
            if (isNameReserved && destination.length() == 0L) disk.delete(destination)
            throw e
        }
        disk.syncFolder(parent)
    }

    /** True when [file] is a plain copy of the item, compared in full. */
    fun hasSameContent(id: String, file: File): Boolean = hasContent(file, readMetadata(id))

    /** Decrypts the whole content and compares it with the hash taken when it was added. */
    fun isIntact(id: String, onBytes: (Int) -> Unit = {}): Boolean = try {
        val sha256 = readMetadata(id).sha256
        open(id, EncryptedFolder.MEDIA_SUFFIX, EncryptedFileKind.MEDIA)
            .use { sha256Of(it.stream(), onBytes) } == sha256
    } catch (_: IOException) {
        false
    }

    /**
     * Replaces the description, for a new name or folder. What describes the content itself can't change.
     */
    fun updateMetadata(id: String, metadata: EncryptedItemMetadata) {
        val current = readMetadata(id)
        require(
            metadata.sha256 == current.sha256 && metadata.size == current.size && metadata.fileId == current.fileId
        ) { "The description belongs to other content" }
        try {
            writePartial(id.toIdBytes(), EncryptedFolder.METADATA_SUFFIX, EncryptedFileKind.METADATA, metadata.encode())
            finishPartial(id, EncryptedFolder.METADATA_SUFFIX)
        } catch (e: Exception) {
            disk.delete(partial(id, EncryptedFolder.METADATA_SUFFIX))
            throw e
        }
        disk.syncFolder(folder)
    }

    /**
     * Deletes the item for good. From its first step on it is gone from the list; whatever is left
     * then, after a crash or a file that can't be deleted, goes with the next [cleanUp].
     */
    fun remove(id: String) {
        val description = file(id, EncryptedFolder.METADATA_SUFFIX)
        if (!description.exists()) throw FileNotFoundException("The item is not there")
        disk.rename(description, file(id, EncryptedFolder.REMOVED_SUFFIX))
        disk.syncFolder(folder)
        finishRemoval(id)
    }

    /**
     * Tidies up after an interrupted change. Returns the ids of content without a description.
     *
     * Such content is never deleted. No interrupted change of ours leaves it that way for long:
     * [remove] leaves a marker, and [add] a finished description that only lacks its final name and
     * gets it here. So somebody deleted the description, and this may be the only copy left. It is
     * kept even when it can't be decrypted, since a damaged file may still be worth something.
     */
    fun cleanUp(): List<String> {
        fileNames().itemIds(EncryptedFolder.REMOVED_SUFFIX).forEach(::finishRemoval)

        val names = fileNames()
        for (id in names.itemIds(EncryptedFolder.METADATA_SUFFIX + EncryptedFolder.PARTIAL_SUFFIX)) {
            val isFinishedItem = id + EncryptedFolder.METADATA_SUFFIX !in names &&
                id + EncryptedFolder.MEDIA_SUFFIX in names && hasReadablePartialMetadata(id)
            if (isFinishedItem) finishPartial(id, EncryptedFolder.METADATA_SUFFIX)
            else disk.delete(partial(id, EncryptedFolder.METADATA_SUFFIX))
        }
        for (suffix in listOf(EncryptedFolder.MEDIA_SUFFIX, EncryptedFolder.THUMBNAIL_SUFFIX)) {
            names.itemIds(suffix + EncryptedFolder.PARTIAL_SUFFIX).forEach { disk.delete(partial(it, suffix)) }
        }

        val remaining = fileNames()
        val described = remaining.itemIds(EncryptedFolder.METADATA_SUFFIX).toSet()
        val withContent = remaining.itemIds(EncryptedFolder.MEDIA_SUFFIX).toSet()
        (remaining.itemIds(EncryptedFolder.THUMBNAIL_SUFFIX) - described - withContent)
            .forEach { disk.delete(file(it, EncryptedFolder.THUMBNAIL_SUFFIX)) }
        val beingRemoved = remaining.itemIds(EncryptedFolder.REMOVED_SUFFIX).toSet()
        return (withContent - described - beingRemoved).toList()
    }

    // the marker goes last, so this can be repeated until everything is gone
    private fun finishRemoval(id: String) {
        val isGone = disk.delete(file(id, EncryptedFolder.MEDIA_SUFFIX)) &&
            disk.delete(file(id, EncryptedFolder.THUMBNAIL_SUFFIX)) &&
            disk.delete(partial(id, EncryptedFolder.METADATA_SUFFIX))
        if (isGone) disk.delete(file(id, EncryptedFolder.REMOVED_SUFFIX))
    }

    // only for an item that never got its description, while its source is still there
    private fun discardUnfinished(id: String) {
        if (file(id, EncryptedFolder.METADATA_SUFFIX).exists()) return
        for (suffix in listOf(
            EncryptedFolder.METADATA_SUFFIX, EncryptedFolder.MEDIA_SUFFIX, EncryptedFolder.THUMBNAIL_SUFFIX
        )) {
            disk.delete(partial(id, suffix))
            disk.delete(file(id, suffix))
        }
    }

    private fun writePartial(id: ByteArray, suffix: String, kind: EncryptedFileKind, content: ByteArray) {
        val hexId = id.toHexId()
        disk.write(partial(hexId, suffix)) { output ->
            EncryptedFileFormat.encrypt(
                content.inputStream(), content.size.toLong(), output, masterKey, kind, id, SMALL_CHUNK_BYTES
            )
        }
        val written = openPartial(hexId, suffix, kind).use { it.readAll() }
        if (!written.contentEquals(content)) throw IOException("The encrypted copy differs from the original")
    }

    private fun finishPartial(id: String, suffix: String) = disk.rename(partial(id, suffix), file(id, suffix))

    private fun hasReadablePartialMetadata(id: String): Boolean = try {
        readMetadata(id, EncryptedFolder.METADATA_SUFFIX + EncryptedFolder.PARTIAL_SUFFIX)
        true
    } catch (_: IOException) {
        false
    }

    private fun readMetadata(id: String, suffix: String): EncryptedItemMetadata {
        val bytes = open(id, suffix, EncryptedFileKind.METADATA).use { reader ->
            if (reader.size > MAX_METADATA_BYTES) throw InvalidItemMetadataException()
            reader.readAll()
        }
        return EncryptedItemMetadata.decode(bytes)
    }

    private fun open(id: String, suffix: String, kind: EncryptedFileKind) =
        openItemFile(folder, id, suffix, kind, masterKey)

    private fun openPartial(id: String, suffix: String, kind: EncryptedFileKind) =
        open(id, suffix + EncryptedFolder.PARTIAL_SUFFIX, kind)

    private fun file(id: String, suffix: String): File {
        require(EncryptedFolder.isItemId(id)) { "Not an item id" }
        return File(folder, id + suffix)
    }

    private fun partial(id: String, suffix: String) = file(id, suffix + EncryptedFolder.PARTIAL_SUFFIX)

    private fun fileNames(): Set<String> =
        folder.list()?.toHashSet() ?: throw FileNotFoundException("The encrypted folder can't be read")

    private fun Set<String>.itemIds(suffix: String): List<String> =
        filter { it.endsWith(suffix) }.map { it.removeSuffix(suffix) }.filter(EncryptedFolder::isItemId)

    private fun requireSpace(target: File, bytes: Long) {
        if (disk.freeSpace(target) < bytes + SPACE_MARGIN_BYTES) throw NotEnoughSpaceException()
    }

    private fun hasContent(file: File, metadata: EncryptedItemMetadata): Boolean =
        file.isFile && file.length() == metadata.size && sha256Of(FileInputStream(file)) == metadata.sha256

    private fun sha256Of(input: InputStream, onBytes: (Int) -> Unit = {}): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_BYTES)
        input.use { while (true) {
            val count = it.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
            onBytes(count)
        } }
        return digest.digest().toHexId()
    }

    /** Hashes and counts what passes through, so the source is read only once. */
    private class CountingInput(
        input: InputStream,
        private val digest: MessageDigest?,
        private val onBytes: (Int) -> Unit
    ) : FilterInputStream(input) {
        override fun read(): Int {
            val single = ByteArray(1)
            return if (read(single, 0, 1) < 0) -1 else single[0].toInt() and 0xFF
        }

        override fun read(target: ByteArray, offset: Int, length: Int): Int {
            val count = super.read(target, offset, length)
            if (count > 0) {
                digest?.update(target, offset, count)
                onBytes(count)
            }
            return count
        }
    }

    companion object {
        /** Starts the name of a plain copy that is not finished yet, beside its destination. */
        const val RESTORING_PREFIX = ".keepsake-restoring-"

        /** Kept free beyond the file itself, so the phone never runs completely full. */
        const val SPACE_MARGIN_BYTES = 32L * 1024 * 1024

        // descriptions are a few hundred bytes; the usual 64 KiB buffers would slow a long list down
        private const val SMALL_CHUNK_BYTES = 4 * 1024
        private const val MAX_METADATA_BYTES = 256 * 1024
        private const val BUFFER_BYTES = 64 * 1024
    }
}

/** Opens one file of an item, and refuses a file that belongs to another item or is of another kind. */
internal fun openItemFile(
    folder: File,
    id: String,
    suffix: String,
    kind: EncryptedFileKind,
    masterKey: SecretKey
): EncryptedFileReader {
    if (!EncryptedFolder.isItemId(id)) throw EncryptedFileException.NotEncrypted()
    val reader = EncryptedFileReader(File(folder, id + suffix), masterKey)
    if (reader.kind != kind || reader.id.toHexId() != id) {
        reader.close()
        throw EncryptedFileException.WrongKeyOrDamaged()
    }
    return reader
}

private fun String.toIdBytes(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

class NotEnoughSpaceException : IOException("Not enough free space")

/** The file was written to while it was being encrypted, so the copy may be a mix of old and new. */
class SourceChangedException : IOException("The file changed meanwhile")

class DestinationTakenException : IOException("A file with this name already exists")
