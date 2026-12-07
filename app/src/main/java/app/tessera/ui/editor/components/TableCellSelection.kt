package app.tessera.ui.editor.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import app.tessera.core.ui.theme.TesseraMotion
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot

internal class TableCellGeometry {
    val cells = HashMap<Pair<Int, Int>, LayoutCoordinates>()

    fun cellAt(x: Float, y: Float): Pair<Int, Int>? =
        cells.entries.firstOrNull { (_, c) ->
            if (!c.isAttached) return@firstOrNull false
            val p = c.positionInRoot()
            x >= p.x && x < p.x + c.size.width && y >= p.y && y < p.y + c.size.height
        }?.key
}

internal val LocalTableCellGeometry = compositionLocalOf<TableCellGeometry?> { null }

internal val LocalTableSelection = compositionLocalOf<Set<Pair<Int, Int>>> { emptySet() }

internal fun rectangleOf(from: Pair<Int, Int>, to: Pair<Int, Int>): Set<Pair<Int, Int>> {
    val rows = minOf(from.first, to.first)..maxOf(from.first, to.first)
    val cols = minOf(from.second, to.second)..maxOf(from.second, to.second)
    return rows.flatMap { r -> cols.map { c -> r to c } }.toSet()
}

@Composable
internal fun selectedCellColor(selected: Boolean): State<Color> {
    val base = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
    return animateColorAsState(
        if (selected) base else base.copy(alpha = 0f),
        animationSpec = TesseraMotion.smoothSpring(),
        label = "cellSelection",
    )
}
