package app.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HistoryFilterTest {
    private val today = LocalDate.of(2026, 10, 15)
    private var n = 0
    private fun e(date: String, cat: String, amount: Double, desc: String = "", account: String? = null, to: String? = null, place: String = "") =
        Entry("k${n++}", LocalDate.parse(date), cat, desc, amount, createdAt = n.toLong(), account = account, toAccount = to, place = place)

    private val all = listOf(
        e("2026-10-14", "Groceries", 100.0, "CARREFOUR MAADI", account = "Main"),
        e("2026-10-01", Calc.INCOME, 5000.0, "Salary", account = "Main"),
        e("2026-10-10", Calc.TRANSFER, 300.0, "to cash", account = "Main", to = "Cash"),
        e("2026-09-20", "Dining out", 250.0, "Cafe", account = "Cash"),
        e("2026-01-05", "Bills", 700.0, "Internet"),
        e("2025-12-30", "Bills", 60.0, "Old"),
        e("2026-10-12", Calc.TRANSFER, 50.0, "lent", account = "Main", place = "Omar"),
    )

    private fun run(f: HistoryFilter) = HistoryFilter.apply(all, f, today, MonthBounds.CALENDAR)

    @Test fun emptyFilterIsInactiveAndKeepsEverythingNewestFirst() {
        assertFalse(HistoryFilter().isActive)
        val r = run(HistoryFilter())
        assertEquals(all.size, r.size)
        assertEquals(LocalDate.of(2026, 10, 14), r.first().date)
        assertEquals(LocalDate.of(2025, 12, 30), r.last().date)
    }

    @Test fun allTimePeriodIsNotActive() = assertFalse(HistoryFilter(period = HistoryPeriod.ALL_TIME).isActive)

    @Test fun searchMatchesDescriptionPlaceAndCategoryIgnoringCase() {
        assertEquals(1, run(HistoryFilter(query = "carrefour")).size)
        assertEquals(1, run(HistoryFilter(query = "OMAR")).size)
        assertEquals(2, run(HistoryFilter(query = "bills")).size)
        assertTrue(HistoryFilter(query = "x").isActive)
    }

    @Test fun typeFiltersUseEntryRules() {
        assertEquals(4, run(HistoryFilter(type = HistoryType.SPENDING)).size)
        assertEquals(1, run(HistoryFilter(type = HistoryType.INCOME)).size)
        assertEquals(2, run(HistoryFilter(type = HistoryType.TRANSFERS)).size)
    }

    @Test fun accountMatchesEitherSide() {
        assertEquals(4, run(HistoryFilter(account = "Main")).size)
        assertEquals(2, run(HistoryFilter(account = "cash")).size)
    }

    @Test fun categoryIsExactIgnoringCase() = assertEquals(2, run(HistoryFilter(category = "bills")).size)

    @Test fun periods() {
        assertEquals(4, run(HistoryFilter(period = HistoryPeriod.THIS_MONTH)).size)
        assertEquals(1, run(HistoryFilter(period = HistoryPeriod.LAST_MONTH)).size)
        assertEquals(5, run(HistoryFilter(period = HistoryPeriod.LAST_3_MONTHS)).size)
        assertEquals(6, run(HistoryFilter(period = HistoryPeriod.THIS_YEAR)).size)
    }

    @Test fun customMonthStartMovesThePeriod() {
        val b = MonthBounds(mapOf(java.time.YearMonth.of(2026, 10) to LocalDate.of(2026, 9, 25)))
        val r = HistoryFilter.apply(all, HistoryFilter(period = HistoryPeriod.THIS_MONTH), today, b)
        assertEquals(4, r.size) // Sep 20 is still last month
    }

    @Test fun totalsIgnoreTransfers() {
        val t = HistoryFilter.totals(all)
        assertEquals(7, t.count)
        assertEquals(1110.0, t.spent, 0.001)
        assertEquals(5000.0, t.income, 0.001)
    }

    @Test fun filtersCombine() {
        val r = run(HistoryFilter(type = HistoryType.SPENDING, account = "Main", period = HistoryPeriod.THIS_MONTH))
        assertEquals(1, r.size)
    }
}
