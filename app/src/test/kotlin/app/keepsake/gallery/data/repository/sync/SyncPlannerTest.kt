package app.keepsake.gallery.data.repository.sync

import app.keepsake.gallery.data.database.entity.FileEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SyncPlannerTest {

    private val root = "/r"

    private fun entry(path: String, size: Long = 10, mtime: Long = 1) = DiskEntry(
        path = path,
        parent = path.substringBeforeLast('/'),
        name = path.substringAfterLast('/'),
        mimeType = "image/jpg",
        relativePath = path.removePrefix("$root/"),
        size = size,
        lastModified = mtime
    )

    private fun row(id: String, path: String, size: Long = 10, mtime: Long = 1) = entry(path, size, mtime).toEntity(id)

    private class Hasher(val hashes: Map<String, String>) {
        val calls = mutableListOf<String>()
        suspend fun hash(e: DiskEntry): String { calls.add(e.path); return hashes.getValue(e.path) }
    }

    private fun plan(
        db: List<FileEntity>,
        disk: List<DiskEntry>,
        hashes: Map<String, String> = emptyMap(),
        unreadable: Set<String> = emptySet()
    ): Pair<SyncPlan, Hasher> {
        val h = Hasher(hashes)
        val p = runBlocking { SyncPlanner.plan(db, disk, emptyList(), unreadable, h::hash) }
        return p to h
    }

    @Test fun `unchanged path size and mtime gives an empty plan and no hashing`() {
        val (p, h) = plan(listOf(row("a", "/r/a.jpg")), listOf(entry("/r/a.jpg")))
        assertTrue(p.inserts.isEmpty() && p.moves.isEmpty() && p.updates.isEmpty() && p.removedFileIds.isEmpty())
        assertTrue(h.calls.isEmpty())
    }

    @Test fun `new path with unknown hash is inserted`() {
        val (p, _) = plan(emptyList(), listOf(entry("/r/a.jpg")), mapOf("/r/a.jpg" to "a"))
        assertEquals(listOf("a"), p.inserts.map { it.fileId })
        assertTrue(p.moves.isEmpty() && p.removedFileIds.isEmpty())
    }

    @Test fun `new path matching a gone row is one move keeping the fileId`() {
        val (p, _) = plan(listOf(row("a", "/r/x/a.jpg")), listOf(entry("/r/y/a.jpg")), mapOf("/r/y/a.jpg" to "a"))
        assertEquals(listOf("a"), p.moves.map { it.fileId })
        assertEquals("/r/y/a.jpg", p.moves.single().uri)
        assertTrue(p.inserts.isEmpty() && p.removedFileIds.isEmpty())
    }

    @Test fun `rename in place keeps the fileId`() {
        val (p, _) = plan(listOf(row("a", "/r/a.jpg")), listOf(entry("/r/b.jpg")), mapOf("/r/b.jpg" to "a"))
        assertEquals(1, p.moves.size)
        assertEquals("b.jpg", p.moves.single().name)
        assertTrue(p.inserts.isEmpty() && p.removedFileIds.isEmpty())
    }

    @Test fun `changed mtime with same hash is an update only`() {
        val (p, h) = plan(listOf(row("a", "/r/a.jpg")), listOf(entry("/r/a.jpg", mtime = 2)), mapOf("/r/a.jpg" to "a"))
        assertEquals(1, p.updates.size)
        assertEquals(2L, p.updates.single().modifiedTime)
        assertTrue(p.inserts.isEmpty() && p.removedFileIds.isEmpty() && p.moves.isEmpty())
        assertEquals(1, h.calls.size)
    }

    @Test fun `changed content removes the old row and inserts a new one`() {
        val (p, _) = plan(listOf(row("a", "/r/a.jpg")), listOf(entry("/r/a.jpg", mtime = 2)), mapOf("/r/a.jpg" to "b"))
        assertEquals(listOf("a"), p.removedFileIds)
        assertEquals(listOf("b"), p.inserts.map { it.fileId })
    }

    @Test fun `gone path is removed`() {
        val (p, _) = plan(listOf(row("a", "/r/a.jpg"), row("b", "/r/b.jpg")), listOf(entry("/r/a.jpg")))
        assertEquals(listOf("b"), p.removedFileIds)
    }

    @Test fun `gone path under an unreadable folder is kept`() {
        val (p, _) = plan(listOf(row("a", "/r/locked/sub/a.jpg")), emptyList(), unreadable = setOf("/r/locked"))
        assertTrue(p.removedFileIds.isEmpty())
        assertEquals(1, p.skippedUnreadable)
    }

    @Test fun `duplicate copy of a present row is skipped`() {
        val (p, _) = plan(listOf(row("a", "/r/a.jpg")), listOf(entry("/r/a.jpg"), entry("/r/copy.jpg")), mapOf("/r/copy.jpg" to "a"))
        assertTrue(p.inserts.isEmpty() && p.moves.isEmpty() && p.removedFileIds.isEmpty())
    }

    @Test fun `mass removal over both thresholds needs confirmation`() {
        val db = (1..200).map { row("f$it", "/r/f$it.jpg") }
        val keep = db.take(50).map { entry(it.uri) }
        assertTrue(plan(db, keep).first.needsConfirmation)
        // more than 100 removed but not more than half
        val mostly = db.take(150).map { entry(it.uri) }
        assertFalse(plan(db, mostly).first.needsConfirmation)
        // more than half but under 100 files
        val small = (1..10).map { row("s$it", "/r/s$it.jpg") }
        assertFalse(plan(small, emptyList()).first.needsConfirmation)
    }

    @Test fun `path whose content was replaced is removed before it is inserted`() {
        // a.jpg now holds b's old content, b.jpg holds new content: A's row must move onto b's old path
        val db = listOf(row("a", "/r/a.jpg"), row("b", "/r/b.jpg"))
        val disk = listOf(entry("/r/b.jpg", mtime = 2))
        val (p, _) = plan(db, disk, mapOf("/r/b.jpg" to "a"))
        assertEquals(listOf("b"), p.removedFileIds)
        assertEquals(listOf("a"), p.moves.map { it.fileId })
        assertEquals("/r/b.jpg", p.moves.single().uri)
        val after = SyncPlanner.applyTo(db, p)
        assertEquals(listOf("a"), after.map { it.fileId })
    }

    @Test fun `oracle - applying the plan equals a rebuild for random trees`() {
        val rnd = Random(42)
        repeat(200) {
            var next = 0
            fun fresh() = "c${next++}"
            val dirs = listOf("/r", "/r/x", "/r/y", "/r/x/z")
            // before state: path -> content
            val before = mutableMapOf<String, String>()
            repeat(rnd.nextInt(0, 12)) { before["${dirs.random(rnd)}/f${rnd.nextInt(8)}.jpg"] = fresh() }
            val mtimes = before.keys.associateWith { 1L }
            val db = before.map { (p, c) -> entry(p).toEntity(c) }
            // after state: mutate
            val after = before.toMutableMap()
            val after_mtime = mtimes.toMutableMap()
            repeat(rnd.nextInt(0, 6)) {
                val paths = after.keys.toList()
                when (rnd.nextInt(5)) {
                    0 -> if (paths.isNotEmpty()) after.remove(paths.random(rnd))
                    1 -> if (paths.isNotEmpty()) { // move or rename
                        val old = paths.random(rnd)
                        val dest = "${dirs.random(rnd)}/g${rnd.nextInt(8)}.jpg"
                        if (dest !in after) { after[dest] = after.remove(old)!!; after_mtime[dest] = 1L }
                    }
                    2 -> if (paths.isNotEmpty()) { val p = paths.random(rnd); after[p] = fresh(); after_mtime[p] = 5L }
                    3 -> if (paths.isNotEmpty()) { val p = paths.random(rnd); after_mtime[p] = 7L } // touched, same content
                    else -> { val p = "${dirs.random(rnd)}/n${rnd.nextInt(8)}.jpg"; if (p !in after) { after[p] = fresh(); after_mtime[p] = 3L } }
                }
            }
            val disk = after.keys.map { entry(it, mtime = after_mtime[it] ?: 1L) }
            val (p, _) = plan(db, disk, after)
            val result = SyncPlanner.applyTo(db, p).sortedBy { it.fileId }
            val rebuild = disk.map { it.toEntity(after.getValue(it.path)) }.sortedBy { it.fileId }
            assertEquals(rebuild, result)
        }
    }

    @Test fun `oracle with duplicates keeps one row per content on a real path`() {
        val db = listOf(row("a", "/r/a.jpg"))
        val disk = listOf(entry("/r/a.jpg"), entry("/r/b.jpg"), entry("/r/c.jpg"))
        val (p, _) = plan(db, disk, mapOf("/r/b.jpg" to "a", "/r/c.jpg" to "n"))
        val after = SyncPlanner.applyTo(db, p)
        assertEquals(setOf("a", "n"), after.map { it.fileId }.toSet())
        assertEquals(2, after.size)
    }
}
