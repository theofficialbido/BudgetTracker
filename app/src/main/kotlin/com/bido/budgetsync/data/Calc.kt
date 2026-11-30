package com.bido.budgetsync.data

import java.time.LocalDate
import java.time.YearMonth

/**
 * One dated entry. Income has category [Calc.INCOME], a move between your own accounts has [Calc.TRANSFER]. [key] is the
 * id of the stored entry. [account] is where it was paid from / arrived in / left; [toAccount] is where a transfer arrived.
 */
data class Entry(
    val key: String,
    val date: LocalDate?,
    val category: String,
    val description: String,
    val amount: Double,
    val createdAt: Long = 0L,
    val account: String? = null,
    val toAccount: String? = null,
    val place: String = "",
    val source: String = Expense.SOURCE_MANUAL,
) {
    val isIncome get() = category.equals(Calc.INCOME, ignoreCase = true)
    /** Money moved between your own accounts: never spending and never income. */
    val isTransfer get() = category.equals(Calc.TRANSFER, ignoreCase = true)
    val isSpending get() = !isIncome && !isTransfer
}

/** What one account holds: its opening balance plus everything dated on or after its opening day. */
data class AccountBalance(val name: String, val hub: Boolean, val openingBalance: Double, val openingDay: LocalDate, val balance: Double)

data class CategorySummary(
    val name: String,
    val planned: Double,
    val actual: Double,
    val percent: Double,
    val status: String,
    val custom: Boolean = false,
)

data class MonthSummary(
    val month: YearMonth,
    val categories: List<CategorySummary>,
    val total: CategorySummary,
    val incomeReceived: Double,
    /** What carried in from earlier months (a running balance), unless a month end was closed with "start at 0". */
    val carriedIn: Double,
    /** What is left to spend: carried in + income declared this month - spending declared this month. */
    val left: Double,
)

/** What was decided when [month] ended: carry its leftover into the next month, or invest / treat yourself and start at 0. */
data class Closing(val month: YearMonth, val reset: Boolean, val invested: Double = 0.0, val splurged: Double = 0.0)

/** The earliest finished month that still needs a decision, and what it ended with (negative means overspent). */
data class PendingClose(val month: YearMonth, val balance: Double)

/** Works out the budget numbers on the phone from the entries, plans and month-end decisions stored here. */
object Calc {
    const val INCOME = "Income"
    /** The category of a move between your own accounts. It is left out of every budget figure. */
    const val TRANSFER = "Transfer"
    const val WATCH_AT = 0.8
    const val OVER_AT = 1.0
    /** Catches entries whose category no longer exists, so it always keeps this name. */
    const val OTHER = "Other"
    val DEFAULT_CATEGORIES = listOf("Claude subscription", "Breakfast", "Going out", OTHER)

    fun entries(local: List<Expense>): List<Entry> =
        local.map {
            Entry(it.id, parse(it.date), it.category, it.description, it.amount, it.createdAt, it.account, it.toAccount, it.place, it.source)
        }

    // ---- accounts --------------------------------------------------------------------------------------------------

    /** How much an entry moves [account]: income in +, spending out -, transfer out -, transfer in +. */
    fun effectOn(e: Entry, account: String): Double {
        val from = e.account?.equals(account, ignoreCase = true) == true
        val to = e.toAccount?.equals(account, ignoreCase = true) == true
        return when {
            e.isTransfer -> (if (to) e.amount else 0.0) - (if (from) e.amount else 0.0)
            e.isIncome -> if (from) e.amount else 0.0
            else -> if (from) -e.amount else 0.0
        }
    }

    /**
     * The four accounts' balances, in their fixed order: each one's opening balance plus every entry dated on or after its
     * opening day that moved money in or out of it. Entries without an account (from before accounts) change nothing.
     * An account never set up starts at 0 from the earliest entry (or [fallbackDay]), so nothing of it is left out.
     */
    fun balances(entries: List<Entry>, settings: List<AccountSetting>, fallbackDay: LocalDate): List<AccountBalance> =
        Accounts.settings(settings, minOf(fallbackDay, entries.mapNotNull { it.date }.minOrNull() ?: fallbackDay)).map { s ->
            val day = parse(s.openingDay) ?: fallbackDay
            val moved = entries.filter { it.date != null && !it.date.isBefore(day) }.sumOf { effectOn(it, s.name) }
            AccountBalance(s.name, s.name == Accounts.HUB, s.openingBalance, day, s.openingBalance + moved)
        }

