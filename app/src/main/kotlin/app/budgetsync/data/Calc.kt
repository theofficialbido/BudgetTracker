package app.budgetsync.data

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
    /**
     * Money lent to, borrowed from or paid back by someone else (see [Debt]): a transfer with one side outside your accounts.
     * [place] holds the person's name. Like any transfer it is never spending or income; it moves only the account it has.
     */
    val isWithPerson get() = isTransfer && (account == null || toAccount == null)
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
)

/** Works out the budget numbers on the phone from the entries, plans and account balances stored here. */
object Calc {
    const val INCOME = "Income"
    /** The category of a move between your own accounts. It is left out of every budget figure. */
    const val TRANSFER = "Transfer"
    const val WATCH_AT = 0.8
    const val OVER_AT = 1.0
    /** Catches entries whose category no longer exists, so it always keeps this name. */
    const val OTHER = "Other"
    /** The categories a fresh install starts with. Each can be renamed, and more can be added. */
    val STANDARD_CATEGORIES = listOf(
        "Groceries", "Dining out", "Transport", "Bills", "Shopping", "Health", "Entertainment", "Subscriptions", OTHER,
    )

    /**
     * The built-in categories of the earlier private build. An install that imported its data keeps these instead of
     * [STANDARD_CATEGORIES], so its plans, emoji and renamed categories mean what they meant there.
     */
    val LEGACY_CATEGORIES = listOf("Claude subscription", "Breakfast", "Going out", OTHER)

    @Volatile private var builtIns: List<String> = STANDARD_CATEGORIES

    /** This install's built-in categories: [STANDARD_CATEGORIES] unless [useBuiltIns] chose others. */
    val DEFAULT_CATEGORIES: List<String> get() = builtIns

    /** Sets this install's built-in categories (from Prefs, when the database opens). Empty means the standard ones; Other is always kept. */
    fun useBuiltIns(names: List<String>) {
        val list = names.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        builtIns = when {
            list.isEmpty() -> STANDARD_CATEGORIES
            list.any { it.equals(OTHER, ignoreCase = true) } -> list
            else -> list + OTHER
        }
    }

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
     * The accounts' balances, in their order: each one's opening balance plus every entry dated on or after its opening day
     * that moved money in or out of it. Entries without an account (from before accounts) change nothing. With no accounts
     * stored, the starting accounts ([Accounts.defaults]) from the earliest entry (or [fallbackDay]) are used.
     */
    fun balances(entries: List<Entry>, settings: List<AccountSetting>, fallbackDay: LocalDate): List<AccountBalance> =
        Accounts.settings(settings, minOf(fallbackDay, entries.mapNotNull { it.date }.minOrNull() ?: fallbackDay)).let { list ->
            val hub = Accounts.hubOf(list)
            list.map { s ->
                val day = parse(s.openingDay) ?: fallbackDay
                val moved = entries.filter { it.date != null && !it.date.isBefore(day) }.sumOf { effectOn(it, s.name) }
                AccountBalance(s.name, s.name == hub, s.openingBalance, day, toCents(s.openingBalance + moved))
            }
        }

    /** Entries that touch [account], from or to. */
    fun entriesOf(entries: List<Entry>, account: String): List<Entry> = entries.filter {
        it.account.equals(account, ignoreCase = true) || (it.isTransfer && it.toAccount.equals(account, ignoreCase = true))
    }

    /**
     * Left to spend: the account balances added up, exactly as the Home tiles show them. It is not a monthly figure
     * and nothing carries over; every consumer (Home, widget, daily allowance, forecast, assistant, BaseCamp) uses this.
     */
    fun totalBalance(entries: List<Entry>, settings: List<AccountSetting>, fallbackDay: LocalDate): Double =
        toCents(balances(entries, settings, fallbackDay).sumOf { it.balance })

    /** To the piastre and never -0, so adding many amounts up does not leave a balance like -0.00000001. */
    /**
     * A day's total for the line above its entries: income minus spending, added up in whole piastres. Transfers count for
     * neither, and so do debts, loans and other people's shares, which are transfers with one side outside your accounts.
     * Null when nothing counts (only transfers, or no entries).
     */
    fun dayNet(entries: List<Entry>): Double? {
        val counted = entries.filter { !it.isTransfer }
        if (counted.isEmpty()) return null
        return counted.sumOf { Math.round(it.amount * 100) * (if (it.isIncome) 1L else -1L) } / 100.0
    }

    fun toCents(v: Double): Double = Math.round(v * 100) / 100.0

    /** True once any account has an opening balance; until then the total is only what the entries moved. */
    fun hasOpeningBalances(balances: List<AccountBalance>): Boolean = balances.any { it.openingBalance != 0.0 }

