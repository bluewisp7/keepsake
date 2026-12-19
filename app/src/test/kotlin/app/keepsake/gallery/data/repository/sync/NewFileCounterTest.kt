package app.keepsake.gallery.data.repository.sync

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class NewFileCounterTest {

    private val library = setOf("/scan/a.jpg", "/scan/b.mp4")
    private val ids = setOf("id-a", "id-b")

    private suspend fun count(disk: List<String>, cache: Map<String, String> = emptyMap()) =
        NewFileCounter.count(disk, library, ids) { cache[it] }

    @Test
    fun `nothing new when every path has a row`() = runTest {
        assertEquals(0, count(listOf("/scan/a.jpg", "/scan/b.mp4")))
    }

    @Test
    fun `a path never hashed counts as new`() = runTest {
        assertEquals(1, count(listOf("/scan/a.jpg", "/scan/new.jpg")))
    }

    @Test
    fun `a known identical copy of a library file is not new`() = runTest {
        assertEquals(0, count(listOf("/scan/a.jpg", "/scan/copy-of-a.jpg"), mapOf("/scan/copy-of-a.jpg" to "id-a")))
    }

    @Test
    fun `a hashed file whose content the library lacks is new`() = runTest {
        assertEquals(1, count(listOf("/scan/other.jpg"), mapOf("/scan/other.jpg" to "id-z")))
    }

    @Test
    fun `an empty folder has nothing new`() = runTest {
        assertEquals(0, count(emptyList()))
    }
}
