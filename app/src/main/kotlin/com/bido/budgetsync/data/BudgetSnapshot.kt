package com.bido.budgetsync.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * The copy of the budget handed to BaseCamp: sync contract version 2 (docs/sync-contract-v2.md). Built from the stored
 * rows with the same calculations as Home, so every reader quotes exactly what the app shows. Pure, so it is tested on
 * the JVM.
 */
object BudgetSnapshot {
    const val VERSION = 2

    fun kind(e: Expense): String = when {
        e.category.equals(Calc.INCOME, ignoreCase = true) -> "INCOME"
        e.category.equals(Calc.TRANSFER, ignoreCase = true) -> "TRANSFER"
        else -> "EXPENSE"
    }

    /** Money to the piastre, so sums do not carry floating-point dust. */
    private fun m(v: Double): Double = Math.round(v * 100) / 100.0

    private fun orNull(v: Any?): Any = v ?: JSONObject.NULL

    fun build(
        expenses: List<Expense>,
        custom: List<CustomCategory>,
        plans: List<PlanOverride>,
        closings: List<MonthClosing>,
        accounts: List<AccountSetting>,
        bounds: MonthBounds,
        today: LocalDate,
        generatedAt: Long,
        appVersion: String,
        appVersionCode: Long,
    ): JSONObject {
        val entries = Calc.entries(expenses)
        val planMap = Calc.planMap(plans)
        val emojis = Calc.emojiMap(custom)
        val month = bounds.monthOf(today)
        val summary = Calc.summarize(entries, custom, month, planMap, bounds)
        val forecast = Calc.forecast(entries, custom, today, planMap, bounds, accounts)

        val accountsJson = JSONArray()
        Calc.balances(entries, accounts, today).forEach { a ->
            accountsJson.put(
                JSONObject().put("name", a.name).put("hub", a.hub).put("openingBalance", m(a.openingBalance))
                    .put("openingDay", a.openingDay.toString()).put("balance", m(a.balance))
            )
        }

        val entriesJson = JSONArray()
        expenses.sortedWith(compareBy<Expense> { it.date }.thenBy { it.createdAt }).forEach { e ->
            val k = kind(e)
            entriesJson.put(
                JSONObject().put("id", e.id).put("day", e.date).put("kind", k).put("category", e.category)
                    .put("description", e.description).put("place", e.place).put("amount", m(e.amount))
                    .put("account", orNull(Accounts.normalize(e.account) ?: e.account))
                    .put("toAccount", if (k == "TRANSFER") orNull(Accounts.normalize(e.toAccount) ?: e.toAccount) else JSONObject.NULL)
                    .put("source", e.source).put("createdAt", e.createdAt)
            )
        }

        val categoriesJson = JSONArray()
        summary.categories.forEach { c ->
            categoriesJson.put(JSONObject().put("name", c.name).put("planned", m(c.planned)).put("emoji", emojis[c.name.lowercase()] ?: ""))
        }

        val closingsJson = JSONArray()
        closings.sortedBy { it.month }.forEach { c ->
            closingsJson.put(JSONObject().put("month", c.month).put("reset", c.reset).put("invested", m(c.invested)).put("splurged", m(c.splurged)))
        }

        val spentToday = entries.filter { it.isSpending && it.date == today }.sumOf { it.amount }
        val summaryJson = JSONObject()
            .put("month", month.toString())
            .put("monthStart", bounds.start(month).toString())
            .put("monthEnd", bounds.end(month).toString())
            .put("leftToSpend", m(forecast.leftToSpend)) // the total of the four accounts
            .put("carriedIn", 0) // deprecated: there is no carry over any more
            .put("received", m(summary.incomeReceived))
            .put("spent", m(summary.total.actual))
            .put("planned", m(summary.total.planned))
            .put("spentToday", m(spentToday))
            .put("safePerDay", m(forecast.safePerDay))
            .put("daysLeft", forecast.daysLeft)
            // null until a few days of the month have passed, as on Home
            .put("projectedSpend", forecast.projectedTotal?.let { m(it) } ?: JSONObject.NULL)
            .put("categories", JSONArray().apply {
                summary.categories.forEach { c ->
                    put(JSONObject().put("name", c.name).put("planned", m(c.planned)).put("actual", m(c.actual)).put("status", c.status))
                }
            })
            .put("atRisk", JSONArray().apply {
                forecast.atRisk.forEach { r -> put(JSONObject().put("name", r.name).put("projected", m(r.projected)).put("planned", m(r.planned))) }
            })

        return JSONObject()
            .put("version", VERSION)
            .put("device", "phone")
            .put("appVersion", appVersion)
            .put("appVersionCode", appVersionCode)
            .put("generatedAt", generatedAt)
            .put("today", today.toString())
            .put("accounts", accountsJson)
            .put("entries", entriesJson)
            .put("categories", categoriesJson)
            .put("closings", closingsJson)
            .put("summary", summaryJson)
    }
}
