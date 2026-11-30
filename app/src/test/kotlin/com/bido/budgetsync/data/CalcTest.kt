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
        plans: Map<String, Double> = this.plans, closings: List<Closing> = emptyList(),
    ) = Calc.summarize(entries, custom, month, plans, closings)

    private fun close(month: YearMonth, reset: Boolean) = Closing(month, reset)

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

    @Test fun incomeAndLeftAfterSpendingFollowTheMonth() {
        val all = listOf(
            e("2026-09-10", "Breakfast", 200.0), e("2026-08-31", "Breakfast", 999.0),
            income("2026-09-01", 5000.0), income("2026-08-01", 4000.0), income("2026-09-30", 100.0),
        )
        val sum = summarize(all)
        assertEquals(5100.0, sum.incomeReceived, 0.001)
        assertEquals(200.0, sum.total.actual, 0.001)            // August row ignored for this month's spending
        assertEquals(4000.0 - 999.0, sum.carriedIn, 0.001)      // but August's leftover carries in
        assertEquals(3001.0 + 5100.0 - 200.0, sum.left, 0.001)
        val a = summarize(all, month = aug)
        assertEquals(4000.0, a.incomeReceived, 0.001)
        assertEquals(999.0, a.total.actual, 0.001)
        assertEquals(4000.0 - 999.0, a.left, 0.001)
    }

    @Test fun startingAtZeroDropsWhatWasLeftOver() {
        val all = listOf(e("2026-08-10", "Breakfast", 1000.0), e("2026-09-05", "Breakfast", 200.0), income("2026-08-01", 5000.0), income("2026-09-01", 3000.0))
        assertEquals(4000.0 + 3000.0 - 200.0, summarize(all).left, 0.001)
        val reset = summarize(all, closings = listOf(close(aug, true)))
        assertEquals(0.0, reset.carriedIn, 0.001)
        assertEquals(3000.0 - 200.0, reset.left, 0.001)
        assertEquals(6800.0, summarize(all, closings = listOf(close(aug, false))).left, 0.001)
    }

    @Test fun anOverspentMonthCarriesItsShortfallUnlessStartedAtZero() {
        val all = listOf(e("2026-08-10", "Going out", 700.0), income("2026-08-01", 500.0, "Allowance"), income("2026-09-01", 500.0, "Allowance"))
        assertEquals(500.0 - 700.0 + 500.0, summarize(all).left, 0.001)
        assertEquals(500.0, summarize(all, closings = listOf(close(aug, true))).left, 0.001)
    }

    @Test fun aDecisionOnlyAffectsTheMonthAfterItAndTheOnesThatFollow() {
        val all = listOf(income("2026-08-01", 1000.0), income("2026-09-01", 1000.0), income("2026-10-01", 1000.0))
        assertEquals(3000.0, summarize(all, month = oct).left, 0.001)
        assertEquals(2000.0, summarize(all, month = oct, closings = listOf(close(aug, true))).left, 0.001)
        assertEquals(1000.0, summarize(all, month = oct, closings = listOf(close(sep, true))).left, 0.001)
        assertEquals(1000.0, summarize(all, month = aug, closings = listOf(close(aug, true))).left, 0.001)
    }

    @Test fun theEarliestUnclosedMonthWithMoneyInItIsAsked() {
        val all = listOf(e("2026-08-10", "Breakfast", 100.0), income("2026-08-01", 1000.0), income("2026-09-01", 500.0))
        val first = Calc.pendingClose(all, emptyList(), oct)!!
        assertEquals(aug, first.month)
        assertEquals(900.0, first.balance, 0.001)
        val second = Calc.pendingClose(all, listOf(close(aug, false)), oct)!!
        assertEquals(sep, second.month)
        assertEquals(1400.0, second.balance, 0.001)
        assertEquals(500.0, Calc.pendingClose(all, listOf(close(aug, true)), oct)!!.balance, 0.001)
        assertNull(Calc.pendingClose(all, listOf(close(aug, false), close(sep, false)), oct))
        assertNull(Calc.pendingClose(all, emptyList(), sep.minusMonths(1)))
    }

    @Test fun monthsWithNothingInThemAreNotAsked() {
        val p = Calc.pendingClose(listOf(income("2026-06-01", 1000.0)), listOf(close(YearMonth.of(2026, 6), false)), oct)
        assertNull(p)   // July to September are empty; June was decided
        val zero = listOf(e("2026-06-05", "Breakfast", 1000.0), income("2026-06-01", 1000.0))
        assertNull(Calc.pendingClose(zero, emptyList(), YearMonth.of(2026, 7)))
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

    @Test fun closingsAreReadFromTheStoredRows() {
        val rows = listOf(MonthClosing("2026-08", reset = true, invested = 10.0, splurged = 5.0), MonthClosing("junk", false, 0.0, 0.0))
        val c = Calc.closings(rows)
        assertEquals(1, c.size)
        assertEquals(aug, c[0].month)
        assertTrue(c[0].reset)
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

    private fun forecast(entries: List<Entry>, today: LocalDate = oct10, closings: List<Closing> = emptyList()) =
        Calc.forecast(entries, emptyList(), today, plans, closings)

    @Test fun safeDailyAmountSpreadsWhatIsLeftOverTheDaysLeft() {
        // Oct has 31 days; on the 10th there are 22 days left including today
        val f = forecast(listOf(income("2026-10-01", 3000.0), e("2026-10-05", "Breakfast", 600.0)))
        assertEquals(22, f.daysLeft)
        assertEquals(5600.0 - 600.0, f.remainingPlan, 0.001)         // the plan still has this much unused
        assertEquals(3000.0 - 600.0, f.leftToSpend, 0.001)           // but you can only spend what you've received
        assertEquals((3000.0 - 600.0) / 22, f.safePerDay, 0.001)
    }

    @Test fun carriedMoneyCountsTowardTheDailyAllowance() {
        val all = listOf(income("2026-09-01", 1000.0), e("2026-09-10", "Breakfast", 100.0))
        val f = forecast(all)
        assertEquals(900.0, f.leftToSpend, 0.001)
        assertEquals(900.0 / 22, f.safePerDay, 0.001)
        val g = forecast(all, closings = listOf(Closing(sep, reset = true)))
        assertEquals(0.0, g.leftToSpend, 0.001)
        assertEquals(0.0, g.safePerDay, 0.0)
    }

    @Test fun anOverspentMonthHasNothingSafeToSpend() {
        val f = forecast(listOf(e("2026-10-02", "Other", 9000.0)))
        assertEquals(0.0, f.safePerDay, 0.0)
        assertEquals(0.0, f.remainingPlan, 0.0)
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
        assertEquals(without.left, with.left, 0.001)
        assertEquals(without.carriedIn, with.carriedIn, 0.001)
        assertEquals(without.categories.map { it.status }, with.categories.map { it.status })
        // a transfer is not an orphan that lands in Other
        assertEquals(0.0, with.categories.first { it.name == "Other" }.actual, 0.001)
        assertNull("a month with only a transfer needs no decision", Calc.pendingClose(all, emptyList(), sep))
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
