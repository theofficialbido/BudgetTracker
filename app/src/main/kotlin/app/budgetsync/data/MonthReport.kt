package app.budgetsync.data

import java.time.YearMonth

/** A category's spending in one month and its share of the month's total (0 to 1). */
data class MonthTopCategory(val name: String, val amount: Double, val share: Double)

/** A category that used up or went over its plan (OVER on Home). */
data class MonthOverPlan(val name: String, val planned: Double, val actual: Double)

/**
 * One month told in numbers: spent against planned, income, what was saved (income minus spent, negative when you spent more
 * than came in), the top three categories, categories at or over plan, the biggest single expense, and the change on the month before.
 * Built on [Calc.summarize] so it always agrees with Home.
 */
data class MonthReport(
    val month: YearMonth,
    val spent: Double,
    val planned: Double,
    val status: String,
    val income: Double,
    val saved: Double,
    val topCategories: List<MonthTopCategory>,
    val overPlan: List<MonthOverPlan>,
    val biggest: Entry?,
    val previousSpent: Double,
    /** Spent now minus spent the month before. */
    val change: Double,
    /** [change] as a share of the month before, or null when nothing was spent then. */
    val changePercent: Double?,
) {
    val hasData: Boolean get() = spent > 0 || income > 0

    companion object {
        fun of(
            month: YearMonth, entries: List<Entry>, custom: List<CustomCategory>, plans: Map<String, Double>, bounds: MonthBounds,
        ): MonthReport {
            val sum = Calc.summarize(entries, custom, month, plans, bounds)
            val prev = Calc.summarize(entries, custom, month.minusMonths(1), plans, bounds)
            val spent = sum.total.actual
            val top = sum.categories.filter { it.actual > 0 }.sortedByDescending { it.actual }.take(3)
                .map { MonthTopCategory(it.name, it.actual, if (spent > 0) it.actual / spent else 0.0) }
            val over = sum.categories.filter { it.planned > 0 && it.status == "OVER" }
                .sortedByDescending { it.actual - it.planned }.map { MonthOverPlan(it.name, it.planned, it.actual) }
            val biggest = entries.filter { it.isSpending && it.date != null && bounds.monthOf(it.date) == month }
                .maxByOrNull { it.amount }
            val change = spent - prev.total.actual
            return MonthReport(
                month, spent, sum.total.planned, sum.total.status, sum.incomeReceived, sum.incomeReceived - spent,
                top, over, biggest, prev.total.actual, change,
                if (prev.total.actual > 0) change / prev.total.actual else null,
            )
        }
    }
}
