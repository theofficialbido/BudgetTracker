package com.bido.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class CalcTest {
    private val sep = YearMonth.of(2026, 9)
    private val aug = YearMonth.of(2026, 8)
    private val oct = YearMonth.of(2026, 10)
    private val oct10 = LocalDate.of(2026, 10, 10)

    private val plans = mapOf("Claude subscription" to 1200.0, "Breakfast" to 3200.0, "Going out" to 1200.0, "Other" to 0.0)

    private var n = 0
    private fun e(date: String, cat: String, amount: Double, desc: String = "") =
        Entry("k${n++}", LocalDate.parse(date), cat, desc, amount, createdAt = n.toLong())

    private fun income(date: String, amount: Double, source: String = "Salary") = e(date, Calc.INCOME, amount, source)

    private fun summarize(
        entries: List<Entry>, custom: List<CustomCategory> = emptyList(), month: YearMonth = sep,
        plans: Map<String, Double> = this.plans,
    ) = Calc.summarize(entries, custom, month, plans)

    @Test fun addsUpEntriesPerCategoryAndInTotal() {
        val sum = summarize(listOf(e("2026-09-29", "Going out", 175.0), e("2026-09-30", "Going out", 100.0), e("2026-09-30", "Breakfast", 50.0)))
        assertEquals(275.0, sum.categories.first { it.name == "Going out" }.actual, 0.001)
        assertEquals(50.0, sum.categories.first { it.name == "Breakfast" }.actual, 0.001)
        assertEquals(325.0, sum.total.actual, 0.001)
        assertEquals(5600.0, sum.total.planned, 0.001)
    }

    @Test fun statusMatchesTheTrackerRules() {
        assertEquals("OK", Calc.status(1000.0, 799.0, 0.8, 1.0))
        assertEquals("WATCH", Calc.status(1000.0, 800.0, 0.8, 1.0))
        assertEquals("OVER", Calc.status(1000.0, 1000.0, 0.8, 1.0))
        assertEquals("UNPLANNED", Calc.status(0.0, 1.0, 0.8, 1.0))
        assertEquals("OK", Calc.status(0.0, 0.0, 0.8, 1.0))
        val sum = summarize(listOf(e("2026-09-30", "Claude subscription", 1200.0), e("2026-09-30", "Other", 10.0)))
        assertEquals("OVER", sum.categories.first { it.name == "Claude subscription" }.status)
        assertEquals("UNPLANNED", sum.categories.first { it.name == "Other" }.status)
    }

    @Test fun incomeAndSpendingFollowTheMonth() {
        val all = listOf(
            e("2026-09-10", "Breakfast", 200.0), e("2026-08-31", "Breakfast", 999.0),
            income("2026-09-01", 5000.0), income("2026-08-01", 4000.0), income("2026-09-30", 100.0),
        )
        val sum = summarize(all)
        assertEquals(5100.0, sum.incomeReceived, 0.001)
        assertEquals(200.0, sum.total.actual, 0.001)            // August row ignored for this month's spending
        val a = summarize(all, month = aug)
        assertEquals(4000.0, a.incomeReceived, 0.001)
        assertEquals(999.0, a.total.actual, 0.001)
    }

    @Test fun plansDriveStatusAndTotals() {
        val all = listOf(e("2026-09-10", "Breakfast", 900.0))
        assertEquals("OK", summarize(all).categories.first { it.name == "Breakfast" }.status)               // 900 of 3200
        val app = summarize(all, plans = mapOf("breakfast" to 1000.0))                                       // 90%
        val line = app.categories.first { it.name == "Breakfast" }
        assertEquals(1000.0, line.planned, 0.001)
        assertEquals("WATCH", line.status)
        assertEquals(1000.0, app.total.planned, 0.001)
    }

    @Test fun planCanBeSetForACustomCategory() {
        val sum = summarize(emptyList(), listOf(CustomCategory("Books", 0.0)), plans = mapOf("Books" to 250.0))
        assertEquals(250.0, sum.categories.first { it.name == "Books" }.planned, 0.001)
    }

    @Test fun customCategoriesAreIncludedOnceEvenIfTheNameRepeats() {
        val custom = listOf(CustomCategory("Books", 100.0), CustomCategory("books", 5.0), CustomCategory("other", 1.0))
        val sum = summarize(listOf(e("2026-09-30", "Books", 120.0)), custom)
        assertEquals(listOf("Claude subscription", "Breakfast", "Going out", "Other", "Books"), sum.categories.map { it.name })
        assertEquals("OVER", sum.categories.first { it.name == "Books" }.status)
        assertTrue(sum.categories.first { it.name == "Books" }.custom)
        assertEquals(listOf("Claude subscription", "Breakfast", "Going out", "Other", "Books"), Calc.categoryNames(custom))
    }

    @Test fun onlyCategoriesWithAnEmojiAreInTheEmojiMap() {
        val map = Calc.emojiMap(listOf(CustomCategory("Books", 0.0, "📚"), CustomCategory("Gym")))
        assertEquals(mapOf("books" to "📚"), map)
    }

    @Test fun aRenamedBuiltInCategoryTakesTheOldOnesPlace() {
        val row = Calc.editedRow("Breakfast", null, "Morning", 100.0, "🍳")
        assertEquals(CustomCategory("Morning", 100.0, "🍳", replaces = "Breakfast"), row)
        val sum = summarize(listOf(e("2026-09-30", "Morning", 40.0)), listOf(row))
        assertEquals(listOf("Claude subscription", "Going out", "Other", "Morning"), sum.categories.map { it.name })
        assertEquals(listOf("Claude subscription", "Going out", "Other", "Morning"), Calc.categoryNames(listOf(row)))
        assertEquals(40.0, sum.categories.first { it.name == "Morning" }.actual, 0.001)
    }

    @Test fun aBuiltInCategoryGetsItsPlaceBackWithItsOldName() {
        val renamed = CustomCategory("Morning", 0.0, replaces = "Breakfast")
        val row = Calc.editedRow("Morning", renamed, "Brunch", 0.0, "")
        assertEquals("Breakfast", row.replaces)
        val back = Calc.editedRow("Brunch", row, "Breakfast", 0.0, "🍳")
        assertEquals(CustomCategory("Breakfast", 0.0, "🍳"), back)
        assertEquals(Calc.DEFAULT_CATEGORIES, Calc.categoryNames(listOf(back)))
    }

    @Test fun anEmojiOnABuiltInCategoryLeavesItInPlace() {
        val row = Calc.editedRow("Other", null, "Other", 0.0, "📦")
        assertEquals(Calc.DEFAULT_CATEGORIES, Calc.categoryNames(listOf(row)))
        assertEquals(mapOf("other" to "📦"), Calc.emojiMap(listOf(row)))
    }

    @Test fun editingAnAddedCategoryReplacesNothing() {
        assertEquals("", Calc.editedRow("Books", CustomCategory("Books"), "Novels", 0.0, "").replaces)
    }

    @Test fun worksWithNoPlansAtAll() {
        val sum = summarize(listOf(e("2026-09-30", "Breakfast", 40.0)), plans = emptyMap())
        assertEquals(4, sum.categories.size)
        assertEquals(40.0, sum.total.actual, 0.001)
        assertEquals("UNPLANNED", sum.categories.first { it.name == "Breakfast" }.status)
    }

    @Test fun unknownCategoryCountsUnderOther() {
        val sum = summarize(listOf(e("2026-09-30", "Mystery", 25.0)))
        assertEquals(25.0, sum.categories.first { it.name == "Other" }.actual, 0.001)
    }

    @Test fun storedEntriesBecomeDatedEntries() {
        val x = Expense(id = "a", date = "2026-09-30", category = "Income", description = "Salary", amount = 5.0, createdAt = 7L)
        val entry = Calc.entries(listOf(x, x.copy(id = "b", date = "not a date"))).let { it[0] to it[1] }
        assertEquals("a", entry.first.key)
        assertTrue(entry.first.isIncome)
        assertEquals(LocalDate.of(2026, 9, 30), entry.first.date)
        assertNull(entry.second.date)
    }

    @Test fun templatesAreWhatYouRepeat() {
        val rows = listOf(
            e("2026-10-01", "Breakfast", 50.0, "Foul"), e("2026-10-02", "Breakfast", 50.0, "foul"),
            e("2026-10-03", "Breakfast", 50.0, "Foul"), e("2026-10-04", "Going out", 175.0, "Cafe"),
            e("2026-10-05", "Going out", 175.0, "Cafe"), e("2026-10-06", "Going out", 99.0, "Once"),
            e("2026-01-01", "Breakfast", 50.0, "Foul"),   // too old to count
        )
        val t = Calc.templates(rows, oct10, income = false)
        assertEquals(listOf("Foul", "Cafe"), t.map { it.description })        // most repeated first, one-offs left out
        assertEquals(listOf(3, 2), t.map { it.count })
        assertEquals("Foul · 50", t[0].label)
        val inc = Calc.templates(listOf(income("2026-10-01", 5000.0), income("2026-09-20", 5000.0)), oct10, income = true)
        assertEquals(listOf("Salary"), inc.map { it.description })
    }

    private val qnbFrom = listOf(AccountSetting(Accounts.QNB, 1000.0, "2026-09-01"))

    private fun forecast(entries: List<Entry>, today: LocalDate = oct10, accounts: List<AccountSetting> = emptyList()) =
        Calc.forecast(entries, emptyList(), today, plans, accounts = accounts)

    @Test fun safeDailyAmountSpreadsTheAccountTotalOverTheDaysLeft() {
        // Oct has 31 days; on the 10th there are 22 days left including today
        val f = forecast(
            listOf(on(Accounts.QNB, "2026-10-01", Calc.INCOME, 3000.0), on(Accounts.QNB, "2026-10-05", "Breakfast", 600.0)),
            accounts = listOf(AccountSetting(Accounts.QNB, 500.0, "2026-10-01")),
        )
        assertEquals(22, f.daysLeft)
        assertEquals(5600.0 - 600.0, f.remainingPlan, 0.001)         // the plan still has this much unused
        assertEquals(500.0 + 3000.0 - 600.0, f.leftToSpend, 0.001)   // but you can only spend what the accounts hold
        assertEquals((500.0 + 3000.0 - 600.0) / 22, f.safePerDay, 0.001)
    }

    @Test fun leftToSpendIsTheSumOfTheFourAccountBalances() {
        val settings = listOf(
            AccountSetting(Accounts.QNB, 10000.0, "2026-11-01"), AccountSetting(Accounts.HSBC, 250.5, "2026-11-01"),
            AccountSetting(Accounts.CASH, 100.0, "2026-11-10"),
        )
        val all = listOf(
            on(Accounts.QNB, "2026-11-01", Calc.INCOME, 15000.0), transfer("2026-11-02", 3000.0), transfer("2026-11-12", 2000.0, Accounts.QNB, Accounts.CASH),
            on(Accounts.CASH, "2026-11-12", "Breakfast", 150.0), on(Accounts.TELDA, "2026-11-20", "Going out", 300.0),
            on(Accounts.QNB, "2026-10-31", Calc.INCOME, 99999.0),   // before QNB's opening day
            on(null, "2026-11-15", "Going out", 777.0),             // no account: counts nowhere
        )
        val day = LocalDate.of(2026, 11, 25)
        val total = Calc.totalBalance(all, settings, day)
        assertEquals(Calc.balances(all, settings, day).sumOf { it.balance }, total, 0.0)
        assertEquals(10000.0 + 15000 - 3000 - 2000 + 250.5 + 3000 + 100 + 2000 - 150 - 300, total, 0.001)
        // a money move between your own accounts never changes the total
        assertEquals(total, Calc.totalBalance(all + transfer("2026-11-21", 400.0, Accounts.HSBC, Accounts.TELDA), settings, day), 0.001)
        // the forecast and the daily allowance read the same number
        val f = Calc.forecast(all, emptyList(), day, plans, accounts = settings)
        assertEquals(total, f.leftToSpend, 0.0)
        assertEquals(total / 6, f.safePerDay, 0.001)
    }

    @Test fun nothingCarriesOverBetweenMonths() {
        // the same account total whichever month the spending was in, and no month-end decision exists to change it
        val all = listOf(on(Accounts.QNB, "2026-09-10", "Going out", 100.0), on(Accounts.QNB, "2026-10-02", "Going out", 100.0))
        val f = forecast(all, accounts = qnbFrom)
        assertEquals(800.0, f.leftToSpend, 0.001)
        assertEquals(800.0 / 22, f.safePerDay, 0.001)
        assertEquals(100.0, summarize(all, month = oct).total.actual, 0.001)   // spending stays monthly
    }

    @Test fun anOverdrawnTotalHasNothingSafeToSpend() {
        val f = forecast(listOf(on(Accounts.CASH, "2026-10-02", "Other", 9000.0)))
        assertEquals(-9000.0, f.leftToSpend, 0.001)
        assertEquals(0.0, f.safePerDay, 0.0)
        assertEquals(0.0, f.remainingPlan, 0.0)
    }

    @Test fun totalAsOfCountsOnlyEntriesUpToThatDayAndOpeningDaysReached() {
        val settings = listOf(AccountSetting(Accounts.QNB, 1000.0, "2026-09-05"), AccountSetting(Accounts.CASH, 200.0, "2026-10-01"))
        val all = listOf(
            on(Accounts.QNB, "2026-09-01", "Going out", 50.0),     // before QNB's opening day: ignored
            on(Accounts.QNB, "2026-09-20", "Going out", 100.0),
            on(Accounts.QNB, "2026-10-15", Calc.INCOME, 500.0),
            on(Accounts.CASH, "2026-10-20", "Breakfast", 30.0),
            on(Accounts.CASH, "2026-11-02", "Breakfast", 70.0),
        )
        assertEquals(900.0, Calc.totalAsOf(all, settings, LocalDate.of(2026, 9, 30))!!, 0.001)    // Cash not open yet
        assertEquals(900.0 + 200 + 500 - 30, Calc.totalAsOf(all, settings, LocalDate.of(2026, 10, 31))!!, 0.001)
        assertEquals(900.0 + 500 + 200 - 30 - 70, Calc.totalAsOf(all, settings, LocalDate.of(2026, 11, 30))!!, 0.001)
        assertEquals(Calc.totalBalance(all, settings, LocalDate.of(2026, 11, 30)), Calc.totalAsOf(all, settings, LocalDate.of(2026, 11, 30))!!, 0.0)
        assertNull(Calc.totalAsOf(all, settings, LocalDate.of(2026, 9, 4)))        // before the earliest opening day
    }

    @Test fun historyShowsTheAccountTotalAtEachMonthEnd() {
        val settings = listOf(AccountSetting(Accounts.QNB, 1000.0, "2026-09-01"))
        val all = listOf(on(Accounts.QNB, "2026-09-10", "Breakfast", 300.0), on(Accounts.QNB, "2026-10-02", "Going out", 50.0))
        val h = Calc.history(all, emptyList(), oct, count = 3, plans = plans, accounts = settings)
        assertEquals(listOf(aug, sep, oct), h.map { it.month })
        assertNull(h[0].left)                       // August ended before the earliest opening day
        assertEquals(700.0, h[1].left!!, 0.001)
        assertEquals(650.0, h[2].left!!, 0.001)
        val bounds = MonthBounds().withStart(oct, LocalDate.of(2026, 9, 25))!!   // October starts early, so September ends on the 24th
        val early = Calc.history(all, emptyList(), oct, count = 2, plans = plans, bounds = bounds, accounts = settings)
        assertEquals(700.0, early[0].left!!, 0.001)
    }

    @Test fun hasOpeningBalancesOnlyOnceOneIsSet() {
        val none = Calc.balances(listOf(on(Accounts.CASH, "2026-10-02", "Other", 21.0)), emptyList(), oct10)
        assertEquals(false, Calc.hasOpeningBalances(none))
        val some = Calc.balances(emptyList(), listOf(AccountSetting(Accounts.QNB, 5.0, "2026-10-01")), oct10)
        assertEquals(true, Calc.hasOpeningBalances(some))
    }

    @Test fun aSubscriptionPaidEarlyIsNotProjectedAsADailyHabit() {
        val f = forecast(listOf(e("2026-10-01", "Claude subscription", 1200.0), e("2026-10-02", "Breakfast", 100.0)))
        // Claude: one big entry (>= half of its 1200 plan) is a one-off, so it stays at 1200
        // Breakfast: 100 so far over 10 days, 21 days to go: 100 + 10/day * 21 = 310; everything else 0
        assertEquals(1200.0 + 310.0, f.projectedTotal!!, 0.001)
    }

    @Test fun fasterThanPlanIsFlaggedBeforeItGoesOver() {
        // Going out: plan 1200, spent 700 in the first 10 days at 70/day: on pace for 700 + 70*21 = 2170
        val f = forecast((1..10).map { e("2026-10-%02d".format(it), "Going out", 70.0) })
        assertEquals(listOf("Going out"), f.atRisk.map { it.name })
        assertEquals(2170.0, f.atRisk[0].projected, 0.001)
    }

    @Test fun noProjectionsInTheFirstDays() {
        val f = forecast(emptyList(), LocalDate.of(2026, 10, 3))
        assertNull(f.projectedTotal)
        assertTrue(f.atRisk.isEmpty())
        assertEquals(29, f.daysLeft)
    }

    @Test fun historyListsTheLastMonthsOldestFirst() {
        val all = listOf(e("2026-08-10", "Breakfast", 100.0), e("2026-09-10", "Breakfast", 300.0), e("2026-10-02", "Going out", 50.0), income("2026-09-01", 5000.0))
        val h = Calc.history(all, emptyList(), oct, count = 3, plans = plans)
        assertEquals(listOf(aug, sep, oct), h.map { it.month })
        assertEquals(listOf(100.0, 300.0, 50.0), h.map { it.spent })
        assertEquals(listOf(0.0, 5000.0, 0.0), h.map { it.income })
    }

    // ---- accounts and transfers --------------------------------------------------------------------------------

    private fun on(account: String?, date: String, cat: String, amount: Double, to: String? = null) =
        Entry("k${n++}", LocalDate.parse(date), cat, "", amount, createdAt = n.toLong(), account = account, toAccount = to)

    private fun transfer(date: String, amount: Double, from: String = Accounts.QNB, to: String = Accounts.HSBC) =
        on(from, date, Calc.TRANSFER, amount, to)

    @Test fun transfersAreNeitherSpendingNorIncome() {
        val base = listOf(income("2026-09-01", 5000.0), e("2026-09-10", "Breakfast", 200.0))
        val all = base + transfer("2026-09-05", 3000.0) + transfer("2026-08-20", 999.0)
        val with = summarize(all)
        val without = summarize(base)
        assertEquals(without.total.actual, with.total.actual, 0.001)
        assertEquals(without.incomeReceived, with.incomeReceived, 0.001)
        assertEquals(without.categories.map { it.status }, with.categories.map { it.status })
        // a transfer is not an orphan that lands in Other
        assertEquals(0.0, with.categories.first { it.name == "Other" }.actual, 0.001)
    }

    @Test fun transfersStayOutOfForecastTemplatesAndHistory() {
        val spending = (1..10).map { e("2026-10-%02d".format(it), "Going out", 70.0) }
        val transfers = (1..10).map { transfer("2026-10-%02d".format(it), 500.0) }
        val f = forecast(spending + transfers)
        val g = forecast(spending)
        assertEquals(g.projectedTotal!!, f.projectedTotal!!, 0.001)
        assertEquals(g.leftToSpend, f.leftToSpend, 0.001)
        assertEquals(g.safePerDay, f.safePerDay, 0.001)
        assertTrue(Calc.templates(transfers, oct10, income = false).isEmpty())
        assertTrue(Calc.templates(transfers, oct10, income = true).isEmpty())
        val h = Calc.history(spending + transfers, emptyList(), oct, count = 2, plans = plans)
        assertEquals(listOf(0.0, 700.0), h.map { it.spent })
        assertEquals(listOf(0.0, 0.0), h.map { it.income })
    }

    @Test fun templatesKeepTheirAccount() {
        val rows = listOf(
            on(Accounts.CASH, "2026-10-01", "Breakfast", 60.0), on(Accounts.TELDA, "2026-10-05", "Breakfast", 60.0),
        )
        assertEquals(Accounts.TELDA, Calc.templates(rows, oct10, income = false).single().account)
    }

    @Test fun balancesAddEverythingFromTheOpeningDay() {
        val settings = listOf(
            AccountSetting(Accounts.QNB, 10000.0, "2026-11-01"),
            AccountSetting(Accounts.HSBC, 0.0, "2026-11-01"),
            AccountSetting(Accounts.CASH, 100.0, "2026-11-10"),
        )
        val all = listOf(
            on(Accounts.QNB, "2026-11-01", Calc.INCOME, 15000.0),           // salary into QNB
            on(Accounts.QNB, "2026-10-31", Calc.INCOME, 99999.0),           // before the opening day
            transfer("2026-11-02", 3000.0, Accounts.QNB, Accounts.HSBC),    // QNB -> HSBC
            transfer("2026-11-12", 2000.0, Accounts.QNB, Accounts.CASH),    // QNB -> Cash (ATM)
            transfer("2026-11-05", 500.0, Accounts.QNB, Accounts.CASH),     // before Cash's opening day: only QNB moves
            on(Accounts.HSBC, "2026-11-03", "Going out", 1200.5),
            on(Accounts.CASH, "2026-11-12", "Breakfast", 150.0),
            on(Accounts.TELDA, "2026-11-20", "Going out", 300.0),
            on(null, "2026-11-15", "Going out", 777.0),                     // from before accounts: moves nothing
        )
        val b = Calc.balances(all, settings, LocalDate.of(2026, 11, 1))
        assertEquals(Accounts.ALL, b.map { it.name })
        assertEquals(listOf(true, false, false, false), b.map { it.hub })
        assertEquals(10000.0 + 15000 - 3000 - 2000 - 500, b[0].balance, 0.001)
        assertEquals(3000.0 - 1200.5, b[1].balance, 0.001)
        assertEquals(-300.0, b[2].balance, 0.001)                             // Telda had no row: 0 from the earliest entry
        assertEquals(LocalDate.of(2026, 10, 31), b[2].openingDay)
        assertEquals(100.0 + 2000 - 150, b[3].balance, 0.001)
    }

    @Test fun entriesOfAnAccountIncludeTransfersInAndOut() {
        val all = listOf(transfer("2026-11-02", 10.0, Accounts.QNB, Accounts.CASH), on(Accounts.CASH, "2026-11-03", "Other", 5.0), on(Accounts.QNB, "2026-11-03", "Other", 5.0))
        assertEquals(2, Calc.entriesOf(all, Accounts.CASH).size)
        assertEquals(2, Calc.entriesOf(all, Accounts.QNB).size)
        assertEquals(0, Calc.entriesOf(all, Accounts.TELDA).size)
    }
}
