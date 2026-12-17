package app.tessera.ui.journal

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.toSize
import androidx.hilt.navigation.compose.hiltViewModel
import app.tessera.R
import app.tessera.core.preferences.JournalViewMode
import app.tessera.core.ui.components.MonthGrid
import app.tessera.core.ui.components.rememberMonthGridState
import app.tessera.core.ui.tessera.TesseraSnackbarHost
import app.tessera.core.ui.tessera.TesseraTopBar
import app.tessera.core.ui.tessera.TesseraTopBarIconButton
import app.tessera.core.ui.tessera.icons.TesseraIcons
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.ui.journal.components.JournalCalendarCellContent
import app.tessera.ui.journal.components.JournalCreateButton
import app.tessera.ui.journal.components.JournalDayCard
import app.tessera.ui.journal.components.JournalDayCardContent
import app.tessera.ui.journal.components.hiddenWhen
import app.tessera.ui.navigation.BehindDepth
import app.tessera.ui.navigation.BehindDepthTargets
import java.time.LocalDate
import java.time.YearMonth
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

private val SnackbarAboveCreate = 96.dp

object JournalScreenTags {
    const val Root = "journal_root"
    const val Feed = "journal_feed"
    const val Calendar = "journal_calendar"
    const val ViewToggle = "journal_view_toggle"

    fun card(date: LocalDate) = "journal_card_${date.toEpochDay()}"

    fun cell(date: LocalDate) = "journal_cell_${date.toEpochDay()}"
}

@Composable
internal fun JournalRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: JournalViewModel = hiltViewModel(),
    layer: JournalDayLayerState = rememberJournalDayLayerState(),
) {
    val state by viewModel.state.collectAsState()
    val backdrop by viewModel.backdrop.collectAsState()
    val edit by viewModel.edit.collectAsState()
    val editing = JournalEditing(
        edit = edit,
        onCreate = viewModel::onCreate,
        onFreeTap = viewModel::onFreeTap,
        onStartEdit = viewModel::onStartEdit,
        onTextChange = viewModel::onTextChange,
        onFinish = viewModel::onFinish,
        onDelete = viewModel::onDelete,
        onTimeChosen = viewModel::onTimeChosen,
        onUndoDelete = viewModel::onUndoDelete,
        onMove = viewModel::onMove,
    )
    JournalScreen(
        state = state,
        backdrop = backdrop,
        onBack = onBack,
        onToggleViewMode = viewModel::onToggleViewMode,
        modifier = modifier,
        layer = layer,
        monthExpanded = viewModel.dayMonthExpanded,
        onMonthExpandedChange = viewModel::onDayMonthExpandedChange,
        editing = editing,
        events = viewModel.events,
    )
}

