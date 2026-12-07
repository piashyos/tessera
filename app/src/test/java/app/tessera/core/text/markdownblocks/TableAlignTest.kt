package app.tessera.core.text.markdownblocks

import app.tessera.core.text.notedoc.NoteBlock
import app.tessera.core.text.notedoc.NoteDoc
import app.tessera.core.text.notedoc.NoteMarkdown
import app.tessera.core.text.notedoc.normalize
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import app.tessera.core.text.markdownblocks.CellAlign.Center
import app.tessera.core.text.markdownblocks.CellAlign.Left
import app.tessera.core.text.markdownblocks.CellAlign.Right

class TableAlignTest {
    private val grid = TableGrid(listOf("A", "B"), listOf(listOf("1", "2"), listOf("3", "4")))
    private val aligned = grid.copy(aligns = listOf(listOf(Left, Center), listOf(Right, Left), listOf(Left, Left)))

    private fun doc(g: TableGrid) = NoteDoc(listOf(NoteBlock.Table(g)))

    @Test fun `a grid has no alignment by default and every cell is left`() {
        assertNull(grid.aligns)
        assertEquals(Left, grid.alignOf(0, 0))
        assertEquals(Left, grid.alignOf(2, 1))
    }

    @Test fun `withAlign sets the cells and keeps the others`() {
        assertEquals(aligned, grid.withAlign(listOf(0 to 1), Center).withAlign(listOf(1 to 0), Right))
        val g = grid.withAlign(listOf(0 to 1, 1 to 0), Center)
        assertEquals(Center, g.alignOf(0, 1))
        assertEquals(Center, g.alignOf(1, 0))
        assertEquals(Left, g.alignOf(2, 1))
    }

    @Test fun `all left is the canonical null`() {
        assertNull(aligned.withAlign(listOf(0 to 1, 1 to 0), Left).aligns)
        assertNull(grid.withAlign(listOf(0 to 0), Left).aligns)
    }

    @Test fun `cells out of the grid are ignored`() {
        assertEquals(grid, grid.withAlign(listOf(5 to 0, 0 to 9, -1 to 0), Right))
    }

    @Test fun `addRow shifts the matrix and the new row is left`() {
        val g = aligned.addRow(0)
        assertEquals(listOf(listOf(Left, Center), listOf(Left, Left), listOf(Right, Left), listOf(Left, Left)), g.aligns)
        assertEquals(aligned.aligns!!.take(3) + listOf(listOf(Left, Left)), aligned.addRow().aligns)
        assertEquals(listOf(listOf(Left, Center), listOf(Right, Left), listOf(Left, Left), listOf(Left, Left)), aligned.addRow(1).aligns)
    }

    @Test fun `addRow on a grid without alignment stays null`() {
        assertNull(grid.addRow(1).aligns)
    }

    @Test fun `removeRow drops the row and goes null when only left is left`() {
        assertEquals(listOf(listOf(Left, Center), listOf(Left, Left)), aligned.removeRow(0).aligns)
        assertEquals(listOf(listOf(Left, Center), listOf(Right, Left)), aligned.removeRow(1).aligns)
        assertNull(aligned.withAlign(listOf(0 to 1), Left).removeRow(0).aligns)
    }

    @Test fun `addColumn inserts a left column`() {
        assertEquals(listOf(listOf(Left, Left, Center), listOf(Right, Left, Left), listOf(Left, Left, Left)), aligned.addColumn(1).aligns)
        assertEquals(listOf(listOf(Left, Center, Left), listOf(Right, Left, Left), listOf(Left, Left, Left)), aligned.addColumn().aligns)
        assertEquals(listOf(listOf(Left, Left, Center), listOf(Left, Right, Left), listOf(Left, Left, Left)), aligned.addColumn(0).aligns)
        assertNull(grid.addColumn().aligns)
    }

    @Test fun `removeColumn drops the column and goes null when only left is left`() {
        assertEquals(listOf(listOf(Center), listOf(Left), listOf(Left)), aligned.removeColumn(0).aligns)
        assertEquals(listOf(listOf(Left), listOf(Right), listOf(Left)), aligned.removeColumn(1).aligns)
        assertNull(aligned.removeColumn(0).withAlign(listOf(0 to 0), Left).aligns)
        assertNull(aligned.withAlign(listOf(0 to 1, 1 to 0), Left).removeColumn(0).aligns)
    }

    @Test fun `removeColumn on a single column grid changes nothing`() {
        val one = TableGrid(listOf("A"), listOf(listOf("1")), aligns = listOf(listOf(Right), listOf(Left)))
        assertEquals(one, one.removeColumn(0))
    }

    @Test fun `align key is written after cols and rows`() {
        assertEquals("<!-- tessera:align=lc,rl,ll -->", metaComment(aligned))
        val sized = aligned.copy(colWidths = listOf(140f, 80f), rowHeights = listOf(44f, 30f, 30f))
        assertEquals("<!-- tessera:cols=140,80;rows=44,30,30;align=lc,rl,ll -->", metaComment(sized))
    }

    @Test fun `a grid without alignment is written byte for byte as before`() {
        assertNull(metaComment(grid))
        assertEquals("<!-- tessera:cols=140,80;rows=44,30,30 -->", metaComment(grid.copy(colWidths = listOf(140f, 80f), rowHeights = listOf(44f, 30f, 30f))))
        assertEquals("<!-- tessera:cols=140,80 -->", metaComment(grid.copy(colWidths = listOf(140f, 80f))))
        assertNull(metaComment(grid.copy(aligns = List(3) { listOf(Left, Left) })))
        assertEquals("<!-- tessera:cols=140,80 -->", metaComment(grid.copy(colWidths = listOf(140f, 80f), aligns = List(3) { listOf(Left, Left) })))
    }

