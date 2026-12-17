package app.tessera.ui.journal

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import app.tessera.R
import app.tessera.core.ui.components.MonthGrid
import app.tessera.core.ui.components.StripHandle
import app.tessera.core.ui.components.WeekStrip
import app.tessera.core.ui.components.rememberMonthGridState
import app.tessera.core.ui.components.rememberWeekStripState
import app.tessera.core.ui.components.weekStartOf
import app.tessera.core.ui.components.weeksInMonth
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.TesseraShape
import app.tessera.core.ui.theme.TesseraSpacing
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val StripId = "journal_strip"
private const val MonthId = "journal_month"
private const val HandleId = "journal_handle"
private const val FutureAlpha = 0.38f
private const val LandscapeWeeks = 6

private val PortraitWeekRow = 44.dp
private val LandscapeMinWeekRow = 28.dp
private val HandleHeight = 20.dp
private val MonthHeader = 48.dp
private val CompactMonthHeader = 40.dp
private val WeekdayRowMin = 20.dp
private val LandscapeChrome = CompactMonthHeader + WeekdayRowMin
private val PortraitMonthWithHandle = MonthHeader + WeekdayRowMin + PortraitWeekRow * LandscapeWeeks + HandleHeight
private val CellNumberMinWidth = 36.dp
private val CellNumberMinHeight = 28.dp
private val CellDotSize = 4.dp
private val CellDotGap = 3.dp

internal val LocalJournalDayLive = compositionLocalOf { true }

