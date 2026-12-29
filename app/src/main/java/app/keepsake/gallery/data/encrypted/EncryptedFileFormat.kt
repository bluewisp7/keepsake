package app.keepsake.gallery.data.encrypted

import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Project: Keepsake
 * File: EncryptedFileFormat
 *
 * The container every file in the encrypted folder uses. Pure JCA (AES-256-GCM), no Android.
 * The content is cut into chunks that open on their own, so a video can seek without
 * decrypting what lies before.
 *
 * Layout (big-endian):
 *   magic         8 bytes  "KSENCFIL"
 *   version       1 byte   [VERSION]
 *   kind          1 byte   [EncryptedFileKind.code]
 *   id           16 bytes  the item the file belongs to, also its name on disk
 *   chunk size    4 bytes  plain bytes per chunk
 *   plain size    8 bytes
 *   key nonce    12 bytes
 *   file key     48 bytes  this file's random key, AES-GCM under the master key; every header
 *                          byte before the nonce is the associated data, so none can be changed
 *   chunks       each plain chunk through AES-GCM with the file key, plus its 16-byte tag
 *
 * A chunk's nonce is its number. That is safe because a file key encrypts exactly one file, once:
 * never encrypt again with a key read from a header. The number and the plain size in the header
 * make a moved, missing or extra chunk fail.
 *
 * Never log a key, a name or decrypted content.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
object EncryptedFileFormat {

    const val VERSION: Byte = 1
    const val CHUNK_SIZE = 64 * 1024
    const val ID_BYTES = 16
    const val KEY_BYTES = 32

    internal const val TAG_BYTES = 16
    private const val NONCE_BYTES = 12
    private val MAGIC = "KSENCFIL".toByteArray(Charsets.US_ASCII)
    private val FIELDS_BYTES = MAGIC.size + 1 + 1 + ID_BYTES + 4 + 8
    val HEADER_BYTES = FIELDS_BYTES + NONCE_BYTES + KEY_BYTES + TAG_BYTES

    // what a header may ask for, so a damaged file can't make the reader allocate gigabytes
    private val CHUNK_SIZE_RANGE = 1024..(4 * 1024 * 1024)

    private val secureRandom = SecureRandom()

    fun newId(): ByteArray = ByteArray(ID_BYTES).also(secureRandom::nextBytes)

    /** Bytes on disk for [plainSize] bytes of content. */
    fun encryptedSize(plainSize: Long, chunkSize: Int = CHUNK_SIZE): Long =
        HEADER_BYTES + plainSize + chunkCount(plainSize, chunkSize) * TAG_BYTES

