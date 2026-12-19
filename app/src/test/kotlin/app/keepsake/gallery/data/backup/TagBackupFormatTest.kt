package app.keepsake.gallery.data.backup

import app.keepsake.gallery.data.database.entity.FileTagCrossRef
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.data.database.entity.TagGroupCrossRef
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The single-file format, the old two-file format and the file names. */
class TagBackupFormatTest {

    private val data = TagBackupData(
        tags = listOf(
            TagEntity(tagId = 1, tagName = "trip"),
            TagEntity(tagId = 2, tagName = "hidden_private", isHidden = true),
            TagEntity(tagId = 3, tagName = "places", isCategory = true),
            TagEntity(tagId = 4, tagName = "zażółć \"quoted\""),
        ),
        fileTagCrossRefs = listOf(FileTagCrossRef("hash-a", 1), FileTagCrossRef("hash-b", 2)),
        tagGroupCrossRefs = listOf(TagGroupCrossRef(3, 1), TagGroupCrossRef(3, 4)),
    )
    private val now = Instant.parse("2026-12-19T10:30:00Z")

    private inline fun <reified T : Throwable> assertThrows(block: () -> Unit) {
        try {
            block()
            fail("expected ${T::class.simpleName}")
        } catch (e: Throwable) {
            if (e !is T) throw e
        }
    }

    @Test fun `encode then decode gives the same data, groups included`() {
        assertEquals(data, TagBackupFormat.decode(TagBackupFormat.encode(data, now)))
    }

    @Test fun `the file holds kind, format and creation time`() {
        val json = TagBackupFormat.encode(data, now)
        assertTrue(json.contains("\"kind\":\"keepsake-tag-backup\""))
        assertTrue(json.contains("\"format\":2"))
        assertTrue(json.contains("\"createdAt\":${now.toEpochMilli()}"))
    }

    @Test fun `a plain file passes through decodeFile without a PIN`() {
        val bytes = TagBackupFormat.encodeFile(data, now, pin = null)
        assertFalse(TagBackupCrypto.isEncrypted(bytes))
        assertEquals(data, TagBackupFormat.decodeFile(bytes, pin = null))
        assertEquals(data, TagBackupFormat.decodeFile(bytes, "9999".toCharArray()))
    }

    @Test fun `a protected file needs its PIN`() {
        val bytes = TagBackupFormat.encodeFile(data, now, "2468".toCharArray())
        assertTrue(TagBackupCrypto.isEncrypted(bytes))
        assertThrows<TagBackupException.PinRequired> { TagBackupFormat.decodeFile(bytes, null) }
        assertThrows<TagBackupException.WrongPin> { TagBackupFormat.decodeFile(bytes, "2469".toCharArray()) }
        assertEquals(data, TagBackupFormat.decodeFile(bytes, "2468".toCharArray()))
    }

    @Test fun `an old two-file backup still decodes, without groups`() {
        // exactly what the old Gson-based backup wrote
        val gson = com.google.gson.Gson()
        val legacy = TagBackupFormat.decodeLegacy(gson.toJson(data.tags), gson.toJson(data.fileTagCrossRefs))
        assertEquals(data.tags, legacy.tags)
        assertEquals(data.fileTagCrossRefs, legacy.fileTagCrossRefs)
        assertTrue(legacy.tagGroupCrossRefs.isEmpty())
    }

    @Test fun `an old backup from before the hidden and category flags decodes with them off`() {
        val legacy = TagBackupFormat.decodeLegacy("""[{"tagId":7,"tagName":"old"}]""", """[{"fileId":"x","tagId":7}]""")
        assertEquals(listOf(TagEntity(tagId = 7, tagName = "old")), legacy.tags)
    }

    @Test fun `an old backup drops links to tags it doesn't hold instead of failing`() {
        val legacy = TagBackupFormat.decodeLegacy(
            """[{"tagId":7,"tagName":"old"}]""",
            """[{"fileId":"x","tagId":7},{"fileId":"y","tagId":8}]"""
        )
        assertEquals(listOf(FileTagCrossRef("x", 7)), legacy.fileTagCrossRefs)
    }

    @Test fun `damaged or foreign content is NotABackup`() {
        val good = TagBackupFormat.encode(data, now)
        listOf(
            "", "not json", "[]", "{}", good.dropLast(10),
            good.replace("keepsake-tag-backup", "something-else"),
            good.replace("\"format\":2", "\"format\":1"),
            good.replace("\"tagName\":\"trip\"", "\"tagName\":null"),
            good.replace("\"fileId\":\"hash-a\"", "\"fileId\":\"\""),
            good.replace("\"tagId\":4,", "\"tagId\":1,"), // duplicate tag id
            good.replace("\"memberTagId\":4", "\"memberTagId\":99"), // group to a missing tag
            good.replace("{\"fileId\":\"hash-b\",\"tagId\":2}", "{\"fileId\":\"hash-b\",\"tagId\":99}"),
            good.replace(",\"tagGroupCrossRefs\":[", ",\"groups\":["),
        ).forEach { json ->
            try {
                TagBackupFormat.decode(json)
                fail("accepted: $json")
            } catch (_: TagBackupException.NotABackup) {
            }
        }
        assertThrows<TagBackupException.NotABackup> { TagBackupFormat.decodeLegacy("{}", "[]") }
        assertThrows<TagBackupException.NotABackup> { TagBackupFormat.decodeLegacy("not json", "[]") }
    }

    @Test fun `a newer format is UnsupportedVersion`() {
        val json = TagBackupFormat.encode(data, now).replace("\"format\":2", "\"format\":3")
        assertThrows<TagBackupException.UnsupportedVersion> { TagBackupFormat.decode(json) }
    }

    @Test fun `file names are dated and parse back`() {
        val plainName = TagBackupFormat.fileNameFor(now, isEncrypted = false, zone = ZoneOffset.UTC)
        val lockedName = TagBackupFormat.fileNameFor(now, isEncrypted = true, zone = ZoneOffset.UTC)
        assertEquals("keepsake-tags-20261219-103000.json", plainName)
        assertEquals("keepsake-tags-20261219-103000.enc", lockedName)
        assertEquals(TagBackupFileName(now, false), TagBackupFormat.parseFileName(plainName, ZoneOffset.UTC))
        assertEquals(TagBackupFileName(now, true), TagBackupFormat.parseFileName(lockedName, ZoneOffset.UTC))
        assertEquals(TagBackupFileName(now, false), TagBackupFormat.parseFileName("keepsake-tags-20261219-103000 (1).json", ZoneOffset.UTC))
    }

    @Test fun `other names are not backups`() {
        listOf(
            "tags_backup.json", "keepsake-tags-20261219-103000.json.tmp", "keepsake-tags-2026.json",
            "keepsake-tags-20261399-103000.json", "photo.jpg", "keepsake-tags-20261219-103000.txt",
        ).forEach { assertNull(it, TagBackupFormat.parseFileName(it, ZoneOffset.UTC)) }
    }
}