    /** Entries that touch [account], from or to. */
    fun entriesOf(entries: List<Entry>, account: String): List<Entry> = entries.filter {
        it.account.equals(account, ignoreCase = true) || (it.isTransfer && it.toAccount.equals(account, ignoreCase = true))
    }

    fun closings(local: List<MonthClosing>): List<Closing> = local.mapNotNull { c ->
        runCatching { Closing(YearMonth.parse(c.month), c.reset, c.invested, c.splurged) }.getOrNull()
    }

    fun planMap(plans: List<PlanOverride>): Map<String, Double> = plans.associate { it.name to it.planned }

    /** The built-in categories that still have their own name. */
    private fun builtIn(custom: List<CustomCategory>) = DEFAULT_CATEGORIES.filter { d -> custom.none { it.replaces.equals(d, true) } }

    /** The row to store when the category [old], stored as [row] if at all, is edited. A renamed built-in stays replaced until it gets its name back. */
    fun editedRow(old: String, row: CustomCategory?, name: String, planned: Double, emoji: String): CustomCategory {
        val builtIn = row?.replaces?.ifEmpty { null } ?: DEFAULT_CATEGORIES.firstOrNull { it.equals(old, true) } ?: ""
        return CustomCategory(name, planned, emoji, if (builtIn == name) "" else builtIn)
    }

    /** All category names to offer: the defaults, then the ones made on the phone. */
    fun categoryNames(custom: List<CustomCategory>): List<String> {
        val names = ArrayList<String>(builtIn(custom))
        custom.forEach { c -> if (names.none { it.equals(c.name, true) }) names += c.name }
        return names
    }

    /** [names] in the user's saved [order]; see [CategoryOrder.ordered]. */
    fun ordered(names: List<String>, order: List<String>): List<String> = CategoryOrder.ordered(names, order)

    /** Each chosen emoji by lower-case category name, since entries match their category whatever the case. */
    fun emojiMap(custom: List<CustomCategory>): Map<String, String> =
        custom.filter { it.emoji.isNotEmpty() }.associate { it.name.lowercase() to it.emoji }

    /** [plans] are the monthly plans per category. [closings] are the month-end decisions, which decide what carries into [month]. */
    fun summarize(
        entries: List<Entry>, custom: List<CustomCategory>, month: YearMonth,
        plans: Map<String, Double> = emptyMap(), closings: List<Closing> = emptyList(), bounds: MonthBounds = MonthBounds.CALENDAR,
    ): MonthSummary {
        val watch = WATCH_AT
        val over = OVER_AT
        val byName = plans.mapKeys { it.key.lowercase() }
        fun planned(name: String) = byName[name.lowercase()] ?: 0.0
        val base = builtIn(custom).map { it to planned(it) }
        val added = custom
            .filter { c -> base.none { it.first.equals(c.name, true) } }
            .map { it.name to (byName[it.name.lowercase()] ?: it.planned) }
        val all = (base + added).distinctBy { it.first.trim().lowercase() }
        val customNames = added.map { it.first }.toSet()

        val inMonth = entries.filter { !it.isTransfer && it.date != null && bounds.monthOf(it.date) == month }
        val spending = inMonth.filter { it.isSpending }
        // An entry whose category no longer exists counts under "Other".
        val orphans = spending.filter { s -> all.none { it.first.equals(s.category, true) } }.sumOf { it.amount }

        val lines = all.map { (name, planned) ->
            var actual = spending.filter { it.category.equals(name, true) }.sumOf { it.amount }
            if (name.equals("Other", true)) actual += orphans
            summary(name, planned, actual, watch, over, name in customNames)
        }
        val totalPlanned = lines.sumOf { it.planned }
        val totalActual = lines.sumOf { it.actual }
        // Same rule as each category, so a total exactly on plan agrees with its lines (and 0 of 0 is OK, not WATCH).
        val totalStatus = status(totalPlanned, totalActual, watch, over)
        val total = CategorySummary("Total", totalPlanned, totalActual, ratio(totalActual, totalPlanned), totalStatus)
        val income = inMonth.filter { it.isIncome }.sumOf { it.amount }
        val carried = openingFor(entries, closings, month, bounds)
        return MonthSummary(month, lines, total, income, carried, carried + income - spending.sumOf { it.amount })
    }

