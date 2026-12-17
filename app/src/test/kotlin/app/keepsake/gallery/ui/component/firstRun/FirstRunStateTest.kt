package app.keepsake.gallery.ui.component.firstRun

import app.keepsake.gallery.data.repository.ScanFolderStatus
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FirstRunStateTest {

    private val ready = ScanFolderStatus.Available("/storage/ABCD-1234/.x")

    private fun state(
        folder: ScanFolderStatus = ready,
        granted: Boolean = true,
        hasFiles: Boolean = true,
        scanned: Boolean = true,
        checked: Boolean = true,
    ) = FirstRunState(checked, folder, granted, hasFiles, scanned)

    @get:Rule val tmp = TemporaryFolder()

    @Test fun `an existing library with folder and permission shows the app`() {
        assertFalse(state().needsSetup)
    }

    @Test fun `nothing is shown before the first check finished`() {
        assertFalse(state(folder = ScanFolderStatus.NotSet, checked = false).needsSetup)
    }

    @Test fun `no folder needs setup`() {
        assertTrue(state(folder = ScanFolderStatus.NotSet, hasFiles = false, scanned = false).needsSetup)
        assertTrue(state(folder = ScanFolderStatus.NotSet).needsSetup)
    }

    @Test fun `a missing all-files permission needs setup, also for an old library`() {
        assertTrue(state(granted = false).needsSetup)
    }

    @Test fun `an empty library that was never scanned needs the first scan`() {
        val s = state(hasFiles = false, scanned = false)
        assertTrue(s.needsSetup)
        assertTrue(s.canStartScan)
    }

    @Test fun `an empty folder that was scanned is not a setup problem`() {
        assertFalse(state(hasFiles = false, scanned = true).needsSetup)
    }

    @Test fun `a folder that is out blocks only an empty library`() {
        assertTrue(state(folder = ScanFolderStatus.Unavailable, hasFiles = false).needsSetup)
        assertFalse(state(folder = ScanFolderStatus.Unavailable, hasFiles = true).needsSetup)
        assertTrue(state(folder = ScanFolderStatus.Unavailable, hasFiles = false).folderUnavailable)
    }

    @Test fun `the first scan needs a usable folder and the permission`() {
        assertFalse(state(folder = ScanFolderStatus.Unavailable).canStartScan)
        assertFalse(state(folder = ScanFolderStatus.NotSet).canStartScan)
        assertFalse(state(granted = false).canStartScan)
    }

    @Test fun `scan folder status classification`() {
        assertEquals(ScanFolderStatus.NotSet, ScanFolderStatus.classify(false, null, false, false))
        assertEquals(ScanFolderStatus.Unavailable, ScanFolderStatus.classify(true, null, false, false))
        assertEquals(ScanFolderStatus.Unavailable, ScanFolderStatus.classify(true, "/storage/ABCD-1234/.x", false, false))
        assertEquals(ScanFolderStatus.Unavailable, ScanFolderStatus.classify(true, "/x", true, false))
        assertEquals(ScanFolderStatus.Available("/x"), ScanFolderStatus.classify(true, "/x", true, true))
    }

    @Test fun `a real folder is classified by what is on disk`() {
        val dir = tmp.newFolder(".x")
        File(dir, "a.jpg").writeText("x")
        val missing = File(tmp.root, "gone")
        assertEquals(
            ScanFolderStatus.Available(dir.path),
            ScanFolderStatus.classify(true, dir.path, dir.isDirectory, dir.listFiles() != null)
        )
        assertEquals(
            ScanFolderStatus.Unavailable,
            ScanFolderStatus.classify(true, missing.path, missing.isDirectory, missing.listFiles() != null)
        )
    }
}
