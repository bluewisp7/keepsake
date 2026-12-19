package app.keepsake.gallery.ui.component.whatsNew

import org.junit.Assert.assertEquals
import org.junit.Test

class WhatsNewDecisionTest {

    @Test
    fun `a fresh install stores the version silently, with or without news`() {
        assertEquals(WhatsNewDecision.StoreSilently, decideWhatsNew(null, 301, setupDone = false, hasTextForCurrent = true))
        assertEquals(WhatsNewDecision.StoreSilently, decideWhatsNew(null, 301, setupDone = false, hasTextForCurrent = false))
    }

    @Test
    fun `an upgrade from a version that stored nothing shows the news once`() {
        assertEquals(WhatsNewDecision.Show, decideWhatsNew(null, 301, setupDone = true, hasTextForCurrent = true))
    }

    @Test
    fun `an upgrade from a version that stored nothing, without news, stores silently`() {
        assertEquals(WhatsNewDecision.StoreSilently, decideWhatsNew(null, 301, setupDone = true, hasTextForCurrent = false))
    }

    @Test
    fun `an upgrade from a stored older version shows the news`() {
        assertEquals(WhatsNewDecision.Show, decideWhatsNew(300, 301, setupDone = true, hasTextForCurrent = true))
    }

    @Test
    fun `an upgrade without news stores the version silently`() {
        assertEquals(WhatsNewDecision.StoreSilently, decideWhatsNew(300, 301, setupDone = true, hasTextForCurrent = false))
    }

    @Test
    fun `the same version does nothing, so the dialog shows only once`() {
        assertEquals(WhatsNewDecision.None, decideWhatsNew(301, 301, setupDone = true, hasTextForCurrent = true))
    }

    @Test
    fun `a downgrade does nothing`() {
        assertEquals(WhatsNewDecision.None, decideWhatsNew(302, 301, setupDone = true, hasTextForCurrent = true))
    }
}
