package app.keepsake.gallery.testing

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import app.keepsake.gallery.data.database.dao.FileDao
import app.keepsake.gallery.data.database.dao.FileTagCrossRefDao
import app.keepsake.gallery.data.database.dao.TagDao
import app.keepsake.gallery.data.encrypted.EncryptedItem
import app.keepsake.gallery.data.encrypted.EncryptedItemMetadata
import app.keepsake.gallery.data.repository.EncryptedItemRepository
import app.keepsake.gallery.data.repository.FileRepository
import app.keepsake.gallery.data.repository.LibraryFiles
import app.keepsake.gallery.data.repository.ScanFolderResolver
import app.keepsake.gallery.data.repository.TagRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow

const val TEST_SCAN_FOLDER = "/r"

/** The encrypted folder of a test: set [items] to unlock with these items, to an empty list to lock. */
class TestEncryptedItems {
    val items = MutableStateFlow<List<EncryptedItem>>(emptyList())
    val repository = mockk<EncryptedItemRepository>(relaxed = true) {
        every { items } returns this@TestEncryptedItems.items
    }

    fun unlock(vararg unlocked: EncryptedItem) { items.value = unlocked.toList() }
    fun lock() { items.value = emptyList() }
}

/** A real [LibraryFiles] on the mocked repositories of a view model test. Changes arrive before the call returns. */
fun testLibraryFiles(
    fileRepository: FileRepository,
    tagRepository: TagRepository,
    encrypted: TestEncryptedItems = TestEncryptedItems(),
    dataStore: DataStore<Preferences> = FakePreferencesDataStore(),
    fileDao: FileDao = mockk(relaxed = true) { coEvery { getFilesByIds(any()) } returns emptyList() },
    tagDao: TagDao = mockk(relaxed = true) { coEvery { getTagLinksForFiles(any()) } returns emptyList() },
    fileTagCrossRefDao: FileTagCrossRefDao = mockk(relaxed = true) {
        coEvery { getLinksOfFiles(any()) } returns emptyList()
        coEvery { getFileIdsWithHiddenTagsExcept(any()) } returns emptyList()
    }
): LibraryFiles = LibraryFiles(
    fileRepository, tagRepository, encrypted.repository,
    mockk<ScanFolderResolver> { coEvery { getScanFolderPath() } returns TEST_SCAN_FOLDER },
    fileDao, tagDao, fileTagCrossRefDao, dataStore, Dispatchers.Unconfined
)

fun encryptedItem(
    id: String,
    name: String = "$id.jpg",
    originalFolder: String = "",
    fileId: String = "file-$id",
    modifiedTime: Long = 1,
    size: Long = 1,
    mimeType: String = "image/jpeg"
) = EncryptedItem(
    id,
    EncryptedItemMetadata(
        name = name, folder = "", originalFolder = originalFolder, mimeType = mimeType, size = size,
        modifiedTime = modifiedTime, addedTime = 1, fileId = fileId, sha256 = "0".repeat(64),
        width = null, height = null, durationMs = null
    ),
    hasThumbnail = false
)
