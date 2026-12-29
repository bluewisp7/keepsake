package app.keepsake.gallery.data.encrypted

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.WeakHashMap
import javax.crypto.SecretKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Project: Keepsake
 * File: EncryptedFolderSession
 *
 * Whether the encrypted folders are open, and the only holder of the master key while they are.
 * Everything that reads an encrypted file goes through here, so [lock] can cut all of it off at
 * once: a video that is playing, a photo that is loading, thumbnails in memory.
 *
 * Locking forgets the key and closes the readers. The JVM gives no way to be sure that every copy
 * of a key left memory, so this protects against someone using the phone, not a memory dump.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Singleton
class EncryptedFolderSession @Inject constructor() {

    private class Opened(val folder: File, val masterKey: SecretKey)

    @Volatile private var opened: Opened? = null
    private val readers: MutableSet<EncryptedFileReader> =
        Collections.newSetFromMap(WeakHashMap())

    private val thumbnails = object : LruCache<String, Bitmap>(THUMBNAIL_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    private val _isOpen = MutableStateFlow(false)
    val isOpen: StateFlow<Boolean> = _isOpen.asStateFlow()

    /** [folder] is the encrypted folder itself, [masterKey] what its key file held. */
    fun open(folder: File, masterKey: SecretKey) = synchronized(readers) {
        lock()
        opened = Opened(folder, masterKey)
        _isOpen.value = true
    }

    fun lock() = synchronized(readers) {
        opened = null
        readers.forEach { it.close() }
        readers.clear()
        thumbnails.evictAll()
        _isOpen.value = false
    }

    /** Runs [block] with the folder and key. Fails when locked; never keep the key past [block]. */
    fun <T> withKey(block: (folder: File, masterKey: SecretKey) -> T): T {
        val current = opened ?: throw EncryptedFolderLockedException()
        return block(current.folder, current.masterKey)
    }

    /** A reader for the photo or video of item [id]; the caller closes it, or [lock] does. */
    fun openMedia(id: String): EncryptedFileReader =
        openReader(id, EncryptedFolder.MEDIA_SUFFIX, EncryptedFileKind.MEDIA)

    /** The item's thumbnail, or null when it has none, is damaged or the folders are locked. */
    suspend fun loadThumbnail(id: String): Bitmap? = thumbnails.get(id) ?: withContext(Dispatchers.IO) {
        val bitmap = try {
            openReader(id, EncryptedFolder.THUMBNAIL_SUFFIX, EncryptedFileKind.THUMBNAIL).use { reader ->
                val bytes = reader.readAll()
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        } catch (_: IOException) {
            null
        }
        // under the lock, so a thumbnail that finishes loading during lock() is not kept
        synchronized(readers) {
            if (opened == null) return@withContext null
            bitmap?.also { thumbnails.put(id, it) }
        }
    }

    private fun openReader(id: String, suffix: String, kind: EncryptedFileKind): EncryptedFileReader {
        // ids come from file names we made; anything else could point outside the folder
        if (!ID_PATTERN.matches(id)) throw EncryptedFileException.NotEncrypted()
        return synchronized(readers) {
            withKey { folder, masterKey ->
                val reader = EncryptedFileReader(File(folder, id + suffix), masterKey)
                if (reader.kind != kind || reader.id.toHexId() != id) {
                    reader.close()
                    throw EncryptedFileException.WrongKeyOrDamaged()
                }
                reader.also { readers.add(it) }
            }
        }
    }

    private companion object {
        const val THUMBNAIL_CACHE_BYTES = 48 * 1024 * 1024
        val ID_PATTERN = Regex("[0-9a-f]{${EncryptedFileFormat.ID_BYTES * 2}}")
    }
}

class EncryptedFolderLockedException : IOException("The encrypted folders are locked")

/** An item id as it appears in file names. */
fun ByteArray.toHexId(): String = joinToString("") { "%02x".format(it) }
