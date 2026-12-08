package app.tessera.ui.editor.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Rotate90DegreesCw
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlin.math.sqrt

private val HandleSize = 12.dp
private val HandleHitSize = 22.dp
private val RotateButtonSize = 36.dp

/**
 * Selection chrome drawn over a tapped image: a 2dp outline, four draggable corner handles
 * (aspect-locked horizontal resize), and a rotate button above the top edge. [rect] is the image's
 * on-screen rectangle in the parent's px coordinate space.
 *
 * @param onResizeDelta live per-drag callback with the CUMULATIVE outward-positive delta (px) since
 *   the drag began — positive grows the image, negative shrinks. Left/top handles negate the raw dx.
 * @param onResizeCommit fires once when a resize drag ends (persist the new width).
 * @param onRotate fires on a rotate-button tap (rotate 90° clockwise + persist).
 */
@Composable
fun ImageSelectionOverlay(
    rect: Rect,
    onResizeDelta: (Float) -> Unit,
    onResizeCommit: () -> Unit,
    onRotate: () -> Unit,
    resizeContentDescription: String,
    rotateContentDescription: String,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val handlePx = with(density) { HandleHitSize.toPx() }
    val rotatePx = with(density) { RotateButtonSize.toPx() }
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    // a gesture block lives through recompositions: it must call the callbacks of the latest one (the image, its src and its size change under it)
    val currentOnRotate by rememberUpdatedState(onRotate)

    val corner = MaterialTheme.shapes.medium.topStart
    val strokePx = with(density) { 2.dp.toPx() }
    val radiusPx = corner.toPx(Size(rect.width, rect.height), density)
    val inset = radiusPx - (radiusPx - strokePx / 2f) / sqrt(2f)
    val rotX = (rect.left + rect.right) / 2f - rotatePx / 2f
    val pinned = rect.top < 0f
    val rotY = if (pinned) minOf(0f, rect.bottom - rotatePx) else rect.top - rotatePx - handlePx / 2f
    val rotateButton: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .offset { IntOffset(rotX.roundToInt(), rotY.roundToInt()) }
                .size(RotateButtonSize)
                .clip(CircleShape)
                .background(primary)
                .semantics {
                    contentDescription = rotateContentDescription
                    onClick { onRotate(); true }
                }
                .pointerInput(Unit) { detectTapGestures { currentOnRotate() } },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Rotate90DegreesCw,
                contentDescription = null,
                tint = onPrimary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
    Box(modifier.fillMaxSize()) {
        // Outline
        Box(
            Modifier
                .fillMaxSize()
                .clip(OpenSidesClip(handlePx))
                .drawBehind {
                    drawRoundRect(
                        color = primary,
                        topLeft = Offset(rect.left + strokePx / 2f, rect.top + strokePx / 2f),
                        size = Size(rect.width - strokePx, rect.height - strokePx),
                        cornerRadius = CornerRadius(radiusPx - strokePx / 2f),
                        style = Stroke(strokePx),
                    )
                },
        ) {

            // Corner handles: (x, y, outward-sign for the raw dx). Left corners grow when dragged left.
            val corners = listOf(
                Triple(rect.left + inset, rect.top + inset, -1f),
                Triple(rect.right - inset, rect.top + inset, 1f),
                Triple(rect.left + inset, rect.bottom - inset, -1f),
                Triple(rect.right - inset, rect.bottom - inset, 1f),
            )
            corners.forEach { (cx, cy, sign) ->
                ResizeHandle(
                    centerX = cx,
                    centerY = cy,
                    sizePx = handlePx,
                    sign = sign,
                    color = primary,
                    handleDescription = resizeContentDescription,
                    onResizeDelta = onResizeDelta,
                    onResizeCommit = onResizeCommit,
                )
            }
            if (pinned) rotateButton()
        }

        // Rotate button centered above the top edge.
        if (!pinned) rotateButton()
    }
}

private class OpenSidesClip(private val margin: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(Rect(-margin, 0f, size.width + margin, size.height))
}

@Composable
private fun ResizeHandle(
    centerX: Float,
    centerY: Float,
    sizePx: Float,
    sign: Float,
    color: Color,
    handleDescription: String,
    onResizeDelta: (Float) -> Unit,
    onResizeCommit: () -> Unit,
) {
    val density = LocalDensity.current
    var accum by remember { mutableStateOf(0f) }
    val currentOnResizeDelta by rememberUpdatedState(onResizeDelta)
    val currentOnResizeCommit by rememberUpdatedState(onResizeCommit)
    Box(
        Modifier
            .offset {
                IntOffset(
                    (centerX - sizePx / 2f).roundToInt(),
                    (centerY - sizePx / 2f).roundToInt(),
                )
            }
            .size(with(density) { sizePx.toDp() })
            .semantics { contentDescription = handleDescription }
            .pointerInput(sign) {
                detectDragGestures(
                    onDragStart = { accum = 0f },
                    onDragEnd = { currentOnResizeCommit() },
                    onDragCancel = { currentOnResizeCommit() },
                ) { change, dragAmount ->
                    change.consume()
                    accum += dragAmount.x * sign
                    currentOnResizeDelta(accum)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(HandleSize).clip(CircleShape).background(color))
    }
}
