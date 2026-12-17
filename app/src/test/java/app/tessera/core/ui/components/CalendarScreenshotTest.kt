package app.tessera.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.theme.TesseraShape
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.core.ui.theme.TesseraTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w375dp-h812dp-port-xxhdpi")
class CalendarScreenshotTest {
    @get:Rule val composeRule = createComposeRule()

    private val today = LocalDate.of(2026, 12, 14)
    private val entryDays = setOf(1, 8, 11, 13, 14).map { LocalDate.of(2026, 12, it) }.toSet()

    private fun capture(name: String, dark: Boolean, fontScale: Float = 1f, fill: Boolean = true, content: @Composable () -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TesseraTheme(darkTheme = dark, dynamicColor = false) {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = if (fill) Modifier.fillMaxSize() else Modifier) {
                        content()
                    }
                }
            }
        }
        composeRule.onRoot().captureRoboImage("ui/calendar/$name.png")
    }

    @Composable
    private fun FeedCell(date: LocalDate) {
        val colors = MaterialTheme.colorScheme
        val future = date.isAfter(today)
        Column(Modifier.fillMaxSize().padding(top = TesseraSpacing.sm), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(width = 24.dp, height = 24.dp)
                    .background(if (date == today) colors.primary else Color.Transparent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = when {
                        date == today -> colors.onPrimary
                        future -> colors.onSurface.copy(alpha = 0.38f)
                        else -> colors.onSurface
                    },
                )
            }
            if (date in entryDays) {
                Text(
                    text = "Запись",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSecondaryContainer,
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TesseraSpacing.xs, vertical = 2.dp)
                        .background(colors.secondaryContainer, MaterialTheme.shapes.extraSmall),
                )
            }
        }
    }

    @Composable
    private fun StripMonthCell(date: LocalDate) {
        val colors = MaterialTheme.colorScheme
        val future = date.isAfter(today)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(
                modifier = Modifier
                    .size(width = 40.dp, height = 28.dp)
                    .background(if (date == today) colors.primary else Color.Transparent, TesseraShape.pill),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = when {
                        date == today -> colors.onPrimary
                        future -> colors.onSurface.copy(alpha = 0.38f)
                        else -> colors.onSurface
                    },
                )
            }
            Box(
                Modifier
                    .size(4.dp)
                    .background(if (date in entryDays) colors.primary else Color.Transparent, CircleShape),
            )
        }
    }

    @Composable
    private fun FeedMonth(initial: YearMonth) {
        val state = rememberMonthGridState(today, initial)
        MonthGrid(
            state = state,
            dayDescription = { "$it" },
            onDayClick = {},
            previousMonthDescription = "Назад",
            nextMonthDescription = "Вперёд",
            modifier = Modifier.fillMaxSize(),
        ) { FeedCell(it) }
    }

    @Composable
    private fun StripMonth() {
        val state = rememberMonthGridState(today)
        Column(Modifier.fillMaxSize()) {
            MonthGrid(
                state = state,
                dayDescription = { "$it" },
                onDayClick = {},
                previousMonthDescription = "Назад",
                nextMonthDescription = "Вперёд",
                selectedDate = today,
                showDividers = false,
                weekRowHeight = 44.dp,
                gridHorizontalPadding = TesseraSpacing.sm,
            ) { StripMonthCell(it) }
            StripHandle(description = "Скрыть месяц", onClick = {})
        }
    }

    @Composable
    private fun Strip() {
        val selected = LocalDate.of(2026, 12, 15)
        val stripToday = LocalDate.of(2026, 12, 17)
        val withEntries = setOf(14, 15, 17, 19).map { LocalDate.of(2026, 12, it) }.toSet()
        val state = rememberWeekStripState(stripToday, selected)
        Column(Modifier.padding(top = TesseraSpacing.md)) {
            WeekStrip(state, selected, { it in withEntries }, { "$it" }, {})
            StripHandle(description = "Показать месяц", onClick = {})
        }
    }

    @Test fun monthDecemberLight() = capture("month_dec_light", dark = false) { FeedMonth(YearMonth.of(2026, 12)) }

    @Test fun monthDecemberDark() = capture("month_dec_dark", dark = true) { FeedMonth(YearMonth.of(2026, 12)) }

    @Test fun monthDecemberScaled() = capture("month_dec_x13", dark = false, fontScale = 1.3f) { FeedMonth(YearMonth.of(2026, 12)) }

    @Test fun monthAugustLight() = capture("month_aug_light", dark = false) { FeedMonth(YearMonth.of(2026, 8)) }

    @Test fun monthAugustDark() = capture("month_aug_dark", dark = true) { FeedMonth(YearMonth.of(2026, 8)) }

    @Test fun monthAugustScaled() = capture("month_aug_x13", dark = false, fontScale = 1.3f) { FeedMonth(YearMonth.of(2026, 8)) }

    @Test fun stripMonthLight() = capture("strip_month_light", dark = false) { StripMonth() }

    @Test fun stripMonthDark() = capture("strip_month_dark", dark = true) { StripMonth() }

    @Test fun stripLight() = capture("strip_light", dark = false, fill = false) { Strip() }

    @Test fun stripDark() = capture("strip_dark", dark = true, fill = false) { Strip() }

    @Test fun stripScaled() = capture("strip_x13", dark = false, fontScale = 1.3f, fill = false) { Strip() }
}