    // ---- left to spend: a running balance with a decision at each month end ----------------------------------------

    private fun received(entries: List<Entry>, m: YearMonth, b: MonthBounds) =
        entries.filter { it.isIncome && it.date != null && b.monthOf(it.date) == m }.sumOf { it.amount }

    private fun spent(entries: List<Entry>, m: YearMonth, b: MonthBounds) =
        entries.filter { it.isSpending && it.date != null && b.monthOf(it.date) == m }.sumOf { it.amount }

    private fun firstMonth(entries: List<Entry>, b: MonthBounds): YearMonth? = entries.filter { !it.isTransfer }.mapNotNull { it.date }.minOrNull()?.let { b.monthOf(it) }

    /**
     * What carries into [month] from everything before it. Each earlier month hands on what it ended with, unless it was
     * closed with "start at 0" (or has no decision yet, which counts as carrying on until you decide).
     */
    fun openingFor(entries: List<Entry>, closings: List<Closing>, month: YearMonth, bounds: MonthBounds = MonthBounds.CALENDAR): Double {
        var m = firstMonth(entries, bounds) ?: return 0.0
        var opening = 0.0
        while (m < month) {
            val end = opening + received(entries, m, bounds) - spent(entries, m, bounds)
            opening = if (closings.any { it.month == m && it.reset }) 0.0 else end
            m = m.plusMonths(1)
        }
        return opening
    }

    /** The earliest month before [current] that had entries and has no decision yet, or null. */
    fun pendingClose(entries: List<Entry>, closings: List<Closing>, current: YearMonth, bounds: MonthBounds = MonthBounds.CALENDAR): PendingClose? {
        var m = firstMonth(entries, bounds) ?: return null
        var opening = 0.0
        while (m < current) {
            val end = opening + received(entries, m, bounds) - spent(entries, m, bounds)
            val closed = closings.any { it.month == m }
            val busy = entries.any { !it.isTransfer && it.date != null && bounds.monthOf(it.date) == m }
            if (!closed && busy && Math.abs(end) >= 0.5) return PendingClose(m, end)
            opening = if (closings.any { it.month == m && it.reset }) 0.0 else end
            m = m.plusMonths(1)
        }
        return null
    }

    // ---- templates: the entries you repeat -------------------------------------------------------------------------

    /** [account] is the account of the newest of the repeated entries; quick add saves there again. */
    data class Template(val category: String, val description: String, val amount: Double, val count: Int, val account: String? = null) {
        val label get() = listOf(description.ifBlank { category }, moneyText(amount)).joinToString(" · ")
        /** [label] with the merchant name tidied for display ("GEIDEA*DEUTSCH REST" reads "Deutsch Rest"). */
        val displayLabel get() = listOf(MerchantName.clean(description).ifBlank { category }, moneyText(amount)).joinToString(" · ")
    }

    /**
     * Entries you log again and again (same category, description and amount, at least twice in the last 90 days),
     * most repeated first. [income] picks income or expense templates.
     */
    fun templates(entries: List<Entry>, today: LocalDate, income: Boolean, limit: Int = 6): List<Template> {
        val since = today.minusDays(90)
        return entries
            .filter { !it.isTransfer && it.isIncome == income && it.date != null && !it.date.isBefore(since) && it.amount > 0 }
            .groupBy { Triple(it.category.lowercase(), it.description.trim().lowercase(), Math.round(it.amount * 100)) }
            .filterValues { it.size >= 2 }
            .map { (_, list) ->
                val newest = list.maxBy { it.date!! }
                val latest = list.maxWith(compareBy<Entry> { it.date!! }.thenBy { it.createdAt })
                Template(newest.category, newest.description.trim(), newest.amount, list.size, latest.account) to newest.date!!
            }
            .sortedWith(compareByDescending<Pair<Template, LocalDate>> { it.first.count }.thenByDescending { it.second })
            .map { it.first }
            .take(limit)
    }