    @Test fun `an alignment of the wrong shape is left out of the record`() {
        assertNull(metaComment(grid.copy(aligns = listOf(listOf(Center, Left)))))
        assertNull(metaComment(grid.copy(aligns = List(3) { listOf(Center) })))
    }

    @Test fun `valid align is attached to the grid`() {
        assertEquals(aligned.aligns, applyMeta(grid, "align=lc,rl,ll").aligns)
        assertEquals(aligned.aligns, applyMeta(grid, "cols=140,80;align=lc,rl,ll;rows=44,30,30").aligns)
    }

    @Test fun `align of the wrong group count or letter count is dropped whole`() {
        for (bad in listOf("lc,rl", "lc,rl,ll,ll", "l,rl,ll", "lcc,rl,ll", "lc,rl,l", "", ",,", "lc;rl;ll")) {
            assertNull(applyMeta(grid, "align=$bad").aligns, bad)
        }
    }

    @Test fun `foreign letters drop the key`() {
        for (bad in listOf("lx,rl,ll", "LC,rl,ll", "l-,rl,ll", "l1,rl,ll", "l ,rl,ll")) assertNull(applyMeta(grid, "align=$bad").aligns, bad)
    }

    @Test fun `a broken align does not take the sizes down`() {
        val g = applyMeta(grid, "cols=140,80;align=zz;rows=44,30,30")
        assertEquals(listOf(140f, 80f), g.colWidths)
        assertEquals(listOf(44f, 30f, 30f), g.rowHeights)
        assertNull(g.aligns)
    }

    @Test fun `all l is no alignment`() {
        assertEquals(grid, applyMeta(grid, "align=ll,ll,ll"))
        assertNull(applyMeta(grid, "cols=140,80;align=ll,ll,ll").aligns)
    }

    @Test fun `an unknown key is skipped and the table reads without alignment`() {
        assertEquals(grid, applyMeta(grid, "valign=tt,tt,tt"))
    }

    @Test fun `a table without body rows keeps its alignment`() {
        val md = "<!-- tessera:align=c -->\n| A |\n|---|"
        val g = TableGrid(listOf("A"), emptyList(), aligns = listOf(listOf(Center)))
        assertEquals(doc(g), NoteMarkdown.parse(md))
        assertEquals(md, NoteMarkdown.serialize(doc(g)))
        assertEquals(doc(g), normalize(doc(g)))
        assertEquals(listOf(listOf(Center), listOf(Left)), g.addRow(0).aligns)
        assertEquals(listOf(listOf(Center)), g.addRow(0).removeRow(0).aligns)
        assertNull(g.withAlign(listOf(0 to 0), Left).aligns)
    }

    @Test fun `a one column table keeps its alignment`() {
        val g = TableGrid(listOf("A"), listOf(listOf("1")), aligns = listOf(listOf(Right), listOf(Center)))
        val md = "<!-- tessera:align=r,c -->\n| A |\n|---|\n| 1 |"
        assertEquals(doc(g), NoteMarkdown.parse(md))
        assertEquals(md, NoteMarkdown.serialize(doc(g)))
        assertEquals(doc(g), normalize(doc(g)))
        assertEquals(listOf(listOf(Left, Right), listOf(Left, Center)), g.addColumn(0).aligns)
        assertEquals(listOf(listOf(Right, Left), listOf(Center, Left)), g.addColumn().aligns)
    }

    @Test fun `a broken repeat of align does not take down a valid one`() {
        assertEquals(aligned.aligns, applyMeta(grid, "align=lc,rl,ll;align=zz").aligns)
        assertEquals(aligned.aligns, applyMeta(grid, "align=lc,rl,ll;align=ll,ll,ll").aligns)
    }

    @Test fun `align of a grid with only left is null for the canonical form`() {
        assertNull(listOf(listOf(Left, Left), listOf(Left)).canonical())
        assertEquals(listOf(listOf(Left, Right)), listOf(listOf(Left, Right)).canonical())
    }

    @Test fun `align round-trips through the note markdown`() {
        val md = "<!-- tessera:align=lc,rl,ll -->\n| A | B |\n|---|---|\n| 1 | 2 |\n| 3 | 4 |"
        assertEquals(doc(aligned), NoteMarkdown.parse(md))
        assertEquals(md, NoteMarkdown.serialize(doc(aligned)))
        val sized = aligned.copy(colWidths = listOf(140f, 80f), rowHeights = listOf(44f, 30f, 30f))
        assertEquals(doc(sized), NoteMarkdown.parse(NoteMarkdown.serialize(doc(sized))))
    }

    @Test fun `normalize keeps the alignment and drops it when all left`() {
        assertEquals(doc(aligned), normalize(doc(aligned)))
        assertEquals(doc(grid), normalize(doc(grid.copy(aligns = List(3) { listOf(Left, Left) }))))
    }

    @Test fun `alignment of a row wider than the header follows the widened table`() {
        val md = "<!-- tessera:align=lcl,rll -->\n| A | B |\n|---|---|\n| 1 | 2 | 3 |"
        val g = (NoteMarkdown.parse(md).blocks.single() as NoteBlock.Table).grid
        assertEquals(listOf(listOf(Left, Center, Left), listOf(Right, Left, Left)), g.aligns)
    }
}
