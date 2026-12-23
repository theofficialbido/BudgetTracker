package app.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class MonthReportTest {
    private val oct = YearMonth.of(2026, 10)
    private var n = 0
    private fun e(date: String, cat: String, amount: Double, desc: String = "") =
        Entry("k${n++}", LocalDate.parse(date), cat, desc, amount, createdAt = n.toLong())

    private val plans = mapOf("Groceries" to 1000.0, "Dining out" to 500.0)
    private fun report(entries: List<Entry>, month: YearMonth = oct) = MonthReport.of(month, entries, emptyList(), plans, MonthBounds.CALENDAR)

    private val entries = listOf(
        e("2026-10-02", "Groceries", 1200.0, "Big shop"),
        e("2026-10-05", "Dining out", 300.0),
        e("2026-10-06", "Transport", 100.0),
        e("2026-10-07", "Bills", 50.0),
        e("2026-10-01", Calc.INCOME, 5000.0),
        e("2026-10-09", Calc.TRANSFER, 900.0),
        e("2026-09-10", "Groceries", 800.0),
    )

    @Test fun agreesWithSummarize() {
        val r = report(entries)
        val s = Calc.summarize(entries, emptyList(), oct, plans)
        assertEquals(s.total.actual, r.spent, 0.001)
        assertEquals(s.total.planned, r.planned, 0.001)
        assertEquals(s.total.status, r.status)
        assertEquals(1650.0, r.spent, 0.001)
    }

    @Test fun savedIsIncomeMinusSpentAndCanBeNegative() {
        assertEquals(3350.0, report(entries).saved, 0.001)
        assertEquals(-800.0, report(listOf(e("2026-09-10", "Groceries", 800.0)), YearMonth.of(2026, 9)).saved, 0.001)
    }

    @Test fun topThreeWithShares() {
        val top = report(entries).topCategories
        assertEquals(listOf("Groceries", "Dining out", "Transport"), top.map { it.name })
        assertEquals(1200.0 / 1650.0, top[0].share, 0.001)
    }

    @Test fun overPlanListsOnlyCategoriesOverTheirPlan() {
        val over = report(entries).overPlan
        assertEquals(listOf("Groceries"), over.map { it.name })
        assertEquals(200.0, over[0].actual - over[0].planned, 0.001)
    }

    @Test fun aCategoryExactlyAtItsPlanIsListedAsOnHome() {
        val exact = listOf(e("2026-10-02", "Groceries", plans.getValue("Groceries")))
        assertEquals("OVER", Calc.summarize(exact, emptyList(), oct, plans).categories.first { it.name == "Groceries" }.status)
        assertEquals(listOf("Groceries"), report(exact).overPlan.map { it.name })
    }

    @Test fun biggestIgnoresTransfersAndIncome() {
        assertEquals(1200.0, report(entries).biggest!!.amount, 0.001)
    }

    @Test fun changeAgainstPreviousMonth() {
        val r = report(entries)
        assertEquals(800.0, r.previousSpent, 0.001)
        assertEquals(850.0, r.change, 0.001)
        assertEquals(850.0 / 800.0, r.changePercent!!, 0.001)
    }

    @Test fun noPreviousMonthMeansNoPercent() {
        val r = report(listOf(e("2026-10-02", "Groceries", 10.0)))
        assertNull(r.changePercent)
    }

    @Test fun emptyMonth() {
        val r = report(emptyList())
        assertEquals(0.0, r.spent, 0.001)
        assertNull(r.biggest)
        assertTrue(r.topCategories.isEmpty())
        assertTrue(!r.hasData)
    }
}
