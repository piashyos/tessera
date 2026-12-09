package app.tessera.core.ui.tessera.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

internal class GlyphPath(val data: String, val evenOdd: Boolean)

internal fun nz(data: String) = GlyphPath(data, evenOdd = false)

internal fun eo(data: String) = GlyphPath(data, evenOdd = true)

internal fun glyph(
  name: String,
  viewportWidth: Float,
  viewportHeight: Float,
  autoMirror: Boolean,
  vararg paths: GlyphPath,
): ImageVector = ImageVector.Builder(
  name = name,
  defaultWidth = 24.dp,
  defaultHeight = 24.dp,
  viewportWidth = viewportWidth,
  viewportHeight = viewportHeight,
  autoMirror = autoMirror,
).apply {
  paths.forEach {
    addPath(
      pathData = addPathNodes(it.data),
      pathFillType = if (it.evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
      fill = SolidColor(Color.Black),
    )
  }
}.build()
