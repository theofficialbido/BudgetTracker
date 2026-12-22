package app.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SampleDataTest {
    private fun check(today: LocalDate) {
        val b = SampleData.build(today)
        val entries = Calc.entries(b.expenses)
        assertTrue(b.expenses.size >= 25)
        assertEquals(b.expenses.size, b.expenses.map { it.id }.toSet().size)
        assertTrue(b.expenses.all { it.id.startsWith(SampleData.ID_PREFIX) })
        assertTrue(b.pending.all { it.key.startsWith(SampleData.KEY_PREFIX) })
        assertEquals(1, entries.count { it.isTransfer })
        // nothing is dated in the future, and only this and last month are used
        val first = today.withDayOfMonth(1).minusMonths(1)
        assertTrue(entries.all { it.date!! <= today && it.date >= first })
        // every spending category is one that exists
        assertTrue(entries.filter { it.isSpending }.all { it.category in Calc.DEFAULT_CATEGORIES })
        assertEquals(1, b.accounts.count { it.hub })
        val total = Calc.totalBalance(entries, b.accounts, today)
        assertTrue("left to spend $total", total > 50_000)
        Calc.balances(entries, b.accounts, today).forEach { assertTrue("${it.name} ${it.balance}", it.balance > 0) }
    }

    @Test fun entriesConfirmedFromSampleItemsAreSampleData() {
        val b = SampleData.build(LocalDate.of(2026, 3, 18))
        assertTrue(b.pending.all { SampleData.entryId(it.key).startsWith(SampleData.ID_PREFIX) })
        assertFalse(SampleData.entryId("QNB|1760000000000|42").startsWith(SampleData.ID_PREFIX))
    }

    @Test fun sampleBalancesAreRecognisedUnderANewName() {
        val b = SampleData.build(LocalDate.of(2026, 3, 18))
        val day = b.accounts.first().openingDay
        assertTrue(b.accounts.all { SampleData.hasSampleOpening(it, "") })
        assertTrue(b.accounts.all { SampleData.hasSampleOpening(it.copy(name = "My bank"), day) })
        // a balance or a day of the user's own is left alone
        assertFalse(SampleData.hasSampleOpening(b.accounts[0].copy(openingBalance = 900.0), day))
        assertFalse(SampleData.hasSampleOpening(b.accounts[0].copy(name = "My bank", openingDay = "2026-03-10"), day))
        assertFalse(SampleData.hasSampleOpening(b.accounts[0].copy(name = "My bank"), ""))
    }

    @Test fun midMonth() = check(LocalDate.of(2026, 3, 18))
    @Test fun firstOfMonth() = check(LocalDate.of(2026, 3, 1))
    @Test fun afterShortMonth() = check(LocalDate.of(2026, 3, 31))
    @Test fun yearStart() = check(LocalDate.of(2027, 1, 2))
}
