package app.keepsake.gallery.ui.component.slideshow.slides

import org.junit.Assert.assertEquals
import org.junit.Test

class EncryptedSlidePhotoTest {

    @Test fun `a large photo is decoded no larger than the screen`() {
        assertEquals(2400 to 1800, sizeWithin(8000, 6000, 2400))
        assertEquals(1800 to 2400, sizeWithin(6000, 8000, 2400))
    }

    @Test fun `a small photo keeps its size and a thin one keeps a pixel`() {
        assertEquals(640 to 480, sizeWithin(640, 480, 2400))
        assertEquals(2400 to 1, sizeWithin(100_000, 3, 2400))
    }
}
