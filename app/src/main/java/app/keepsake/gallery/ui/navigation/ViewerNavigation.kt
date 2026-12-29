package app.keepsake.gallery.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.repository.LibraryFiles
import app.keepsake.gallery.ui.component.viewer.MediaAspectRatios
import app.keepsake.gallery.ui.component.viewer.buildViewerMediaList
import app.keepsake.gallery.ui.component.viewer.rememberViewerController
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch

/**
 * Project: Keepsake
 * File: ViewerNavigation
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/**
 * Returns a callback that opens the in-app viewer overlay at `startFile`, paging through the
 * images and videos of `files` (the grid's current items, in grid order). The tapped file's
 * aspect ratio is read first (a header read, a few ms) so the open animation can grow the
 * thumbnail into the media's real shape from the very first frame.
 */
@Composable
fun rememberViewerLauncher(): (files: List<FileEntity>, startFile: FileEntity) -> Unit {
    val viewerController = rememberViewerController()
    val coroutineScope = rememberCoroutineScope()
    val applicationContext = LocalContext.current.applicationContext
    val libraryFiles = remember(applicationContext) {
        EntryPointAccessors
            .fromApplication(applicationContext, LibraryFilesEntryPoint::class.java)
            .libraryFiles()
    }
    return remember(viewerController, coroutineScope) {
        val launcher: (List<FileEntity>, FileEntity) -> Unit = { files, startFile ->
            val viewerMediaList = buildViewerMediaList(files, startFile, libraryFiles.encryptedAspectRatios())
            viewerMediaList.items.getOrNull(viewerMediaList.startIndex)?.let { startItem ->
                coroutineScope.launch {
                    MediaAspectRatios.resolve(startItem)
                    viewerController.open(viewerMediaList)
                }
            }
        }
        launcher
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface LibraryFilesEntryPoint {
    fun libraryFiles(): LibraryFiles
}
