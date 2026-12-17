package app.tessera.ui.journal.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Job
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.InterceptPlatformTextInput
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import app.tessera.R
import app.tessera.core.ui.tessera.icons.TesseraIcons
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraElevation
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.core.ui.theme.tesseraLiftShadow
import app.tessera.core.ui.theme.tesseraShadow

object JournalEntryCardMetrics {
    val HorizontalPadding = TesseraSpacing.lg
    val VerticalPadding = TesseraSpacing.md
    val EditBottomPadding = TesseraSpacing.xs
    val ActionSize = 40.dp
    val ActionsTopPadding = TesseraSpacing.xs
    val ActionsEndShift = TesseraSpacing.sm
}

object JournalEntryCardTags {
    const val Field = "journal_entry_field"
    const val Hint = "journal_entry_hint"
    const val Actions = "journal_entry_actions"
    const val Delete = "journal_entry_delete"
    const val Done = "journal_entry_done"
}

internal val JournalLineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

class JournalEntryEdit(
    val text: String,
    val onTextChange: (String) -> Unit,
    val onDone: () -> Unit,
    val onDelete: () -> Unit,
    val dialogOpen: Boolean = false,
    val live: Boolean = true,
    val onCursor: (top: Float, bottom: Float) -> Unit = { _, _ -> },
)

internal const val LiftScale = 0.03f
internal val LiftElevation = TesseraElevation.Level4

@Composable
internal fun JournalEntryCard(
    text: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    edit: JournalEntryEdit? = null,
    lift: () -> Float = { 0f },
    interactionSource: MutableInteractionSource? = null,
) {
    val shape = journalCardShape()
    val liftValue = lift()
    val color = androidx.compose.ui.graphics.lerp(
        MaterialTheme.colorScheme.surfaceBright,
        MaterialTheme.colorScheme.surfaceContainerHigh,
        liftValue,
    )
    val content = @Composable {
        JournalEntryCardContent(text = text, onClick = onClick, edit = edit, interactionSource = interactionSource)
    }
    val liftModifier = modifier
        .graphicsLayer {
            val value = lift()
            scaleX = 1f + LiftScale * value
            scaleY = 1f + LiftScale * value
        }
        .tesseraShadow({ LiftElevation.dp * lift() }, shape)
        .tesseraLiftShadow(liftValue, shape)
    if (LocalClassicMaterial.current) {
        Card(
            modifier = liftModifier.fillMaxWidth(),
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = color),
            elevation = CardDefaults.cardElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        ) { content() }
    } else {
        Surface(color = color, shape = shape, modifier = liftModifier.fillMaxWidth()) { content() }
    }
}

@Composable
private fun JournalEntryCardContent(
    text: String,
    onClick: (() -> Unit)?,
    edit: JournalEntryEdit?,
    interactionSource: MutableInteractionSource?,
) {
    val editing = edit != null
    val bottom by animateDpAsState(
        if (editing) JournalEntryCardMetrics.EditBottomPadding else JournalEntryCardMetrics.VerticalPadding,
        TesseraMotion.smoothSpring(),
        label = "journalEntryBottom",
    )
    val clickable = if (onClick != null && !editing) {
        if (interactionSource != null) {
            Modifier.clickable(interactionSource = interactionSource, indication = LocalIndication.current, onClick = onClick)
        } else {
            Modifier.clickable(onClick = onClick)
        }
    } else if (editing) {
        Modifier.pointerInput(Unit) { detectTapGestures { } }
    } else {
        Modifier
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(clickable)
            .animateContentSize(TesseraMotion.smoothSpring())
            .padding(
                start = JournalEntryCardMetrics.HorizontalPadding,
                end = JournalEntryCardMetrics.HorizontalPadding,
                top = JournalEntryCardMetrics.VerticalPadding,
                bottom = bottom,
            ),
    ) {
        val style = MaterialTheme.typography.bodyLarge.copy(lineHeightStyle = JournalLineHeightStyle)
        if (edit == null) {
            Text(text = text, style = style, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxWidth())
        } else {
            JournalEntryField(edit = edit, style = style)
        }
        AnimatedVisibility(
            visible = editing,
            modifier = Modifier.testTag(JournalEntryCardTags.Actions),
            enter = expandVertically(TesseraMotion.smoothSpring()) + fadeIn(TesseraMotion.smoothSpring()),
            exit = shrinkVertically(TesseraMotion.smoothSpring()) + fadeOut(TesseraMotion.smoothSpring()),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(x = JournalEntryCardMetrics.ActionsEndShift)
                    .padding(top = JournalEntryCardMetrics.ActionsTopPadding),
                horizontalArrangement = Arrangement.spacedBy(TesseraSpacing.xs, Alignment.End),
            ) {
                JournalEntryAction(
                    icon = TesseraIcons.Trash,
                    description = stringResource(R.string.note_action_delete),
                    tint = MaterialTheme.colorScheme.error,
                    onClick = { edit?.onDelete?.invoke() },
                    modifier = Modifier.testTag(JournalEntryCardTags.Delete),
                )
                JournalEntryAction(
                    icon = TesseraIcons.Check,
                    description = stringResource(R.string.journal_entry_done),
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = { edit?.onDone?.invoke() },
                    modifier = Modifier.testTag(JournalEntryCardTags.Done),
                )
            }
        }
    }
}

@Composable
private fun JournalEntryAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(JournalEntryCardMetrics.ActionSize)
            .clip(CircleShape)
            .clickable(onClickLabel = description, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint)
    }
}