    /**
     * The total of the accounts at the end of [asOf]: entries dated after it are ignored, and an account only counts
     * once its opening day has come. Null when [asOf] is before the earliest opening day you set, since nothing is known
     * yet (with no opening day set at all, the total is just what the entries moved, as on Home).
     */
    fun totalAsOf(entries: List<Entry>, settings: List<AccountSetting>, asOf: LocalDate): Double? {
        val earliestEntry = entries.mapNotNull { it.date }.minOrNull() ?: asOf
        val resolved = Accounts.settings(settings, minOf(asOf, earliestEntry))
        val first = settings.mapNotNull { parse(it.openingDay) }.minOrNull() ?: earliestEntry
        if (asOf.isBefore(first)) return null
        return balances(entries.filter { it.date != null && !it.date.isAfter(asOf) }, resolved, asOf)
            .filter { !it.openingDay.isAfter(asOf) }.sumOf { it.balance }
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

    /** Monthly figures only: spending against [plans] per category, and the income received in [month]. */
    fun summarize(
        entries: List<Entry>, custom: List<CustomCategory>, month: YearMonth,
        plans: Map<String, Double> = emptyMap(), bounds: MonthBounds = MonthBounds.CALENDAR,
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
        // Sums are put back to whole piastres: 224.95 + 287.15 + 87.9 adds up to 599.9999999999999, not 600.

        val lines = all.map { (name, planned) ->
            var actual = spending.filter { it.category.equals(name, true) }.sumOf { it.amount }
            if (name.equals("Other", true)) actual += orphans
            summary(name, planned, toCents(actual), watch, over, name in customNames)
        }
        val totalPlanned = toCents(lines.sumOf { it.planned })
        val totalActual = toCents(lines.sumOf { it.actual })
        // Same rule as each category, so a total exactly on plan agrees with its lines (and 0 of 0 is OK, not WATCH).
        val totalStatus = status(totalPlanned, totalActual, watch, over)
        val total = CategorySummary("Total", totalPlanned, totalActual, ratio(totalActual, totalPlanned), totalStatus)
        val income = toCents(inMonth.filter { it.isIncome }.sumOf { it.amount })
        return MonthSummary(month, lines, total, income)
    }

    // ---- templates: the entries you repeat -------------------------------------------------------------------------

    /** [account] is the account of the newest of the repeated entries; quick add saves there again. */
    data class Template(val category: String, val description: String, val amount: Double, val count: Int, val account: String? = null) {
        val label get() = listOf(description.ifBlank { category }, moneyText(amount)).joinToString(" · ")
        /** [label] with the merchant name tidied for display ("GEIDEA*SAMPLE BISTRO" reads "Sample Bistro"). */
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
        val leftToSpend: Double,           // the total of the accounts (see totalBalance)
        val safePerDay: Double,            // the account total, spread over the days left (never below 0)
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
        plans: Map<String, Double> = emptyMap(), bounds: MonthBounds = MonthBounds.CALENDAR, accounts: List<AccountSetting> = emptyList(),
    ): Forecast {
        val month = bounds.monthOf(today)
        val summary = summarize(entries, custom, month, plans, bounds)
        val left = totalBalance(entries, accounts, today)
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
            leftToSpend = left,
            safePerDay = left.coerceAtLeast(0.0) / (daysAfterToday + 1),
            projectedTotal = if (enough) paces.sumOf { it.projected } else null,
            plannedTotal = summary.total.planned,
            atRisk = if (!enough) emptyList() else paces
                .filter { it.planned > 0 && it.actual < it.planned && it.projected > it.planned }
                .sortedByDescending { it.projected - it.planned }
                .take(3),
        )
    }

    // ---- history ---------------------------------------------------------------------------------------------------

    data class MonthPoint(val month: YearMonth, val spent: Double, val income: Double, val planned: Double,
        /** The total of the accounts at the end of the month; null for months that end before the earliest opening day. */
        val left: Double? = null,
    )

    /** The [count] months ending at [end], oldest first. Each month's [MonthPoint.left] is [totalAsOf] its last day. */
    fun history(
        entries: List<Entry>, custom: List<CustomCategory>, end: YearMonth, count: Int = 6,
        plans: Map<String, Double> = emptyMap(), bounds: MonthBounds = MonthBounds.CALENDAR, accounts: List<AccountSetting> = emptyList(),
    ): List<MonthPoint> =
        (count - 1 downTo 0).map { back ->
            val m = end.minusMonths(back.toLong())
            val s = summarize(entries, custom, m, plans, bounds)
            MonthPoint(m, s.total.actual, s.incomeReceived, s.total.planned, totalAsOf(entries, accounts, bounds.end(m)))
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
