package app.budgetsync.assistant

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import app.budgetsync.data.Accounts
import app.budgetsync.data.Alerts
import app.budgetsync.data.AppDatabase
import app.budgetsync.data.Calc
import app.budgetsync.data.Expense
import app.budgetsync.data.MonthSummary
import app.budgetsync.data.Prefs
import app.budgetsync.widget.BudgetWidget
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

/**
 * Signature-protected API for the Jarvis assistant (package app.jarvis), reached with
 * `contentResolver.call("content://app.budgetsync.assistant", method, arg, extras)`.
 * Callers must hold `app.budgetsync.permission.ASSISTANT` (signature level); call() enforces it itself.
 *
 * Every reply is a Bundle: `ok` (Boolean), `json` (String, payload) and, when ok is false, `error` (String).
 *
 * - `listCategories`: json `[{name, emoji, planned, isIncome}]`, the categories the app offers (defaults and custom,
 *   renames honoured, Income last). planned is the monthly plan for the current month.
 * - `monthSummary` (extras `month` "yyyy-MM", default current): json `{month, income, spent, planned, remaining,
 *   categories:[{name, emoji, planned, spent, remaining}]}`; from [Calc.summarize], as on Home.
 * - `recentExpenses` (extras `n` Int, default 10, max 100): json `[{id, date, category, description, amount, account}]`,
 *   newest first. category "Transfer" is a move between two of your accounts, not spending.
 * - `addExpense` (extras `date` "yyyy-MM-dd" default today, `category` required (case-insensitive match, else ok=false
 *   listing valid names), `description` optional, `amount` Double required > 0, `account` optional: the name of one of
 *   the user's accounts, case-insensitive, else ok=false listing valid names; when left out, the account last used for that kind): json `{id}`.
 * - `listAccounts`: json `[{name, hub, balance, openingBalance, openingDay}]`, the user's accounts in order (hub marks the main account),
 *   with the balance the app shows.
 * - anything else: ok=false, error "unknown method".
 */
class AssistantProvider : ContentProvider() {
    private val db by lazy { AppDatabase.get(context!!) }

    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        // call() is not covered by the provider's android:permission, so check here. SecurityException propagates.
        context!!.enforceCallingPermission(PERMISSION, "assistant access only")
        return try {
            val json = runBlocking { Accounts.refresh(context!!); dispatch(method, extras) } ?: return fail("unknown method")
            Bundle().apply { putBoolean("ok", true); putString("json", json) }
        } catch (e: ApiError) {
            fail(e.message ?: "error")
        } catch (e: Exception) {
            fail(e.message ?: e.javaClass.simpleName)
        }
    }

    private class ApiError(message: String) : Exception(message)

    private suspend fun dispatch(method: String, extras: Bundle?): String? = when (method) {
        "listCategories" -> AssistantApi.categoriesJson(summary(currentMonth()), emojis()).toString()
        "monthSummary" -> {
            val month = AssistantApi.parseMonth(extras?.getString("month"), currentMonth()) ?: throw ApiError("month must be yyyy-MM")
            AssistantApi.monthSummaryJson(summary(month), emojis(), leftToSpend()).toString()
        }
        "recentExpenses" -> AssistantApi.recentJson(db.expenseDao().allNow(), AssistantApi.parseCount(extras?.get("n"))).toString()
        "addExpense" -> addExpense(extras)
        "listAccounts" -> AssistantApi.accountsJson(
            Calc.balances(Calc.entries(db.expenseDao().allNow()), db.accountDao().allNow(), LocalDate.now()),
        ).toString()
        else -> null
    }

    private suspend fun addExpense(extras: Bundle?): String {
        val parsed = AssistantApi.parseAdd(
            extras?.getString("date"), extras?.getString("category"), extras?.getString("description"),
            extras?.get("amount"), db.customCategoryDao().allNow(), LocalDate.now(), extras?.getString("account"),
        )
        val entry = when (parsed) {
            is AssistantApi.Parsed.Ok -> parsed.entry
            is AssistantApi.Parsed.Error -> throw ApiError(parsed.message)
        }
        val income = entry.category == Calc.INCOME
        val expense = Expense(
            date = entry.date.toString(), category = entry.category, description = entry.description, amount = entry.amount,
            account = entry.account ?: Prefs(context!!).lastAccount(income), source = Expense.SOURCE_ASSISTANT,
        )
        db.expenseDao().insert(expense)
        // the same side effects as MainViewModel.addEntry
        BudgetWidget.refresh(context!!)
        runCatching { Alerts.evaluate(context!!) }
        return JSONObject().put("id", expense.id).toString()
    }

    private fun currentMonth(): YearMonth = Prefs(context!!).monthBounds.monthOf(LocalDate.now())

    private suspend fun summary(month: YearMonth): MonthSummary = Calc.summarize(
        Calc.entries(db.expenseDao().allNow()), db.customCategoryDao().allNow(), month,
        Calc.planMap(db.planDao().allNow()), Prefs(context!!).monthBounds,
    )

    /** Left to spend: the total of the accounts, the same figure as Home. */
    private suspend fun leftToSpend(): Double = Calc.totalBalance(Calc.entries(db.expenseDao().allNow()), db.accountDao().allNow(), LocalDate.now())

    private suspend fun emojis() = Calc.emojiMap(db.customCategoryDao().allNow())

    private fun fail(error: String) = Bundle().apply { putBoolean("ok", false); putString("json", "{}"); putString("error", error) }

    private companion object {
        const val PERMISSION = "app.budgetsync.permission.ASSISTANT"
    }
}
