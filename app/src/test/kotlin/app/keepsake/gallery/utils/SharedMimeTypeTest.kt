package app.keepsake.gallery.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class SharedMimeTypeTest {

    @Test fun `one type is kept exactly`() {
        assertEquals("image/jpeg", FileOpenUtils.sharedMimeType(listOf("image/jpeg", "image/jpeg")))
    }

    @Test fun `mixed photos share as any image`() {
        assertEquals("image/*", FileOpenUtils.sharedMimeType(listOf("image/jpeg", "image/png")))
    }

    @Test fun `photos and videos share as anything`() {
        assertEquals("*/*", FileOpenUtils.sharedMimeType(listOf("image/jpeg", "video/mp4")))
    }

    @Test fun `unknown types share as anything`() {
        assertEquals("*/*", FileOpenUtils.sharedMimeType(listOf("*/*", "*/*", "image/png")))
    }

    @Test fun `no files share as anything`() {
        assertEquals("*/*", FileOpenUtils.sharedMimeType(emptyList()))
    }
}
