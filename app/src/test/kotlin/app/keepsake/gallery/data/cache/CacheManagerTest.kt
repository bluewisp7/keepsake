package app.keepsake.gallery.data.cache

import app.keepsake.gallery.data.database.entity.FileWithTags
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric: ThreadSafeLruCache wraps android.util.LruCache
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CacheManagerTest {

    private val capacity = CacheManager.DIRECTORY_FILES_CACHE_SIZE
    private val folders = (0..capacity).map { "/vault/folder$it" }

    private class CountingFetcher {
        val fetchCounts = mutableMapOf<String, Int>()

        fun fetcherFor(folder: String): suspend () -> List<FileWithTags> = {
            fetchCounts[folder] = (fetchCounts[folder] ?: 0) + 1
            emptyList()
        }
    }

    @Test
    fun `a cached folder is not fetched again`() = runBlocking {
        val cache = CacheManager()
        val fetcher = CountingFetcher()

        cache.getOrFetchDirectoryFiles(folders[0], fetcher.fetcherFor(folders[0]))
        cache.getOrFetchDirectoryFiles(folders[0], fetcher.fetcherFor(folders[0]))

        assertEquals(1, fetcher.fetchCounts[folders[0]])
    }

    @Test
    fun `one folder past the capacity evicts the oldest, which is fetched again`() = runBlocking {
        val cache = CacheManager()
        val fetcher = CountingFetcher()

        folders.forEach { cache.getOrFetchDirectoryFiles(it, fetcher.fetcherFor(it)) }

        assertEquals(capacity, cache.getCacheStats().directoryFilesCacheSize)

        // the newest folder is still cached, the oldest was evicted
        cache.getOrFetchDirectoryFiles(folders.last(), fetcher.fetcherFor(folders.last()))
        cache.getOrFetchDirectoryFiles(folders.first(), fetcher.fetcherFor(folders.first()))

        assertEquals(1, fetcher.fetchCounts[folders.last()])
        assertEquals(2, fetcher.fetchCounts[folders.first()])
    }

    @Test
    fun `a failing fetch leaves no lock behind and is retried`() = runBlocking {
        val cache = CacheManager()
        val fetcher = CountingFetcher()

        try {
            cache.getOrFetchDirectoryFiles(folders[0]) { throw IllegalStateException("unreadable") }
            fail("the fetcher's exception should reach the caller")
        } catch (expected: IllegalStateException) {
        }

        assertEquals(0, cache.getCacheStats().activeFetchLocks)

        cache.getOrFetchDirectoryFiles(folders[0], fetcher.fetcherFor(folders[0]))

        assertEquals(1, fetcher.fetchCounts[folders[0]])
        assertEquals(0, cache.getCacheStats().activeFetchLocks)
    }

    @Test
    fun `the hash cache keeps the newest entries up to its bound`() {
        val cache = CacheManager()
        val keys = (0..CacheManager.HASH_CACHE_SIZE).map { "/vault/file$it.jpg-0" }

        keys.forEach { cache.putHash(it, "hash-$it") }

        assertEquals(CacheManager.HASH_CACHE_SIZE, cache.getCacheStats().hashCacheSize)
        assertNull(cache.getHash(keys.first()))
        assertEquals("hash-${keys.last()}", cache.getHash(keys.last()))
    }
}
