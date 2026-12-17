package app.tessera.core.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.tessera.icons.TesseraIcons
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.TesseraSpacing
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

@Stable
class MonthGridState internal constructor(
    internal val pagerState: PagerState,
    private val oldest: YearMonth,
    private val todayState: State<LocalDate>,
) {
    val today: LocalDate get() = todayState.value
    val pageCount: Int get() = monthPageCount(oldest, today)
    val visibleMonth: YearMonth get() = oldest.plusMonths(pagerState.currentPage.toLong())
    val settledMonth: YearMonth get() = oldest.plusMonths(pagerState.settledPage.toLong())
    val canGoForward: Boolean get() = pagerState.currentPage < pageCount - 1
    val canGoBack: Boolean get() = pagerState.currentPage > 0

    internal fun monthOfPage(page: Int): YearMonth = oldest.plusMonths(page.toLong())

    internal var programmaticPage: Int? = null

    suspend fun scrollToMonth(month: YearMonth) {
        val target = monthPageOf(oldest, today, month)
        if (target != pagerState.currentPage) programmaticPage = target
        pagerState.scrollToPage(target)
    }
}

@Composable
fun rememberMonthGridState(today: LocalDate, initialMonth: YearMonth = YearMonth.from(today)): MonthGridState {
    val todayState = remember { mutableStateOf(today) }
    SideEffect { todayState.value = today }
    val oldest = rememberSaveable { oldestMonth(today) }
    val pagerState = rememberPagerState(initialPage = monthPageOf(oldest, today, initialMonth)) {
        monthPageCount(oldest, todayState.value)
    }
    return remember(pagerState) { MonthGridState(pagerState, oldest, todayState) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MonthGrid(
    state: MonthGridState,
    dayDescription: (LocalDate) -> String,
    onDayClick: (LocalDate) -> Unit,
    previousMonthDescription: String,
    nextMonthDescription: String,
    modifier: Modifier = Modifier,
    selectedDate: LocalDate? = null,
    onMonthChanged: (YearMonth) -> Unit = {},
    showDividers: Boolean = true,
    compact: Boolean = false,
    weekRowHeight: Dp = Dp.Unspecified,
    gridHorizontalPadding: Dp = 0.dp,
    dayContent: @Composable (LocalDate) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val scope = rememberCoroutineScope()
    val currentOnMonthChanged by rememberUpdatedState(onMonthChanged)
    LaunchedEffect(state) {
        snapshotFlow { state.pagerState.settledPage }.drop(1).collect { page ->
            val programmatic = state.programmaticPage
            state.programmaticPage = null
            if (programmatic != page) currentOnMonthChanged(state.monthOfPage(page))
        }
    }
    val fixedRows = weekRowHeight != Dp.Unspecified
    Column(modifier = modifier) {
        MonthHeader(
            title = formatMonthTitle(state.visibleMonth, locale),
            compact = compact,
            canGoBack = state.canGoBack,
            canGoForward = state.canGoForward,
            previousDescription = previousMonthDescription,
            nextDescription = nextMonthDescription,
            onPrevious = { scope.launch { state.pagerState.animateScrollToPage(state.pagerState.currentPage - 1) } },
            onNext = { scope.launch { state.pagerState.animateScrollToPage(state.pagerState.currentPage + 1) } },
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = gridHorizontalPadding)
                .heightIn(min = if (compact || fixedRows) 20.dp else 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DayOfWeek.entries.forEach { day ->
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        text = formatWeekdayShort(day, locale),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                    )
                }
            }
        }
        HorizontalPager(
            state = state.pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fixedRows) Modifier.animateContentSize(TesseraMotion.smoothSpring()) else Modifier.weight(1f))
                .skipMeasureWithoutWidth(),
        ) { page ->
            MonthPage(
                month = state.monthOfPage(page),
                today = state.today,
                selectedDate = selectedDate,
                showDividers = showDividers,
                weekRowHeight = weekRowHeight,
                horizontalPadding = gridHorizontalPadding,
                dayDescription = dayDescription,
                onDayClick = onDayClick,
                dayContent = dayContent,
            )
        }
    }
}

@Composable
private fun MonthHeader(
    title: String,
    compact: Boolean,
    canGoBack: Boolean,
    canGoForward: Boolean,
    previousDescription: String,
    nextDescription: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val buttonSize = if (compact) 40.dp else 48.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(buttonSize)
            .padding(start = TesseraSpacing.lg, end = TesseraSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            AnimatedContent(
                targetState = title,
                transitionSpec = { fadeIn(TesseraMotion.smoothSpring()) togetherWith fadeOut(TesseraMotion.smoothSpring()) },
                label = "monthTitle",
            ) { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onPrevious, enabled = canGoBack, modifier = Modifier.size(buttonSize)) {
            Icon(TesseraIcons.ChevronLeft, contentDescription = previousDescription)
        }
        IconButton(onClick = onNext, enabled = canGoForward, modifier = Modifier.size(buttonSize)) {
            Icon(TesseraIcons.ChevronRight, contentDescription = nextDescription)
        }
    }
}

@Composable
private fun MonthPage(
    month: YearMonth,
    today: LocalDate,
    selectedDate: LocalDate?,
    showDividers: Boolean,
    weekRowHeight: Dp,
    horizontalPadding: Dp,
    dayDescription: (LocalDate) -> String,
    onDayClick: (LocalDate) -> Unit,
    dayContent: @Composable (LocalDate) -> Unit,
) {
    val weeks = weeksInMonth(month)
    val leadingBlanks = month.atDay(1).dayOfWeek.value - 1
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val fixedRows = weekRowHeight != Dp.Unspecified
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (fixedRows) Modifier else Modifier.fillMaxHeight())
            .padding(horizontal = horizontalPadding)
            .then(
                if (showDividers) {
                    Modifier.drawBehind {
                        val stroke = 1.dp.toPx()
                        val rowHeight = size.height / weeks
                        val columnWidth = size.width / 7
                        for (row in 0 until weeks) {
                            val y = row * rowHeight + stroke / 2
                            drawLine(lineColor, Offset(0f, y), Offset(size.width, y), stroke)
                        }
                        for (column in 1 until 7) {
                            val x = column * columnWidth
                            drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), stroke)
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        repeat(weeks) { week ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (fixedRows) Modifier.height(weekRowHeight) else Modifier.weight(1f)),
            ) {
                repeat(7) { column ->
                    val dayOfMonth = week * 7 + column - leadingBlanks + 1
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        if (dayOfMonth in 1..month.lengthOfMonth()) {
                            val date = month.atDay(dayOfMonth)
                            val future = date.isAfter(today)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .selectable(
                                        selected = date == selectedDate,
                                        enabled = !future,
                                        role = Role.Button,
                                        onClick = { onDayClick(date) },
                                    )
                                    .semantics { contentDescription = dayDescription(date) },
                            ) {
                                Box(modifier = Modifier.fillMaxSize().clearAndSetSemantics {}) { dayContent(date) }
                            }
                        }
                    }
                }
            }
        }
    }
}
