package com.bido.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class MonthBoundsTest {
    private val sep = YearMonth.of(2026, 9)
    private val oct = YearMonth.of(2026, 10)
    private val nov = YearMonth.of(2026, 11)

    @Test fun calendarByDefault() {
        val b = MonthBounds.CALENDAR
        assertEquals(oct, b.monthOf(LocalDate.of(2026, 10, 1)))
        assertEquals(oct, b.monthOf(LocalDate.of(2026, 10, 31)))
        assertEquals(31, b.length(oct))
    }

    @Test fun startingOctoberOnThe25thOfSeptember() {
        val b = MonthBounds.CALENDAR.withStart(oct, LocalDate.of(2026, 9, 25))!!
        assertEquals(sep, b.monthOf(LocalDate.of(2026, 9, 24)))
        assertEquals(oct, b.monthOf(LocalDate.of(2026, 9, 25)))
        assertEquals(oct, b.monthOf(LocalDate.of(2026, 10, 31)))
        assertEquals(LocalDate.of(2026, 9, 24), b.end(sep))
        assertEquals(37, b.length(oct))
    }

    @Test fun endingOctoberOnThe27thStartsNovemberOnThe28th() {
        val b = MonthBounds.CALENDAR.withStart(nov, LocalDate.of(2026, 10, 28))!!
        assertEquals(oct, b.monthOf(LocalDate.of(2026, 10, 27)))
        assertEquals(nov, b.monthOf(LocalDate.of(2026, 10, 28)))
        assertEquals(LocalDate.of(2026, 10, 27), b.end(oct))
        assertEquals(27, b.length(oct))
    }

    @Test fun startsMustStayInOrder() {
        val b = MonthBounds.CALENDAR.withStart(oct, LocalDate.of(2026, 9, 25))!!
        assertNull(b.withStart(nov, LocalDate.of(2026, 9, 20)))      // before October starts
        assertNull(b.withStart(oct, LocalDate.of(2026, 8, 20)))      // more than a month early
    }

    @Test fun roundTripsThroughText() {
        val b = MonthBounds.CALENDAR.withStart(oct, LocalDate.of(2026, 9, 25))!!.withStart(nov, LocalDate.of(2026, 10, 28))!!
        assertEquals(b.starts, MonthBounds.decode(b.encode()).starts)
        assertEquals(emptyMap<YearMonth, LocalDate>(), MonthBounds.decode("junk;;=").starts)
    }

    @Test fun statisticsFollowTheMonthName() {
        val b = MonthBounds.CALENDAR.withStart(oct, LocalDate.of(2026, 9, 25))!!
        val entries = listOf(
            Entry("a", LocalDate.of(2026, 9, 24), "Breakfast", "", 10.0, false),
            Entry("b", LocalDate.of(2026, 9, 26), "Breakfast", "", 20.0, false),
        )
        assertEquals(10.0, Calc.summarize(null, entries, emptyList(), sep, bounds = b).total.actual, 0.0)
        assertEquals(20.0, Calc.summarize(null, entries, emptyList(), oct, bounds = b).total.actual, 0.0)
    }
}