    /**
     * Encrypts exactly [plainSize] bytes of [input] to [output]; closes neither.
     *
     * @throws IOException when [input] holds fewer or more bytes, so a file that changed while
     *   it was read never ends up as a silently cut copy
     */
    fun encrypt(
        input: InputStream,
        plainSize: Long,
        output: OutputStream,
        masterKey: SecretKey,
        kind: EncryptedFileKind,
        id: ByteArray,
        chunkSize: Int = CHUNK_SIZE
    ) {
        require(id.size == ID_BYTES && plainSize >= 0 && chunkSize in CHUNK_SIZE_RANGE)
        val fields = ByteBuffer.allocate(FIELDS_BYTES)
            .put(MAGIC).put(VERSION).put(kind.code).put(id).putInt(chunkSize).putLong(plainSize)
            .array()
        val keyNonce = ByteArray(NONCE_BYTES).also(secureRandom::nextBytes)
        val fileKey = ByteArray(KEY_BYTES).also(secureRandom::nextBytes)
        try {
            val wrap = cipher(Cipher.ENCRYPT_MODE, masterKey, keyNonce)
            wrap.updateAAD(fields)
            output.write(fields)
            output.write(keyNonce)
            output.write(wrap.doFinal(fileKey))

            val key = SecretKeySpec(fileKey, "AES")
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val plain = ByteArray(chunkSize)
            val sealed = ByteArray(chunkSize + TAG_BYTES)
            var left = plainSize
            var index = 0L
            while (left > 0) {
                val size = minOf(left, chunkSize.toLong()).toInt()
                input.readExactly(plain, size)
                cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BYTES * 8, chunkNonce(index++)))
                output.write(sealed, 0, cipher.doFinal(plain, 0, size, sealed, 0))
                left -= size
            }
            if (input.read() != -1) throw IOException("The input is longer than expected")
            Arrays.fill(plain, 0)
        } finally {
            Arrays.fill(fileKey, 0)
        }
    }

    internal fun chunkCount(plainSize: Long, chunkSize: Int): Long = (plainSize + chunkSize - 1) / chunkSize

    internal fun chunkNonce(index: Long): ByteArray =
        ByteBuffer.allocate(NONCE_BYTES).putInt(0).putLong(index).array()

    /**
     * Reads and checks a header. [actualSize] is the file's length on disk.
     *
     * @throws EncryptedFileException.WrongKeyOrDamaged when the key is wrong or a byte was changed
     */
    internal fun openHeader(header: ByteArray, actualSize: Long, masterKey: SecretKey): Header {
        if (header.size != HEADER_BYTES || !MAGIC.indices.all { header[it] == MAGIC[it] }) {
            throw EncryptedFileException.NotEncrypted()
        }
        val buffer = ByteBuffer.wrap(header)
        buffer.position(MAGIC.size)
        if (buffer.get() != VERSION) throw EncryptedFileException.UnsupportedVersion()
        val kindCode = buffer.get()
        val id = ByteArray(ID_BYTES).also { buffer.get(it) }
        val chunkSize = buffer.int
        val plainSize = buffer.long
        val nonce = ByteArray(NONCE_BYTES).also { buffer.get(it) }
        val fileKey = opening {
            val cipher = cipher(Cipher.DECRYPT_MODE, masterKey, nonce)
            cipher.updateAAD(header, 0, FIELDS_BYTES)
            cipher.doFinal(header, FIELDS_BYTES + NONCE_BYTES, KEY_BYTES + TAG_BYTES)
        }
        // checked after the header proved genuine, so these only fail on a cut or extended file
        val kind = EncryptedFileKind.entries.firstOrNull { it.code == kindCode }
        if (kind == null || chunkSize !in CHUNK_SIZE_RANGE || plainSize < 0 ||
            encryptedSize(plainSize, chunkSize) != actualSize
        ) {
            throw EncryptedFileException.WrongKeyOrDamaged()
        }
        return Header(kind, id, chunkSize, plainSize, SecretKeySpec(fileKey, "AES").also { Arrays.fill(fileKey, 0) })
    }

    internal inline fun <T> opening(block: () -> T): T = try {
        block()
    } catch (_: GeneralSecurityException) {
        throw EncryptedFileException.WrongKeyOrDamaged()
    }

    private fun cipher(mode: Int, key: SecretKey, nonce: ByteArray): Cipher =
        Cipher.getInstance(TRANSFORMATION).apply { init(mode, key, GCMParameterSpec(TAG_BYTES * 8, nonce)) }

    private fun InputStream.readExactly(target: ByteArray, size: Int) {
        var done = 0
        while (done < size) {
            val read = read(target, done, size - done)
            if (read < 0) throw EOFException("The input is shorter than expected")
            done += read
        }
    }

    internal const val TRANSFORMATION = "AES/GCM/NoPadding"

    internal class Header(
        val kind: EncryptedFileKind,
        val id: ByteArray,
        val chunkSize: Int,
        val plainSize: Long,
        val fileKey: SecretKey
    )
}

/** What a file holds. Part of the authenticated header, so one kind can't pass for another. */
enum class EncryptedFileKind(val code: Byte) { MEDIA(1), METADATA(2), THUMBNAIL(3) }

/** Fixed messages only: these can reach a log or the screen. */
sealed class EncryptedFileException(message: String) : IOException(message) {
    class NotEncrypted : EncryptedFileException("Not an encrypted Keepsake file")
    class UnsupportedVersion : EncryptedFileException("Made by a newer version")

    /** GCM can't tell a wrong key from changed bytes. */
    class WrongKeyOrDamaged : EncryptedFileException("Wrong key or damaged file")
}

