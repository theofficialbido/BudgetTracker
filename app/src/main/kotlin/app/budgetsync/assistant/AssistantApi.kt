package app.budgetsync.assistant

import app.budgetsync.data.AccountBalance
import app.budgetsync.data.Accounts
import app.budgetsync.data.Amounts
import app.budgetsync.data.Calc
import app.budgetsync.data.CustomCategory
import app.budgetsync.data.Expense
import app.budgetsync.data.MonthSummary
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

/** Pure validation and JSON shaping for [AssistantProvider]; nothing here touches Android, so it is unit-tested on the JVM. */
object AssistantApi {
    const val MAX_RECENT = 100
    const val DEFAULT_RECENT = 10
    const val MAX_DESCRIPTION = 500

    /** Dates outside this range are a slip (a wrong century or year), not an entry. */
    private const val MAX_DAYS_AHEAD = 366L
    private val EARLIEST: LocalDate = LocalDate.of(2000, 1, 1)

    /** A validated request to add an entry. [account] is null when the caller did not say; the app then uses the last one. */
    data class NewEntry(val date: LocalDate, val category: String, val description: String, val amount: Double, val account: String? = null)

    sealed class Parsed {
        data class Ok(val entry: NewEntry) : Parsed()
        data class Error(val message: String) : Parsed()
    }

    /** Names the app offers: defaults and custom categories, then Income. */
    fun validNames(custom: List<CustomCategory>): List<String> = Calc.categoryNames(custom) + Calc.INCOME

    fun parseMonth(raw: String?, default: YearMonth): YearMonth? =
        if (raw.isNullOrBlank()) default else runCatching { YearMonth.parse(raw.trim()) }.getOrNull()

    fun parseCount(raw: Any?): Int = (toDouble(raw)?.toInt() ?: DEFAULT_RECENT).coerceIn(1, MAX_RECENT)

    /** Accepts numbers or numeric strings, since callers may send either in a Bundle. */
    fun toDouble(raw: Any?): Double? = when (raw) {
        is Number -> raw.toDouble()
        is String -> raw.trim().toDoubleOrNull()
        else -> null
    }?.takeIf { it.isFinite() }

    fun parseAdd(
        dateRaw: String?, categoryRaw: String?, descriptionRaw: String?, amountRaw: Any?,
        custom: List<CustomCategory>, today: LocalDate, accountRaw: String? = null,
    ): Parsed {
        val names = validNames(custom)
        val wanted = categoryRaw?.trim().orEmpty()
        if (wanted.isEmpty()) return Parsed.Error("category is required. Valid categories: ${names.joinToString(", ")}")
        val category = names.firstOrNull { it.equals(wanted, ignoreCase = true) }
            ?: return Parsed.Error("unknown category \"$wanted\". Valid categories: ${names.joinToString(", ")}")
        val number = toDouble(amountRaw) ?: return Parsed.Error("amount is required and must be a number")
        if (number <= 0.0) return Parsed.Error("amount must be greater than 0")
        val amount = Amounts.whole(number) ?: return Parsed.Error("amount is too large")
        if (amount <= 0.0) return Parsed.Error("amount must be at least 0.01")
        val date = if (dateRaw.isNullOrBlank()) today else runCatching { LocalDate.parse(dateRaw.trim()) }.getOrNull()
            ?: return Parsed.Error("date must be yyyy-MM-dd")
        if (date < EARLIEST || date > today.plusDays(MAX_DAYS_AHEAD)) return Parsed.Error("date must be between $EARLIEST and a year from today")
        val description = descriptionRaw?.trim().orEmpty()
        if (description.length > MAX_DESCRIPTION) return Parsed.Error("description must be at most $MAX_DESCRIPTION characters")
        val account = if (accountRaw.isNullOrBlank()) null else Accounts.normalize(accountRaw)
            ?: return Parsed.Error("unknown account \"${accountRaw.trim()}\". Valid accounts: ${Accounts.ALL.joinToString(", ")}")
        return Parsed.Ok(NewEntry(date, category, description, amount, account))
    }

    /** The accounts in their order, with the balance the app shows. */
    fun accountsJson(balances: List<AccountBalance>): JSONArray = JSONArray().apply {
        balances.forEach {
            put(
                JSONObject().put("name", it.name).put("hub", it.hub).put("balance", Math.round(it.balance * 100) / 100.0)
                    .put("openingBalance", it.openingBalance).put("openingDay", it.openingDay.toString())
            )
        }
    }

    /** [summary] must be the effective summary (plans applied) so planned amounts match the app. */
    fun categoriesJson(summary: MonthSummary, emojis: Map<String, String>): JSONArray = JSONArray().apply {
        summary.categories.forEach { put(categoryObj(it.name, emojis, it.planned, false)) }
        put(categoryObj(Calc.INCOME, emojis, 0.0, true))
    }

    private fun categoryObj(name: String, emojis: Map<String, String>, planned: Double, income: Boolean) = JSONObject()
        .put("name", name).put("emoji", emojis[name.lowercase()] ?: "").put("planned", planned).put("isIncome", income)

    /**
     * Numbers are the ones the Home screen shows: spent and planned are the month's totals, remaining is plan minus spent
     * (a plan figure, per category too). [leftToSpend] is not monthly: it is the total of the accounts right now.
     */
    fun monthSummaryJson(summary: MonthSummary, emojis: Map<String, String>, leftToSpend: Double): JSONObject = JSONObject()
        .put("month", summary.month.toString())
        .put("income", summary.incomeReceived)
        .put("spent", summary.total.actual)
        .put("planned", summary.total.planned)
        .put("remaining", Calc.toCents(summary.total.planned - summary.total.actual))
        .put("leftToSpend", leftToSpend)
        .put("categories", JSONArray().apply {
            summary.categories.forEach {
                put(
                    JSONObject().put("name", it.name).put("emoji", emojis[it.name.lowercase()] ?: "")
                        .put("planned", it.planned).put("spent", it.actual).put("remaining", Calc.toCents(it.planned - it.actual))
                )
            }
        })

    fun recentJson(all: List<Expense>, n: Int): JSONArray = JSONArray().apply {
        all.sortedByDescending { it.createdAt }.take(n).forEach {
            put(
                JSONObject().put("id", it.id).put("date", it.date).put("category", it.category)
                    .put("description", it.description).put("amount", it.amount).put("account", it.account ?: JSONObject.NULL)
            )
        }
    }
}
