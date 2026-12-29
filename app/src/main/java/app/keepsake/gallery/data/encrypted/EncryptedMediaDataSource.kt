package app.keepsake.gallery.data.encrypted

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import java.io.IOException

/**
 * Project: Keepsake
 * File: EncryptedMediaDataSource
 *
 * Lets ExoPlayer play an encrypted video: each read decrypts only the chunk it lands in, in
 * memory. A seek opens the source again at the new position.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@OptIn(UnstableApi::class)
class EncryptedMediaDataSource(
    /** Opens the item a uri names; throws an [IOException] when the folders are locked. */
    private val openReader: (Uri) -> EncryptedFileReader
) : BaseDataSource(/* isNetwork = */ false) {

    private var reader: EncryptedFileReader? = null
    private var openedUri: Uri? = null
    private var position = 0L
    private var bytesLeft = 0L
    private var isTransferStarted = false

    override fun open(dataSpec: DataSpec): Long {
        openedUri = dataSpec.uri
        transferInitializing(dataSpec)
        val opened = try {
            openReader(dataSpec.uri).also { reader = it }
        } catch (e: IOException) {
            throw DataSourceException(e, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        }
        if (dataSpec.position > opened.size) {
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }
        position = dataSpec.position
        val available = opened.size - position
        bytesLeft = if (dataSpec.length == C.LENGTH_UNSET.toLong()) available else minOf(dataSpec.length, available)
        isTransferStarted = true
        transferStarted(dataSpec)
        return bytesLeft
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesLeft == 0L) return C.RESULT_END_OF_INPUT
        val source = reader ?: throw DataSourceException(PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        val count = try {
            source.read(position, buffer, offset, minOf(length.toLong(), bytesLeft).toInt())
        } catch (e: IOException) {
            throw DataSourceException(e, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        }
        if (count < 0) return C.RESULT_END_OF_INPUT
        position += count
        bytesLeft -= count
        bytesTransferred(count)
        return count
    }

    override fun getUri(): Uri? = openedUri

    override fun close() {
        openedUri = null
        reader?.close()
        reader = null
        if (isTransferStarted) {
            isTransferStarted = false
            transferEnded()
        }
    }

    class Factory(private val openReader: (Uri) -> EncryptedFileReader) : DataSource.Factory {
        override fun createDataSource(): DataSource = EncryptedMediaDataSource(openReader)
    }
}