/**
 * Random access to the plain content of one encrypted file. Holds one decrypted chunk in memory,
 * cleared on [close]. Every byte handed out has passed its chunk's check.
 *
 * Safe to call from several threads, one at a time.
 */
class EncryptedFileReader(file: File, masterKey: SecretKey) : AutoCloseable {

    private val source = RandomAccessFile(file, "r")
    private val header: EncryptedFileFormat.Header
    private val cipher = Cipher.getInstance(EncryptedFileFormat.TRANSFORMATION)
    private val sealed: ByteArray
    private val plain: ByteArray
    private var loadedChunk = -1L
    private var isClosed = false

    init {
        try {
            val bytes = ByteArray(EncryptedFileFormat.HEADER_BYTES)
            if (source.length() < bytes.size) throw EncryptedFileException.NotEncrypted()
            source.readFully(bytes)
            header = EncryptedFileFormat.openHeader(bytes, source.length(), masterKey)
        } catch (e: Throwable) {
            source.close()
            throw e
        }
        sealed = ByteArray(header.chunkSize + EncryptedFileFormat.TAG_BYTES)
        // GCM decryption may ask for room for the tag as well
        plain = ByteArray(header.chunkSize + EncryptedFileFormat.TAG_BYTES)
    }

    /** Size of the plain content. */
    val size: Long get() = header.plainSize
    val kind: EncryptedFileKind get() = header.kind
    val id: ByteArray get() = header.id.copyOf()

    /** Copies up to [length] bytes from [position] into [target]; -1 at the end. */
    @Synchronized
    fun read(position: Long, target: ByteArray, offset: Int, length: Int): Int {
        if (isClosed) throw IOException("The reader is closed")
        require(position >= 0 && offset >= 0 && length >= 0 && length <= target.size - offset)
        if (length == 0) return 0
        if (position >= size) return -1
        val chunk = position / header.chunkSize
        load(chunk)
        val start = (position % header.chunkSize).toInt()
        val count = minOf(length, chunkLength(chunk) - start)
        System.arraycopy(plain, start, target, offset, count)
        return count
    }

    /** The content from [position] on. Closing the stream does not close the reader. */
    fun stream(position: Long = 0): InputStream = object : InputStream() {
        private var at = position
        private val single = ByteArray(1)

        override fun read(): Int = if (read(single, 0, 1) < 0) -1 else single[0].toInt() and 0xFF

        override fun read(target: ByteArray, offset: Int, length: Int): Int =
            this@EncryptedFileReader.read(at, target, offset, length).also { if (it > 0) at += it }

        override fun skip(count: Long): Long = count.coerceIn(0, maxOf(0, size - at)).also { at += it }

        override fun available(): Int = (size - at).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
    }

    /** The whole content; only for small files such as metadata, thumbnails and photos. */
    fun readAll(): ByteArray {
        if (size > Int.MAX_VALUE - 8) throw IOException("Too large to read at once")
        val result = ByteArray(size.toInt())
        var done = 0
        while (done < result.size) done += read(done.toLong(), result, done, result.size - done)
        return result
    }

    private fun load(chunk: Long) {
        if (chunk == loadedChunk) return
        loadedChunk = -1
        val length = chunkLength(chunk)
        source.seek(EncryptedFileFormat.HEADER_BYTES + chunk * sealed.size)
        source.readFully(sealed, 0, length + EncryptedFileFormat.TAG_BYTES)
        EncryptedFileFormat.opening {
            val spec = GCMParameterSpec(EncryptedFileFormat.TAG_BYTES * 8, EncryptedFileFormat.chunkNonce(chunk))
            cipher.init(Cipher.DECRYPT_MODE, header.fileKey, spec)
            cipher.doFinal(sealed, 0, length + EncryptedFileFormat.TAG_BYTES, plain, 0)
        }
        loadedChunk = chunk
    }

    private fun chunkLength(chunk: Long): Int =
        minOf(header.chunkSize.toLong(), size - chunk * header.chunkSize).toInt()

    @Synchronized
    override fun close() {
        if (isClosed) return
        isClosed = true
        loadedChunk = -1
        Arrays.fill(plain, 0)
        source.close()
    }
}
