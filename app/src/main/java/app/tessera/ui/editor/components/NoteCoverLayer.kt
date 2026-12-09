package app.tessera.ui.editor.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import app.tessera.ui.editor.cover.UnsplashHomeUrl
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tessera.R
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.domain.model.NoteCover
import app.tessera.ui.editor.cover.coverFillColor
import app.tessera.ui.editor.cover.withUnsplashUtm
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import kotlin.math.max

internal const val CoverLayerTag = "note-cover-layer"
internal const val CoverAttributionTag = "note-cover-attribution"
internal const val CoverAttributionPillTag = "note-cover-attribution-pill"

internal val CoverHeight = 300.dp
internal val CoverBlockHeight = 200.dp
internal val CoverTextGap = TesseraSpacing.lg
internal val CoverMinTextInset = 40.dp
internal val CoverScrimExtra = 24.dp
internal val CoverAttributionGap = TesseraSpacing.sm
internal val CoverAttributionZoneHeight = 48.dp
internal val CoverHeaderFadeTail = 48.dp
internal val CoverAttributionZoneExtra = TesseraSpacing.sm
internal const val CoverBackdropAlpha = 0.72f
internal const val CoverAddBackdropAlpha = 1f
internal const val CoverAttributionBackdropAlpha = 0.4f

private val FadeStops = listOf(
    0.00f to 1.00f,
    0.50f to 1.00f,
    0.65f to 0.85f,
    0.80f to 0.45f,
    0.92f to 0.12f,
    1.00f to 0.00f,
)

private val HeaderTailStops = listOf(
    0.000f to 1.000f,
    0.125f to 0.957f,
    0.250f to 0.844f,
    0.375f to 0.684f,
    0.500f to 0.500f,
    0.625f to 0.316f,
    0.750f to 0.156f,
    0.875f to 0.043f,
    1.000f to 0.000f,
)

private val ScrimStops = listOf(
    0.0f to 0.80f,
    0.5f to 0.55f,
    1.0f to 0.00f,
)

internal fun coverTextInsetPx(
    coverBottomPx: Int,
    editorTopPx: Int,
    gapPx: Int,
    padTopPx: Int,
    minPx: Int,
): Int = max(minPx, coverBottomPx + gapPx - editorTopPx - padTopPx)

internal fun scrimMultiplier(coverHeightPx: Float, scrollY: Int, scrimHeightPx: Float): Float =
    ((coverHeightPx - scrollY) / scrimHeightPx).coerceIn(0f, 1f)

@Composable
internal fun NoteCoverLayer(
    visibility: CoverVisibility,
    imageModel: (NoteCover) -> Any,
    scrollY: () -> Int,
    scrimHeight: Dp,
    editorTop: () -> Int,
    headerFade: () -> Float,
    modifier: Modifier = Modifier,
) {
    val background = MaterialTheme.colorScheme.background
    val scrimBrush = remember(background) {
        Brush.verticalGradient(colorStops = ScrimStops.map { (at, alpha) -> at to background.copy(alpha = alpha) }.toTypedArray())
    }
    val fadeBrush = remember {
        Brush.verticalGradient(colorStops = FadeStops.map { (at, alpha) -> at to Color.Black.copy(alpha = alpha) }.toTypedArray())
    }
    val tailPx = with(LocalDensity.current) { CoverHeaderFadeTail.toPx() }
    val tailBrush = remember(tailPx) {
        Brush.verticalGradient(
            colorStops = HeaderTailStops.map { (at, alpha) -> at to Color.Black.copy(alpha = alpha) }.toTypedArray(),
            startY = 0f,
            endY = tailPx,
        )
    }
    Box(modifier.fillMaxWidth().height(CoverHeight).testTag(CoverLayerTag)) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val strip = editorTop().coerceIn(0, size.height.toInt())
                    val p = headerFade()
                    if (strip > 0 && p > 0f) {
                        drawRect(Color.Black, size = Size(size.width, strip.toFloat()), alpha = p, blendMode = BlendMode.DstOut)
                        translate(top = strip.toFloat()) {
                            drawRect(tailBrush, size = Size(size.width, tailPx), alpha = p, blendMode = BlendMode.DstOut)
                        }
                    }
                },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = -scrollY().toFloat()
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        drawRect(brush = fadeBrush, blendMode = BlendMode.DstIn)
                    },
            ) {
                CoverPhotoStack(visibility, imageModel)
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(scrimHeight)
                .drawBehind {
                    val k = scrimMultiplier(CoverHeight.toPx(), scrollY(), scrimHeight.toPx())
                    drawRect(scrimBrush, alpha = k * (1f - headerFade()))
                },
        )
    }
}

@Composable
internal fun NoteCoverBlock(
    visibility: CoverVisibility,
    imageModel: (NoteCover) -> Any,
    scrollY: () -> Int,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().height(CoverBlockHeight).clipToBounds().testTag(CoverLayerTag)) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = -scrollY().toFloat() },
        ) {
            CoverPhotoStack(visibility, imageModel)
        }
    }
}

@Composable
private fun CoverPhotoStack(visibility: CoverVisibility, imageModel: (NoteCover) -> Any) {
    val base = visibility.base ?: return
    val incoming = visibility.incoming
    CoverPhotoLayer(base, imageModel(base), withFill = true, modifier = Modifier)
    if (incoming != null) {
        val fade = remember(incoming.photoId) { Animatable(0f) }
        val scope = rememberCoroutineScope()
        CoverPhotoLayer(
            cover = incoming,
            model = imageModel(incoming),
            withFill = false,
            modifier = Modifier.graphicsLayer { alpha = fade.value },
            onFinished = {
                visibility.onReveal(incoming.photoId)
                scope.launch {
                    fade.animateTo(1f, TesseraMotion.smoothSpring())
                    visibility.onSettled(incoming.photoId)
                }
            },
            onFailed = { visibility.onFailed(incoming.photoId) },
        )
    }
}