    private fun moneyText(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else String.format(java.util.Locale.US, "%.2f", v)

    // ---- pace: what you can spend today and where the month is heading --------------------------------------------

    data class CategoryPace(val name: String, val planned: Double, val actual: Double, val projected: Double)

    data class Forecast(
        val daysLeft: Int,                 // including today
        val remainingPlan: Double,         // planned spending not used yet this month
        val leftToSpend: Double,           // the running balance: income declared minus spending declared
        val safePerDay: Double,            // what is left to spend, spread over the days left (never below 0)
        val projectedTotal: Double?,       // null until a few days of data exist
        val plannedTotal: Double,
        val atRisk: List<CategoryPace>,    // not over yet, but on pace to go over their plan
    )

    /**
     * Daily allowance and month-end projection for the month [today] is in. A category's projection is what it has
     * spent plus its everyday rate for the days still to come. A single big entry (half the plan or more, like a
     * subscription) is treated as a one-off, not as a daily habit, so paying it on day 1 does not predict a huge bill.
     */
    fun forecast(
        entries: List<Entry>, custom: List<CustomCategory>, today: LocalDate,
        plans: Map<String, Double> = emptyMap(), closings: List<Closing> = emptyList(), bounds: MonthBounds = MonthBounds.CALENDAR,
    ): Forecast {
        val month = bounds.monthOf(today)
        val summary = summarize(entries, custom, month, plans, closings, bounds)
        val elapsed = (today.toEpochDay() - bounds.start(month).toEpochDay()).toInt() + 1
        val daysAfterToday = (bounds.length(month) - elapsed).coerceAtLeast(0)
        val spending = entries.filter { it.isSpending && it.date != null && bounds.monthOf(it.date) == month && !it.date.isAfter(today) }

        val paces = summary.categories.map { c ->
            val mine = spending.filter { it.category.equals(c.name, true) }
            val regular = mine.filter { c.planned <= 0 || it.amount < 0.5 * c.planned }.sumOf { it.amount }
            CategoryPace(c.name, c.planned, c.actual, c.actual + regular / elapsed * daysAfterToday)
        }
        val remaining = (summary.total.planned - summary.total.actual).coerceAtLeast(0.0)
        val enough = elapsed >= 5
        return Forecast(
            daysLeft = daysAfterToday + 1,
            remainingPlan = remaining,
            leftToSpend = summary.left,
            safePerDay = summary.left.coerceAtLeast(0.0) / (daysAfterToday + 1),
            projectedTotal = if (enough) paces.sumOf { it.projected } else null,
            plannedTotal = summary.total.planned,
            atRisk = if (!enough) emptyList() else paces
                .filter { it.planned > 0 && it.actual < it.planned && it.projected > it.planned }
                .sortedByDescending { it.projected - it.planned }
                .take(3),
        )
    }

    // ---- history ---------------------------------------------------------------------------------------------------

    data class MonthPoint(val month: YearMonth, val spent: Double, val income: Double, val planned: Double, val left: Double = 0.0)

    /** The [count] months ending at [end], oldest first. */
    fun history(
        entries: List<Entry>, custom: List<CustomCategory>, end: YearMonth, count: Int = 6,
        plans: Map<String, Double> = emptyMap(), closings: List<Closing> = emptyList(), bounds: MonthBounds = MonthBounds.CALENDAR,
    ): List<MonthPoint> =
        (count - 1 downTo 0).map { back ->
            val m = end.minusMonths(back.toLong())
            val s = summarize(entries, custom, m, plans, closings, bounds)
            MonthPoint(m, s.total.actual, s.incomeReceived, s.total.planned, s.left)
        }

    /** Same rules as the Tracker's Status column. */
    fun status(planned: Double, actual: Double, watch: Double, over: Double): String = when {
        planned == 0.0 -> if (actual > 0) "UNPLANNED" else "OK"
        actual / planned >= over -> "OVER"
        actual / planned >= watch -> "WATCH"
        else -> "OK"
    }

    private fun summary(name: String, planned: Double, actual: Double, watch: Double, over: Double, custom: Boolean) =
        CategorySummary(name, planned, actual, ratio(actual, planned), status(planned, actual, watch, over), custom)

    private fun ratio(actual: Double, planned: Double) = if (planned == 0.0) 0.0 else actual / planned

    private fun parse(date: String?): LocalDate? = date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
}
