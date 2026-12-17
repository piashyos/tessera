package app.tessera.ui.journal

import org.junit.Assert.assertEquals
import org.junit.Test

class JournalStripRulesTest {
    private val today = dec(14)

    @Test fun pagingBackKeepsTheWeekday() {
        assertEquals(dec(2), dayAfterWeekPaged(dec(9), dec(1).minusDays(1), today))
    }

    @Test fun pagingBackFromSaturdayLandsOnSaturday() {
        assertEquals(dec(5), dayAfterWeekPaged(dec(12), dec(7).minusDays(7), today))
    }

    @Test fun pagingForwardKeepsTheWeekdayWhileItIsNotInTheFuture() {
        assertEquals(dec(9), dayAfterWeekPaged(dec(2), dec(7), today))
    }

    @Test fun pagingForwardToTheCurrentWeekPicksTodayWhenTheWeekdayIsInTheFuture() {
        assertEquals(today, dayAfterWeekPaged(dec(11), dec(14), today))
    }

    @Test fun pagingForwardToTheCurrentWeekKeepsTodaysWeekday() {
        assertEquals(today, dayAfterWeekPaged(dec(7), dec(14), today))
    }

    @Test fun theRuleIsComputedFromTheCurrentSelectionEachTime() {
        val first = dayAfterWeekPaged(dec(11), dec(7), today)
        val second = dayAfterWeekPaged(first, dec(14), today)
        assertEquals(dec(11), first)
        assertEquals(today, second)
    }

    @Test fun crossingAMonthBoundaryKeepsTheWeekday() {
        assertEquals(dec(1), dayAfterWeekPaged(dec(8), dec(1).minusDays(1), today))
    }
}
