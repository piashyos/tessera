package app.tessera.ui.journal

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.util.lerp

internal const val CloseDragFraction = 0.15f
internal const val CloseVelocityDpPerSecond = 1000f
internal const val MinDragScale = 0.4f
private const val DragRadiusFullFraction = 0.1f

internal fun ramp(value: Float, from: Float, to: Float): Float = ((value - from) / (to - from)).coerceIn(0f, 1f)

internal fun sourceCopyAlpha(progress: Float, closing: Boolean = false, closeFrom: Float = 1f): Float {
    if (!closing) return 1f - ramp(progress, 0.15f, 0.55f)
    if (closeFrom <= 0.2f) return 1f
    val startAlpha = sourceCopyAlpha(closeFrom)
    return 1f - (1f - startAlpha) * ramp(progress, 0.2f, minOf(closeFrom, 0.8f))
}

internal fun dayBodyAlpha(progress: Float): Float = ramp(progress, 0.25f, 0.75f)

internal fun dayHeaderAlpha(progress: Float): Float = ramp(progress, 0.3f, 0.75f)

internal fun flyingTitleAlpha(card: Boolean, progress: Float, targetKnown: Boolean): Float = when {
    !targetKnown && progress > 0.1f -> 0f
    card -> 1f
    else -> ramp(progress, 0.3f, 0.7f)
}

internal fun lerpRect(from: Rect, to: Rect, fraction: Float): Rect = Rect(
    left = lerp(from.left, to.left, fraction),
    top = lerp(from.top, to.top, fraction),
    right = lerp(from.right, to.right, fraction),
    bottom = lerp(from.bottom, to.bottom, fraction),
)

internal fun dragFraction(dragY: Float, screenHeight: Float): Float =
    if (screenHeight <= 0f) 0f else (dragY / screenHeight).coerceAtLeast(0f)

internal fun dragScale(dragY: Float, screenHeight: Float): Float =
    (1f - dragFraction(dragY, screenHeight)).coerceIn(MinDragScale, 1f)

internal fun draggedScreenRect(screen: Size, dragY: Float): Rect {
    val scale = dragScale(dragY, screen.height)
    val width = screen.width * scale
    val height = screen.height * scale
    val left = (screen.width - width) / 2f
    val top = dragY.coerceAtLeast(0f)
    return Rect(left, top, left + width, top + height)
}

internal fun containerRect(source: Rect, screen: Size, progress: Float, dragY: Float): Rect =
    lerpRect(source, draggedScreenRect(screen, dragY), progress)

internal fun shouldCloseOnRelease(dragY: Float, velocityY: Float, screenHeight: Float, density: Float): Boolean =
    dragFraction(dragY, screenHeight) >= CloseDragFraction || velocityY >= CloseVelocityDpPerSecond * density

internal fun behindFraction(progress: Float, dragY: Float, screenHeight: Float): Float =
    progress.coerceIn(0f, 1f) * (1f - dragCornerFraction(dragY, screenHeight))

internal fun dragCornerFraction(dragY: Float, screenHeight: Float): Float =
    (dragFraction(dragY, screenHeight) / CloseDragFraction).coerceIn(0f, 1f)

internal fun dragRadiusFraction(dragY: Float, screenHeight: Float): Float =
    dragScale(dragY, screenHeight) * ramp(dragFraction(dragY, screenHeight), 0f, DragRadiusFullFraction)

internal fun titleOffset(source: Offset, target: Offset, progress: Float): Offset = Offset(
    lerp(source.x, target.x, progress),
    lerp(source.y, target.y, progress),
)
