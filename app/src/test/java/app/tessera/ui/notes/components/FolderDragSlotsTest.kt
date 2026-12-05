package app.tessera.ui.notes.components

import app.tessera.domain.model.Folder
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderPlacement
import app.tessera.domain.model.FolderTreeNode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FolderDragSlotsTest {
    private fun id(value: String) = FolderId(value)

    private fun root(name: String, vararg children: String) =
        FolderTreeNode(
            Folder(id(name), name, null, 0L),
            children.map { Folder(id(it), it, id(name), 0L) },
        )

    private fun place(folder: String, parent: String?, index: Int) =
        FolderPlacement(id(folder), parent?.let(::id), index)

    private fun heights(vararg pairs: Pair<String, Float>): Map<FolderId, Float> =
        pairs.associate { id(it.first) to it.second }

    @Test
    fun `root slots are only between root blocks`() {
        val tree = listOf(root("r1", "c1", "c2"), root("r2"), root("r3", "c3"))

        val slots = folderDragSlots(tree, id("r1"))

        assertEquals(listOf(place("r1", null, 0), place("r1", null, 1), place("r1", null, 2)), slots)
    }

    @Test
    fun `subfolder can go into an empty root and stays under its row`() {
        val tree = listOf(root("a", "x"), root("b"))

        val slots = folderDragSlots(tree, id("x"))

        assertEquals(listOf(place("x", "a", 0), place("x", "b", 0)), slots)
    }

    @Test
    fun `subfolder slots count siblings without the dragged one and follow display order`() {
        val tree = listOf(root("a", "a1", "a2"), root("b", "b1"))

        val slots = folderDragSlots(tree, id("a1"))

        assertEquals(
            listOf(
                place("a1", "a", 0),
                place("a1", "a", 1),
                place("a1", "b", 0),
                place("a1", "b", 1),
            ),
            slots,
        )
    }

    @Test
    fun `subfolder cannot go above the first root`() {
        val tree = listOf(root("a", "a1"), root("b", "b1"))

        val slots = folderDragSlots(tree, id("b1"))

        assertTrue(slots.all { it.parentId != null })
        assertEquals(place("b1", "a", 0), slots.first())
    }

    @Test
    fun `unknown folder has no slots`() {
        val tree = listOf(root("a", "a1"))

        assertTrue(folderDragSlots(tree, id("missing")).isEmpty())
        assertNull(nearestFolderSlot(tree, id("missing"), heights("a" to 40f, "a1" to 30f), 10f))
        assertNull(adjacentFolderSlot(tree, id("missing"), up = true))
        assertNull(adjacentFolderSlot(tree, id("missing"), up = false))
    }

    @Test
    fun `root slot follows the centre, the neighbour yields at half its height`() {
        val tree = listOf(root("r1"), root("r2"), root("r3"))
        val rows = heights("r1" to 40f, "r2" to 40f, "r3" to 80f)

        assertEquals(place("r2", null, 1), nearestFolderSlot(tree, id("r2"), rows, 99f))
        assertEquals(place("r2", null, 2), nearestFolderSlot(tree, id("r2"), rows, 101f))
        assertEquals(place("r2", null, 0), nearestFolderSlot(tree, id("r2"), rows, -50f))
        assertEquals(place("r2", null, 2), nearestFolderSlot(tree, id("r2"), rows, 500f))
    }

    @Test
    fun `root with children moves as one block of the summed height`() {
        val tree = listOf(root("r1", "c1"), root("r2"))
        val rows = heights("r1" to 40f, "c1" to 30f, "r2" to 40f)

        assertEquals(place("r1", null, 0), nearestFolderSlot(tree, id("r1"), rows, 54f))
        assertEquals(place("r1", null, 1), nearestFolderSlot(tree, id("r1"), rows, 56f))
    }

    @Test
    fun `subfolder picks a slot across roots by the centre`() {
        val tree = listOf(root("a", "a1"), root("b"))
        val rows = heights("a" to 40f, "a1" to 30f, "b" to 40f)

        assertEquals(place("a1", "a", 0), nearestFolderSlot(tree, id("a1"), rows, 74f))
        assertEquals(place("a1", "b", 0), nearestFolderSlot(tree, id("a1"), rows, 76f))
    }

    @Test
    fun `adjacent slot of a root moves over a whole neighbour block`() {
        val tree = listOf(root("r1", "c1"), root("r2"), root("r3"))

        assertNull(adjacentFolderSlot(tree, id("r1"), up = true))
        assertEquals(place("r1", null, 1), adjacentFolderSlot(tree, id("r1"), up = false))
        assertEquals(place("r2", null, 0), adjacentFolderSlot(tree, id("r2"), up = true))
        assertEquals(place("r2", null, 2), adjacentFolderSlot(tree, id("r2"), up = false))
        assertNull(adjacentFolderSlot(tree, id("r3"), up = false))
    }

    @Test
    fun `first subfolder goes up to the end of the previous root`() {
        val tree = listOf(root("a", "a1", "a2"), root("b", "b1"))

        assertEquals(place("b1", "a", 2), adjacentFolderSlot(tree, id("b1"), up = true))
        assertEquals(place("a2", "a", 0), adjacentFolderSlot(tree, id("a2"), up = true))
    }

    @Test
    fun `last subfolder goes down to the start of the next root`() {
        val tree = listOf(root("a", "a1", "a2"), root("b", "b1"))

        assertEquals(place("a2", "b", 0), adjacentFolderSlot(tree, id("a2"), up = false))
        assertEquals(place("a1", "a", 1), adjacentFolderSlot(tree, id("a1"), up = false))
    }

    @Test
    fun `no adjacent slot above the first root or below the last`() {
        val tree = listOf(root("a", "a1"), root("b", "b1"))

        assertNull(adjacentFolderSlot(tree, id("a1"), up = true))
        assertNull(adjacentFolderSlot(tree, id("b1"), up = false))
    }

    @Test
    fun `only child of the only root has no adjacent slot`() {
        val tree = listOf(root("a", "a1"))

        assertNull(adjacentFolderSlot(tree, id("a1"), up = true))
        assertNull(adjacentFolderSlot(tree, id("a1"), up = false))
        assertEquals(listOf(place("a1", "a", 0)), folderDragSlots(tree, id("a1")))
    }

    @Test
    fun `row top sums the pitches of rows above in display order`() {
        val tree = listOf(root("a", "a1"), root("b", "b1"))
        val pitches = heights("a" to 10f, "a1" to 20f, "b" to 40f, "b1" to 80f)

        assertEquals(0f, folderRowTop(tree, id("a"), pitches))
        assertEquals(30f, folderRowTop(tree, id("b"), pitches))
        assertEquals(70f, folderRowTop(tree, id("b1"), pitches))
    }
}