@Composable
internal fun JournalScreen(
    state: JournalState,
    onBack: () -> Unit,
    onToggleViewMode: () -> Unit,
    modifier: Modifier = Modifier,
    layer: JournalDayLayerState = rememberJournalDayLayerState(),
    backdrop: JournalBackdrop = JournalBackdrop.None,
    monthExpanded: Boolean = false,
    onMonthExpandedChange: (Boolean) -> Unit = {},
    editing: JournalEditing = JournalEditing(),
    events: Flow<JournalEvent> = emptyFlow(),
) {
    val classic = LocalClassicMaterial.current
    val today = state.today
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val deletedMessage = stringResource(R.string.journal_entry_deleted)
    val undoLabel = stringResource(R.string.action_undo)
    val currentEditing by rememberUpdatedState(editing)
    val keyboard by rememberUpdatedState(LocalSoftwareKeyboardController.current)
    val endEdit = remember {
        {
            keyboard?.hide()
            currentEditing.onFinish()
        }
    }
    LaunchedEffect(events) {
        events.collect { event ->
            if (event is JournalEvent.EntryDeleted) {
                launch {
                    val result = snackbarHostState.showSnackbar(
                        message = deletedMessage,
                        actionLabel = undoLabel,
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) currentEditing.onUndoDelete(event.id, event.text)
                }
            }
        }
    }
    val feedState = rememberLazyListState()
    val monthState = rememberMonthGridState(today)
    layer.density = LocalDensity.current.density
    val feedDates = (state as? JournalState.Content)?.takeIf { it.viewMode == JournalViewMode.Feed }?.feed?.map { it.date }?.toSet()
    SideEffect { layer.feedDates = feedDates }

    val selectDay: (LocalDate) -> Unit = { date ->
        layer.select(date)
        scope.launch {
            val content = state as? JournalState.Content
            if (content != null) {
                if (content.viewMode == JournalViewMode.Feed) {
                    val index = content.feed.indexOfFirst { it.date == date }
                    val visible = feedState.layoutInfo.visibleItemsInfo.any { it.index == index }
                    if (index >= 0 && !visible) feedState.scrollToItem(index)
                } else {
                    monthState.scrollToMonth(YearMonth.from(date))
                }
            }
        }
    }

    val currentSelectDay by rememberUpdatedState(selectDay)
    val changeDay = remember {
        { date: LocalDate ->
            currentEditing.onFinish()
            currentSelectDay(date)
        }
    }

    LaunchedEffect(today) {
        if (feedState.firstVisibleItemIndex == 1 && feedState.firstVisibleItemScrollOffset == 0) {
            feedState.scrollToItem(0)
        }
    }

    val dayClosed = layer.openDay == null
    LaunchedEffect(dayClosed) {
        if (dayClosed) onMonthExpandedChange(false)
    }

    PredictiveBackHandler(enabled = layer.openDay != null && !layer.hasInnerLayers && !layer.closing && editing.edit == null) { progress ->
        try {
            progress.collect { layer.onBackProgress(it.progress) }
            layer.close()
        } catch (cancelled: CancellationException) {
            layer.onBackCancelled()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(JournalScreenTags.Root)
            .onGloballyPositioned {
                layer.root = it
                layer.screen = it.size.toSize()
            },
    ) {
        JournalBehind(layer = layer, classic = classic) {
            JournalListScreen(
                state = state,
                layer = layer,
                feedState = feedState,
                monthState = monthState,
                onBack = onBack,
                onToggleViewMode = onToggleViewMode,
            )
        }
        val content = state as? JournalState.Content
        val kind = if (state.viewMode == JournalViewMode.Feed) JournalSourceKind.Card else JournalSourceKind.Cell
        JournalDayLayer(
            layer = layer,
            kind = kind,
            today = today,
            byDate = content?.byDate.orEmpty(),
            backdrop = backdrop,
            monthExpanded = monthExpanded,
            onMonthExpandedChange = onMonthExpandedChange,
            onDateChange = changeDay,
            onEditEnd = endEdit,
            floating = { day, bodyState, hazeState ->
                val computed = editing.edit == null && !bodyState.monthHidesCreate && !bodyState.moving
                val frozen = layer.closing || layer.dragging || layer.dragY > 0f
                var latched by remember { mutableStateOf(computed) }
                LaunchedEffect(computed, frozen) { if (!frozen) latched = computed }
                JournalCreateButton(
                    visible = latched,
                    onClick = { editing.onCreate(day) },
                    hazeState = hazeState,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = TesseraSpacing.lg, bottom = TesseraSpacing.xxl),
                )
            },
            timeline = { day, bodyState ->
                JournalDayTimeline(
                    date = day,
                    today = today,
                    nowMinute = content?.nowMinute ?: 0,
                    lines = content?.timeline?.get(day).orEmpty().takeIf { content != null },
                    bodyState = bodyState,
                    editing = editing,
                    frozen = layer.closing || layer.dragging || layer.dragY > 0f,
                )
            },
            sourceCopy = { date ->
                if (kind == JournalSourceKind.Card) {
                    val day = content?.feed?.firstOrNull { it.date == date }
                    if (day != null) JournalDayCardContent(day, today, titleModifier = Modifier.hiddenWhen { true })
                } else {
                    JournalCalendarCellContent(date, today, content?.byDate?.get(date).orEmpty())
                }
            },
        )
        TesseraSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (layer.openDay != null) SnackbarAboveCreate else TesseraSpacing.lg),
        )
    }
}

@Composable
private fun JournalBehind(
    layer: JournalDayLayerState,
    classic: Boolean,
    content: @Composable () -> Unit,
) {
    val fraction = if (classic) 0f else layer.behind
    BehindDepth(
        cornerRadius = BehindDepthTargets.CornerRadius * fraction,
        dimAlpha = BehindDepthTargets.DimAlpha * fraction,
        blurRadius = BehindDepthTargets.BlurRadius * fraction,
        classic = classic,
        dimModifier = Modifier.testTag(JournalTags.Dim),
        content = content,
    )
}

