package app.keepsake.gallery.data.cache

import android.util.LruCache
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Project: Keepsake
 * File: CacheManager
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
/**
 * Thread-safe wrapper around LruCache
 */
class ThreadSafeLruCache<K, V>(maxSize: Int) {
    private val cache = LruCache<K, V>(maxSize)
    private val mutex = Mutex()

    suspend fun get(key: K): V? {
        return mutex.withLock {
            cache.get(key)
        }
    }

    suspend fun put(key: K, value: V): V? {
        return mutex.withLock {
            cache.put(key, value)
        }
    }

    suspend fun remove(key: K): V? {
        return mutex.withLock {
            cache.remove(key)
        }
    }

    suspend fun clear() {
        mutex.withLock {
            cache.evictAll()
        }
    }

    fun size(): Int = cache.size()
}
