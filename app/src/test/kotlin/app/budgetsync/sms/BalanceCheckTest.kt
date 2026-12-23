package app.budgetsync.sms

import app.budgetsync.data.Calc
import app.budgetsync.data.Expense
import app.budgetsync.data.PendingSms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class BalanceCheckTest {
    private val zone = ZoneId.of("Africa/Cairo")
    private val day = LocalDate.of(2026, 12, 7)
    private val at = day.atTime(14, 0).atZone(zone).toInstant().toEpochMilli()

    private fun card(key: String, amount: Double, account: String?, incoming: Boolean = false, kind: String = PendingSms.KIND_NORMAL,
                     toAccount: String? = null, matched: String? = null, status: String = PendingSms.PENDING) =
        PendingSms(key, "QNB", amount, "", at, status = status, incoming = incoming, kind = kind, account = account,
            toAccount = toAccount, matchedExpenseId = matched)

    private fun saved(id: String, amount: Double, account: String?, category: String = "Other", source: String = Expense.SOURCE_MANUAL,
                      date: LocalDate = day) = Expense(id, date.toString(), category, "", amount, account = account, source = source)

    // ---- reading the balance -----------------------------------------------------------------------------------

    @Test fun readsTheUsualBalanceWordings() {
        assertEquals(5000.0, SmsParser.findBalance("Your account was debited with LE 1,200 at Amazon. Balance: LE 5,000")!!, 0.001)
        assertEquals(4000.0, SmsParser.findBalance("Available balance EGP 4,000. You paid EGP 90 at Uber")!!, 0.001)
        assertEquals(6200.0, SmsParser.findBalance("credited with EGP 1,500.00 via IPN. Available balance EGP 6,200.00")!!, 0.001)
        assertEquals(950.5, SmsParser.findBalance("You spent EGP 49.50 at Talabat. Your new balance is 950.50 EGP")!!, 0.001)
        assertEquals(1234.56, SmsParser.findBalance("Purchase EGP 10 at X. Avl Bal: EGP 1,234.56")!!, 0.001)
        assertEquals(-200.0, SmsParser.findBalance("Debited EGP 300. Balance: EGP -200")!!, 0.001)
    }

    @Test fun readsArabicBalances() {
        assertEquals(1500.0, SmsParser.findBalance("تم خصم 250 جنيه من حسابك لدى المتجر. رصيدك الحالي 1,500 جنيه")!!, 0.001)
        assertEquals(820.25, SmsParser.findBalance("عملية شراء بمبلغ 30 ج.م. الرصيد المتاح: ج.م ٨٢٠٫٢٥")!!, 0.001)
    }

    @Test fun noBalanceWhenTheFigureIsSomethingElse() {
        assertNull(SmsParser.findBalance("Purchase of EGP 250.50 at SAMPLE MARKET on 12/09 with card ending 1234"))
        assertNull(SmsParser.findBalance("Your Telda balance has been topped up with EGP 500"))
        assertNull(SmsParser.findBalance("Balance on 28/11/2026 for account **1234"))
        assertNull(SmsParser.findBalance("Purchase EGP 100 at X. Available limit EGP 9,000"))
    }

    @Test fun spendingCarriesTheBalanceAndTheAmountStaysTheSpending() {
        val p = SmsParser.parse("Your account was debited with LE 1,200 at Amazon. Balance: LE 5,000")!!
        assertEquals(1200.0, p.amount, 0.001)
        assertEquals(5000.0, p.balance!!, 0.001)
        assertNull(SmsParser.parse("Purchase of EGP 250.50 at SAMPLE MARKET")!!.balance)
    }

    // ---- comparing -----------------------------------------------------------------------------------------------

    @Test fun compareRaisesFlagsOrLeavesAlone() {
        assertEquals(BalanceCheck.Result.Raise(120.0), BalanceCheck.compare(1120.0, 1000.0))
        assertEquals(BalanceCheck.Result.Missing(250.5), BalanceCheck.compare(749.5, 1000.0))
        assertEquals(BalanceCheck.Result.Same, BalanceCheck.compare(1000.5, 1000.0))      // within the tolerance
        assertEquals(BalanceCheck.Result.Same, BalanceCheck.compare(999.0, 1000.0))
    }

    @Test fun onlyRecentMessagesAreCompared() {
        assertTrue(BalanceCheck.fresh(at, at + 60_000))
        assertFalse(BalanceCheck.fresh(at, at + 2 * 3600_000L))                            // an inbox look-back
    }

    @Test fun theWaitingMessageItselfCounts() {
        // app says 1,000 before the purchase; the bank says 900 after a 100 purchase that is still waiting: nothing is off
        val waiting = listOf(card("a", 100.0, "Main account"))
        val expected = 1000.0 + BalanceCheck.waitingEffect("Main account", waiting, emptyList(), zone)
        assertEquals(BalanceCheck.Result.Same, BalanceCheck.compare(900.0, expected))
    }

    @Test fun aCardWaitingForItsAmountMayBeTheGap() {
        assertTrue(BalanceCheck.hasUnknownSpending("Telda", listOf(card("a", 0.0, "telda"))))
        assertFalse(BalanceCheck.hasUnknownSpending("Main account", listOf(card("a", 0.0, "Telda"))))
        assertFalse(BalanceCheck.hasUnknownSpending("Telda", listOf(card("a", 50.0, "Telda"), card("b", 0.0, "Telda", status = PendingSms.DISMISSED))))
    }

    @Test fun waitingEffectFollowsEachKindOfCard() {
        val expense = saved("e1", 70.0, "Main account", source = Expense.SOURCE_SMS)
        val pending = listOf(
            card("spend", 100.0, "Main account"),
            card("in", 500.0, "Main account", incoming = true),
            card("cash", 200.0, "Main account", kind = PendingSms.KIND_TRANSFER, toAccount = "Cash"),
            card("toMain", 40.0, "Savings", kind = PendingSms.KIND_TRANSFER, toAccount = "Main account"),
            card("rev", 70.0, "Main account", kind = PendingSms.KIND_REVERSAL, matched = "e1"),
            card("miss", 30.0, "Main account", kind = PendingSms.KIND_MISSING),
            card("other", 999.0, "Savings"),
            card("done", 999.0, "Main account", status = PendingSms.CONFIRMED),
        )
        assertEquals(-100.0 + 500 - 200 + 40 + 70 - 30, BalanceCheck.waitingEffect("Main account", pending, listOf(expense), zone), 0.001)
        assertEquals(-999.0 - 40, BalanceCheck.waitingEffect("Savings", pending, listOf(expense), zone), 0.001)
    }

    @Test fun aMessageAlreadyTypedInByHandIsNotCountedTwice() {
        val pending = listOf(card("a", 100.0, "Main account"))
        // typed in by hand: the app's balance already has it
        assertEquals(0.0, BalanceCheck.waitingEffect("Main account", pending, listOf(saved("m", 100.0, "Main account")), zone), 0.001)
        // saved from another bank message (two coffees of the same price): still counted
        assertEquals(-100.0, BalanceCheck.waitingEffect("Main account", pending, listOf(saved("s", 100.0, "Main account", source = Expense.SOURCE_SMS)), zone), 0.001)
        // a different account or an old one: still counted
        assertEquals(-100.0, BalanceCheck.waitingEffect("Main account", pending, listOf(saved("h", 100.0, "Savings")), zone), 0.001)
        assertEquals(-100.0, BalanceCheck.waitingEffect("Main account", pending, listOf(saved("o", 100.0, "Main account", date = day.minusDays(5))), zone), 0.001)
        // one typed-in entry covers only one waiting message
        val two = listOf(card("a", 100.0, "Main account"), card("b", 100.0, "Main account"))
        assertEquals(-100.0, BalanceCheck.waitingEffect("Main account", two, listOf(saved("m", 100.0, "Main account")), zone), 0.001)
    }

    private fun typedMove(id: String, amount: Double, from: String?, to: String?, createdAt: Long = 0) =
        Expense(id, day.toString(), Calc.TRANSFER, "", amount, createdAt = createdAt, account = from, toAccount = to)

    private fun effect(pending: List<PendingSms>, vararg typed: Expense) = BalanceCheck.waitingEffect("Main account", pending, typed.toList(), zone)

    @Test fun aSplitTypedInByHandIsTheOnePaymentTheBankSaw() {
        val paid = listOf(card("a", 300.0, "Main account"))
        val mine = saved("mine", 150.0, "Main account").copy(createdAt = 1_000)
        assertEquals(0.0, effect(paid, mine, typedMove("f", 150.0, "Main account", null, 1_005)), 0.001)
        assertEquals(0.0, effect(paid, mine.copy(amount = 100.0), typedMove("f", 100.0, "Main account", null, 1_005), typedMove("g", 100.0, "Main account", null, 1_010)), 0.001)
        // entries made at different times, or with no friend's share among them, are separate payments
        assertEquals(-300.0, effect(paid, mine, typedMove("f", 150.0, "Main account", null, 60_000)), 0.001)
        assertEquals(-300.0, effect(paid, mine, saved("other", 150.0, "Main account").copy(createdAt = 1_005)), 0.001)
        // a payment of only one share is not the split
        assertEquals(-150.0, effect(listOf(card("b", 150.0, "Main account")), mine, typedMove("f", 150.0, "Main account", null, 1_005)), 0.001)
    }

    @Test fun loansPaybacksAndTransfersTypedInByHandAreNotCountedTwice() {
        val out = listOf(card("a", 500.0, "Main account"))
        val back = listOf(card("a", 500.0, "Main account", incoming = true))
        assertEquals(0.0, effect(out, typedMove("lent", 500.0, "Main account", null)), 0.001)
        assertEquals(0.0, effect(out, typedMove("own", 500.0, "Main account", "Savings")), 0.001)
        assertEquals(0.0, effect(back, typedMove("paidBack", 500.0, null, "Main account")), 0.001)
        // the wrong direction is something else
        assertEquals(500.0, effect(back, typedMove("lent", 500.0, "Main account", null)), 0.001)
        // a cash withdrawal typed in before the bank's message
        val atm = listOf(card("a", 200.0, "Main account", kind = PendingSms.KIND_TRANSFER, toAccount = "Cash"))
        assertEquals(0.0, effect(atm, typedMove("cash", 200.0, "Main account", "Cash")), 0.001)
        assertEquals(-200.0, effect(atm), 0.001)
    }
}
