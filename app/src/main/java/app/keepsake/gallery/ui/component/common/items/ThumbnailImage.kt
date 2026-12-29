package app.keepsake.gallery.ui.component.common.items

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.ui.component.viewer.rememberEncryptedFolderSession
import app.keepsake.gallery.ui.component.viewer.viewerThumbnail
import app.keepsake.gallery.utils.ThumbnailsUtility
import app.keepsake.gallery.utils.encryptedId
import app.keepsake.gallery.utils.listId
import coil.compose.AsyncImage

/**
 * Project: Keepsake
 * File: ThumbnailImage
 *
 * A file's stored thumbnail, cropped to fill the box, or [missingThumbnail] once loading it has
 * failed. Whether the file exists is left to the image loader: checking it here would be one more disk
 * read on the main thread for every cell that scrolls in. Nothing is drawn while it loads, so a
 * thumbnail that is there never flashes the placeholder.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun ThumbnailImage(
    file: FileEntity,
    contentDescription: String,
    modifier: Modifier = Modifier,
    missingThumbnail: @Composable BoxScope.() -> Unit,
) {
    val encryptedId = file.encryptedId
    if (encryptedId != null) {
        EncryptedThumbnailImage(encryptedId, file.listId, contentDescription, modifier, missingThumbnail)
        return
    }
    val fileId = file.fileId
    val context = LocalContext.current
    val thumbnailPath = remember(fileId) { ThumbnailsUtility.getThumbnailPath(context, fileId) }
    var isMissing by remember(fileId) { mutableStateOf(false) }

    Box(modifier = modifier) {
        if (isMissing) {
            missingThumbnail()
        } else {
            AsyncImage(
                model = thumbnailPath,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onError = { isMissing = true },
                modifier = Modifier
                    .fillMaxSize()
                    .viewerThumbnail(fileId)
            )
        }
    }
}

/** The same from the encrypted folder: decrypted into memory, never through the image loader, which caches on disk. */
@Composable
private fun EncryptedThumbnailImage(
    encryptedId: String,
    viewerId: String,
    contentDescription: String,
    modifier: Modifier,
    missingThumbnail: @Composable BoxScope.() -> Unit,
) {
    val session = rememberEncryptedFolderSession()
    var bitmap by remember(encryptedId) { mutableStateOf<Bitmap?>(null) }
    var isMissing by remember(encryptedId) { mutableStateOf(false) }
    LaunchedEffect(encryptedId, session) {
        bitmap = session.loadThumbnail(encryptedId)
        isMissing = bitmap == null
    }

    Box(modifier = modifier) {
        if (isMissing) missingThumbnail()
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().viewerThumbnail(viewerId)
            )
        }
    }
}
