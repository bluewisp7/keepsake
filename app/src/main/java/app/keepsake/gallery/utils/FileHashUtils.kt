package app.keepsake.gallery.utils

import com.google.common.hash.Hashing
import app.keepsake.gallery.utils.AppLog as Log
import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.ConcurrentHashMap

/**
 * Project: Keepsake
 * File: FileHashUtils
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

object FileHashUtils {

    private const val TAG = "FileHashUtils"
    private const val PARTIAL_HASH_SIZE = 1 * 1024 * 1024 // 1MB

    // In-memory cache to store file paths and their corresponding hashes
    private val inMemoryHashCache = ConcurrentHashMap<String, String>()

    /**
     * Calculates a faster non-cryptographic hash (MurmurHash3) of a file's content.
     * It performs partial hashing by reading the first and last PARTIAL_HASH_SIZE bytes.
     *
     * @param file The file to hash.
     * @return The MurmurHash3 hash as a hexadecimal string.
     */
    fun calculateFileHash(file: File): String {
        // Create a unique cache key based on file path and last modified time
        val cacheKey = "${file.absolutePath}-${file.lastModified()}"

        // Check in-memory cache first
        inMemoryHashCache[cacheKey]?.let {
            Log.d(TAG, "Hash retrieved from in-memory cache")
            return it
        }

        Log.d(TAG, "Calculating MurmurHash3 for file")

        return try {
            val startTime = System.currentTimeMillis()

            // Initialize MurmurHash3 with 128-bit seed
            val hashFunction = Hashing.murmur3_128()

            val totalSize = file.length()
            val bytesToRead = PARTIAL_HASH_SIZE
            val buffer = ByteArray(2 * bytesToRead) // Buffer to hold first and last bytes

            FileChannel.open(file.toPath()).use { channel ->
                if (totalSize <= 2 * bytesToRead) {
                    // File is small enough, read entire content
                    val byteBuffer = ByteBuffer.allocate(totalSize.toInt())
                    channel.read(byteBuffer)
                    byteBuffer.flip()
                    buffer.fill(0)
                    byteBuffer.get(buffer, 0, byteBuffer.limit())
                } else {
                    // Read first PARTIAL_HASH_SIZE bytes
                    val firstBuffer = ByteArray(bytesToRead)
                    val lastBuffer = ByteArray(bytesToRead)

                    // Read first bytes
                    channel.position(0)
                    val bytesReadFirst = channel.read(ByteBuffer.wrap(firstBuffer))
                    if (bytesReadFirst < bytesToRead) {
                        Log.w(TAG, "Partial read of first bytes")
                    }

                    // Read last bytes
                    channel.position(totalSize - bytesToRead)
                    val bytesReadLast = channel.read(ByteBuffer.wrap(lastBuffer))
                    if (bytesReadLast < bytesToRead) {
                        Log.w(TAG, "Partial read of last bytes")
                    }

                    // Combine first and last buffers
                    System.arraycopy(firstBuffer, 0, buffer, 0, bytesToRead)
                    System.arraycopy(lastBuffer, 0, buffer, bytesToRead, bytesToRead)
                }
            }

            // Compute the hash
            val hash = hashFunction.hashBytes(buffer).toString()

            // Store the hash in the in-memory cache
            inMemoryHashCache[cacheKey] = hash

            val endTime = System.currentTimeMillis()
            Log.d(
                TAG,
                "Hash calculated and cached in ${endTime - startTime} ms"
            )

            hash
        } catch (e: Exception) {
            Log.e(TAG, "Error calculating hash: ${e.message}")
            throw e
        }
    }

    /**
     * Clears the in-memory hash cache. Call this when necessary to free memory.
     */
    fun clearCache() {
        inMemoryHashCache.clear()
        Log.d(TAG, "In-memory hash cache cleared.")
    }
}