@Composable
private fun JournalListScreen(
    state: JournalState,
    layer: JournalDayLayerState,
    feedState: androidx.compose.foundation.lazy.LazyListState,
    monthState: app.tessera.core.ui.components.MonthGridState,
    onBack: () -> Unit,
    onToggleViewMode: () -> Unit,
) {
    val classic = LocalClassicMaterial.current
    val scheme = MaterialTheme.colorScheme
    Scaffold(
        containerColor = if (classic) scheme.surfaceContainer else Color.Transparent,
        topBar = {
            TesseraTopBar(
                title = { Text(stringResource(R.string.journal_title)) },
                classicContainerColor = scheme.surfaceContainer,
                navigationIcon = {
                    JournalBackButton(enabled = true, onBack = onBack)
                },
                actions = {
                    val feed = state.viewMode == JournalViewMode.Feed
                    AnimatedVisibility(
                        visible = state.viewModeKnown,
                        enter = fadeIn(TesseraMotion.smoothSpring()) + scaleIn(TesseraMotion.smoothSpring()),
                        exit = ExitTransition.None,
                    ) {
                        TesseraTopBarIconButton(
                            onClick = onToggleViewMode,
                            contentDescription = stringResource(
                                if (feed) R.string.journal_view_calendar else R.string.journal_view_feed,
                            ),
                            modifier = Modifier.testTag(JournalScreenTags.ViewToggle),
                        ) {
                            AnimatedContent(
                                targetState = feed,
                                transitionSpec = { fadeIn(TesseraMotion.smoothSpring()) togetherWith fadeOut(TesseraMotion.smoothSpring()) },
                                label = "journalViewIcon",
                            ) { showCalendarIcon ->
                                Icon(
                                    if (showCalendarIcon) TesseraIcons.Calendar else TesseraIcons.ViewList,
                                    contentDescription = null,
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            val loaded = state is JournalState.Content
            val visibleState = remember { MutableTransitionState(loaded) }.apply { targetState = loaded }
            AnimatedVisibility(
                visibleState = visibleState,
                enter = fadeIn(TesseraMotion.smoothSpring()),
                exit = ExitTransition.None,
            ) {
                AnimatedContent(
                    targetState = state.viewMode,
                    transitionSpec = { fadeIn(TesseraMotion.smoothSpring()) togetherWith fadeOut(TesseraMotion.smoothSpring()) },
                    label = "journalViewMode",
                ) { mode ->
                    val content = state as? JournalState.Content
                    if (content != null) {
                        if (mode == JournalViewMode.Feed) {
                            JournalFeed(content, layer, feedState)
                        } else {
                            JournalCalendar(content, layer, monthState)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JournalFeed(
    content: JournalState.Content,
    layer: JournalDayLayerState,
    feedState: androidx.compose.foundation.lazy.LazyListState,
) {
    val classic = LocalClassicMaterial.current
    val sideMargin = if (classic && LocalConfiguration.current.screenWidthDp >= 600) TesseraSpacing.xxl else TesseraSpacing.lg
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        state = feedState,
        modifier = Modifier.fillMaxSize().testTag(JournalScreenTags.Feed),
        contentPadding = PaddingValues(top = TesseraSpacing.sm, bottom = bottomInset + TesseraSpacing.lg),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(TesseraSpacing.sm),
    ) {
        items(items = content.feed, key = { it.date.toEpochDay() }) { day ->
            JournalDayCard(
                day = day,
                today = content.today,
                onClick = { layer.open(day.date) },
                modifier = Modifier
                    .animateItem(
                        placementSpec = TesseraMotion.smoothSpring(),
                        fadeOutSpec = TesseraMotion.smoothSpring(),
                    )
                    .padding(horizontal = sideMargin)
                    .journalSource(layer, day.date)
                    .hiddenWhen { layer.openDay == day.date }
                    .testTag(JournalScreenTags.card(day.date)),
            )
        }
    }
}

@Composable
private fun JournalCalendar(
    content: JournalState.Content,
    layer: JournalDayLayerState,
    monthState: app.tessera.core.ui.components.MonthGridState,
) {
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val today = content.today
    val dayDescription = rememberJournalDayDescription(content.byDate, today)
    MonthGrid(
        state = monthState,
        dayDescription = dayDescription,
        onDayClick = { layer.open(it) },
        previousMonthDescription = stringResource(R.string.journal_month_previous),
        nextMonthDescription = stringResource(R.string.journal_month_next),
        modifier = Modifier.fillMaxSize().padding(bottom = bottomInset).testTag(JournalScreenTags.Calendar),
    ) { date ->
        JournalCalendarCellContent(
            date = date,
            today = today,
            lines = content.byDate[date].orEmpty(),
            modifier = Modifier
                .journalSource(layer, date)
                .hiddenWhen { layer.openDay == date }
                .testTag(JournalScreenTags.cell(date)),
        )
    }
}

@Composable
internal fun Modifier.journalSource(layer: JournalDayLayerState, date: LocalDate): Modifier {
    var last: androidx.compose.ui.layout.LayoutCoordinates? = null
    DisposableEffect(layer, date) {
        onDispose { layer.unregisterSource(date, last) }
    }
    return pointerInput(layer) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            layer.recordSourceDown(down.uptimeMillis)
            var lastTime = down.uptimeMillis
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                lastTime = event.changes.first().uptimeMillis
            } while (event.changes.fastAny { it.pressed })
            layer.recordSourceUp(lastTime)
        }
    }.onGloballyPositioned {
        last = it
        layer.registerSource(date, it)
    }
}
