package com.bido.budgetsync.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class BudgetSnapshotTest {
    private val today = LocalDate.of(2026, 11, 30)
    private val expenses = listOf(
        Expense("salary", "2026-11-01", Calc.INCOME, "Salary", 15000.0, 1, account = Accounts.QNB, source = Expense.SOURCE_SMS),
        Expense("move", "2026-11-02", Calc.TRANSFER, "", 3000.0, 2, account = Accounts.QNB, toAccount = Accounts.HSBC),
        Expense("dinner", "2026-11-30", "Going out", "Dinner", 320.0, 3, account = Accounts.TELDA, place = "Talabat", source = Expense.SOURCE_TELDA),
        Expense("coffee", "2026-11-30", "Breakfast", "", 80.0, 4, account = Accounts.CASH),
        Expense("old", "2026-10-15", "Breakfast", "", 100.0, 0, source = Expense.SOURCE_LEGACY),
    )
    private val custom = listOf(CustomCategory("Gym", 500.0, "🏋"))
    private val plans = listOf(PlanOverride("Going out", 2000.0), PlanOverride("Breakfast", 300.0))
    private val closings = listOf(MonthClosing("2026-10", reset = false, invested = 0.0, splurged = 0.0))
    private val accounts = listOf(AccountSetting(Accounts.QNB, 10000.0, "2026-11-01"))

    private fun snap(): JSONObject = BudgetSnapshot.build(
        expenses, custom, plans, closings, accounts, MonthBounds.CALENDAR, today, 1796030869000, "1.16", 123456,
    )

    @Test fun headerAndFixedAccounts() {
        val s = snap()
        assertEquals(2, s.getInt("version"))
        assertEquals("phone", s.getString("device"))
        assertEquals("1.16", s.getString("appVersion"))
        assertEquals(123456L, s.getLong("appVersionCode"))
        assertEquals("2026-11-30", s.getString("today"))
        val a = s.getJSONArray("accounts")
        assertEquals(Accounts.ALL, (0 until a.length()).map { a.getJSONObject(it).getString("name") })
        assertTrue(a.getJSONObject(0).getBoolean("hub"))
        assertFalse(a.getJSONObject(1).getBoolean("hub"))
        assertEquals(10000.0 + 15000 - 3000, a.getJSONObject(0).getDouble("balance"), 0.001)
        assertEquals(3000.0, a.getJSONObject(1).getDouble("balance"), 0.001)
        assertEquals("2026-11-01", a.getJSONObject(0).getString("openingDay"))
    }

    @Test fun entriesCarryKindAccountsPlaceAndSource() {
        val e = snap().getJSONArray("entries")
        val byId = (0 until e.length()).map { e.getJSONObject(it) }.associateBy { it.getString("id") }
        assertEquals("INCOME", byId["salary"]!!.getString("kind"))
        assertEquals("SMS", byId["salary"]!!.getString("source"))
        assertTrue(byId["salary"]!!.isNull("toAccount"))
        val move = byId["move"]!!
        assertEquals("TRANSFER", move.getString("kind"))
        assertEquals("Transfer", move.getString("category"))
        assertEquals("QNB", move.getString("account"))
        assertEquals("HSBC", move.getString("toAccount"))
        val dinner = byId["dinner"]!!
        assertEquals("EXPENSE", dinner.getString("kind"))
        assertEquals("Talabat", dinner.getString("place"))
        assertEquals("Telda", dinner.getString("account"))
        assertEquals("2026-11-30", dinner.getString("day"))
        assertEquals(320.0, dinner.getDouble("amount"), 0.0)
        val old = byId["old"]!!
        assertTrue(old.isNull("account"))
        assertEquals("", old.getString("place"))
        assertEquals("LEGACY", old.getString("source"))
    }

    @Test fun summaryIsWhatHomeShows() {
        val s = snap().getJSONObject("summary")
        val entries = Calc.entries(expenses)
        val home = Calc.summarize(entries, custom, YearMonth.of(2026, 11), Calc.planMap(plans))
        val f = Calc.forecast(entries, custom, today, Calc.planMap(plans), accounts = accounts)
        assertEquals("2026-11", s.getString("month"))
        assertEquals("2026-11-01", s.getString("monthStart"))
        assertEquals("2026-11-30", s.getString("monthEnd"))
        // left to spend is the total of the four account balances, with nothing carried in
        assertEquals(Calc.totalBalance(entries, accounts, today), s.getDouble("leftToSpend"), 0.001)
        assertEquals(22000.0 + 3000 - 320 - 80, s.getDouble("leftToSpend"), 0.001)
        assertEquals(f.leftToSpend, s.getDouble("leftToSpend"), 0.0)
        assertEquals(0.0, s.getDouble("carriedIn"), 0.0)
        assertEquals(15000.0, s.getDouble("received"), 0.001)          // the transfer is not income
        assertEquals(400.0, s.getDouble("spent"), 0.001)               // nor spending
        assertEquals(home.total.planned, s.getDouble("planned"), 0.001)
        assertEquals(400.0, s.getDouble("spentToday"), 0.001)
        assertEquals(f.safePerDay, s.getDouble("safePerDay"), 0.001)
        assertEquals(1, s.getInt("daysLeft"))
        assertEquals(f.projectedTotal!!, s.getDouble("projectedSpend"), 0.001)
        val cats = s.getJSONArray("categories")
        val goingOut = (0 until cats.length()).map { cats.getJSONObject(it) }.first { it.getString("name") == "Going out" }
        assertEquals(320.0, goingOut.getDouble("actual"), 0.001)
        assertEquals("OK", goingOut.getString("status"))
        val top = snap().getJSONArray("categories")
        val gym = (0 until top.length()).map { top.getJSONObject(it) }.first { it.getString("name") == "Gym" }
        assertEquals("🏋", gym.getString("emoji"))
        assertEquals(500.0, gym.getDouble("planned"), 0.001)
        assertEquals("2026-10", snap().getJSONArray("closings").getJSONObject(0).getString("month"))
    }

    @Test fun statusLine() {
        val zone = ZoneOffset.UTC
        val at = today.atTime(14, 32).toInstant(zone).toEpochMilli()
        assertEquals("Not sent yet", BaseCampSync.statusLine(0, 0, today, zone))
        assertEquals("Last sent: today 14:32", BaseCampSync.statusLine(at, at, today, zone))
        assertEquals("Last sent: yesterday 14:32", BaseCampSync.statusLine(at - 86_400_000, at - 86_400_000, today, zone))
        assertEquals("Couldn't reach BaseCamp (last tried 14:32)", BaseCampSync.statusLine(at - 3_600_000, at, today, zone))
        assertEquals("Couldn't reach BaseCamp (last tried 14:32)", BaseCampSync.statusLine(0, at, today, zone))
    }
}
