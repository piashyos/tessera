package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.journal.components.JournalDayCard
import java.time.LocalDate
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w375dp-h812dp-port-xxhdpi")
class JournalCardTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 12, 14)

    private fun day(date: LocalDate, count: Int) = JournalFeedDay(
        date = date,
        count = count,
        lines = List(minOf(count, 3)) { JournalLine(app.tessera.domain.model.JournalEntryId("$it"), 540 + it * 5, "Запись $it") },
        moreCount = (count - 3).coerceAtLeast(0),
    )

    private fun show(fontScale: Float = 1f, vararg days: JournalFeedDay) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TesseraTheme(darkTheme = false, dynamicColor = false) {
                    Column {
                        days.forEach { JournalDayCard(it, today, onClick = {}) }
                    }
                }
            }
        }
    }

    @Test fun russianPluralFormsOfTheEntryCount() {
        show(1f, day(today, 1), day(dec(13), 2), day(dec(12), 5), day(dec(11), 21), day(dec(10), 11))
        listOf("1 запись", "2 записи", "5 записей", "21 запись", "11 записей").forEach {
            rule.onNodeWithText(it, useUnmergedTree = true).assertExists()
        }
    }

    @Test fun moreEntriesCounterAndEmptyHint() {
        show(1f, day(dec(13), 7), day(today, 0))
        rule.onNodeWithText("ещё 4", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Пока ни строчки. Откройте, чтобы записать", useUnmergedTree = true).assertExists()
    }

    @Test fun scaledFontKeepsDayAndCountApart() {
        show(1.3f, day(LocalDate.of(2025, 12, 11), 21))
        val title = rule.onNodeWithText("четверг, 11 декабря 2025", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val count = rule.onNodeWithText("21 запись", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("title $title and count $count must not overlap", title.right <= count.left + 1f || title.bottom <= count.top || count.bottom <= title.top)
    }
}
