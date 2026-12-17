package app.tessera.domain.model

import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class JournalEntryTest {
    private fun entry(id: String, minute: Int, placedAt: Long) = JournalEntry(
        id = JournalEntryId(id),
        date = LocalDate.of(2026, 12, 14),
        minuteOfDay = minute,
        text = id,
        placedAt = placedAt,
        isNew = false,
        updatedAt = placedAt,
    )

    @Test
    fun `snap rounds down to five minutes`() {
        assertEquals(575, snapToJournalStep(577))
        assertEquals(575, snapToJournalStep(575))
        assertEquals(840, snapToJournalStep(844))
        assertEquals(0, snapToJournalStep(4))
    }

    @Test
    fun `snap clamps to the first and last step of the day`() {
        assertEquals(0, snapToJournalStep(-30))
        assertEquals(1435, snapToJournalStep(1439))
        assertEquals(1435, snapToJournalStep(1440))
        assertEquals(1435, snapToJournalStep(5000))
    }

    @Test
    fun `clamp keeps minutes within 00-00 and 23-55`() {
        assertEquals(0, clampJournalMinute(-1))
        assertEquals(1435, clampJournalMinute(1500))
        assertEquals(612, clampJournalMinute(612))
    }

    @Test
    fun `entries of one step are ordered by placedAt then id`() {
        val a = entry("a", 540, placedAt = 30)
        val b = entry("b", 540, placedAt = 10)
        val c = entry("c", 540, placedAt = 10)
        val early = entry("z", 535, placedAt = 99)
        val late = entry("y", 545, placedAt = 1)

        assertEquals(listOf("z", "b", "c", "a", "y"), listOf(late, a, c, early, b).inStepOrder().map { it.id.value })
    }
}
