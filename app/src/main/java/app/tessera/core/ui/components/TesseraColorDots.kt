package app.tessera.core.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tessera.R
import app.tessera.core.ui.tessera.chipColors
import app.tessera.core.ui.tessera.icons.TesseraIcons
import app.tessera.core.ui.theme.AccentColor
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.accentRoles

@Composable
fun ColorDot(
    accent: AccentColor,
    selected: Boolean,
    onClick: () -> Unit,
    fill: Color? = null,
    content: Color? = null,
    animateCheck: Boolean = false,
    outline: Color? = null,
) {
    val colors = accent.chipColors()
    if (LocalClassicMaterial.current) {
        val roles = accentRoles(accent)
        val ringColor = content ?: MaterialTheme.colorScheme.primary
        val ringAlpha = if (animateCheck) {
            animateFloatAsState(if (selected) 1f else 0f, TesseraMotion.smoothSpring(), label = "ring").value
        } else {
            if (selected) 1f else 0f
        }
        val ringModifier = if (ringAlpha > 0f) Modifier.border(BorderStroke(2.dp, ringColor.copy(alpha = ringColor.alpha * ringAlpha)), CircleShape) else Modifier
        val outlineModifier = if (outline != null) Modifier.border(BorderStroke(1.5.dp, outline), CircleShape) else Modifier
        DotSlot(selected = selected, label = stringResource(colorLabelRes(accent)), onClick = onClick) {
            Box(
                modifier = Modifier
                    .size(ClassicDotSize)
                    .clip(CircleShape)
                    .background(fill ?: roles.accent)
                    .then(ringModifier)
                    .then(outlineModifier),
                contentAlignment = Alignment.Center,
            ) {
                DotCheck(selected, animateCheck, content ?: roles.onAccent)
            }
        }
        return
    }
    val stroke = content ?: colors.content
    DotSlot(selected = selected, label = stringResource(colorLabelRes(accent)), onClick = onClick) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(fill ?: colors.container)
                .border(BorderStroke(1.5.dp, stroke), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            DotCheck(selected, animateCheck, stroke)
        }
    }
}

/** "No colour": an outlined dot with a diagonal. */
@Composable
fun NoColorDot(selected: Boolean, label: String, onClick: () -> Unit, animateCheck: Boolean = false) {
    val outline = MaterialTheme.colorScheme.outline
    val classic = LocalClassicMaterial.current
    DotSlot(selected = selected, label = label, onClick = onClick) {
        Box(
            modifier = Modifier
                .size(if (classic) ClassicDotSize else 32.dp)
                .clip(CircleShape)
                .border(BorderStroke(1.5.dp, outline), CircleShape)
                .drawBehind {
                    val inset = size.minDimension * 0.22f
                    drawLine(
                        color = outline,
                        start = Offset(inset, size.height - inset),
                        end = Offset(size.width - inset, inset),
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            DotCheck(selected, animateCheck, MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DotCheck(selected: Boolean, animate: Boolean, tint: Color) {
    if (!animate) {
        if (selected) Icon(TesseraIcons.Check, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        return
    }
    val visible = remember { MutableTransitionState(selected) }
    visible.targetState = selected
    AnimatedVisibility(
        visibleState = visible,
        enter = fadeIn(TesseraMotion.smoothSpring()) + scaleIn(TesseraMotion.snappySpring(), initialScale = 0.6f),
        exit = fadeOut(TesseraMotion.smoothSpring()) + scaleOut(TesseraMotion.snappySpring(), targetScale = 0.6f),
    ) {
        Icon(TesseraIcons.Check, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun DotSlot(selected: Boolean, label: String, onClick: () -> Unit, dot: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(dotSlotSize())
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { dot() }
}

val ClassicDotSize: Dp = 40.dp
val ClassicSlotSize: Dp = 48.dp

@Composable
fun dotSlotSize(): Dp = if (LocalClassicMaterial.current) ClassicSlotSize else 40.dp

@StringRes
fun colorLabelRes(accent: AccentColor): Int = when (accent) {
    AccentColor.Red -> R.string.color_red
    AccentColor.Orange -> R.string.color_orange
    AccentColor.Yellow -> R.string.color_yellow
    AccentColor.Green -> R.string.color_green
    AccentColor.Teal -> R.string.color_teal
    AccentColor.Blue -> R.string.color_blue
    AccentColor.Indigo -> R.string.color_indigo
    AccentColor.Purple -> R.string.color_purple
    AccentColor.Pink -> R.string.color_pink
    AccentColor.Brown -> R.string.color_brown
}
