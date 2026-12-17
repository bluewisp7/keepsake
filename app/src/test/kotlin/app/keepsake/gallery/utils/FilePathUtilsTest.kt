package app.keepsake.gallery.utils

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class FilePathUtilsTest {

    @Test fun `relative to a scan folder on another volume`() {
        assertEquals(
            "Trips/2024/a.jpg",
            FilePathUtils.getRelativePath("/storage/ABCD-1234/.x/Trips/2024/a.jpg", "/storage/ABCD-1234/.x")
        )
    }

    @Test fun `relative to a scan folder on primary storage`() {
        assertEquals(
            "a.jpg",
            FilePathUtils.getRelativePath("/storage/emulated/0/Pictures/Private/a.jpg", "/storage/emulated/0/Pictures/Private")
        )
        assertEquals(
            "Sub/a.jpg",
            FilePathUtils.getRelativePath("/storage/emulated/0/Pictures/Private/Sub/a.jpg", "/storage/emulated/0/Pictures/Private")
        )
    }

    @Test fun `a trailing slash on the scan folder changes nothing`() {
        assertEquals(
            "Sub/a.jpg",
            FilePathUtils.getRelativePath("/storage/ABCD-1234/.x/Sub/a.jpg", "/storage/ABCD-1234/.x/")
        )
    }

    @Test fun `a sibling folder sharing the name prefix is not inside the scan folder`() {
        val sibling = "/storage/emulated/0/Pictures/Private2/a.jpg"
        assertEquals(sibling, FilePathUtils.getRelativePath(sibling, "/storage/emulated/0/Pictures/Private"))
    }

    @Test fun `a path outside the scan folder is returned unchanged`() {
        val outside = "/storage/emulated/0/DCIM/a.jpg"
        assertEquals(outside, FilePathUtils.getRelativePath(outside, "/storage/ABCD-1234/.x"))
    }

    @Test fun `without a scan folder the path is returned unchanged`() {
        val path = "/storage/emulated/0/DCIM/a.jpg"
        assertEquals(path, FilePathUtils.getRelativePath(path, null))
        assertEquals(path, FilePathUtils.getRelativePath(path, ""))
    }

    @Test fun `the folder itself has no relative path inside it`() {
        val root = "/storage/ABCD-1234/.x"
        assertEquals(root, FilePathUtils.getRelativePath(root, root))
    }

    @Test fun `scan formula and move formula agree`() {
        val root = "/storage/ABCD-1234/.x"
        val file = File("$root/Trips/a.jpg")
        assertEquals(
            FilePathUtils.getRelativePath(file.absolutePath, root),
            app.keepsake.gallery.data.repository.sync.DiskEntry.of(file, root).relativePath
        )
    }

    @Test fun `new formats map to registered mime types`() {
        assertEquals("image/heic", FilePathUtils.getMimeType(File("a.heic")))
        assertEquals("image/heif", FilePathUtils.getMimeType(File("a.heif")))
        assertEquals("image/avif", FilePathUtils.getMimeType(File("a.avif")))
        assertEquals("image/jpeg", FilePathUtils.getMimeType(File("a.jpg")))
        assertEquals("image/jpeg", FilePathUtils.getMimeType(File("a.jpeg")))
        assertEquals("video/3gpp", FilePathUtils.getMimeType(File("a.3gp")))
    }

    @Test fun `mime type ignores the extension's letter case`() {
        assertEquals("image/jpeg", FilePathUtils.getMimeType(File("IMG_0001.JPG")))
        assertEquals("image/heic", FilePathUtils.getMimeType(File("IMG_0001.HEIC")))
        assertEquals("video/mp4", FilePathUtils.getMimeType(File("clip.MP4")))
    }

    @Test fun `unsupported extensions stay unknown`() {
        assertEquals("*/*", FilePathUtils.getMimeType(File("notes.txt")))
        assertEquals("*/*", FilePathUtils.getMimeType(File("noextension")))
    }

    @Test fun `every supported format is classified as image, video or audio`() {
        (AppConstants.SUPPORTED_IMAGE_FORMATS + AppConstants.SUPPORTED_VIDEO_FORMATS + AppConstants.SUPPORTED_AUDIO_FORMATS)
            .forEach { assertEquals(false, FilePathUtils.getMimeType(File("a.$it")) == "*/*") }
    }

    @Test fun `tree ids map to the volume they name`() {
        assertEquals("/storage/emulated/0/.x", FilePathUtils.treeDocumentIdToPath("primary:.x"))
        assertEquals("/storage/emulated/0/Pictures/Private", FilePathUtils.treeDocumentIdToPath("primary:Pictures/Private"))
        assertEquals("/storage/emulated/0", FilePathUtils.treeDocumentIdToPath("primary:"))
        assertEquals("/storage/ABCD-1234/.x", FilePathUtils.treeDocumentIdToPath("ABCD-1234:.x"))
        assertEquals("/storage/ABCD-1234/a/b", FilePathUtils.treeDocumentIdToPath("ABCD-1234:a/b/"))
        assertEquals("/storage/ABCD-1234", FilePathUtils.treeDocumentIdToPath("ABCD-1234:"))
        assertEquals("/storage/emulated/0/Documents/x", FilePathUtils.treeDocumentIdToPath("home:x"))
        assertEquals("/storage/emulated/0/Download/x", FilePathUtils.treeDocumentIdToPath("raw:/storage/emulated/0/Download/x"))
    }

    @Test fun `tree ids that are not a storage folder map to nothing`() {
        assertEquals(null, FilePathUtils.treeDocumentIdToPath("nocolon"))
        assertEquals(null, FilePathUtils.treeDocumentIdToPath(":x"))
        assertEquals(null, FilePathUtils.treeDocumentIdToPath("raw:relative"))
        assertEquals(null, FilePathUtils.treeDocumentIdToPath("a/b:x"))
    }
}
