package app.keepsake.gallery.ui.component.slideshow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SlideshowMediaHolderTest {

    private fun media(uri: String) = SlideshowMedia(uri, isVideo = uri.endsWith(".mp4"))

    @Test
    fun `starts empty, as after process death`() {
        assertNull(SlideshowMediaHolder().session)
    }

    @Test
    fun `a hand-over is read back in the caller's order`() {
        val holder = SlideshowMediaHolder()
        val uris = listOf(media("/vault/c.jpg"), media("/vault/a.mp4"), media("/vault/b.png"))

        holder.handOver(uris)

        assertEquals(uris, holder.session?.mediaUris)
    }

    @Test
    fun `the held list does not change when the caller's list does`() {
        val holder = SlideshowMediaHolder()
        val uris = mutableListOf(media("/vault/a.jpg"), media("/vault/b.jpg"))

        holder.handOver(uris)
        uris.add(media("/vault/c.jpg"))

        assertEquals(listOf(media("/vault/a.jpg"), media("/vault/b.jpg")), holder.session?.mediaUris)
    }

    @Test
    fun `clearing the session in hand empties the holder`() {
        val holder = SlideshowMediaHolder()
        val session = holder.handOver(listOf(media("/vault/a.jpg")))

        holder.clear(session.id)

        assertNull(holder.session)
    }

    @Test
    fun `a leaving slideshow does not clear a newer hand-over`() {
        val holder = SlideshowMediaHolder()
        val leaving = holder.handOver(listOf(media("/vault/a.jpg")))
        val next = holder.handOver(listOf(media("/vault/b.jpg"), media("/vault/c.jpg")))

        holder.clear(leaving.id)

        assertEquals(next, holder.session)
        assertEquals(listOf(media("/vault/b.jpg"), media("/vault/c.jpg")), holder.session?.mediaUris)
    }
}
