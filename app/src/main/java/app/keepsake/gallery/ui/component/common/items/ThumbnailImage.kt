package app.keepsake.gallery.ui.component.common.items

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import app.keepsake.gallery.ui.component.viewer.viewerThumbnail
import app.keepsake.gallery.utils.ThumbnailsUtility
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
    fileId: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    missingThumbnail: @Composable BoxScope.() -> Unit,
) {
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
