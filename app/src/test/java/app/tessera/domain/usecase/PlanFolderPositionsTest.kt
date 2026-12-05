package app.tessera.domain.usecase

import app.tessera.domain.model.Folder
import app.tessera.domain.model.FolderId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanFolderPositionsTest {
    private fun folder(id: String, position: Double? = null) =
        Folder(FolderId(id), id, null, 0L, position = position)

    private fun plan(siblings: List<Folder>, index: Int, moved: String = "m") =
        planFolderPositions(siblings, FolderId(moved), index).mapKeys { it.key.value }

    @Test
    fun `only child of an empty level gets zero`() {
        assertEquals(mapOf("m" to 0.0), plan(emptyList(), 0))
    }

    @Test
    fun `between two positioned siblings takes the midpoint`() {
        val s = listOf(folder("a", 1.0), folder("b", 2.0))

        assertEquals(mapOf("m" to 1.5), plan(s, 1))
    }

    @Test
    fun `first among positioned is next minus one`() {
        val s = listOf(folder("a", 1.0), folder("b", 2.0))

        assertEquals(mapOf("m" to 0.0), plan(s, 0))
    }

    @Test
    fun `last among positioned is previous plus one`() {
        val s = listOf(folder("a", 1.0), folder("b", 2.0))

        assertEquals(mapOf("m" to 3.0), plan(s, 2))
    }

    @Test
    fun `single positioned sibling before and after`() {
        val s = listOf(folder("a", 5.0))

        assertEquals(mapOf("m" to 4.0), plan(s, 0))
        assertEquals(mapOf("m" to 6.0), plan(s, 1))
    }

    @Test
    fun `before the tail with positioned siblings writes only the moved folder`() {
        val s = listOf(folder("a", 1.0), folder("t1"), folder("t2"))

        assertEquals(mapOf("m" to 2.0), plan(s, 1))
    }

    @Test
    fun `into the tail numbers the unpositioned siblings before the index and the folder`() {
        val s = listOf(folder("a", 1.0), folder("t1"), folder("t2"), folder("t3"))

        assertEquals(mapOf("t1" to 2.0, "m" to 3.0), plan(s, 2))
        assertEquals(mapOf("t1" to 2.0, "t2" to 3.0, "m" to 4.0), plan(s, 3))
    }

    @Test
    fun `past the whole tail numbers all of it`() {
        val s = listOf(folder("a", 1.0), folder("t1"), folder("t2"))

        assertEquals(mapOf("t1" to 2.0, "t2" to 3.0, "m" to 4.0), plan(s, 3))
    }

    @Test
    fun `level without positions starts from zero`() {
        val s = listOf(folder("t1"), folder("t2"), folder("t3"))

        assertEquals(mapOf("m" to 0.0), plan(s, 0))
        assertEquals(mapOf("t1" to 0.0, "m" to 1.0), plan(s, 1))
        assertEquals(mapOf("t1" to 0.0, "t2" to 1.0, "t3" to 2.0, "m" to 3.0), plan(s, 3))
    }

    @Test
    fun `moved folder is never planned among its own siblings`() {
        val s = listOf(folder("a", 1.0), folder("m", 9.0), folder("b", 2.0))

        assertEquals(mapOf("m" to 1.5), plan(s, 1))
    }

    @Test
    fun `exhausted precision in the middle renumbers the positioned part`() {
        val a = 1.0
        val b = Math.nextUp(a)
        val s = listOf(folder("a", a), folder("b", b), folder("t"))

        assertEquals(mapOf("a" to 0.0, "m" to 1.0, "b" to 2.0), plan(s, 1))
    }

    @Test
    fun `exhausted precision at the start renumbers`() {
        val big = 1e300
        val s = listOf(folder("a", big), folder("b", big + 1e290))

        val result = plan(s, 0)

        assertEquals(mapOf("m" to 0.0, "a" to 1.0, "b" to 2.0), result)
    }

    @Test
    fun `exhausted precision at the end renumbers`() {
        val big = 1e300
        val s = listOf(folder("a", big - 1e290), folder("b", big))

        val result = plan(s, 2)

        assertEquals(mapOf("a" to 0.0, "b" to 1.0, "m" to 2.0), result)
    }

    @Test
    fun `exhausted precision before the tail renumbers placed and the unpositioned before the index`() {
        val s = listOf(folder("a", 1e300), folder("t1"), folder("t2"))

        assertEquals(mapOf("a" to 0.0, "t1" to 1.0, "m" to 2.0), plan(s, 2))
    }

    @Test
    fun `renumbering keeps tail siblings untouched`() {
        val a = 1.0
        val b = Math.nextUp(a)
        val s = listOf(folder("a", a), folder("b", b), folder("t1"), folder("t2"))

        val result = plan(s, 1)

        assertTrue("t1" !in result && "t2" !in result)
    }

    @Test
    fun `identical neighbour positions renumber`() {
        val s = listOf(folder("a", 1.0), folder("b", 1.0))

        assertEquals(mapOf("a" to 0.0, "m" to 1.0, "b" to 2.0), plan(s, 1))
    }
}
