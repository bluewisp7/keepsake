package app.keepsake.gallery.ui.component.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import app.keepsake.gallery.data.encrypted.EncryptedFileReader
import app.keepsake.gallery.data.encrypted.EncryptedFolderSession
import app.keepsake.gallery.utils.ThumbnailsUtility
import coil.compose.AsyncImage
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import me.saket.telephoto.subsamplingimage.SubSamplingImageSource
import me.saket.telephoto.subsamplingimage.util.canBeSubSampled
import me.saket.telephoto.zoomable.ZoomableImageSource
import me.saket.telephoto.zoomable.ZoomableImageSource.ResolveResult
import okio.source

/**
 * Project: Keepsake
 * File: EncryptedViewerMedia
 *
 * Photos and thumbnails of encrypted items for the viewer. They deliberately do not go through
 * Coil: telephoto's Coil source insists on Coil's disk cache for large images, and nothing
 * decrypted may be written to storage. The encoded photo is held in memory while its page exists.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Stable
class EncryptedPhotoSource(
    private val session: EncryptedFolderSession,
    private val id: String
) : ZoomableImageSource {

    @Composable
    override fun resolve(canvasSize: Flow<Size>): ResolveResult {
        val context = LocalContext.current
        val delegate by produceState<ZoomableImageSource.ImageDelegate?>(null, this) {
            value = try {
                withContext(Dispatchers.IO) { load(context) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                // locked meanwhile or damaged: the thumbnail stays, as for a plain photo that fails
                null
            }
        }
        return ResolveResult(delegate = delegate)
    }

    private suspend fun load(context: Context): ZoomableImageSource.ImageDelegate {
        val bytes = session.openMedia(id).use(EncryptedFileReader::readAll)
        val tiled = SubSamplingImageSource.rawSource(source = { bytes.inputStream().source() })
        return if (tiled.canBeSubSampled(context)) {
            ZoomableImageSource.SubSamplingDelegate(tiled)
        } else {
            // formats the tile decoder can't read (GIF, AVIF) are shown as one image
            ZoomableImageSource.PainterDelegate(BitmapPainter(decodeWhole(bytes).asImageBitmap()))
        }
    }

    private fun decodeWhole(bytes: ByteArray): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            val longSide = maxOf(info.size.width, info.size.height)
            if (longSide > MAX_WHOLE_SIDE_PX) {
                decoder.setTargetSampleSize((longSide + MAX_WHOLE_SIDE_PX - 1) / MAX_WHOLE_SIDE_PX)
            }
        }

    private companion object {
        const val MAX_WHOLE_SIDE_PX = 4096
    }
}

/** Any viewer item's thumbnail: the stored file, or the decrypted one of an encrypted item. */
@Composable
internal fun ViewerThumbnail(item: ViewerItem, contentScale: ContentScale, modifier: Modifier = Modifier) {
    val encryptedId = item.encryptedId
    if (encryptedId != null) {
        EncryptedThumbnail(encryptedId, contentDescription = null, modifier = modifier, contentScale = contentScale)
        return
    }
    val context = LocalContext.current
    val file = remember(item.fileId) {
        ThumbnailsUtility.getThumbnailFile(context, item.fileId).takeIf { it.exists() }
    }
    if (file != null) {
        AsyncImage(model = file, contentDescription = null, contentScale = contentScale, modifier = modifier)
    }
}

internal fun hasThumbnail(context: Context, item: ViewerItem): Boolean =
    item.encryptedId != null || ThumbnailsUtility.getThumbnailFile(context, item.fileId).exists()

/** An encrypted item's thumbnail from memory; draws nothing until it is decrypted. */
@Composable
fun EncryptedThumbnail(
    id: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val session = rememberEncryptedFolderSession()
    val bitmap by produceState<Bitmap?>(null, id, session) { value = session.loadThumbnail(id) }
    bitmap?.let {
        Image(
            bitmap = it.asImageBitmap(),
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier
        )
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface EncryptedFolderSessionEntryPoint {
    fun encryptedFolderSession(): EncryptedFolderSession
}

@Composable
fun rememberEncryptedFolderSession(): EncryptedFolderSession {
    val applicationContext = LocalContext.current.applicationContext
    return remember(applicationContext) {
        EntryPointAccessors
            .fromApplication(applicationContext, EncryptedFolderSessionEntryPoint::class.java)
            .encryptedFolderSession()
    }
}