@Composable
private fun CoverPhotoLayer(
    cover: NoteCover,
    model: Any,
    withFill: Boolean,
    modifier: Modifier,
    onFinished: () -> Unit = {},
    onFailed: () -> Unit = {},
) {
    val fill = coverFillColor(cover.color)
    val request = ImageRequest.Builder(LocalContext.current).data(model).crossfade(true).build()
    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(if (withFill) fill else Color.Transparent))
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            onSuccess = { onFinished() },
            onError = { onFailed() },
        )
    }
}

private sealed interface AttributionPart {
    data class Literal(val text: String) : AttributionPart
    data class Slot(val index: Int) : AttributionPart
}

private val AttributionSlot = Regex("%([12])[$]s")

private fun attributionParts(template: String): List<AttributionPart> {
    val parts = mutableListOf<AttributionPart>()
    var from = 0
    for (match in AttributionSlot.findAll(template)) {
        if (match.range.first > from) parts += AttributionPart.Literal(template.substring(from, match.range.first))
        parts += AttributionPart.Slot(match.groupValues[1].toInt())
        from = match.range.last + 1
    }
    if (from < template.length) parts += AttributionPart.Literal(template.substring(from))
    return parts
}

private class AttributionGeometry {
    var zoneLeft = 0f
    var pill: Rect? = null
    var author: Rect? = null
    var brand: Rect? = null

    fun hits(part: Rect?, x: Float, zoneWidth: Float, padPx: Float): Boolean {
        val pill = pill ?: return false
        part ?: return false
        val left = if (part.left - pill.left <= padPx + 1f) 0f else part.left - zoneLeft
        val right = if (pill.right - part.right <= padPx + 1f) zoneWidth else part.right - zoneLeft
        return x in left..right
    }
}

private fun LayoutCoordinates.rootRect(): Rect {
    val origin = positionInRoot()
    return Rect(origin.x, origin.y, origin.x + size.width, origin.y + size.height)
}

@Composable
internal fun CoverAttribution(cover: NoteCover, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val parts = attributionParts(stringResource(R.string.cover_attribution))
    val authorUrl = cover.authorUrl.takeIf { it.isNotBlank() }?.let(::withUnsplashUtm)
    val openAuthor = authorUrl?.let { url -> { openWebLink(context, url) } }
    val openBrand = { openWebLink(context, UnsplashHomeUrl) }
    val currentOpenAuthor by rememberUpdatedState(openAuthor)
    val currentOpenBrand by rememberUpdatedState(openBrand)
    val geometry = remember { AttributionGeometry() }
    val authorAction = stringResource(R.string.cover_attribution_author_action, cover.authorName)
    val brandAction = stringResource(R.string.cover_attribution_unsplash_action)
    val brand = stringResource(R.string.cover_attribution_brand)
    val style = MaterialTheme.typography.labelSmall
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier
            .testTag(CoverAttributionTag)
            .defaultMinSize(minHeight = CoverAttributionZoneHeight)
            .onGloballyPositioned { geometry.zoneLeft = it.positionInRoot().x }
            .pointerInput(Unit) {
                val padPx = TesseraSpacing.sm.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val x = down.position.x
                    val width = size.width.toFloat()
                    val action = when {
                        currentOpenAuthor != null && geometry.hits(geometry.author, x, width, padPx) -> currentOpenAuthor
                        geometry.hits(geometry.brand, x, width, padPx) -> currentOpenBrand
                        else -> null
                    } ?: return@awaitEachGesture
                    down.consume()
                    val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                    up.consume()
                    action()
                }
            }
            .padding(horizontal = CoverAttributionZoneExtra),
        contentAlignment = Alignment.BottomEnd,
    ) {
        Row(
            Modifier
                .testTag(CoverAttributionPillTag)
                .onGloballyPositioned { geometry.pill = it.rootRect() }
                .background(MaterialTheme.colorScheme.surface.copy(alpha = CoverAttributionBackdropAlpha), CircleShape)
                .padding(horizontal = TesseraSpacing.sm, vertical = 2.dp),
        ) {
            parts.forEach { part ->
                when (part) {
                    is AttributionPart.Literal -> Text(part.text, style = style, color = color, maxLines = 1)
                    is AttributionPart.Slot -> if (part.index == 1) {
                        Text(
                            text = cover.authorName,
                            style = style,
                            color = color,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .onGloballyPositioned { geometry.author = it.rootRect() }
                                .then(
                                    if (openAuthor != null) {
                                        Modifier.semantics {
                                            role = Role.Button
                                            onClick(label = authorAction) { currentOpenAuthor?.invoke(); true }
                                        }
                                    } else {
                                        Modifier
                                    },
                                ),
                        )
                    } else {
                        Text(
                            text = brand,
                            style = style,
                            color = color,
                            maxLines = 1,
                            modifier = Modifier
                                .onGloballyPositioned { geometry.brand = it.rootRect() }
                                .semantics {
                                    role = Role.Button
                                    onClick(label = brandAction) { currentOpenBrand(); true }
                                },
                        )
                    }
                }
            }
        }
    }
}
