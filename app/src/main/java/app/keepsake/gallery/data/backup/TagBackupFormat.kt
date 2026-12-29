package app.keepsake.gallery.data.backup

import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.database.entity.TagGroupCrossRef
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Arrays

/**
 * Project: Keepsake
 * File: TagBackupFormat
 *
 * The tag backup file: one JSON document holding tags, file links and tag group memberships,
 *
 *   { "kind": "keepsake-tag-backup", "format": 2, "createdAt": <epoch ms>,
 *     "tags": [{tagId, tagName, isHidden, isCategory}],
 *     "fileTagCrossRefs": [{fileId, tagId}],
 *     "tagGroupCrossRefs": [{categoryTagId, memberTagId}] }
 *
 * optionally wrapped in [TagBackupCrypto]'s PIN envelope. Format 1 is the old pair
 * tags_backup.json + cross_refs_backup.json, still read by [decodeLegacy].
 *
 * Parsing walks the JSON tree by hand instead of Gson reflection, so R8 can't rename what it
 * reads, and every field is checked: a file either decodes completely or throws
 * [TagBackupException] before anything is applied. Pure, no Android.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
data class TagBackupData(
    val tags: List<TagEntity>,
    val fileTagCrossRefs: List<FileTagCrossRef>,
    val tagGroupCrossRefs: List<TagGroupCrossRef>,
)

/** A backup file's name split into its parts; [createdAt] is read from the name. */
data class TagBackupFileName(val createdAt: Instant, val isEncrypted: Boolean)

object TagBackupFormat {

    const val KIND = "keepsake-tag-backup"
    const val FORMAT_VERSION = 2

    const val LEGACY_TAGS_FILE = "tags_backup.json"
    const val LEGACY_LINKS_FILE = "cross_refs_backup.json"

    const val PLAIN_MIME_TYPE = "application/json"
    const val ENCRYPTED_MIME_TYPE = "application/octet-stream"

    private const val FILE_PREFIX = "keepsake-tags-"
    private const val KEY_FILE_PREFIX = "keepsake-encrypted-folders-"
    private const val PLAIN_EXTENSION = ".json"
    private const val ENCRYPTED_EXTENSION = ".enc"
    private val nameTimeFormat = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

    // the provider may add " (1)" or similar when a name is taken; anything after the stamp is ignored
    private val fileNamePattern = Regex("""^keepsake-tags-(\d{8}-\d{6})[^.]*\.(json|enc)$""")

    /** Name for a new backup made at [createdAt]; dated, so a backup never replaces another. */
    fun fileNameFor(createdAt: Instant, isEncrypted: Boolean, zone: ZoneId = ZoneId.systemDefault()): String {
        val stamp = LocalDateTime.ofInstant(createdAt, zone).format(nameTimeFormat)
        return FILE_PREFIX + stamp + if (isEncrypted) ENCRYPTED_EXTENSION else PLAIN_EXTENSION
    }

