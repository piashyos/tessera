package app.tessera.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.TesseraShape
import app.tessera.core.ui.theme.TesseraSpacing
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.drop

object WeekStripTags {
    const val Pill = "week_strip_pill"

    fun dot(date: LocalDate): String = "week_strip_dot_$date"
}

@Stable
class WeekStripState internal constructor(
    internal val pagerState: PagerState,
    private val oldestWeek: LocalDate,
    private val todayState: State<LocalDate>,
) {
    val today: LocalDate get() = todayState.value
    val pageCount: Int get() = weekPageCount(oldestWeek, today)
    val visibleWeekStart: LocalDate get() = oldestWeek.plusWeeks(pagerState.currentPage.toLong())
    val settledWeekStart: LocalDate get() = oldestWeek.plusWeeks(pagerState.settledPage.toLong())

    internal fun weekStartOfPage(page: Int): LocalDate = oldestWeek.plusWeeks(page.toLong())

    internal var programmaticPage: Int? = null

    suspend fun scrollToWeekOf(date: LocalDate) {
        val target = weekPageOf(oldestWeek, today, date)
        if (target != pagerState.currentPage) programmaticPage = target
        pagerState.scrollToPage(target)
    }
}

@Composable
fun rememberWeekStripState(today: LocalDate, initialDate: LocalDate = today): WeekStripState {
    val todayState = remember { mutableStateOf(today) }
    SideEffect { todayState.value = today }
    val oldest = rememberSaveable { oldestWeekStart(today) }
    val pagerState = rememberPagerState(initialPage = weekPageOf(oldest, today, initialDate)) {
        weekPageCount(oldest, todayState.value)
    }
    return remember(pagerState) { WeekStripState(pagerState, oldest, todayState) }
}

private val PillWidth = 40.dp
private val PillMinHeight = 32.dp
private val DotSize = 4.dp
private const val FutureAlpha = 0.38f

@Composable
fun WeekStrip(
    state: WeekStripState,
    selectedDate: LocalDate,
    hasEntries: (LocalDate) -> Boolean,
    dayDescription: (LocalDate) -> String,
    onDayClick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    onWeekChanged: (LocalDate) -> Unit = {},
) {
    val currentOnWeekChanged by rememberUpdatedState(onWeekChanged)
    LaunchedEffect(state) {
        snapshotFlow { state.pagerState.settledPage }.drop(1).collect { page ->
            val programmatic = state.programmaticPage
            state.programmaticPage = null
            if (programmatic != page) currentOnWeekChanged(state.weekStartOfPage(page))
        }
    }
    HorizontalPager(state = state.pagerState, modifier = modifier.fillMaxWidth().skipMeasureWithoutWidth()) { page ->
        WeekPage(
            weekStart = state.weekStartOfPage(page),
            today = state.today,
            selectedDate = selectedDate,
            hasEntries = hasEntries,
            dayDescription = dayDescription,
            onDayClick = onDayClick,
        )
    }
}

@Composable
private fun WeekPage(
    weekStart: LocalDate,
    today: LocalDate,
    selectedDate: LocalDate,
    hasEntries: (LocalDate) -> Boolean,
    dayDescription: (LocalDate) -> String,
    onDayClick: (LocalDate) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val density = LocalDensity.current
    val typography = MaterialTheme.typography
    val nameHeight = typography.labelSmall.lineHeightDp(density)
    val numberHeight = maxOf(PillMinHeight, typography.titleMedium.lineHeightDp(density))
    val selectedInWeek = selectedDate >= weekStart && selectedDate < weekStart.plusDays(7)
    val pillColumn by animateFloatAsState(
        targetValue = (selectedDate.dayOfWeek.value - 1).toFloat(),
        animationSpec = TesseraMotion.snappySpring(),
        label = "pillColumn",
    )
    val pillAlpha by animateFloatAsState(
        targetValue = if (selectedInWeek) 1f else 0f,
        animationSpec = TesseraMotion.smoothSpring(),
        label = "pillAlpha",
    )
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(start = TesseraSpacing.sm, end = TesseraSpacing.sm, top = TesseraSpacing.xs)) {
        val columnWidthPx = constraints.maxWidth / 7f
        val pillWidthPx = with(density) { PillWidth.toPx() }
        val pillTopPx = with(density) { (nameHeight + TesseraSpacing.xs).roundToPx() }
        Box(
            modifier = Modifier
                .offset { IntOffset((pillColumn * columnWidthPx + (columnWidthPx - pillWidthPx) / 2f).roundToInt(), pillTopPx) }
                .size(PillWidth, numberHeight)
                .graphicsLayer { alpha = pillAlpha }
                .background(MaterialTheme.colorScheme.primary, TesseraShape.pill)
                .testTag(WeekStripTags.Pill),
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            repeat(7) { index ->
                val date = weekStart.plusDays(index.toLong())
                DayColumn(
                    date = date,
                    label = formatWeekdayShort(date.dayOfWeek, locale),
                    today = today,
                    selected = date == selectedDate,
                    hasEntries = hasEntries(date),
                    description = dayDescription(date),
                    nameHeight = nameHeight,
                    numberHeight = numberHeight,
                    onClick = { onDayClick(date) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DayColumn(
    date: LocalDate,
    label: String,
    today: LocalDate,
    selected: Boolean,
    hasEntries: Boolean,
    description: String,
    nameHeight: Dp,
    numberHeight: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val future = date.isAfter(today)
    val numberTarget = when {
        selected -> colors.onPrimary
        future -> colors.onSurface.copy(alpha = FutureAlpha)
        date == today -> colors.primary
        else -> colors.onSurface
    }
    val numberColor by animateColorAsState(numberTarget, TesseraMotion.snappySpring(), label = "numberColor")
    val nameColor = if (future) colors.onSurfaceVariant.copy(alpha = FutureAlpha) else colors.onSurfaceVariant
    val dotAlpha by animateFloatAsState(
        targetValue = if (hasEntries) 1f else 0f,
        animationSpec = TesseraMotion.smoothSpring(),
        label = "dotAlpha",
    )
    Box(
        modifier = modifier
            .selectable(selected = selected, enabled = !future, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(modifier = Modifier.height(nameHeight), contentAlignment = Alignment.Center) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = nameColor,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }
            Spacer(Modifier.height(TesseraSpacing.xs))
            Box(modifier = Modifier.height(numberHeight), contentAlignment = Alignment.Center) {
                Text(
                    text = date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    color = numberColor,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }
            Spacer(Modifier.height(TesseraSpacing.xs))
            Box(
                modifier = Modifier
                    .size(DotSize)
                    .graphicsLayer { alpha = dotAlpha }
                    .background(colors.primary, CircleShape)
                    .testTag(WeekStripTags.dot(date)),
            )
            Spacer(Modifier.height(TesseraSpacing.xs))
        }
    }
}

private fun TextStyle.lineHeightDp(density: Density): Dp = with(density) {
    if (lineHeight.isSpecified) lineHeight.toDp() else (fontSize * 1.4f).toDp()
}
