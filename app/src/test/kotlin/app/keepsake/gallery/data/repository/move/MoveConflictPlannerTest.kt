package app.keepsake.gallery.data.repository.move

import app.keepsake.gallery.data.repository.move.ConflictChoice.KEEP_BOTH
import app.keepsake.gallery.data.repository.move.ConflictChoice.REPLACE
import app.keepsake.gallery.data.repository.move.ConflictChoice.SKIP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveConflictPlannerTest {

    private val dest = "/r/dest"

    private fun file(name: String, parent: String = "/r/src") = MoveCandidate("$parent/$name", name, parent, isDirectory = false)
    private fun folder(name: String, parent: String = "/r/src") = MoveCandidate("$parent/$name", name, parent, isDirectory = true)
    private fun existing(vararg names: String) = names.map { DestinationEntry(it, isDirectory = false) }

    private fun plan(
        candidates: List<MoveCandidate>,
        destination: List<DestinationEntry> = emptyList(),
        decisions: Map<String, ConflictChoice> = emptyMap(),
        default: ConflictChoice? = null
    ) = MoveConflictPlanner.plan(candidates, dest, destination, decisions, default)

    private fun MovePlan.steps() = (this as MovePlan.Ready).steps
    private fun MovePlan.clash() = (this as MovePlan.NeedsDecision).clash

    @Test fun `no clash moves everything under its own name`() {
        val result = plan(listOf(file("a.jpg"), folder("b")), existing("c.jpg"))
        assertEquals(
            listOf(MoveStep.Move("/r/src/a.jpg", "a.jpg"), MoveStep.Move("/r/src/b", "b")),
            result.steps()
        )
    }

    @Test fun `an item already in the destination gets no step and is not a clash`() {
        val result = plan(listOf(file("a.jpg", parent = dest)), existing("a.jpg"))
        assertEquals(emptyList<MoveStep>(), result.steps())
    }

    @Test fun `a clash asks first and offers replace for a file over a file`() {
        val result = plan(listOf(file("a.jpg")), existing("a.jpg")) as MovePlan.NeedsDecision
        assertEquals("a.jpg", result.clash.existingName)
        assertTrue(result.clash.allowsReplace)
        assertEquals("a (1).jpg", result.clash.keepBothName)
        assertEquals(1, result.clashesLeft)
        assertEquals(1, result.replaceableLeft)
    }

    @Test fun `each choice gives its step`() {
        val c = file("a.jpg")
        assertEquals(listOf(MoveStep.Move(c.key, "a (1).jpg")), plan(listOf(c), existing("a.jpg"), mapOf(c.key to KEEP_BOTH)).steps())
        assertEquals(listOf(MoveStep.Replace(c.key, "a.jpg")), plan(listOf(c), existing("a.jpg"), mapOf(c.key to REPLACE)).steps())
        assertEquals(listOf(MoveStep.Skip(c.key)), plan(listOf(c), existing("a.jpg"), mapOf(c.key to SKIP)).steps())
    }

    @Test fun `names clash ignoring case, as on shared storage`() {
        val c = file("Photo.JPG")
        val clash = plan(listOf(c), existing("photo.jpg")).clash()
        assertEquals("photo.jpg", clash.existingName)
        assertEquals(listOf(MoveStep.Replace(c.key, "photo.jpg")), plan(listOf(c), existing("photo.jpg"), mapOf(c.key to REPLACE)).steps())
    }

    @Test fun `folders never offer replace, in either direction`() {
        val overFolder = plan(listOf(file("a")), listOf(DestinationEntry("a", isDirectory = true))).clash()
        assertFalse(overFolder.allowsReplace)
        val folderOverFile = plan(listOf(folder("a")), existing("a")).clash()
        assertFalse(folderOverFile.allowsReplace)
        val folderOverFolder = plan(listOf(folder("a")), listOf(DestinationEntry("a", isDirectory = true))).clash()
        assertFalse(folderOverFolder.allowsReplace)
    }

    @Test fun `a replace answer for a folder is not taken, the clash is asked again`() {
        val c = folder("a")
        val result = plan(listOf(c), listOf(DestinationEntry("a", isDirectory = true)), mapOf(c.key to REPLACE))
        assertTrue(result is MovePlan.NeedsDecision)
    }

    @Test fun `keep both for a folder keeps dots in the folder name`() {
        val c = folder("trip.2024")
        val result = plan(listOf(c), listOf(DestinationEntry("trip.2024", isDirectory = true)), mapOf(c.key to KEEP_BOTH))
        assertEquals(listOf(MoveStep.Move(c.key, "trip.2024 (1)")), result.steps())
    }

    @Test fun `two incoming items with one name clash with each other, and replace is not offered`() {
        val first = file("a.jpg", parent = "/r/x")
        val second = file("a.jpg", parent = "/r/y")
        val result = plan(listOf(first, second)) as MovePlan.NeedsDecision
        assertEquals(second, result.clash.candidate)
        assertTrue(result.clash.withIncoming)
        assertFalse(result.clash.allowsReplace)
        assertEquals(
            listOf(MoveStep.Move(first.key, "a.jpg"), MoveStep.Move(second.key, "a (1).jpg")),
            plan(listOf(first, second), decisions = mapOf(second.key to KEEP_BOTH)).steps()
        )
    }

    @Test fun `keep both picks the next free number, counting earlier keep-both names`() {
        val first = file("a.jpg", parent = "/r/x")
        val second = file("a.jpg", parent = "/r/y")
        val result = plan(listOf(first, second), existing("a.jpg", "a (1).jpg"), default = KEEP_BOTH)
        assertEquals(
            listOf(MoveStep.Move(first.key, "a (2).jpg"), MoveStep.Move(second.key, "a (3).jpg")),
            result.steps()
        )
    }

    @Test fun `apply to all answers every later clash`() {
        val items = listOf(file("a.jpg"), file("b.jpg"), file("c.jpg"))
        val first = plan(items, existing("a.jpg", "b.jpg")) as MovePlan.NeedsDecision
        assertEquals(2, first.clashesLeft)
        val result = plan(items, existing("a.jpg", "b.jpg"), default = SKIP)
        assertEquals(
            listOf(MoveStep.Skip(items[0].key), MoveStep.Skip(items[1].key), MoveStep.Move(items[2].key, "c.jpg")),
            result.steps()
        )
    }

    @Test fun `an explicit answer wins over apply to all`() {
        val items = listOf(file("a.jpg"), file("b.jpg"))
        val result = plan(items, existing("a.jpg", "b.jpg"), mapOf(items[0].key to KEEP_BOTH), default = SKIP)
        assertEquals(listOf(MoveStep.Move(items[0].key, "a (1).jpg"), MoveStep.Skip(items[1].key)), result.steps())
    }

    @Test fun `replace for all still asks about clashes that cannot be replaced`() {
        val f = file("a.jpg")
        val d = folder("b")
        val destination = existing("a.jpg") + DestinationEntry("b", isDirectory = true)
        val first = plan(listOf(f, d), destination) as MovePlan.NeedsDecision
        assertEquals(2, first.clashesLeft)
        assertEquals(1, first.replaceableLeft)
        val next = plan(listOf(f, d), destination, default = REPLACE)
        assertEquals(d, next.clash().candidate)
        val done = plan(listOf(f, d), destination, mapOf(d.key to SKIP), default = REPLACE)
        assertEquals(listOf(MoveStep.Replace(f.key, "a.jpg"), MoveStep.Skip(d.key)), done.steps())
    }

    @Test fun `a replaced name then clashes with incoming for a later item`() {
        val first = file("a.jpg", parent = "/r/x")
        val second = file("a.jpg", parent = "/r/y")
        val result = plan(listOf(first, second), existing("a.jpg"), mapOf(first.key to REPLACE))
        val clash = result.clash()
        assertEquals(second, clash.candidate)
        assertTrue(clash.withIncoming)
        assertFalse(clash.allowsReplace)
    }

    @Test fun `next free name handles numbers, dotfiles and no extension`() {
        assertEquals("a (1).jpg", MoveConflictPlanner.nextFreeName("a.jpg", listOf("a.jpg")))
        assertEquals("a (3).jpg", MoveConflictPlanner.nextFreeName("a (2).jpg", listOf("a (2).jpg")))
        assertEquals("a (2).jpg", MoveConflictPlanner.nextFreeName("a.jpg", listOf("a.jpg", "A (1).JPG")))
        assertEquals(".nomedia (1)", MoveConflictPlanner.nextFreeName(".nomedia", listOf(".nomedia")))
        assertEquals("notes (1)", MoveConflictPlanner.nextFreeName("notes", listOf("notes")))
        assertEquals("a.tar (1).gz", MoveConflictPlanner.nextFreeName("a.tar.gz", listOf("a.tar.gz")))
    }
}