internal const val JournalImeHideConfirmMillis = 500L

internal const val JournalImeSettleMillis = 4_000L

internal const val JournalImeRetryMillis = 2_000L

internal const val JournalImeTapGuardMillis = 1_500L

private const val ImeNoFullscreenFlags = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN

@OptIn(ExperimentalComposeUiApi::class)
private val NoFullscreenImeInterceptor = PlatformTextInputInterceptor { request, nextHandler ->
    nextHandler.startInputMethod(
        object : PlatformTextInputMethodRequest by request {
            override fun createInputConnection(outAttributes: EditorInfo): InputConnection {
                val connection = request.createInputConnection(outAttributes)
                outAttributes.imeOptions = outAttributes.imeOptions or ImeNoFullscreenFlags
                return connection
            }
        },
    )
}

private class ImeWatch {
    var showRequested = false
    var shownByUs = false
    var settling = false
    var backgrounded = false
    var tapGuard = false
    var tapJob: Job? = null

    fun reset() {
        showRequested = false
        shownByUs = false
        settling = false
    }
}

internal val LocalJournalImeVisible = compositionLocalOf<(() -> Boolean)?> { null }

@OptIn(ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun JournalEntryField(edit: JournalEntryEdit, style: androidx.compose.ui.text.TextStyle) {
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(edit.text, TextRange(edit.text.length)))
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val currentOnDone by rememberUpdatedState(edit.onDone)
    val dialogOpen by rememberUpdatedState(edit.dialogOpen)
    val live by rememberUpdatedState(edit.live)
    val scope = rememberCoroutineScope()
    val insetsImeVisible = WindowInsets.isImeVisible
    val imeVisible by rememberUpdatedState(LocalJournalImeVisible.current?.invoke() ?: insetsImeVisible)
    val windowInfo = LocalWindowInfo.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val imeWatch = remember { ImeWatch() }
    var resumed by remember { mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resumed = true
                Lifecycle.Event.ON_PAUSE -> {
                    resumed = false
                    if (!dialogOpen) imeWatch.backgrounded = true
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val foreground = resumed && windowInfo.isWindowFocused
    val currentForeground by rememberUpdatedState(foreground)
    val foregroundNow = { lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && windowInfo.isWindowFocused }
    val firstInstanceState = rememberSaveable { mutableStateOf(true) }
    val restored = remember { !firstInstanceState.value }
    var firstShow by remember { mutableStateOf(true) }
    LaunchedEffect(edit.dialogOpen, foreground) {
        if (!foreground) imeWatch.reset()
        if (edit.dialogOpen) {
            firstShow = false
            imeWatch.backgrounded = false
            keyboard?.hide()
        }
        if (!edit.dialogOpen && foreground) {
            focus.requestFocus()
            keyboard?.show()
            imeWatch.showRequested = true
            val settle = imeWatch.backgrounded || (firstShow && restored)
            firstShow = false
            imeWatch.backgrounded = false
            if (settle) {
                imeWatch.settling = true
                try {
                    repeat((JournalImeSettleMillis / JournalImeRetryMillis).toInt()) {
                        delay(JournalImeRetryMillis)
                        if (!imeVisible && live && !dialogOpen && foregroundNow()) keyboard?.show()
                    }
                } finally {
                    imeWatch.settling = false
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        var previous: Boolean? = null
        val firstInstance = firstInstanceState.value
        firstInstanceState.value = false
        snapshotFlow { imeVisible }.collectLatest { visible ->
            val ours = if (previous == null) firstInstance else previous == false && imeWatch.showRequested
            previous = visible
            if (visible) {
                if (ours && currentForeground) imeWatch.shownByUs = true
            } else if (imeWatch.shownByUs && imeWatch.tapGuard) {
                imeWatch.shownByUs = false
            } else if (imeWatch.shownByUs && imeWatch.settling) {
                imeWatch.shownByUs = false
                if (live && !dialogOpen && foregroundNow()) keyboard?.show()
            } else if (imeWatch.shownByUs) {
                delay(JournalImeHideConfirmMillis)
                if (imeWatch.shownByUs && !imeWatch.tapGuard && live && !dialogOpen && foregroundNow()) currentOnDone()
                imeWatch.shownByUs = false
            }
        }
    }
    InterceptPlatformTextInput(NoFullscreenImeInterceptor) {
        BasicTextField(
            value = value,
            onValueChange = {
                val changed = it.text != value.text
                value = it
                if (changed) edit.onTextChange(it.text)
            },
            textStyle = style.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            onTextLayout = { layout ->
                val end = value.selection.end.coerceIn(0, value.text.length)
                val rect = layout.getCursorRect(end)
                edit.onCursor(rect.top, rect.bottom)
            },
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        imeWatch.tapGuard = true
                        imeWatch.tapJob?.cancel()
                        imeWatch.tapJob = scope.launch {
                            delay(JournalImeTapGuardMillis)
                            imeWatch.tapGuard = false
                        }
                    }
                }
                .focusRequester(focus)
                .testTag(JournalEntryCardTags.Field),
            decorationBox = { inner ->
                Box {
                    AnimatedVisibility(
                        visible = value.text.isEmpty(),
                        enter = fadeIn(TesseraMotion.smoothSpring()),
                        exit = fadeOut(TesseraMotion.smoothSpring()),
                    ) {
                        Text(
                            text = stringResource(R.string.journal_entry_hint),
                            style = style,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag(JournalEntryCardTags.Hint),
                        )
                    }
                    inner()
                }
            },
        )
    }
}
