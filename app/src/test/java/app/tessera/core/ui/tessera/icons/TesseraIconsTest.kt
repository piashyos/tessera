package app.tessera.core.ui.tessera.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TesseraIconsTest {
  private val icons = allTesseraIcons()

  private fun paths(node: VectorNode): List<VectorPath> = when (node) {
    is VectorPath -> listOf(node)
    is VectorGroup -> node.flatMap(::paths)
    else -> emptyList()
  }

  private fun ImageVector.paths(): List<VectorPath> = paths(root)

  @Test fun everyGlyphIsBuilt() {
    assertEquals(168, icons.size)
  }

  @Test fun everyGlyphHasPositiveViewportAndStandardSize() {
    icons.forEach { (name, vector) ->
      assertTrue("$name viewportWidth", vector.viewportWidth > 0f)
      assertTrue("$name viewportHeight", vector.viewportHeight > 0f)
      assertEquals("$name defaultWidth", 24.dp, vector.defaultWidth)
      assertEquals("$name defaultHeight", 24.dp, vector.defaultHeight)
    }
  }

  @Test fun everyGlyphHasPathsFilledWithBlack() {
    icons.forEach { (name, vector) ->
      val paths = vector.paths()
      assertTrue("$name has no path", paths.isNotEmpty())
      paths.forEach { assertEquals("$name fill", SolidColor(Color.Black), it.fill) }
    }
  }

  @Test fun vectorIsBuiltOnce() {
    icons.forEach { (name, vector) -> assertSame(name, vector, allTesseraIcons().getValue(name)) }
  }

  @Test fun onlyDirectionalGlyphsMirror() {
    val mirrored = icons.filterValues { it.autoMirror }.keys
    assertEquals(
      setOf(
        "ArrowBack", "ChevronRight", "ChevronLeft", "FolderMove", "ViewList", "Undo", "Redo", "Logout",
        "Notes", "ListBulleted", "IndentIncrease", "IndentDecrease",
      ),
      mirrored,
    )
  }

  @Test fun twentyPxSourcesKeepTheirViewport() {
    listOf("TreePine", "Shirt", "RestoreFromTrash").forEach {
      assertEquals(it, 20f, icons.getValue(it).viewportWidth)
    }
  }
}
