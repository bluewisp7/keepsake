package app.keepsake.gallery.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.keepsake.gallery.utils.AppConstants
import app.keepsake.gallery.utils.FilePathUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Whether the scan folder can be used right now. */
sealed interface ScanFolderStatus {
    /** No folder was ever picked. */
    data object NotSet : ScanFolderStatus

    /** A folder is set, but nothing readable is there: an SD card or drive that is out, or a folder that was removed. */
    data object Unavailable : ScanFolderStatus

    data class Available(val path: String) : ScanFolderStatus

    companion object {
        /** Pure so the decision can be tested: [path] is where the stored URI points, whether or not it exists. */
        fun classify(isSet: Boolean, path: String?, isDirectory: Boolean, canList: Boolean): ScanFolderStatus = when {
            !isSet -> NotSet
            // the encrypted folder is never a library of its own
            path == null || !isDirectory || !canList || isInEncryptedFolder(path) -> Unavailable
            else -> Available(path)
        }
    }
}

/**
 * Single source of truth for where the scan folder is: the tree URI the user picked (DataStore) turned
 * into a file path. Everything that needs the scan root, such as relativePath of moved or renamed rows,
 * asks here instead of keeping its own copy.
 */
@Singleton
class ScanFolderResolver @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @param:ApplicationContext private val context: Context
) {
    private val scanFolderKey = stringPreferencesKey(AppConstants.SCAN_FOLDER_PREFERENCE)

    /** The picked folder's tree URI, or null when none is set. */
    suspend fun getScanFolderUri(): String? =
        dataStore.data.map { it[scanFolderKey] }.firstOrNull()

    suspend fun setScanFolderUri(uri: String) {
        dataStore.edit { it[scanFolderKey] = uri }
    }

    /** The scan folder as a file path, or null when none is set or the URI cannot be converted. */
    suspend fun getScanFolderPath(): String? = withContext(Dispatchers.IO) {
        getScanFolderUri()?.let { FilePathUtils.uriToFilePath(context, it) }
    }

    suspend fun getStatus(): ScanFolderStatus = withContext(Dispatchers.IO) {
        val uri = getScanFolderUri()
        val path = uri?.let { FilePathUtils.uriToFilePath(context, it, mustExist = false) }
        val folder = path?.let(::File)
        ScanFolderStatus.classify(
            isSet = uri != null,
            path = path,
            isDirectory = folder?.isDirectory == true,
            canList = folder?.listFiles() != null
        )
    }
}
