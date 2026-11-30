package com.bido.budgetsync.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Earlier versions kept a copy of Budget.xlsx on the phone (the last data fetched from the laptop). This brings that copy
 * into the app's own storage once, so history, plans, extra categories and month decisions survive the move away from Excel.
 */
object LegacyImport {
    data class Row(val date: String, val category: String, val description: String, val amount: Double, val order: Long)
    data class Plan(val name: String, val planned: Double)
    data class Legacy(
        val entries: List<Row>, val plans: List<Plan>, val extraCategories: List<Plan>,
        val closings: List<MonthClosing>,
    )

    /** What to add, given what the phone already holds. Entries the phone made and the workbook also holds are not added twice. */
    data class Additions(
        val entries: List<Expense>, val plans: List<PlanOverride>, val categories: List<CustomCategory>,
        val closings: List<MonthClosing>,
    )

    fun merge(existing: List<Expense>, legacy: Legacy): Additions {
        // Each entry the phone already has can stand in for one identical workbook row.
        val unmatched = existing.groupingBy { listOf(it.date, it.category.lowercase(), it.description.trim(), Math.round(it.amount * 100)) }
            .eachCount().toMutableMap()
        val entries = legacy.entries.mapNotNull { r ->
            val key = listOf(r.date, r.category.lowercase(), r.description.trim(), Math.round(r.amount * 100))
            val left = unmatched[key] ?: 0
            if (left > 0) { unmatched[key] = left - 1; null }
            else Expense(
                id = "xlsx-${r.order}", date = r.date, category = r.category, description = r.description, amount = r.amount,
                source = Expense.SOURCE_LEGACY,
                // after the day's own entries, in the order they sat in the workbook
                createdAt = runCatching { LocalDate.parse(r.date).toEpochDay() * 86_400_000L }.getOrDefault(0L) + r.order,
            )
        }
        val builtIn = Calc.DEFAULT_CATEGORIES.map { it.lowercase() }.toSet()
        val plans = (legacy.plans + legacy.extraCategories).filter { it.planned > 0 }.map { PlanOverride(it.name, it.planned) }
        val categories = legacy.extraCategories.filter { it.name.lowercase() !in builtIn }.map { CustomCategory(it.name, it.planned) }
        return Additions(entries, plans, categories, legacy.closings)
    }

    fun parse(text: String): Legacy {
        val o = JSONObject(text)
        fun arr(name: String) = o.optJSONArray(name) ?: JSONArray()
        fun JSONObject.str(k: String) = if (isNull(k)) null else optString(k)
        var order = 0L
        val rows = ArrayList<Row>()
        val log = arr("log")
        for (i in 0 until log.length()) {
            val j = log.getJSONObject(i)
            val date = j.str("date") ?: continue
            if (j.isNull("amount")) continue
            rows += Row(date, j.optString("category"), j.optString("description"), j.getDouble("amount"), order++)
        }
        val income = arr("incomeLog")
        for (i in 0 until income.length()) {
            val j = income.getJSONObject(i)
            val date = j.str("date") ?: continue
            if (j.isNull("amount")) continue
            rows += Row(date, Calc.INCOME, j.optString("source"), j.getDouble("amount"), order++)
        }
        fun plans(name: String) = arr(name).let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map { Plan(it.getString("category"), it.optDouble("planned", 0.0)) }
        }
        val closings = arr("closings").let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map {
                MonthClosing(it.getString("month"), it.optBoolean("reset", false), it.optDouble("invested", 0.0), it.optDouble("splurged", 0.0))
            }
        }
        return Legacy(rows, plans("tracker"), plans("extras"), closings)
    }

    /** Runs once: reads the old cached copy if there is one, adds what is missing, then forgets the copy. */
    suspend fun run(context: Context) {
        val prefs = Prefs(context)
        val cached = prefs.cachedState ?: return
        val db = AppDatabase.get(context)
        val add = merge(db.expenseDao().allNow(), parse(cached))
        db.expenseDao().insertAll(add.entries)
        add.plans.forEach { db.planDao().insertIfMissing(it) }
        add.categories.forEach { db.customCategoryDao().insert(it) }
        add.closings.forEach { db.monthClosingDao().insertIfMissing(it) }
        // Kept until everything above is stored, so a crash halfway simply runs the import again (ids make it idempotent).
        prefs.cachedState = null
    }
}
