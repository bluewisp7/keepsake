package app.keepsake.gallery.data.database.dao

import androidx.paging.PagingSource
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.database.entity.FileWithTags
import app.keepsake.gallery.data.enums.SortOrder
import kotlinx.coroutines.flow.Flow

/**
 * Project: Keepsake
 * File: FileDaoExtensions.kt
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/**
 * Extension function to get the appropriate paging source based on sort order.
 * This provides a clean, modular way to map SortOrder to the corresponding DAO method.
 */
fun FileDao.getFilesWithTagsPagingSource(sortOrder: SortOrder): PagingSource<Int, FileWithTags> {
    return when (sortOrder) {
        SortOrder.CREATED_TIME_NEWEST -> getFilesWithTagsPagingSourceCreatedTimeDesc()
        SortOrder.CREATED_TIME_OLDEST -> getFilesWithTagsPagingSourceCreatedTimeAsc()
        SortOrder.MODIFIED_TIME_NEWEST -> getFilesWithTagsPagingSourceModifiedTimeDesc()
        SortOrder.MODIFIED_TIME_OLDEST -> getFilesWithTagsPagingSourceModifiedTimeAsc()
        SortOrder.NAME_ASCENDING -> getFilesWithTagsPagingSourceNameAsc()
        SortOrder.NAME_DESCENDING -> getFilesWithTagsPagingSourceNameDesc()
        SortOrder.SIZE_LARGEST -> getFilesWithTagsPagingSourceSizeDesc()
        SortOrder.SIZE_SMALLEST -> getFilesWithTagsPagingSourceSizeAsc()
    }
}

fun FileDao.getFilesWithTagsPagingSourceExcludingHidden(sortOrder: SortOrder): PagingSource<Int, FileWithTags> {
    return when (sortOrder) {
        SortOrder.CREATED_TIME_NEWEST -> getFilesWithTagsPagingSourceCreatedTimeDescExcludingHidden()
        SortOrder.CREATED_TIME_OLDEST -> getFilesWithTagsPagingSourceCreatedTimeAscExcludingHidden()
        SortOrder.MODIFIED_TIME_NEWEST -> getFilesWithTagsPagingSourceModifiedTimeDescExcludingHidden()
        SortOrder.MODIFIED_TIME_OLDEST -> getFilesWithTagsPagingSourceModifiedTimeAscExcludingHidden()
        SortOrder.NAME_ASCENDING -> getFilesWithTagsPagingSourceNameAscExcludingHidden()
        SortOrder.NAME_DESCENDING -> getFilesWithTagsPagingSourceNameDescExcludingHidden()
        SortOrder.SIZE_LARGEST -> getFilesWithTagsPagingSourceSizeDescExcludingHidden()
        SortOrder.SIZE_SMALLEST -> getFilesWithTagsPagingSourceSizeAscExcludingHidden()
    }
}

/** Every non-hidden file in [sortOrder], the same order getFilesWithTagsPagingSourceExcludingHidden pages through. */
fun FileDao.observeFilesExcludingHidden(sortOrder: SortOrder): Flow<List<FileEntity>> {
    return when (sortOrder) {
        SortOrder.CREATED_TIME_NEWEST -> observeFilesCreatedTimeDescExcludingHidden()
        SortOrder.CREATED_TIME_OLDEST -> observeFilesCreatedTimeAscExcludingHidden()
        SortOrder.MODIFIED_TIME_NEWEST -> observeFilesModifiedTimeDescExcludingHidden()
        SortOrder.MODIFIED_TIME_OLDEST -> observeFilesModifiedTimeAscExcludingHidden()
        SortOrder.NAME_ASCENDING -> observeFilesNameAscExcludingHidden()
        SortOrder.NAME_DESCENDING -> observeFilesNameDescExcludingHidden()
        SortOrder.SIZE_LARGEST -> observeFilesSizeDescExcludingHidden()
        SortOrder.SIZE_SMALLEST -> observeFilesSizeAscExcludingHidden()
    }
}
