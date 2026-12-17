package app.tessera.ui.journal

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class JournalFeedTest {
    private val today = LocalDate.of(2026, 12, 14)

    private fun feed(vararg entries: app.tessera.domain.model.JournalEntry) =
        buildJournalFeed(groupJournalDays(entries.toList()), today)

    @Test
    fun todayIsAlwaysFirstEvenWithoutEntries() {
        val days = feed()
        assertEquals(listOf(today), days.map { it.date })
        assertEquals(0, days.single().count)
    }

    @Test
    fun onlyDaysWithEntriesFollowNewestFirst() {
        val days = feed(
            journalEntry(LocalDate.of(2026, 12, 3), 600),
            journalEntry(LocalDate.of(2026, 12, 12), 600),
        )
        assertEquals(listOf(14, 12, 3), days.map { it.date.dayOfMonth })
    }

    @Test
    fun todayWithEntriesIsNotDuplicated() {
        val days = feed(journalEntry(today, 600), journalEntry(LocalDate.of(2026, 12, 12), 600))
        assertEquals(listOf(14, 12), days.map { it.date.dayOfMonth })
    }

    @Test
    fun previewShowsThreeLinesAndRemainder() {
        val day = feed(*Array(7) { journalEntry(today, 540 + it * 5, "e$it") }).first()
        assertEquals(7, day.count)
        assertEquals(listOf("e0", "e1", "e2"), day.lines.map { it.text })
        assertEquals(4, day.moreCount)
    }

    @Test
    fun threeEntriesHaveNoRemainder() {
        val day = feed(*Array(3) { journalEntry(today, 540 + it * 5) }).first()
        assertEquals(0, day.moreCount)
    }

    @Test
    fun lineBreaksBecomeSpaces() {
        assertEquals("a b c", journalPreviewText("a\nb \r\n c\n"))
        val day = feed(journalEntry(today, 600, "first\nsecond")).first()
        assertEquals("first second", day.lines.single().text)
    }

    @Test
    fun linesFollowStepOrder() {
        val day = feed(
            journalEntry(today, 900, "late"),
            journalEntry(today, 600, "early"),
            journalEntry(today, 600, "same-later", placedAt = 9_999),
        ).first()
        assertEquals(listOf("early", "same-later", "late"), day.lines.map { it.text })
    }

    @Test
    fun emptyNewEntriesAreHidden() {
        val days = feed(journalEntry(LocalDate.of(2026, 12, 12), 600, "", isNew = true))
        assertFalse(days.any { it.date.dayOfMonth == 12 })
    }
}
