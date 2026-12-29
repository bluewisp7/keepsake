package app.keepsake.gallery.data.encrypted

import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** An item's description: round trips, every field checked, and no name that leads out of a folder. */
class EncryptedItemMetadataTest {

    private val video = EncryptedItemMetadata(
        name = "v\u00fdlet \"1\" \uD83D\uDC34.mp4",
        folder = "Private/Trips",
        originalFolder = "Camera/2024",
        mimeType = "video/mp4",
        size = 5_000_000_000,
        modifiedTime = 1_700_000_000_123,
        addedTime = 1_800_000_000_456,
        fileId = "0123abcd",
        sha256 = "0a".repeat(32),
        width = 1080,
        height = 1920,
        durationMs = 61_000
    )

    private val unsafeNames = listOf(
        "", " ", ".", "..", "a/b", "/a", "a/", "a\\b", "..\\a", "a\u0000.jpg", "a\nb", "a\u007f", "a\u0085"
    )
    private val unsafeFolders =
        listOf("/", "/Private", "Private/", "a//b", "..", "../a", "a/../b", "a/..", "./a", "a/ /b", "a\\..\\b", "a\tb")

    private fun decodeWith(change: JsonObject.() -> Unit): EncryptedItemMetadata {
        val json = JsonParser.parseString(String(video.encode(), Charsets.UTF_8)).asJsonObject.apply(change)
        return EncryptedItemMetadata.decode(json.toString().toByteArray())
    }

    private fun assertInvalid(message: String, block: () -> Unit) {
        assertThrows(message, InvalidItemMetadataException::class.java) { block() }
    }

    @Test fun `a full description comes back unchanged`() {
        assertEquals(video, EncryptedItemMetadata.decode(video.encode()))
    }

    @Test fun `empty folders and unknown sizes come back unchanged`() {
        val photo = video.copy(folder = "", originalFolder = "", width = null, height = null, durationMs = null)
        assertEquals(photo, EncryptedItemMetadata.decode(photo.encode()))
        assertEquals(video.copy(durationMs = null), decodeWith { add("durationMs", JsonNull.INSTANCE) })
    }

    @Test fun `unknown fields are ignored`() {
        assertEquals(video, decodeWith {
            addProperty("rating", 5)
            add("later", JsonObject())
        })
    }

    @Test fun `a newer format is told apart from a broken one`() {
        assertThrows(EncryptedFileException.UnsupportedVersion::class.java) {
            decodeWith {
                addProperty("format", EncryptedItemMetadata.FORMAT_VERSION + 1)
                remove("name")
            }
        }
        assertInvalid("format 0") { decodeWith { addProperty("format", 0) } }
    }

    @Test fun `a missing required field is refused`() {
        val required = listOf(
            "format", "name", "folder", "originalFolder", "mimeType", "size", "modifiedTime", "addedTime", "fileId",
            "sha256"
        )
        for (field in required) assertInvalid(field) { decodeWith { remove(field) } }
    }

    @Test fun `a field of the wrong type or out of range is refused`() {
        val wrong = listOf<Pair<String, JsonElement>>(
            "name" to JsonPrimitive(1),
            "name" to JsonNull.INSTANCE,
            "folder" to JsonObject(),
            "mimeType" to JsonPrimitive(""),
            "fileId" to JsonPrimitive(" "),
            "size" to JsonPrimitive("12"),
            "size" to JsonPrimitive(-1),
            "size" to JsonPrimitive(1.5),
            "modifiedTime" to JsonPrimitive("9223372036854775808".toBigInteger()),
            "sha256" to JsonPrimitive("0A".repeat(32)),
            "sha256" to JsonPrimitive("0a".repeat(31)),
            "width" to JsonPrimitive(0),
            "height" to JsonPrimitive(1L shl 32),
            "durationMs" to JsonPrimitive(-1),
            "durationMs" to JsonPrimitive(true)
        )
        for ((field, value) in wrong) assertInvalid("$field = $value") { decodeWith { add(field, value) } }
    }

    @Test fun `content that is not a JSON object is refused`() {
        for (text in listOf("", "null", "[]", "12", "{", "{\"format\":1", "\uFFFD\u0001")) {
            assertInvalid(text) { EncryptedItemMetadata.decode(text.toByteArray()) }
        }
    }

    @Test fun `names and folders that could lead out of a folder are refused`() {
        for (name in unsafeNames) {
            assertFalse(name, EncryptedItemMetadata.isValidName(name))
            assertInvalid(name) { decodeWith { addProperty("name", name) } }
            assertThrows(IllegalArgumentException::class.java) { video.copy(name = name) }
        }
        for (folder in unsafeFolders) {
            assertFalse(folder, EncryptedItemMetadata.isValidFolder(folder))
            assertInvalid(folder) { decodeWith { addProperty("folder", folder) } }
            assertInvalid(folder) { decodeWith { addProperty("originalFolder", folder) } }
        }
    }

    @Test fun `ordinary names with dots, spaces and accents are allowed`() {
        for (name in listOf(".hidden", "a..b.jpg", "...", " l\u00e9to 2024.jpg", "\u5bb6\u65cf.png")) {
            assertTrue(name, EncryptedItemMetadata.isValidName(name))
        }
        assertTrue(EncryptedItemMetadata.isValidFolder(""))
        assertTrue(EncryptedItemMetadata.isValidFolder(".private/a b/c"))
    }

    @Test fun `printing an item shows nothing about it`() {
        assertEquals("EncryptedItemMetadata", video.toString())
    }
}
