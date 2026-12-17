package app.keepsake.gallery.utils

/**
 * Project: Keepsake
 * File: FileNameEllipsisTest
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FileNameEllipsisTest {

    private fun maxChars(n: Int): (String) -> Boolean = { it.length <= n }

    @Test
    fun `short name is left alone`() {
        assertEquals("cat.jpg", FileNameEllipsis.ellipsize("cat.jpg", maxChars(20)))
    }

    @Test
    fun `long name keeps its extension`() {
        assertEquals(
            "holiday_at...mp4",
            FileNameEllipsis.ellipsize("holiday_at_the_lake_2024.mp4", maxChars(16))
        )
    }

    @Test
    fun `relative path keeps the extension`() {
        assertEquals(
            "Camera/2024/...jpeg",
            FileNameEllipsis.ellipsize("Camera/2024/IMG_0001_long.jpeg", maxChars(19))
        )
    }

    @Test
    fun `name without extension ends with the ellipsis`() {
        assertEquals("README_lo...", FileNameEllipsis.ellipsize("README_long_file", maxChars(12)))
    }

    @Test
    fun `nothing fits still shows the extension`() {
        assertEquals("...mp4", FileNameEllipsis.ellipsize("video.mp4", maxChars(2)))
    }

    @Test
    fun `extension rules`() {
        assertEquals("mp4", FileNameEllipsis.extensionOf("a.b.mp4"))
        assertNull(FileNameEllipsis.extensionOf(".nomedia"))
        assertNull(FileNameEllipsis.extensionOf("archive."))
        assertNull(FileNameEllipsis.extensionOf("folder.v2/file"))
        assertNull(FileNameEllipsis.extensionOf("notes.verylongext"))
    }
}
