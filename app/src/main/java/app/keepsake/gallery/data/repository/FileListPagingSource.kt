package app.keepsake.gallery.data.repository

import androidx.paging.PagingSource
import androidx.paging.PagingState
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags

/**
 * Project: Keepsake
 * File: FileListPagingSource
 *
 * Pages through a list that is already in memory and reads only the tags of each page. Keys are
 * offsets and refreshes land around the row in view, both as in Room's own paging sources, so the
 * Library scrolls the same with and without encrypted files.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
class FileListPagingSource(
    private val files: List<FileEntity>,
    private val withTags: suspend (List<FileEntity>) -> List<FileWithTags>
) : PagingSource<Int, FileWithTags>() {

    override val jumpingSupported: Boolean = true

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FileWithTags> {
        val key = params.key ?: 0
        val start = when (params) {
            is LoadParams.Prepend -> key - params.loadSize
            // the list can have become shorter than the place it was left at
            is LoadParams.Refresh -> if (key >= files.size) files.size - params.loadSize else key
            is LoadParams.Append -> key
        }.coerceIn(0, files.size)
        val end = when (params) {
            is LoadParams.Prepend -> key
            else -> start + params.loadSize
        }.coerceIn(start, files.size)
        return LoadResult.Page(
            data = withTags(files.subList(start, end)),
            prevKey = start.takeIf { it > 0 },
            nextKey = end.takeIf { it < files.size },
            itemsBefore = start,
            itemsAfter = files.size - end
        )
    }

    override fun getRefreshKey(state: PagingState<Int, FileWithTags>): Int? =
        state.anchorPosition?.let { (it - state.config.initialLoadSize / 2).coerceAtLeast(0) }
}
