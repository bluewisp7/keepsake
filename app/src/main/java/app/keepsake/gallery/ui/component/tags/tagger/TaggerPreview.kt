package app.keepsake.gallery.ui.component.tags.tagger

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.ui.component.common.EncryptedBadge
import app.keepsake.gallery.ui.component.common.items.VideoIndicatorBadge
import app.keepsake.gallery.ui.component.viewer.EncryptedThumbnail
import app.keepsake.gallery.ui.component.viewer.ViewerThumbnailScale
import app.keepsake.gallery.ui.component.viewer.viewerThumbnail
import app.keepsake.gallery.utils.ThumbnailsUtility
import app.keepsake.gallery.utils.actualMimeType
import app.keepsake.gallery.utils.encryptedId
import app.keepsake.gallery.utils.listId
import coil.compose.AsyncImage
import java.io.File

/**
 * Project: Keepsake
 * File: TaggerPreview
 *
 * The file in the Tagger's one-file view: a photo itself, anything else by its thumbnail. An
 * encrypted file is always shown by its thumbnail; a tap opens it in full in the viewer.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
internal fun BoxScope.TaggerPreview(file: FileEntity, onClick: () -> Unit) {
    val context = LocalContext.current
    val description = stringResource(R.string.thumbnail_of, file.name)
    val encryptedId = file.encryptedId
    if (encryptedId != null) {
        EncryptedThumbnail(
            id = encryptedId,
            contentDescription = description,
            modifier = Modifier
                .fillMaxSize()
                .viewerThumbnail(file.listId, ViewerThumbnailScale.FitMedia)
                .clickable(onClick = onClick),
            contentScale = ContentScale.Fit
        )
        EncryptedBadge()
    } else {
        // the photo itself first, its thumbnail when it can't be found
        val original = File(file.uri)
        val thumbnail = ThumbnailsUtility.getThumbnailFile(context, file.fileId)
        val isOriginal = file.actualMimeType.startsWith("image") && original.exists()
        val source = if (isOriginal) original else thumbnail.takeIf { it.exists() }
        if (source == null) {
            Text(
                text = stringResource(R.string.no_thumbnail_available),
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )
            return
        }
        AsyncImage(
            model = source.absolutePath,
            contentDescription = description,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    // the viewer opens out of (and closes into) the full image; the thumbnail keeps the fade instead
                    if (isOriginal) Modifier.viewerThumbnail(file.listId, ViewerThumbnailScale.FitMedia) else Modifier
                )
                .clickable(onClick = onClick),
            contentScale = ContentScale.Fit
        )
    }
    if (file.actualMimeType.startsWith("video")) VideoIndicatorBadge()
}
