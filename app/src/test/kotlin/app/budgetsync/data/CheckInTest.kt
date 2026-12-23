package app.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CheckInTest {
    private val zone = ZoneId.of("Africa/Cairo")
    private val today = LocalDate.of(2026, 12, 23)
    private val week = CheckIn.week(today)

    private fun entry(key: String, date: LocalDate, account: String? = "Bank", source: String = Expense.SOURCE_SMS, category: String = "Other") =
        Entry(key, date, category, "", 50.0, account = account, source = source)

    private fun item(key: String, amount: Double, daysAgo: Long = 1, status: String = PendingSms.DISMISSED, kind: String = PendingSms.KIND_NORMAL) =
        PendingSms(key, "Bank", amount, "", today.minusDays(daysAgo).atTime(12, 0).atZone(zone).toInstant().toEpochMilli(), status = status, kind = kind)

    private fun account(balance: Double, name: String = "Bank") = AccountBalance(name, true, 0.0, today, balance)

    @Test fun weekIsTheLastSevenDays() {
        assertEquals(LocalDate.of(2026, 12, 17), week.start)
        assertEquals(today, week.endInclusive)
    }

    @Test fun dueAfterSevenDays() {
        assertTrue(CheckIn.due(null, today))
        assertTrue(CheckIn.due(today.minusDays(7), today))
        assertFalse(CheckIn.due(today.minusDays(6), today))
        assertFalse(CheckIn.due(today, today))
    }

    @Test fun messagesAreOnlyTheWeeksSmsAndTelda() {
        val list = listOf(
            entry("sms", today.minusDays(6)), entry("telda", today, source = Expense.SOURCE_TELDA),
            entry("old", today.minusDays(7)), entry("typed", today, source = Expense.SOURCE_MANUAL),
        )
        assertEquals(listOf("telda", "sms"), CheckIn.fromMessages(list, week).map { it.key })
    }

    @Test fun cashIsSpendingFromCashOnly() {
        val list = listOf(
            entry("lunch", today, "cash", Expense.SOURCE_MANUAL), entry("card", today),
            entry("in", today, "Cash", category = Calc.INCOME), entry("moved", today, "Cash", category = Calc.TRANSFER),
            entry("old", today.minusDays(9), "Cash"),
        )
        assertEquals(listOf("lunch"), CheckIn.cashSpending(list, "Cash", week).map { it.key })
    }

    @Test fun dismissedLeavesOutWhatTheAppPutAway() {
        val items = listOf(
            item("mine", 75.0), item("old", 76.0, daysAgo = 9), item("waiting", 77.0, status = PendingSms.PENDING),
            item("half", 500.0), item("move", 500.0, status = PendingSms.CONFIRMED, kind = PendingSms.KIND_TRANSFER),
            item("reversed", 90.0, daysAgo = 2), item("rev", 90.0, kind = PendingSms.KIND_REVERSAL),
            item("gap", 12.0, kind = PendingSms.KIND_MISSING),
        )
        assertEquals(listOf("mine"), CheckIn.dismissed(items, week, zone).map { it.key })
    }

    @Test fun aReversalDoesNotExplainALaterPayment() {
        val items = listOf(item("rev", 90.0, daysAgo = 3, kind = PendingSms.KIND_REVERSAL), item("again", 90.0, daysAgo = 1))
        assertEquals(listOf("again"), CheckIn.dismissed(items, week, zone).map { it.key })
    }

    @Test fun aBalanceIsUntickedWhenItChanges() {
        val p = CheckInProgress(balances = mapOf("Bank" to 10_050L))
        assertTrue(p.balanceOk(account(100.50)))
        assertTrue(p.balanceOk(account(100.1 + 0.4)))   // rounding noise is not a change
        assertFalse(p.balanceOk(account(99.0)))
    }

    @Test fun countsTheStepsDone() {
        val all = CheckInProgress(true, true, mapOf("Bank" to 10_000L))
        val accounts = listOf(account(100.0))
        assertEquals(3, all.done(waiting = 0, hasCash = true, accounts = accounts))
        assertEquals(2, all.done(waiting = 1, hasCash = true, accounts = accounts))
        assertEquals(2, all.done(waiting = 0, hasCash = false, accounts = accounts))
        assertEquals(2, all.done(waiting = 0, hasCash = true, accounts = accounts + account(5.0, "Wallet")))
    }
}