@Composable
internal fun JournalDayBody(
    date: LocalDate,
    today: LocalDate,
    byDate: Map<LocalDate, List<JournalLine>>,
    onDateChange: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    state: JournalDayBodyState = rememberJournalDayBodyState(),
    onInnerLayersChange: (Boolean) -> Unit = {},
    timeline: @Composable (LocalDate, JournalDayBodyState) -> Unit = { day, _ -> JournalTimelineSlotPlaceholder(day) },
) {
    val scope = rememberCoroutineScope()
    val stripState = rememberWeekStripState(today, date)
    val description = rememberJournalDayDescription(byDate, today)
    val landscapeOrientation = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val monthOpen = state.monthTargetExpanded
    val monthComposed by remember(state) { derivedStateOf { state.monthTargetExpanded || state.monthFraction > 0f } }
    val slotBlocked by remember(state) { derivedStateOf { state.monthOpen } }
    val density = LocalDensity.current
    val typography = MaterialTheme.typography

    LaunchedEffect(date, state.moving) {
        if (!state.moving && stripState.visibleWeekStart != weekStartOf(date)) stripState.scrollToWeekOf(date)
    }
    LaunchedEffect(state, state.distancePx) { state.updateAnchors(state.distancePx) }
    BackHandler(enabled = monthOpen) { scope.launch { state.collapseMonth() } }
    SideEffect { onInnerLayersChange(monthOpen || state.moving) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val landscape = landscapeOrientation && maxHeight < PortraitMonthWithHandle
        val weekRow = if (landscape) {
            ((maxHeight - HandleHeight - LandscapeChrome) / LandscapeWeeks).coerceAtLeast(LandscapeMinWeekRow)
        } else {
            PortraitWeekRow
        }
        val estimatedMonthPx = with(density) {
            val header = if (landscape) CompactMonthHeader else MonthHeader
            val weekdays = maxOf(WeekdayRowMin, typography.labelSmall.lineHeight.takeIf { it.isSpecified }?.toDp() ?: WeekdayRowMin)
            (header + weekdays + weekRow * weeksInMonth(YearMonth.from(date))).roundToPx()
        }
        DayBodyLayout(
            state = state,
            landscape = landscape,
            monthComposed = monthComposed,
            estimatedMonthPx = estimatedMonthPx,
            strip = {
                WeekStrip(
                    state = stripState,
                    selectedDate = date,
                    hasEntries = { byDate[it].orEmpty().isNotEmpty() },
                    dayDescription = description,
                    onDayClick = onDateChange,
                    onWeekChanged = { weekStart -> onDateChange(dayAfterWeekPaged(date, weekStart, today)) },
                    modifier = Modifier.testTag(JournalDayTags.Strip),
                )
            },
            month = {
                if (monthComposed) {
                    val monthState = rememberMonthGridState(today, YearMonth.from(date))
                    LaunchedEffect(date) { monthState.scrollToMonth(YearMonth.from(date)) }
                    MonthGrid(
                        state = monthState,
                        dayDescription = description,
                        onDayClick = { picked ->
                            onDateChange(picked)
                            scope.launch { state.collapseMonth() }
                        },
                        previousMonthDescription = stringResource(R.string.journal_month_previous),
                        nextMonthDescription = stringResource(R.string.journal_month_next),
                        modifier = Modifier.testTag(JournalDayTags.Month),
                        selectedDate = date,
                        showDividers = false,
                        compact = landscape,
                        weekRowHeight = weekRow,
                        gridHorizontalPadding = TesseraSpacing.sm,
                    ) { day ->
                        JournalMonthDayCell(
                            date = day,
                            today = today,
                            selected = day == date,
                            hasEntries = byDate[day].orEmpty().isNotEmpty(),
                            dotBesideNumber = landscape,
                        )
                    }
                }
            },
            handle = {
                StripHandle(
                    description = stringResource(if (monthOpen) R.string.journal_month_hide else R.string.journal_month_show),
                    onClick = { if (!state.moving) scope.launch { state.toggleMonth() } },
                    modifier = Modifier.testTag(JournalDayTags.Handle),
                )
            },
            slot = {
                Box(modifier = Modifier.fillMaxSize().clipToBounds().testTag(JournalDayTags.Slot)) {
                    AnimatedContent(
                        targetState = date,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            val later = targetState.isAfter(initialState)
                            (
                                slideInHorizontally(TesseraMotion.smoothSpring()) { width -> if (later) width else -width } togetherWith
                                    slideOutHorizontally(TesseraMotion.smoothSpring()) { width -> if (later) -width else width }
                                ).using(SizeTransform(clip = false))
                        },
                        label = "journalDaySlot",
                    ) { day ->
                        CompositionLocalProvider(LocalJournalDayLive provides (transition.targetState == EnterExitState.Visible)) {
                            timeline(day, state)
                        }
                    }
                    if (slotBlocked) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag(JournalDayTags.SlotBlocker)
                                .pointerInput(state) {
                                    detectTapGestures(onTap = { scope.launch { state.collapseMonth() } })
                                },
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun DayBodyLayout(
    state: JournalDayBodyState,
    landscape: Boolean,
    monthComposed: Boolean,
    estimatedMonthPx: Int,
    strip: @Composable () -> Unit,
    month: @Composable () -> Unit,
    handle: @Composable () -> Unit,
    slot: @Composable () -> Unit,
) {
    val stripPresent by remember(state) { derivedStateOf { state.stripReveal > 0f } }
    Layout(
        content = {
            if (stripPresent) Layout(
                content = {
                    Box(Modifier.layoutId(StripId)) { strip() }
                    Box(Modifier.layoutId(MonthId)) { month() }
                    Box(Modifier.layoutId(HandleId)) { handle() }
                },
                modifier = Modifier
                    .testTag(JournalDayTags.Block)
                    .anchoredDraggable(state.anchored, Orientation.Vertical)
                    .clipToBounds()
                    .graphicsLayer { alpha = state.stripReveal },
            ) { measurables, constraints ->
                val loose = Constraints(maxWidth = constraints.maxWidth)
                val stripPlaceable = measurables.first { it.layoutId == StripId }.measure(loose)
                val monthPlaceable = measurables.first { it.layoutId == MonthId }.measure(loose)
                val handlePlaceable = measurables.first { it.layoutId == HandleId }.measure(loose)
                val expandedArea = if (landscape && constraints.hasBoundedHeight) {
                    constraints.maxHeight - handlePlaceable.height
                } else if (monthComposed) {
                    monthPlaceable.height
                } else {
                    estimatedMonthPx
                }
                val distance = (expandedArea - stripPlaceable.height).coerceAtLeast(0)
                state.report(distance.toFloat(), (stripPlaceable.height + handlePlaceable.height).toFloat())
                val fraction = state.fractionFor(distance.toFloat())
                val area = stripPlaceable.height + (distance * fraction).roundToInt()
                val height = ((area + handlePlaceable.height) * state.stripReveal).roundToInt()
                layout(constraints.maxWidth, height) {
                    if (fraction < 1f) stripPlaceable.placeWithLayer(0, 0) { alpha = 1f - fraction }
                    if (fraction > 0f) monthPlaceable.placeWithLayer(0, 0) { alpha = fraction }
                    handlePlaceable.place(0, area)
                }
            }
            Box(Modifier.layoutId(SlotId)) { slot() }
        },
        modifier = Modifier.fillMaxSize().clipToBounds(),
    ) { measurables, constraints ->
        val block = measurables.firstOrNull { it.layoutId != SlotId }
            ?.measure(Constraints(maxWidth = constraints.maxWidth, maxHeight = constraints.maxHeight))
        val collapsed = (state.collapsedHeightPx * state.stripReveal).roundToInt()
        val slotHeight = (constraints.maxHeight - collapsed).coerceAtLeast(0)
        val slotPlaceable = measurables.first { it.layoutId == SlotId }
            .measure(Constraints.fixed(constraints.maxWidth, slotHeight))
        layout(constraints.maxWidth, constraints.maxHeight) {
            block?.place(0, 0)
            slotPlaceable.place(0, block?.height ?: 0)
        }
    }
}

private const val SlotId = "journal_slot"

@Composable
private fun JournalMonthDayCell(
    date: LocalDate,
    today: LocalDate,
    selected: Boolean,
    hasEntries: Boolean,
    dotBesideNumber: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val future = date.isAfter(today)
    val pill by animateColorAsState(if (selected) colors.primary else Color.Transparent, TesseraMotion.snappySpring(), label = "monthPill")
    val numberColor by animateColorAsState(
        when {
            selected -> colors.onPrimary
            future -> colors.onSurface.copy(alpha = FutureAlpha)
            date == today -> colors.primary
            else -> colors.onSurface
        },
        TesseraMotion.snappySpring(),
        label = "monthNumber",
    )
    val dotAlpha by animateFloatAsState(if (hasEntries) 1f else 0f, TesseraMotion.smoothSpring(), label = "monthDot")
    val number = @Composable {
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = CellNumberMinWidth, minHeight = CellNumberMinHeight)
                .background(pill, TesseraShape.pill),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = numberColor,
                maxLines = 1,
            )
        }
    }
    val dot = @Composable {
        Box(
            modifier = Modifier
                .size(CellDotSize)
                .graphicsLayer { alpha = dotAlpha }
                .background(colors.primary, CircleShape)
                .testTag(JournalDayTags.monthDot(date)),
        )
    }
    if (dotBesideNumber) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            number()
            Box(modifier = Modifier.offset(x = (CellNumberMinWidth + CellDotSize) / 2 + CellDotGap)) { dot() }
        }
    } else {
        Box(modifier = Modifier.fillMaxSize().padding(top = TesseraSpacing.xs), contentAlignment = Alignment.TopCenter) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                number()
                Spacer(Modifier.size(CellDotGap))
                dot()
            }
        }
    }
}

@Composable
internal fun JournalTimelineSlotPlaceholder(date: LocalDate) {
    Box(modifier = Modifier.fillMaxSize().testTag(JournalDayTags.slot(date)))
}
