package app.keepsake.gallery.ui.component.encrypted

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The folder view worked out from the paths the items carry. */
class EncryptedFolderContentsTest {

    private data class Item(val folder: String, val name: String, val time: Long = 0)

    private fun view(path: String, vararg items: Item) =
        EncryptedFolderContents.of(items.toList(), path, Item::folder, Item::time, Item::name)

    @Test fun `the top shows its own files and counts whole subtrees`() {
        val view = view("", Item("", "a"), Item("Trips", "b"), Item("Trips/Alps", "c"), Item("home", "d"))
        assertEquals(listOf("a"), view.files.map { it.name })
        assertEquals(
            listOf(EncryptedSubfolder("home", "home", 1), EncryptedSubfolder("Trips", "Trips", 2)),
            view.subfolders
        )
    }

    @Test fun `a folder with only subfolders is still shown on the way`() {
        val view = view("Trips", Item("Trips/2026/Alps", "c"))
        assertEquals(listOf(EncryptedSubfolder("Trips/2026", "2026", 1)), view.subfolders)
        assertTrue(view.files.isEmpty())
        assertFalse(view.isEmpty)
    }

    @Test fun `a longer name with the same start is another folder`() {
        assertTrue(view("Trip", Item("Trips", "b")).isEmpty)
        assertFalse(EncryptedFolderContents.isInFolder("Trips", "Trip"))
        assertTrue(EncryptedFolderContents.isInFolder("Trip/a", "Trip"))
    }

    @Test fun `files go newest first, then by name`() {
        val view = view("", Item("", "b", 1), Item("", "a", 1), Item("", "new", 5))
        assertEquals(listOf("new", "a", "b"), view.files.map { it.name })
    }

    @Test fun `an emptied folder falls back to the nearest one left`() {
        val folders = listOf("Trips/2026", "home")
        assertEquals("Trips", EncryptedFolderContents.nearestExisting("Trips/2025/Alps", folders))
        assertEquals("Trips/2026", EncryptedFolderContents.nearestExisting("Trips/2026", folders))
        assertEquals("", EncryptedFolderContents.nearestExisting("Gone", folders))
    }

    @Test fun `choosing a folder offers the ones in between too`() {
        assertEquals(
            listOf("home", "Trips", "Trips/2026"),
            EncryptedFolderContents.allFolders(listOf("Trips/2026", "", "home", "home"))
        )
    }
}
