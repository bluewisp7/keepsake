package app.keepsake.gallery.data.backup

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import app.keepsake.gallery.data.database.dao.TagBackupDao
import app.keepsake.gallery.data.encrypted.EncryptedFolder
import app.keepsake.gallery.data.encrypted.EncryptedKeyFile
import app.keepsake.gallery.data.repository.ScanFolderResolver
import app.keepsake.gallery.utils.AppLog as Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One restorable backup in the backup folder. [legacyLinksUri] is set for the old two-file pair. */
data class TagBackupEntry(
    val fileUri: Uri,
    val createdAt: Instant,
    val isEncrypted: Boolean,
    val legacyLinksUri: Uri? = null,
) {
    val isLegacy: Boolean get() = legacyLinksUri != null
}

/**
 * Project: Keepsake
 * File: TagBackupRepository
 *
 * Manual tag backup and restore (docs/data-layer.md, "Tag backup / restore"):
 * - backup writes a new dated file (never overwrites), checks every write and the close, then
 *   reads the file back and decodes it before reporting success; a failed backup removes its
 *   own partial file and leaves every older backup alone.
 * - restore reads and decodes the chosen file completely (PIN check, validation) before the
 *   database is touched, then replaces all tag data in one transaction, so any failure
 *   changes nothing.
 *
 * - every backup also keeps a copy of the encrypted folders' key file beside it, see [backUpKeyFile].
 *
 * PINs arrive as char arrays owned by the caller, who clears them. Never log a PIN, a file
 * name, a URI or decoded content.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Singleton
class TagBackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tagBackupDao: TagBackupDao,
    private val scanFolderResolver: ScanFolderResolver,
) {
    private val logTag = "TagBackupRepository"
    private val mutex = Mutex()

    /** Backups in the folder, newest first: this app's dated files plus the old pair, if both files are there. */
    suspend fun listBackups(backupDirUri: String?): List<TagBackupEntry> = withContext(Dispatchers.IO) {
        val folder = openFolder(backupDirUri, needsWrite = false)
        val children = folder.listFiles()
        val dated = children.mapNotNull { file ->
            val parsed = file.name?.let(TagBackupFormat::parseFileName) ?: return@mapNotNull null
            if (!file.isFile) return@mapNotNull null
            TagBackupEntry(file.uri, parsed.createdAt, parsed.isEncrypted)
        }
        val legacyTags = children.firstOrNull { it.name == TagBackupFormat.LEGACY_TAGS_FILE && it.isFile }
        val legacyLinks = children.firstOrNull { it.name == TagBackupFormat.LEGACY_LINKS_FILE && it.isFile }
        val legacy = if (legacyTags != null && legacyLinks != null) {
            TagBackupEntry(legacyTags.uri, Instant.ofEpochMilli(legacyTags.lastModified()), false, legacyLinks.uri)
        } else null
        (dated + listOfNotNull(legacy)).sortedByDescending { it.createdAt }
    }

    /**
     * Writes a new backup of all tag data, protected with [pin] when it is given.
     * Returns only after the file was read back and decoded to the same data.
     */
    suspend fun backup(backupDirUri: String?, pin: CharArray?): TagBackupEntry = mutex.withLock {
        writeBackup(backupDirUri, pin).also { backUpKeyFile(backupDirUri, it.createdAt) }
    }

    /**
     * Without its key file nothing in the encrypted folder can be opened, so a copy goes where the
     * backups are. It opens nothing without the password or recovery key of that day. The tag backup
     * is done by now and stands whatever happens here; the next backup tries again.
     */
    private suspend fun backUpKeyFile(backupDirUri: String?, createdAt: Instant) = withContext(Dispatchers.IO) {
        try {
            val scanFolder = scanFolderResolver.getScanFolderPath() ?: return@withContext
            val keyFile = File(File(scanFolder, EncryptedFolder.DIR_NAME), EncryptedFolder.KEY_FILE_NAME)
            if (!keyFile.isFile) return@withContext
            val bytes = keyFile.readBytes()
            // a damaged one is not worth keeping
            EncryptedKeyFile.keyIdOf(bytes)

            val folder = openFolder(backupDirUri, needsWrite = true)
            val hasCopy = folder.listFiles().any {
                it.isFile && it.length() == bytes.size.toLong() && TagBackupFormat.isKeyFileName(it.name.orEmpty()) &&
                    readAll(it.uri).contentEquals(bytes)
            }
            if (hasCopy) return@withContext
            val name = uniqueName(folder, TagBackupFormat.keyFileNameFor(createdAt))
            val copy = folder.createFile(TagBackupFormat.ENCRYPTED_MIME_TYPE, name) ?: return@withContext
            val isWritten = runCatching {
                writeAll(copy.uri, bytes)
                readAll(copy.uri).contentEquals(bytes)
            }.getOrDefault(false)
            if (!isWritten) copy.delete()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(logTag, "Key file copy failed: ${e.javaClass.simpleName}")
        }
    }

    private suspend fun writeBackup(backupDirUri: String?, pin: CharArray?): TagBackupEntry {
        val folder = withContext(Dispatchers.IO) { openFolder(backupDirUri, needsWrite = true) }
        val createdAt = Instant.now()
        val data = tagBackupDao.snapshot()
        val bytes = withContext(Dispatchers.Default) { TagBackupFormat.encodeFile(data, createdAt, pin) }
        val isEncrypted = pin != null

        return withContext(Dispatchers.IO) {
            val name = uniqueName(folder, TagBackupFormat.fileNameFor(createdAt, isEncrypted))
            val mimeType = if (isEncrypted) TagBackupFormat.ENCRYPTED_MIME_TYPE else TagBackupFormat.PLAIN_MIME_TYPE
            val file = folder.createFile(mimeType, name)
                ?: throw TagBackupException.WriteFailed("could not create the backup file")
            try {
                writeAll(file.uri, bytes)
                val readBack = readAll(file.uri)
                if (!readBack.contentEquals(bytes)) {
                    throw TagBackupException.WriteFailed("backup file reads back different")
                }
                verifyDecodes(readBack, pin, data)
                TagBackupEntry(file.uri, createdAt, isEncrypted)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // the file is ours and incomplete or wrong; older backups are untouched
                runCatching { file.delete() }
                Log.e(logTag, "Backup failed: ${e.javaClass.simpleName}")
                throw e as? TagBackupException ?: TagBackupException.WriteFailed("backup write failed")
            }
        }
    }

    /**
     * Reads and decodes [entry] without touching the database. Throws
     * [TagBackupException.PinRequired] when the file turns out to be protected and [pin] is null.
     */
    suspend fun readBackup(entry: TagBackupEntry, pin: CharArray?): TagBackupData {
        val legacyLinksUri = entry.legacyLinksUri
        if (legacyLinksUri != null) {
            val (tags, links) = withContext(Dispatchers.IO) {
                String(readAll(entry.fileUri), Charsets.UTF_8) to String(readAll(legacyLinksUri), Charsets.UTF_8)
            }
            return withContext(Dispatchers.Default) { TagBackupFormat.decodeLegacy(tags, links) }
        }
        val bytes = withContext(Dispatchers.IO) { readAll(entry.fileUri) }
        return decodeBackup(bytes, pin)
    }

    /** Decodes a single backup file's bytes; the encrypted/plain decision is made from its header. */
    suspend fun decodeBackup(bytes: ByteArray, pin: CharArray?): TagBackupData =
        withContext(Dispatchers.Default) { TagBackupFormat.decodeFile(bytes, pin) }

    /** Replaces all tags, links and groups with [data] in one transaction. */
    suspend fun restore(data: TagBackupData) = mutex.withLock {
        tagBackupDao.replaceAll(data)
    }

    /** The bytes [backup] would write now; split out so the round trip can be tested without SAF. */
    suspend fun encodeCurrentTags(createdAt: Instant, pin: CharArray?): ByteArray {
        val data = tagBackupDao.snapshot()
        return withContext(Dispatchers.Default) { TagBackupFormat.encodeFile(data, createdAt, pin) }
    }

    private suspend fun verifyDecodes(readBack: ByteArray, pin: CharArray?, expected: TagBackupData) {
        val decoded = try {
            decodeBackup(readBack, pin)
        } catch (_: TagBackupException) {
            throw TagBackupException.WriteFailed("backup file does not decode")
        }
        if (decoded != expected) throw TagBackupException.WriteFailed("backup file holds different data")
    }

    private fun openFolder(backupDirUri: String?, needsWrite: Boolean): DocumentFile {
        if (backupDirUri == null) throw TagBackupException.NoFolder()
        val folder = try {
            DocumentFile.fromTreeUri(context, backupDirUri.toUri())
        } catch (_: IllegalArgumentException) {
            null
        }
        if (folder == null || !folder.exists() || !folder.isDirectory || (needsWrite && !folder.canWrite())) {
            throw TagBackupException.NoFolder()
        }
        return folder
    }

    // two backups in the same second must not collide or make the provider pick a name
    private fun uniqueName(folder: DocumentFile, name: String): String {
        if (folder.findFile(name) == null) return name
        val dot = name.lastIndexOf('.')
        return (2..99).asSequence()
            .map { "${name.substring(0, dot)}-$it${name.substring(dot)}" }
            .firstOrNull { folder.findFile(it) == null }
            ?: throw TagBackupException.WriteFailed("too many backups in one second")
    }

    private fun writeAll(uri: Uri, bytes: ByteArray) {
        // "wt": truncate, so a provider that hands back an existing document can't leave old bytes at the end
        val stream = context.contentResolver.openOutputStream(uri, "wt")
            ?: throw TagBackupException.WriteFailed("could not open the backup file")
        stream.use {
            it.write(bytes)
            it.flush()
            (it as? FileOutputStream)?.fd?.sync()
        }
    }

    private fun readAll(uri: Uri): ByteArray {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw TagBackupException.NotABackup("could not open the backup file")
        return stream.use { it.readCapped() }
    }

    private fun InputStream.readCapped(): ByteArray {
        val bytes = readNBytes(MAX_BACKUP_BYTES + 1)
        if (bytes.size > MAX_BACKUP_BYTES) throw TagBackupException.NotABackup("backup file too large")
        return bytes
    }

    private companion object {
        // far above any real library (about 60 bytes per link); stops a wrong file from filling memory
        const val MAX_BACKUP_BYTES = 64 * 1024 * 1024
    }
}
