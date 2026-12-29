package app.keepsake.gallery.data.repository

import androidx.paging.PagingConfig
import androidx.paging.PagingSource.LoadParams
import androidx.paging.PagingSource.LoadResult
import androidx.paging.PagingState
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pages have to line up exactly: a wrong offset would show files twice or leave some out. */
class FileListPagingSourceTest {

    private fun files(count: Int) =
        List(count) { FileEntity("$it", "/r/$it.jpg", "$it.jpg", "image/jpeg", "/r", "$it.jpg", 1, 1, 1) }

    private fun source(count: Int) = FileListPagingSource(files(count)) { page -> page.map { FileWithTags(it, emptyList()) } }

    private fun load(count: Int, params: LoadParams<Int>) = runBlocking {
        source(count).load(params) as LoadResult.Page<Int, FileWithTags>
    }

    private fun assertPage(page: LoadResult.Page<Int, FileWithTags>, range: IntRange, size: Int) {
        assertEquals(range.map { "$it" }, page.data.map { it.file.fileId })
        assertEquals(range.first, page.itemsBefore)
        assertEquals(size - range.last - 1, page.itemsAfter)
        assertEquals(range.first.takeIf { it > 0 }, page.prevKey)
        assertEquals((range.last + 1).takeIf { it < size }, page.nextKey)
    }

    @Test fun `the first load starts at the top`() =
        assertPage(load(100, LoadParams.Refresh(null, 30, true)), 0..29, 100)

    @Test fun `a jump loads around the place it was asked for`() =
        assertPage(load(100, LoadParams.Refresh(60, 30, true)), 60..89, 100)

    @Test fun `append goes on after the last file and stops at the end`() {
        assertPage(load(100, LoadParams.Append(30, 20, true)), 30..49, 100)
        assertPage(load(100, LoadParams.Append(90, 20, true)), 90..99, 100)
    }

    @Test fun `prepend ends right before the first file and stops at the top`() {
        assertPage(load(100, LoadParams.Prepend(60, 20, true)), 40..59, 100)
        assertPage(load(100, LoadParams.Prepend(5, 20, true)), 0..4, 100)
    }

    @Test fun `a list that became shorter shows its end`() {
        assertPage(load(40, LoadParams.Refresh(90, 30, true)), 10..39, 40)
        assertPage(load(10, LoadParams.Refresh(90, 30, true)), 0..9, 10)
    }

    @Test fun `an empty list is one empty page`() {
        val page = load(0, LoadParams.Refresh(null, 30, true))
        assertTrue(page.data.isEmpty())
        assertNull(page.prevKey)
        assertNull(page.nextKey)
    }

    @Test fun `a refresh lands around the row in view`() {
        val config = PagingConfig(pageSize = 10, initialLoadSize = 30)
        fun keyAt(anchor: Int?) =
            source(100).getRefreshKey(PagingState(listOf(load(100, LoadParams.Refresh(0, 100, true))), anchor, config, 0))
        assertEquals(45, keyAt(60))
        assertEquals(0, keyAt(5))
        assertNull(keyAt(null))
    }
}