    /** The encrypted folders' key file, kept beside the backup of [createdAt]. */
    fun keyFileNameFor(createdAt: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
        KEY_FILE_PREFIX + LocalDateTime.ofInstant(createdAt, zone).format(nameTimeFormat) + ".key"

    fun isKeyFileName(name: String): Boolean = name.startsWith(KEY_FILE_PREFIX)

    /** True for every kind of file a tag backup writes, the key file's copy and the old pair included. */
    fun isBackupFile(name: String): Boolean =
        isKeyFileName(name) || parseFileName(name) != null || name == LEGACY_TAGS_FILE || name == LEGACY_LINKS_FILE

    /** Null for anything that isn't a backup this app wrote (including .tmp leftovers). */
    fun parseFileName(name: String, zone: ZoneId = ZoneId.systemDefault()): TagBackupFileName? {
        val match = fileNamePattern.matchEntire(name) ?: return null
        val createdAt = try {
            LocalDateTime.parse(match.groupValues[1], nameTimeFormat).atZone(zone).toInstant()
        } catch (_: DateTimeParseException) {
            return null
        }
        return TagBackupFileName(createdAt, isEncrypted = match.groupValues[2] == "enc")
    }

    fun encode(data: TagBackupData, createdAt: Instant): String {
        val root = JsonObject()
        root.addProperty("kind", KIND)
        root.addProperty("format", FORMAT_VERSION)
        root.addProperty("createdAt", createdAt.toEpochMilli())
        root.add("tags", JsonArray().apply {
            data.tags.forEach { tag ->
                add(JsonObject().apply {
                    addProperty("tagId", tag.tagId)
                    addProperty("tagName", tag.tagName)
                    addProperty("isHidden", tag.isHidden)
                    addProperty("isCategory", tag.isCategory)
                })
            }
        })
        root.add("fileTagCrossRefs", JsonArray().apply {
            data.fileTagCrossRefs.forEach { link ->
                add(JsonObject().apply {
                    addProperty("fileId", link.fileId)
                    addProperty("tagId", link.tagId)
                })
            }
        })
        root.add("tagGroupCrossRefs", JsonArray().apply {
            data.tagGroupCrossRefs.forEach { group ->
                add(JsonObject().apply {
                    addProperty("categoryTagId", group.categoryTagId)
                    addProperty("memberTagId", group.memberTagId)
                })
            }
        })
        return root.toString()
    }

    /**
     * The bytes of a backup file: the JSON as UTF-8, wrapped in the PIN envelope when [pin]
     * is given. The caller owns [pin] and clears it.
     */
    fun encodeFile(data: TagBackupData, createdAt: Instant, pin: CharArray?): ByteArray {
        val json = encode(data, createdAt).toByteArray(Charsets.UTF_8)
        if (pin == null) return json
        try {
            return TagBackupCrypto.encrypt(json, pin)
        } finally {
            Arrays.fill(json, 0)
        }
    }

    /**
     * Reads a single-file backup, protected or not. Throws [TagBackupException.PinRequired]
     * for a protected file without [pin], [TagBackupException.WrongPin] when it doesn't open.
     */
    fun decodeFile(bytes: ByteArray, pin: CharArray?): TagBackupData {
        if (!TagBackupCrypto.isEncrypted(bytes)) return decode(String(bytes, Charsets.UTF_8))
        if (pin == null || pin.isEmpty()) throw TagBackupException.PinRequired()
        val json = TagBackupCrypto.decrypt(bytes, pin)
        try {
            return decode(String(json, Charsets.UTF_8))
        } finally {
            Arrays.fill(json, 0)
        }
    }

    fun decode(json: String): TagBackupData {
        val root = parseTree(json).asObjectOrNull() ?: throw TagBackupException.NotABackup()
        if (root.stringOrNull("kind") != KIND) throw TagBackupException.NotABackup()
        val format = root.longOrNull("format") ?: throw TagBackupException.NotABackup()
        if (format > FORMAT_VERSION) throw TagBackupException.UnsupportedVersion()
        if (format != FORMAT_VERSION.toLong()) throw TagBackupException.NotABackup()

        val tags = readTags(root.arrayOrThrow("tags"))
        val links = readLinks(root.arrayOrThrow("fileTagCrossRefs"))
        val groups = root.arrayOrThrow("tagGroupCrossRefs").map { element ->
            val group = element.asObjectOrNull() ?: throw TagBackupException.NotABackup()
            TagGroupCrossRef(
                categoryTagId = group.longOrNull("categoryTagId") ?: throw TagBackupException.NotABackup(),
                memberTagId = group.longOrNull("memberTagId") ?: throw TagBackupException.NotABackup()
            )
        }.distinct()

        val tagIds = tags.map { it.tagId }.toSet()
        // written from one consistent snapshot, so a reference to a missing tag means damage
        if (links.any { it.tagId !in tagIds }) throw TagBackupException.NotABackup()
        if (groups.any { it.categoryTagId !in tagIds || it.memberTagId !in tagIds }) {
            throw TagBackupException.NotABackup()
        }
        return TagBackupData(tags, links, groups)
    }

    /**
     * Reads the old two-file backup (format 1). It never held tag groups. A link to a tag
     * that isn't in the file is dropped rather than failing the restore, so an old backup
     * that the old code accepted still restores.
     */
    fun decodeLegacy(tagsJson: String, linksJson: String): TagBackupData {
        val tagsArray = parseTree(tagsJson).asArrayOrNull() ?: throw TagBackupException.NotABackup()
        val linksArray = parseTree(linksJson).asArrayOrNull() ?: throw TagBackupException.NotABackup()
        val tags = readTags(tagsArray)
        val tagIds = tags.map { it.tagId }.toSet()
        val links = readLinks(linksArray).filter { it.tagId in tagIds }
        return TagBackupData(tags, links, emptyList())
    }

    private fun readTags(array: JsonArray): List<TagEntity> {
        val tags = array.map { element ->
            val tag = element.asObjectOrNull() ?: throw TagBackupException.NotABackup()
            val tagId = tag.longOrNull("tagId")?.takeIf { it > 0 } ?: throw TagBackupException.NotABackup()
            TagEntity(
                tagId = tagId,
                tagName = tag.stringOrNull("tagName") ?: throw TagBackupException.NotABackup(),
                // both flags were added after the first backups were written
                isHidden = tag.booleanOrNull("isHidden") ?: false,
                isCategory = tag.booleanOrNull("isCategory") ?: false
            )
        }
        if (tags.map { it.tagId }.toSet().size != tags.size) throw TagBackupException.NotABackup()
        return tags
    }

    private fun readLinks(array: JsonArray): List<FileTagCrossRef> = array.map { element ->
        val link = element.asObjectOrNull() ?: throw TagBackupException.NotABackup()
        FileTagCrossRef(
            fileId = link.stringOrNull("fileId")?.takeIf { it.isNotBlank() } ?: throw TagBackupException.NotABackup(),
            tagId = link.longOrNull("tagId") ?: throw TagBackupException.NotABackup()
        )
    }.distinct()

    private fun parseTree(json: String): JsonElement = try {
        JsonParser.parseString(json)
    } catch (_: JsonParseException) {
        throw TagBackupException.NotABackup()
    } catch (_: IllegalStateException) {
        throw TagBackupException.NotABackup()
    }

    private fun JsonElement.asObjectOrNull(): JsonObject? = if (isJsonObject) asJsonObject else null
    private fun JsonElement.asArrayOrNull(): JsonArray? = if (isJsonArray) asJsonArray else null

    private fun JsonObject.arrayOrThrow(name: String): JsonArray =
        get(name)?.asArrayOrNull() ?: throw TagBackupException.NotABackup()

    private fun JsonObject.primitive(name: String) =
        get(name)?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive

    private fun JsonObject.stringOrNull(name: String): String? =
        primitive(name)?.takeIf { it.isString }?.asString

    private fun JsonObject.booleanOrNull(name: String): Boolean? =
        primitive(name)?.takeIf { it.isBoolean }?.asBoolean

    private fun JsonObject.longOrNull(name: String): Long? {
        val value = primitive(name)?.takeIf { it.isNumber } ?: return null
        return try {
            value.asBigDecimal.longValueExact()
        } catch (_: ArithmeticException) {
            null
        } catch (_: NumberFormatException) {
            null
        }
    }
}
