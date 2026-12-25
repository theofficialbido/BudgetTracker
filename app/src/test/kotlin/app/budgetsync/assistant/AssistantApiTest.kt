package app.budgetsync.assistant

import app.budgetsync.data.AccountSetting
import app.budgetsync.data.Accounts
import app.budgetsync.data.Calc
import app.budgetsync.data.CustomCategory
import app.budgetsync.data.Expense
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class AssistantApiTest {
    @Before fun accounts() {
        Accounts.use(listOf("Main account", "Savings", "Sample Card", "Cash").mapIndexed { i, name -> AccountSetting(name, 0.0, "2026-11-01", position = i, hub = i == 0) })
    }

    private val today = LocalDate.of(2026, 11, 3)
    private val custom = listOf(CustomCategory("Gym", 50.0, "🏋"))

    private fun add(cat: String?, amount: Any?, date: String? = null) = AssistantApi.parseAdd(date, cat, " lunch ", amount, custom, today)

    @Test fun addMatchesCategoryCaseInsensitively() {
        val ok = add("gYm", 12.5) as AssistantApi.Parsed.Ok
        assertEquals("Gym", ok.entry.category)
        assertEquals("lunch", ok.entry.description)
        assertEquals(today, ok.entry.date)
        assertEquals("Income", (add("income", "3") as AssistantApi.Parsed.Ok).entry.category)
    }

    @Test fun addRejectsBadInput() {
        val unknown = add("Nope", 5.0) as AssistantApi.Parsed.Error
        assertTrue(unknown.message.contains("Groceries") && unknown.message.contains("Gym"))
        assertTrue(add(null, 5.0) is AssistantApi.Parsed.Error)
        assertTrue(add("Gym", 0.0) is AssistantApi.Parsed.Error)
        assertTrue(add("Gym", -1.0) is AssistantApi.Parsed.Error)
        assertTrue(add("Gym", null) is AssistantApi.Parsed.Error)
        assertTrue(add("Gym", Double.NaN) is AssistantApi.Parsed.Error)
        assertTrue(add("Gym", 5.0, "11/03/2026") is AssistantApi.Parsed.Error)
        assertEquals(LocalDate.of(2026, 10, 1), (add("Gym", 5.0, "2026-10-01") as AssistantApi.Parsed.Ok).entry.date)
    }

    @Test fun addRejectsAmountsDatesAndTextNoOneWouldEnter() {
        assertTrue(add("Gym", 1e300) is AssistantApi.Parsed.Error)
        assertTrue(add("Gym", 0.004) is AssistantApi.Parsed.Error)
        assertEquals(12.35, (add("Gym", 12.345) as AssistantApi.Parsed.Ok).entry.amount, 0.0)
        assertTrue(add("Gym", 5.0, "2206-11-03") is AssistantApi.Parsed.Error)
        assertTrue(add("Gym", 5.0, "0026-11-03") is AssistantApi.Parsed.Error)
        assertTrue(add("Gym", 5.0, "2027-06-01") is AssistantApi.Parsed.Ok)
        assertTrue(AssistantApi.parseAdd(null, "Gym", "x".repeat(501), 5.0, custom, today) is AssistantApi.Parsed.Error)
    }

    @Test fun countAndMonthParsing() {
        assertEquals(10, AssistantApi.parseCount(null))
        assertEquals(100, AssistantApi.parseCount(5000))
        assertEquals(1, AssistantApi.parseCount(0))
        assertEquals(7, AssistantApi.parseCount("7"))
        assertEquals(YearMonth.of(2026, 10), AssistantApi.parseMonth("2026-10", YearMonth.of(2026, 11)))
        assertEquals(YearMonth.of(2026, 11), AssistantApi.parseMonth(null, YearMonth.of(2026, 11)))
        assertNull(AssistantApi.parseMonth("oct", YearMonth.of(2026, 11)))
    }

    @Test fun summaryJsonMatchesCalc() {
        val entries = Calc.entries(
            listOf(
                Expense("1", "2026-11-02", "Groceries", "", 20.0, 1),
                Expense("2", "2026-11-01", "Income", "", 1000.0, 2),
            )
        )
        val s = Calc.summarize(entries, custom, YearMonth.of(2026, 11), mapOf("Groceries" to 100.0))
        val emojis = Calc.emojiMap(custom)
        val j = AssistantApi.monthSummaryJson(s, emojis, 4321.5)
        assertEquals("2026-11", j.getString("month"))
        assertEquals(1000.0, j.getDouble("income"), 0.0)
        assertEquals(20.0, j.getDouble("spent"), 0.0)
        assertEquals(150.0, j.getDouble("planned"), 0.0)
        assertEquals(130.0, j.getDouble("remaining"), 0.0)   // plan minus spent, not the account total
        assertEquals(4321.5, j.getDouble("leftToSpend"), 0.0)  // the total of the accounts
        val arr = j.getJSONArray("categories")
        val gym = (0 until arr.length()).map { arr.getJSONObject(it) }.first { it.getString("name") == "Gym" }
        assertEquals("🏋", gym.getString("emoji"))
        val cats = AssistantApi.categoriesJson(s, emojis)
        assertTrue(cats.getJSONObject(cats.length() - 1).getBoolean("isIncome"))
    }

    @Test fun recentIsNewestFirstAndLimited() {
        val list = (1..5).map { Expense("id$it", "2026-11-0$it", "Gym", "d$it", it.toDouble(), it.toLong()) }
        val j = AssistantApi.recentJson(list, 2)
        assertEquals(2, j.length())
        assertEquals("id5", j.getJSONObject(0).getString("id"))
        assertEquals("id4", j.getJSONObject(1).getString("id"))
    }

    @Test fun addTakesAnOptionalAccount() {
        fun withAccount(a: String?) = AssistantApi.parseAdd(null, "Gym", "", 10.0, custom, today, a)
        assertNull((withAccount(null) as AssistantApi.Parsed.Ok).entry.account)
        assertNull((withAccount(" ") as AssistantApi.Parsed.Ok).entry.account)
        assertEquals("Sample Card", (withAccount("sample card") as AssistantApi.Parsed.Ok).entry.account)
        assertEquals("Main account", (withAccount(" MAIN ACCOUNT ") as AssistantApi.Parsed.Ok).entry.account)
        val bad = withAccount("Travel") as AssistantApi.Parsed.Error
        assertTrue(bad.message.contains("Main account, Savings, Sample Card, Cash"))
    }

    @Test fun listAccountsGivesEachAccountWithItsBalance() {
        val entries = Calc.entries(
            listOf(
                Expense("1", "2026-11-01", "Income", "", 1000.0, 1, account = "Main account"),
                Expense("2", "2026-11-02", "Transfer", "", 400.0, 2, account = "Main account", toAccount = "Cash"),
            )
        )
        val j = AssistantApi.accountsJson(Calc.balances(entries, listOf(AccountSetting("Main account", 50.0, "2026-11-01", position = 0, hub = true), AccountSetting("Cash", 0.0, "2026-11-01", position = 1)), today))
        assertEquals(2, j.length())
        assertEquals("Main account", j.getJSONObject(0).getString("name"))
        assertTrue(j.getJSONObject(0).getBoolean("hub"))
        assertEquals(650.0, j.getJSONObject(0).getDouble("balance"), 0.0)
        assertEquals("Cash", j.getJSONObject(1).getString("name"))
        assertEquals(400.0, j.getJSONObject(1).getDouble("balance"), 0.0)
    }
}
