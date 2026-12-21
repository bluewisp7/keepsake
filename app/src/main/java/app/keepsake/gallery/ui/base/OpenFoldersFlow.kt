package app.keepsake.gallery.ui.base

import androidx.compose.runtime.snapshotFlow
import app.keepsake.gallery.ui.component.common.OpenFolders
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * Project: Keepsake
 * File: OpenFoldersFlow
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** The folder list, the open folders and their loaded files, again after every change to any of them. */
fun BaseFileSelectionViewModel.observeOpenFolders(): Flow<OpenFolders> = combine(
    directoryList,
    snapshotFlow { expandedStateMap.filterValues { it }.keys.toSet() to directoryFilesMap.toMap() }
) { directories, (expandedUris, filesByDirectory) ->
    OpenFolders(directories, expandedUris, filesByDirectory)
}
