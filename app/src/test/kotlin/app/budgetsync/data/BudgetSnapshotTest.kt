package app.budgetsync.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class BudgetSnapshotTest {
    private companion object {
        const val MAIN = Accounts.MAIN
        const val SAVINGS = "Savings"
        const val CARD = "Sample Card"
        const val CASH = Accounts.CASH
    }

    private val today = LocalDate.of(2026, 11, 30)
    private val expenses = listOf(
        Expense("salary", "2026-11-01", Calc.INCOME, "Salary", 15000.0, 1, account = MAIN, source = Expense.SOURCE_SMS),
        Expense("move", "2026-11-02", Calc.TRANSFER, "", 3000.0, 2, account = MAIN, toAccount = SAVINGS),
        Expense("dinner", "2026-11-30", "Dining out", "Dinner", 320.0, 3, account = CARD, place = "Sample Cafe", source = Expense.SOURCE_TELDA),
        Expense("coffee", "2026-11-30", "Groceries", "", 80.0, 4, account = CASH),
        Expense("old", "2026-10-15", "Groceries", "", 100.0, 0, source = Expense.SOURCE_LEGACY),
    )
    private val custom = listOf(CustomCategory("Gym", 500.0, "🏋"))
    private val plans = listOf(PlanOverride("Dining out", 2000.0), PlanOverride("Groceries", 300.0))
    private val closings = listOf(MonthClosing("2026-10", reset = false, invested = 0.0, splurged = 0.0))
    private val accounts = listOf(MAIN, SAVINGS, CARD, CASH).mapIndexed { i, name ->
        AccountSetting(name, if (i == 0) 10000.0 else 0.0, "2026-11-01", position = i, hub = i == 0)
    }

    private fun snap(): JSONObject = BudgetSnapshot.build(
        expenses, custom, plans, closings, accounts, MonthBounds.CALENDAR, today, 1796030869000, "1.16", 123456,
    )

    @Test fun headerAndAccounts() {
        val s = snap()
        assertEquals(2, s.getInt("version"))
        assertEquals("phone", s.getString("device"))
        assertEquals("1.16", s.getString("appVersion"))
        assertEquals(123456L, s.getLong("appVersionCode"))
        assertEquals("2026-11-30", s.getString("today"))
        val a = s.getJSONArray("accounts")
        assertEquals(listOf(MAIN, SAVINGS, CARD, CASH), (0 until a.length()).map { a.getJSONObject(it).getString("name") })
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
        assertEquals(MAIN, move.getString("account"))
        assertEquals(SAVINGS, move.getString("toAccount"))
        val dinner = byId["dinner"]!!
        assertEquals("EXPENSE", dinner.getString("kind"))
        assertEquals("Sample Cafe", dinner.getString("place"))
        assertEquals(CARD, dinner.getString("account"))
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
        // left to spend is the total of the account balances, with nothing carried in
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
        val diningOut = (0 until cats.length()).map { cats.getJSONObject(it) }.first { it.getString("name") == "Dining out" }
        assertEquals(320.0, diningOut.getDouble("actual"), 0.001)
        assertEquals("OK", diningOut.getString("status"))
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

    private fun full(order: List<String> = emptyList(), choice: ThemeChoice = ThemeChoice(), dyn: Int? = null): JSONObject {
        val looks = mapOf(
            MAIN to BudgetSnapshot.LookOut(AccountLook("account_balance", "purple", AccountLooks.KIND_APP, app = "x.y"), "QUJD"),
            SAVINGS to BudgetSnapshot.LookOut(AccountLook("account_balance", "crimson", AccountLooks.KIND_PHOTO, photoVersion = 5), "REVG"),
            CARD to BudgetSnapshot.LookOut(AccountLook("credit_card", "cyan", AccountLooks.KIND_EMOJI, emoji = "💳"), "ignored"),
            CASH to BudgetSnapshot.LookOut(AccountLook("account_balance_wallet", "amber")),
        )
        return BudgetSnapshot.build(
            expenses, custom, plans, closings, accounts, MonthBounds.CALENDAR, today, 1L, "1.20", 1,
            looks = looks, categoryOrder = order, theme = BudgetSnapshot.themeOf(choice, dyn),
        )
    }

    @Test fun oldReadersAndOldCallersAreUnaffected() {
        val s = snap()
        assertFalse(s.has("theme"))
        assertFalse(s.getJSONArray("accounts").getJSONObject(0).has("look"))
        assertEquals(2, s.getInt("version"))
        assertTrue(s.getJSONObject("summary").has("leftToSpend"))
    }

    @Test fun accountLooksCarryImagesOnlyForAppAndPhoto() {
        val a = full().getJSONArray("accounts")
        val main = a.getJSONObject(0).getJSONObject("look")
        assertEquals("app", main.getString("kind"))
        assertEquals("account_balance", main.getString("icon"))
        assertEquals("purple", main.getString("color"))
        assertEquals("QUJD", main.getString("image"))
        assertEquals("REVG", a.getJSONObject(1).getJSONObject("look").getString("image"))
        val card = a.getJSONObject(2).getJSONObject("look")
        assertEquals("emoji", card.getString("kind"))
        assertEquals("💳", card.getString("emoji"))
        assertFalse(card.has("image"))
        val cash = a.getJSONObject(3).getJSONObject("look")
        assertEquals("icon", cash.getString("kind"))
        assertEquals("", cash.getString("emoji"))
        assertFalse(cash.has("image"))
    }

    @Test fun categoriesFollowSavedOrderWithIndexColorAndEmoji() {
        val c = full(order = listOf("Gym", "Dining out")).getJSONArray("categories")
        val names = (0 until c.length()).map { c.getJSONObject(it).getString("name") }
        assertEquals("Gym", names[0])
        assertEquals("Dining out", names[1])
        assertEquals((0 until c.length()).toList(), (0 until c.length()).map { c.getJSONObject(it).getInt("order") })
        for (i in 0 until c.length()) {
            val o = c.getJSONObject(i)
            assertEquals(CategoryColors.index(o.getString("name")), o.getInt("colorIndex"))
            assertTrue(o.getInt("colorIndex") in 0 until CategoryColors.SLOTS)
        }
        assertEquals("🏋", c.getJSONObject(0).getString("emoji"))
        assertEquals(names.toSet(), snap().getJSONArray("categories").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("name") }.toSet() })
    }

    @Test fun themeIsAlwaysResolvedHex() {
        val hex = Regex("#[0-9A-F]{6}")
        val t = full(choice = ThemeChoice(preset = "midnight")).getJSONObject("theme")
        assertEquals("SYSTEM", t.getString("mode"))
        assertEquals("midnight", t.getString("preset"))
        for (k in listOf("accent", "bannerStart", "bannerEnd")) assertTrue(t.getString(k), hex.matches(t.getString(k)))
        assertEquals("#4F5BD5", t.getString("accent"))
        assertFalse(t.getBoolean("dynamicColor"))
        val custom = full(choice = ThemeChoice(mode = ThemeMode.DARK, preset = Themes.CUSTOM, accent = 0xFF0B6BA8.toInt())).getJSONObject("theme")
        assertEquals("DARK", custom.getString("mode"))
        for (k in listOf("accent", "bannerStart", "bannerEnd")) assertTrue(hex.matches(custom.getString(k)))
        val dyn = full(choice = ThemeChoice(dynamicColor = true), dyn = 0xFF336699.toInt()).getJSONObject("theme")
        assertTrue(dyn.getBoolean("dynamicColor"))
        assertEquals("#336699", dyn.getString("accent"))
        for (k in listOf("bannerStart", "bannerEnd")) assertTrue(hex.matches(dyn.getString(k)))
        // dynamic colour on but unavailable: the preset's own colours
        assertEquals("#4F5BD5", full(choice = ThemeChoice(preset = "midnight", dynamicColor = true)).getJSONObject("theme").getString("accent"))
    }
}
