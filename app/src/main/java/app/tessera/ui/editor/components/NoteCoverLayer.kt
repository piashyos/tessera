package app.tessera.ui.editor.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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

internal val CoverHeight = 300.dp
internal val CoverBlockHeight = 200.dp
internal val CoverTextGap = TesseraSpacing.lg
internal val CoverMinTextInset = 40.dp
internal val CoverScrimExtra = 24.dp
internal val CoverAttributionGap = TesseraSpacing.sm
internal val CoverAttributionZoneHeight = 48.dp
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
    Box(modifier.fillMaxWidth().height(CoverHeight).testTag(CoverLayerTag)) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val strip = editorTop().coerceIn(0, size.height.toInt())
                    val keep = 1f - headerFade()
                    if (strip > 0 && keep < 1f) {
                        drawRect(Color.Black.copy(alpha = keep), size = Size(size.width, strip.toFloat()), blendMode = BlendMode.DstIn)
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

@Composable
internal fun CoverAttribution(cover: NoteCover, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val tappable = cover.authorUrl.isNotBlank()
    val tap = if (tappable) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            role = Role.Button,
            onClick = { openWebLink(context, withUnsplashUtm(cover.authorUrl)) },
        )
    } else {
        Modifier
    }
    Box(
        modifier
            .testTag(CoverAttributionTag)
            .defaultMinSize(minHeight = CoverAttributionZoneHeight)
            .then(tap)
            .padding(horizontal = CoverAttributionZoneExtra),
        contentAlignment = Alignment.BottomEnd,
    ) {
        Text(
            text = stringResource(R.string.cover_attribution, cover.authorName),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surface.copy(alpha = CoverAttributionBackdropAlpha), CircleShape)
                .padding(horizontal = TesseraSpacing.sm, vertical = 2.dp),
        )
    }
}
