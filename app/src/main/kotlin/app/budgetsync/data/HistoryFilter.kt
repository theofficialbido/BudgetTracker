package app.budgetsync.data

import java.time.LocalDate
import java.time.YearMonth

/** Which kind of entries the History filter shows. */
enum class HistoryType(val label: String) { ALL("All"), SPENDING("Spending"), INCOME("Income"), TRANSFERS("Transfers") }

/** How far back the History filter looks. Months follow the app's own month boundaries. */
enum class HistoryPeriod(val label: String) {
    THIS_MONTH("This month"), LAST_MONTH("Last month"), LAST_3_MONTHS("Last 3 months"), THIS_YEAR("This year"), ALL_TIME("All time"),
}

/** What was spent and received by the entries a filter matched. Transfers count as neither. */
data class HistoryTotals(val count: Int, val spent: Double, val income: Double)

/**
 * The search text and chips on the History screen. [period] is null while no period is chosen, which means "all time"
 * and does not count as an active filter. [account] matches an entry that left from or arrived in that account.
 */
data class HistoryFilter(
    val query: String = "",
    val type: HistoryType = HistoryType.ALL,
    val account: String? = null,
    val category: String? = null,
    val period: HistoryPeriod? = null,
) {
    /** True when anything narrows the list, so the screen shows results instead of the monthly view. */
    val isActive: Boolean
        get() = query.isNotBlank() || type != HistoryType.ALL || account != null || category != null ||
            (period != null && period != HistoryPeriod.ALL_TIME)

    /** The entries that pass every part of the filter, newest day first (undated entries last). */
    fun apply(entries: List<Entry>, today: LocalDate, bounds: MonthBounds): List<Entry> = Companion.apply(entries, this, today, bounds)

    companion object {
        /** Applies [filter] to [entries]: newest day first, then newest created first. */
        fun apply(entries: List<Entry>, filter: HistoryFilter, today: LocalDate, bounds: MonthBounds): List<Entry> {
            val needle = filter.query.trim().lowercase()
            val range = rangeOf(filter.period, today, bounds)
            return entries.filter { e ->
                matchesType(e, filter.type) &&
                    (filter.account == null || e.account.equals(filter.account, true) || e.toAccount.equals(filter.account, true)) &&
                    (filter.category == null || e.category.equals(filter.category, true)) &&
                    (range == null || (e.date != null && e.date in range)) &&
                    (needle.isEmpty() || matchesText(e, needle))
            }.sortedWith(compareByDescending<Entry> { it.date ?: LocalDate.MIN }.thenByDescending { it.createdAt })
        }

        /** Counts, spending and income of [entries]. Uses the entry's own rules so transfers never count. */
        fun totals(entries: List<Entry>): HistoryTotals = HistoryTotals(
            entries.size,
            entries.filter { it.isSpending }.sumOf { it.amount },
            entries.filter { it.isIncome }.sumOf { it.amount },
        )

        private fun matchesType(e: Entry, type: HistoryType) = when (type) {
            HistoryType.ALL -> true
            HistoryType.SPENDING -> e.isSpending
            HistoryType.INCOME -> e.isIncome
            HistoryType.TRANSFERS -> e.isTransfer
        }

        private fun matchesText(e: Entry, needle: String): Boolean {
            val cleaned = runCatching { MerchantName.clean(e.description) }.getOrDefault("")
            return listOf(e.description, cleaned, e.place, e.category).any { it.lowercase().contains(needle) }
        }

        /** The days a period covers, or null for no limit. */
        fun rangeOf(period: HistoryPeriod?, today: LocalDate, bounds: MonthBounds): ClosedRange<LocalDate>? {
            val now: YearMonth = bounds.monthOf(today)
            return when (period) {
                null, HistoryPeriod.ALL_TIME -> null
                HistoryPeriod.THIS_MONTH -> bounds.start(now)..bounds.end(now)
                HistoryPeriod.LAST_MONTH -> bounds.start(now.minusMonths(1))..bounds.end(now.minusMonths(1))
                HistoryPeriod.LAST_3_MONTHS -> bounds.start(now.minusMonths(2))..bounds.end(now)
                HistoryPeriod.THIS_YEAR -> bounds.start(YearMonth.of(now.year, 1))..bounds.end(YearMonth.of(now.year, 12))
            }
        }
    }
}
