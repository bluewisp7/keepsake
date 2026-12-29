package app.keepsake.gallery.data.encrypted

import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser

/**
 * Project: Keepsake
 * File: EncryptedItemMetadata
 *
 * What the library would otherwise know about an encrypted item: the plain content of its
 * [EncryptedFolder.METADATA_SUFFIX] file, one JSON object in UTF-8. Pure, no Android.
 *
 * The JSON tree is walked by hand instead of Gson reflection, so R8 can't rename what it reads.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
data class EncryptedItemMetadata(
    val name: String,
    /** Where it is shown among the encrypted folders, such as `Private/Trips`; empty for the top. */
    val folder: String,
    /** Where it came from, relative to the scan folder; empty for the scan folder itself. */
    val originalFolder: String,
    val mimeType: String,
    val size: Long,
    /** Epoch milliseconds, like every time here. */
    val modifiedTime: Long,
    val addedTime: Long,
    /** The library's id for this content, which its tags are attached to. */
    val fileId: String,
    /** Of the plain content, as 64 lowercase hex digits. */
    val sha256: String,
    /** As shown, so after any rotation the file asks for. Null where unknown, like [height]. */
    val width: Int?,
    val height: Int?,
    /** Null for a photo, or where unknown. */
    val durationMs: Long?
) {
    init {
        require(isValidName(name)) { "Invalid name" }
        require(isValidFolder(folder)) { "Invalid folder" }
        require(isValidFolder(originalFolder)) { "Invalid original folder" }
        require(mimeType.isNotBlank()) { "Missing type" }
        require(fileId.isNotBlank()) { "Missing file id" }
        require(sha256.matches(SHA256_PATTERN)) { "Invalid hash" }
        require(size >= 0) { "Negative size" }
        require((width ?: 1) > 0 && (height ?: 1) > 0) { "Invalid dimensions" }
        require((durationMs ?: 0) >= 0) { "Negative duration" }
    }

    // names must not reach a log by way of a string template
    override fun toString(): String = "EncryptedItemMetadata"

    fun encode(): ByteArray = JsonObject().apply {
        addProperty("format", FORMAT_VERSION)
        addProperty("name", name)
        addProperty("folder", folder)
        addProperty("originalFolder", originalFolder)
        addProperty("mimeType", mimeType)
        addProperty("size", size)
        addProperty("modifiedTime", modifiedTime)
        addProperty("addedTime", addedTime)
        addProperty("fileId", fileId)
        addProperty("sha256", sha256)
        width?.let { addProperty("width", it) }
        height?.let { addProperty("height", it) }
        durationMs?.let { addProperty("durationMs", it) }
    }.toString().toByteArray(Charsets.UTF_8)

    companion object {
        const val FORMAT_VERSION = 1

        private val SHA256_PATTERN = Regex("[0-9a-f]{64}")

        /**
         * True for one plain file or folder name. The name ends up in a path when the item moves
         * back, so nothing that could lead out of a folder may pass.
         */
        fun isValidName(name: String): Boolean =
            name.isNotBlank() && name != "." && name != ".." &&
                name.none { it == '/' || it == '\\' || it.isISOControl() }

        /** True for the empty path, or names joined by single slashes. */
        fun isValidFolder(path: String): Boolean = path.isEmpty() || path.split('/').all(::isValidName)

        /**
         * Reads what [encode] wrote. Fields it doesn't know are ignored.
         *
         * @throws EncryptedFileException.UnsupportedVersion when a newer format made it
         * @throws InvalidItemMetadataException when a field is missing, of the wrong type or unsafe
         */
        fun decode(bytes: ByteArray): EncryptedItemMetadata {
            val root = try {
                JsonParser.parseString(String(bytes, Charsets.UTF_8))
            } catch (_: JsonParseException) {
                throw InvalidItemMetadataException()
            }
            if (!root.isJsonObject) throw InvalidItemMetadataException()
            val item = root.asJsonObject
            val format = item.long("format")
            if (format > FORMAT_VERSION) throw EncryptedFileException.UnsupportedVersion()
            if (format < 1) throw InvalidItemMetadataException()
            return try {
                EncryptedItemMetadata(
                    name = item.string("name"),
                    folder = item.string("folder"),
                    originalFolder = item.string("originalFolder"),
                    mimeType = item.string("mimeType"),
                    size = item.long("size"),
                    modifiedTime = item.long("modifiedTime"),
                    addedTime = item.long("addedTime"),
                    fileId = item.string("fileId"),
                    sha256 = item.string("sha256"),
                    width = item.optionalInt("width"),
                    height = item.optionalInt("height"),
                    durationMs = item.optionalLong("durationMs")
                )
            } catch (_: IllegalArgumentException) {
                throw InvalidItemMetadataException()
            }
        }

        private fun JsonObject.string(name: String): String =
            get(name)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
                ?: throw InvalidItemMetadataException()

        private fun JsonObject.long(name: String): Long {
            val value = get(name)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }
                ?: throw InvalidItemMetadataException()
            return try {
                value.asBigDecimal.longValueExact()
            } catch (_: ArithmeticException) {
                throw InvalidItemMetadataException()
            } catch (_: NumberFormatException) {
                throw InvalidItemMetadataException()
            }
        }

        private fun JsonObject.optionalLong(name: String): Long? =
            if (get(name)?.isJsonNull != false) null else long(name)

        private fun JsonObject.optionalInt(name: String): Int? = optionalLong(name)?.let {
            if (it in 1..Int.MAX_VALUE) it.toInt() else throw InvalidItemMetadataException()
        }
    }
}

/** The file opened, but what it holds is not a usable item description. */
class InvalidItemMetadataException : EncryptedFileException("Invalid item metadata")
