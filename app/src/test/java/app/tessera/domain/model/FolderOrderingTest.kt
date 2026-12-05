package app.tessera.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderOrderingTest {
    private fun folder(id: String, parent: String? = null, position: Double? = null) =
        Folder(FolderId(id), id, parent?.let(::FolderId), 0L, position = position)

    private fun ids(list: List<Folder>) = list.map { it.id.value }

    private fun tree(vararg roots: Pair<String, List<String>>) = roots.map { (root, kids) ->
        FolderTreeNode(folder(root), kids.map { folder(it, root) })
    }

    private fun place(id: String, parent: String?, index: Int) =
        FolderPlacement(FolderId(id), parent?.let(::FolderId), index)

    @Test
    fun `positioned folders come first by position, then unpositioned in input order`() {
        val input = listOf(folder("a"), folder("b", position = 2.0), folder("c"), folder("d", position = 1.0))

        assertEquals(listOf("d", "b", "a", "c"), ids(input.inDisplayOrder()))
    }

    @Test
    fun `without positions the input order is kept`() {
        val input = listOf(folder("b"), folder("a"), folder("c"))

        assertEquals(listOf("b", "a", "c"), ids(input.inDisplayOrder()))
    }

    @Test
    fun `equal positions keep the input order`() {
        val input = listOf(folder("x", position = 1.0), folder("y", position = 1.0), folder("z", position = 0.0))

        assertEquals(listOf("z", "x", "y"), ids(input.inDisplayOrder()))
    }

    @Test
    fun `negative positions sort before zero`() {
        val input = listOf(folder("a", position = 0.0), folder("b", position = -1.0))

        assertEquals(listOf("b", "a"), ids(input.inDisplayOrder()))
    }

    @Test
    fun `structure lists each root followed by its children`() {
        val t = tree("r1" to listOf("c1", "c2"), "r2" to emptyList())

        assertEquals(
            listOf(
                FolderId("r1") to null,
                FolderId("c1") to FolderId("r1"),
                FolderId("c2") to FolderId("r1"),
                FolderId("r2") to null,
            ),
            t.displayStructure(),
        )
    }

    @Test
    fun `root moves among roots and takes its children along`() {
        val t = tree("r1" to listOf("c1"), "r2" to emptyList(), "r3" to listOf("c3"))

        val moved = t.withPlacement(place("r1", null, 2))

        assertEquals(listOf("r2", "r3", "r1"), moved.map { it.folder.id.value })
        assertEquals(listOf("c1"), ids(moved.last().children))
        assertEquals(FolderId("r1"), moved.last().children.single().parentId)
    }

    @Test
    fun `root moves to the front`() {
        val t = tree("r1" to emptyList(), "r2" to emptyList(), "r3" to emptyList())

        assertEquals(listOf("r3", "r1", "r2"), t.withPlacement(place("r3", null, 0)).map { it.folder.id.value })
    }

    @Test
    fun `subfolder reorders inside its folder`() {
        val t = tree("r1" to listOf("c1", "c2", "c3"))

        val moved = t.withPlacement(place("c3", "r1", 0))

        assertEquals(listOf("c3", "c1", "c2"), ids(moved.single().children))
    }

    @Test
    fun `subfolder moves into another folder with the new parent id`() {
        val t = tree("r1" to listOf("c1", "c2"), "r2" to listOf("c3"))

        val moved = t.withPlacement(place("c1", "r2", 1))

        assertEquals(listOf("c2"), ids(moved[0].children))
        assertEquals(listOf("c3", "c1"), ids(moved[1].children))
        assertEquals(FolderId("r2"), moved[1].children[1].parentId)
    }

    @Test
    fun `subfolder moves into a folder without subfolders`() {
        val t = tree("r1" to listOf("c1"), "r2" to emptyList())

        val moved = t.withPlacement(place("c1", "r2", 0))

        assertEquals(emptyList<String>(), ids(moved[0].children))
        assertEquals(listOf("c1"), ids(moved[1].children))
    }

    @Test
    fun `index is clamped to the sibling range`() {
        val t = tree("r1" to listOf("c1", "c2"), "r2" to emptyList())

        assertEquals(listOf("r2", "r1"), t.withPlacement(place("r1", null, 99)).map { it.folder.id.value })
        assertEquals(listOf("r2", "r1"), t.withPlacement(place("r2", null, -5)).map { it.folder.id.value })
        assertEquals(listOf("c2", "c1"), ids(t.withPlacement(place("c1", "r1", 99)).first().children))
    }

    @Test
    fun `missing folder leaves the tree unchanged`() {
        val t = tree("r1" to listOf("c1"))

        assertEquals(t, t.withPlacement(place("ghost", null, 0)))
    }

    @Test
    fun `missing parent leaves the tree unchanged`() {
        val t = tree("r1" to listOf("c1"), "r2" to emptyList())

        assertEquals(t, t.withPlacement(place("c1", "ghost", 0)))
    }

    @Test
    fun `a child is not a valid parent`() {
        val t = tree("r1" to listOf("c1", "c2"))

        assertEquals(t, t.withPlacement(place("c1", "c2", 0)))
    }

    @Test
    fun `level change leaves the tree unchanged`() {
        val t = tree("r1" to listOf("c1"), "r2" to emptyList())

        assertEquals(t, t.withPlacement(place("c1", null, 0)))
        assertEquals(t, t.withPlacement(place("r2", "r1", 0)))
    }

    @Test
    fun `applied placement is a structural fixed point`() {
        val t = tree("r1" to listOf("c1", "c2"), "r2" to listOf("c3"))
        val p = place("c1", "r2", 1)

        val once = t.withPlacement(p)

        assertEquals(once.displayStructure(), once.withPlacement(p).displayStructure())
        assertEquals(false, t.displayStructure() == t.withPlacement(p).displayStructure())
    }

    @Test
    fun `placement at the current spot keeps the structure`() {
        val t = tree("r1" to listOf("c1", "c2"), "r2" to emptyList())

        assertEquals(t.displayStructure(), t.withPlacement(place("c2", "r1", 1)).displayStructure())
        assertEquals(t.displayStructure(), t.withPlacement(place("r1", null, 0)).displayStructure())
    }
}
