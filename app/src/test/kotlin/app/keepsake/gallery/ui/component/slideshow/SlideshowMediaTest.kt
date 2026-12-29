package app.keepsake.gallery.ui.component.slideshow

import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.data.encrypted.EncryptedMediaUri
import app.keepsake.gallery.ui.navigation.toMediaUris
import org.junit.Assert.assertEquals
import org.junit.Test

class SlideshowMediaTest {

    private fun file(uri: String, mimeType: String) = FileEntity("id", uri, "name", mimeType, "/r", "name", 1, 1, 1)

    /** 'p' is a plain slide, 'e' an encrypted one. */
    private fun slides(kinds: String) = kinds.mapIndexed { index, kind ->
        SlideshowMedia(if (kind == 'e') EncryptedMediaUri.of("$index") else "/r/$index.jpg", isVideo = false)
    }

    @Test fun `an encrypted file's kind comes from its stored type, a plain one's from its path`() {
        val photo = EncryptedMediaUri.of("1")
        val video = EncryptedMediaUri.of("2")
        val media = listOf(
            file("/r/a.jpg", "*/*"), file(photo, "image/jpeg"), file(video, "video/mp4"),
            file("/r/b.mp4", "*/*"), file("/r/c.txt", "image/jpeg"), file(EncryptedMediaUri.of("3"), "audio/mpeg")
        ).toMediaUris()
        assertEquals(
            listOf(
                SlideshowMedia("/r/a.jpg", isVideo = false), SlideshowMedia(photo, isVideo = false),
                SlideshowMedia(video, isVideo = true), SlideshowMedia("/r/b.mp4", isVideo = true)
            ),
            media
        )
    }

    @Test fun `a plain slide stays in view when the encrypted ones go`() {
        assertEquals(1, pageWithoutEncrypted(slides("epepp"), currentPage = 3))
        assertEquals(0, pageWithoutEncrypted(slides("pee"), currentPage = 0))
    }

    @Test fun `an encrypted slide gives way to the next plain one`() {
        assertEquals(1, pageWithoutEncrypted(slides("peep"), currentPage = 1))
    }

    @Test fun `with no plain slide after it the slideshow starts over`() {
        assertEquals(0, pageWithoutEncrypted(slides("ppe"), currentPage = 2))
        assertEquals(0, pageWithoutEncrypted(slides("eee"), currentPage = 1))
    }
}
