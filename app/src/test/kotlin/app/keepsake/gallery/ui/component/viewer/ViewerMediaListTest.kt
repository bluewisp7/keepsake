package app.keepsake.gallery.ui.component.viewer

import app.keepsake.gallery.data.database.entity.FileEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerMediaListTest {

    private fun file(name: String) = FileEntity(
        fileId = name,
        uri = "/vault/$name",
        name = name,
        mimeType = "",
        parentUri = "/vault",
        relativePath = name,
        createdTime = 0L,
        modifiedTime = 0L,
        size = 0L
    )

    @Test
    fun `keeps grid order of images and videos and skips audio`() {
        val files = listOf(file("a.jpg"), file("b.mp3"), file("c.mp4"), file("d.png"))

        val viewerMediaList = buildViewerMediaList(files, startFile = files[2])

        assertEquals(listOf("/vault/a.jpg", "/vault/c.mp4", "/vault/d.png"), viewerMediaList.items.map { it.uri })
        assertEquals(listOf(false, true, false), viewerMediaList.items.map { it.isVideo })
        assertEquals(1, viewerMediaList.startIndex)
    }

    @Test
    fun `opens on the tapped file alone when it is missing from the list`() {
        val tapped = file("z.jpg")

        val viewerMediaList = buildViewerMediaList(listOf(file("a.jpg")), startFile = tapped)

        assertEquals(listOf("/vault/z.jpg"), viewerMediaList.items.map { it.uri })
        assertEquals(0, viewerMediaList.startIndex)
    }

    @Test
    fun `only images and videos are viewable in the viewer`() {
        assertTrue(isViewableInViewer("image/jpg"))
        assertTrue(isViewableInViewer("video/mp4"))
        assertFalse(isViewableInViewer("audio/mp3"))
        assertFalse(isViewableInViewer("*/*"))
    }

    @Test
    fun `index after removal moves to the next item, or back from the last`() {
        assertEquals(2, indexAfterRemoval(removedIndex = 2, oldSize = 5))
        assertEquals(3, indexAfterRemoval(removedIndex = 4, oldSize = 5))
        assertEquals(0, indexAfterRemoval(removedIndex = 0, oldSize = 2))
        assertEquals(null, indexAfterRemoval(removedIndex = 0, oldSize = 1))
    }
}
