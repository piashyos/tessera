package app.tessera.ui.update

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import app.tessera.core.text.ReleaseNoteBlock
import app.tessera.core.text.ReleaseSpanStyle
import app.tessera.core.text.ReleaseText
import app.tessera.core.ui.theme.TesseraSpacing

fun ReleaseText.toAnnotatedString(): AnnotatedString =
    buildAnnotatedString {
        append(text)
        spans.forEach { span ->
            val style =
                when (span.style) {
                    ReleaseSpanStyle.Bold -> SpanStyle(fontWeight = FontWeight.SemiBold)
                    ReleaseSpanStyle.Italic -> SpanStyle(fontStyle = FontStyle.Italic)
                }
            addStyle(style, span.start, span.end)
        }
    }

@Composable
fun ReleaseNotesList(blocks: List<ReleaseNoteBlock>, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TesseraSpacing.sm)) {
        blocks.forEach { block ->
            when (block) {
                is ReleaseNoteBlock.Heading ->
                    Text(
                        text = block.content.toAnnotatedString(),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = TesseraSpacing.sm),
                    )

                is ReleaseNoteBlock.Bullet ->
                    Row(horizontalArrangement = Arrangement.spacedBy(TesseraSpacing.sm)) {
                        Text(
                            text = BULLET,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(TesseraSpacing.md),
                        )
                        Text(
                            text = block.content.toAnnotatedString(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }

                is ReleaseNoteBlock.Paragraph ->
                    Text(
                        text = block.content.toAnnotatedString(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
            }
        }
    }
}

private const val BULLET = "•"

internal fun Modifier.softScrollEdges(state: ScrollState, length: Dp = TesseraSpacing.xxl): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val lengthPx = length.toPx()
            val top = (state.value / lengthPx).coerceIn(0f, 1f)
            val bottom = ((state.maxValue - state.value) / lengthPx).coerceIn(0f, 1f)
            if (top == 0f && bottom == 0f) return@drawWithContent
            val fraction = (lengthPx / size.height).coerceIn(0f, 0.5f)
            drawRect(
                brush =
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 1f - top),
                        fraction to Color.Black,
                        1f - fraction to Color.Black,
                        1f to Color.Black.copy(alpha = 1f - bottom),
                    ),
                blendMode = BlendMode.DstIn,
            )
        }
