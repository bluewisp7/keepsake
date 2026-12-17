package app.keepsake.gallery.ui.component.viewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ViewerControllerTest {

    private fun item(id: String) = ViewerItem(id, "/vault/$id.jpg", "$id.jpg", 0L, isVideo = false)

    private fun openOn(startIndex: Int, vararg ids: String): ViewerController =
        ViewerController().apply { open(ViewerMediaList(ids.map { item(it) }, startIndex)) }

    @Test
    fun `deleting the item in view shows the next one`() {
        val controller = openOn(1, "a", "b", "c")

        controller.removeItem("b")

        assertEquals(listOf("a", "c"), controller.session.value?.items?.map { it.fileId })
        assertEquals(1, controller.currentIndex)
        assertEquals("c", controller.currentFileId.value)
    }

    @Test
    fun `deleting the last item in view steps back`() {
        val controller = openOn(2, "a", "b", "c")

        controller.removeItem("c")

        assertEquals(1, controller.currentIndex)
        assertEquals("b", controller.currentFileId.value)
    }

    @Test
    fun `deleting an item before the one in view keeps showing it`() {
        val controller = openOn(2, "a", "b", "c")

        controller.removeItem("a")

        assertEquals(1, controller.currentIndex)
        assertEquals("c", controller.currentFileId.value)
    }

    @Test
    fun `deleting the only item closes the viewer`() {
        val controller = openOn(0, "a")

        controller.removeItem("a")

        assertNull(controller.session.value)
        assertNull(controller.currentFileId.value)
    }

    @Test
    fun `a second open while open is ignored`() {
        val controller = openOn(0, "a", "b")
        val firstSession = controller.session.value

        controller.open(ViewerMediaList(listOf(item("z")), 0))

        assertEquals(firstSession, controller.session.value)
    }

    @Test
    fun `paging updates the current file`() {
        val controller = openOn(0, "a", "b")

        controller.onPageShown(1)

        assertEquals(1, controller.currentIndex)
        assertEquals("b", controller.currentFileId.value)
    }
}
