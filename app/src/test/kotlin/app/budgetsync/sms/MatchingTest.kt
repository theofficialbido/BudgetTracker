package app.budgetsync.sms

import app.budgetsync.data.AccountSetting
import app.budgetsync.data.Accounts
import app.budgetsync.data.Calc
import app.budgetsync.data.Expense
import app.budgetsync.data.PendingSms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class MatchingTest {
    private companion object {
        const val MAIN = "Main account"
        const val SAVINGS = "Savings"
        const val CARD = "Sample Card"
    }

    @Before fun accounts() {
        Accounts.use(listOf(MAIN, SAVINGS, CARD, Accounts.CASH).mapIndexed { i, name -> AccountSetting(name, 0.0, "2026-11-01", position = i, hub = i == 0) })
    }

    private val zone = ZoneOffset.UTC
    private val day = 24 * 3600 * 1000L
    private val now = LocalDate.of(2026, 11, 30).atTime(12, 0).toInstant(zone).toEpochMilli()

    private fun item(
        key: String, amount: Double, ago: Long, sender: String = "QNB", merchant: String = "", incoming: Boolean = false,
        status: String = PendingSms.PENDING, account: String? = null, sent: Boolean = false, kind: String = PendingSms.KIND_NORMAL,
    ) = PendingSms(key, sender, amount, merchant, now - ago, status, incoming = incoming, account = account, sent = sent, kind = kind)

    private fun expense(id: String, amount: Double, date: String, category: String = "Dining out", account: String? = null, place: String = "", createdAt: Long = 0) =
        Expense(id, date, category, "", amount, createdAt, account = account, place = place)

    private fun reversal(amount: Double, pending: List<PendingSms>, expenses: List<Expense> = emptyList(), sender: String = "QNB", merchant: String = "", account: String? = null) =
        ReversalMatch.find(amount, sender, account, merchant, now, pending, expenses, zone)

    // ---- reversals -----------------------------------------------------------------------------------------------

    @Test fun reversalTakesBackTheWaitingItemWithTheSameAmountToThePiastre() {
        val r = reversal(500.0, listOf(item("a", 500.01, day), item("b", 500.0, 2 * day), item("c", 499.99, day)))
        assertEquals("b", (r as ReversalMatch.Result.Waiting).item.key)
    }

    @Test fun reversalIgnoresIncomingDoneAndOldItems() {
        val r = reversal(
            500.0,
            listOf(
                item("in", 500.0, day, incoming = true),
                item("done", 500.0, day, status = PendingSms.CONFIRMED),
                item("old", 500.0, 15 * day),
            ),
        )
        assertEquals(ReversalMatch.Result.None, r)
    }

    @Test fun reversalPrefersSameSenderThenMerchantThenNewest() {
        val pending = listOf(
            item("other-bank-newest", 200.0, 1 * day, sender = "HSBC"),
            item("same-sender-old", 200.0, 5 * day, sender = "QNB"),
            item("same-sender-merchant", 200.0, 6 * day, sender = "QNB", merchant = "Sample Cafe"),
        )
        assertEquals("same-sender-merchant", (reversal(200.0, pending, merchant = "SAMPLE CAFE") as ReversalMatch.Result.Waiting).item.key)
        assertEquals("same-sender-old", (reversal(200.0, pending) as ReversalMatch.Result.Waiting).item.key)
        assertEquals("other-bank-newest", (reversal(200.0, pending, sender = "CIB") as ReversalMatch.Result.Waiting).item.key)
        // the same account counts as the same sender (app notifications, or a renamed sender)
        val byAccount = listOf(item("x", 50.0, day, sender = "A"), item("y", 50.0, 3 * day, sender = "B", account = CARD))
        assertEquals("y", (reversal(50.0, byAccount, sender = "Telda", account = CARD) as ReversalMatch.Result.Waiting).item.key)
    }

    @Test fun reversalFallsBackToASavedExpenseInTheLastTwoWeeks() {
        val expenses = listOf(
            expense("income", 500.0, "2026-11-29", category = Calc.INCOME),
            expense("transfer", 500.0, "2026-11-29", category = Calc.TRANSFER),
            expense("too-old", 500.0, "2026-11-15"),
            expense("cash", 500.0, "2026-11-20", account = Accounts.CASH),
            expense("card-cafe", 500.0, "2026-11-18", account = CARD, place = "Sample Cafe"),
            expense("card", 500.0, "2026-11-25", account = CARD),
        )
        val r = reversal(500.0, emptyList(), expenses, sender = "Telda", merchant = "Sample Cafe", account = CARD)
        assertEquals("card-cafe", (r as ReversalMatch.Result.Saved).expense.id)
        assertEquals("card", (reversal(500.0, emptyList(), expenses, account = CARD) as ReversalMatch.Result.Saved).expense.id)
        assertEquals("card", (reversal(500.0, emptyList(), expenses) as ReversalMatch.Result.Saved).expense.id)   // newest
        assertEquals(ReversalMatch.Result.None, reversal(501.0, emptyList(), expenses))
    }

    @Test fun waitingItemWinsOverSavedExpense() {
        val r = reversal(80.0, listOf(item("w", 80.0, 3 * day)), listOf(expense("e", 80.0, "2026-11-30")))
        assertTrue(r is ReversalMatch.Result.Waiting)
    }

    @Test fun aSavedExpenseThatFitsBetterWinsOverAWaitingItem() {
        val saved = listOf(expense("shop", 200.0, "2026-11-29", account = MAIN, place = "Sample Shop"))
        fun of(waiting: PendingSms, expenses: List<Expense> = saved) =
            reversal(200.0, listOf(waiting), expenses, merchant = "SAMPLE SHOP", account = MAIN)
        // another bank's payment somewhere else, with its account known or not
        assertEquals("shop", (of(item("w", 200.0, day, sender = "HSBC", merchant = "Sample Cafe", account = CARD)) as ReversalMatch.Result.Saved).expense.id)
        assertEquals("shop", (of(item("w", 200.0, day, sender = "HSBC", merchant = "Sample Cafe")) as ReversalMatch.Result.Saved).expense.id)
        // the same bank, but another place
        assertEquals("shop", (of(item("w", 200.0, day, merchant = "Sample Cafe", account = MAIN)) as ReversalMatch.Result.Saved).expense.id)
        // as good a fit: the waiting one
        assertTrue(of(item("w", 200.0, day, merchant = "Sample Shop", account = MAIN)) is ReversalMatch.Result.Waiting)
        // another account's payment is never put away
        assertEquals(ReversalMatch.Result.None, of(item("w", 200.0, day, sender = "HSBC", account = CARD), emptyList()))
    }

    @Test fun aShareAFriendPaidIsNeverReversed() {
        val expenses = listOf(expense("friend", 80.0, "2026-11-29"), expense("mine", 80.0, "2026-11-20", account = MAIN))
        fun of(list: List<Expense>) = ReversalMatch.find(80.0, "QNB", null, "", now, emptyList(), list, zone, exclude = setOf("friend"))
        assertEquals("mine", (of(expenses) as ReversalMatch.Result.Saved).expense.id)
        assertEquals(ReversalMatch.Result.None, of(expenses.take(1)))
    }

    @Test fun anExpenseAlreadyAskedAboutIsLeftToThatCard() {
        val card = item("card", 80.0, day, kind = PendingSms.KIND_REVERSAL).copy(matchedExpenseId = "e1")
        val r = reversal(80.0, listOf(card), listOf(expense("e1", 80.0, "2026-11-29"), expense("e2", 80.0, "2026-11-28")))
        assertEquals("e2", (r as ReversalMatch.Result.Saved).expense.id)
    }

    // ---- transfers between your own accounts ---------------------------------------------------------------------

    private fun out(key: String, amount: Double, ago: Long) = item(key, amount, ago, account = MAIN, sent = true)
    private fun into(key: String, amount: Double, ago: Long, account: String = SAVINGS) =
        item(key, amount, ago, sender = account, incoming = true, account = account)

    @Test fun transferOutOfTheMainAccountPairsWithMoneyArrivingOnAnotherEitherOrder() {
        val sent = out("out", 1000.0, 0)
        val arrived = into("in", 1000.0, 2 * day)
        val m = TransferPairing.find(sent, listOf(sent, arrived), emptyList(), zone) as TransferPairing.Match.Waiting
        assertEquals("in", m.item.key)
        assertEquals(MAIN, m.from)
        assertEquals(SAVINGS, m.to)
        val back = TransferPairing.find(arrived, listOf(sent, arrived), emptyList(), zone) as TransferPairing.Match.Waiting
        assertEquals("out", back.item.key)
        assertEquals(SAVINGS, back.to)
    }

    @Test fun pairingNeedsSameAmountWithinThreeDaysAndTheRightAccounts() {
        val sent = out("out", 1000.0, 0)
        assertEquals(TransferPairing.Match.None, TransferPairing.find(sent, listOf(sent, into("late", 1000.0, 4 * day)), emptyList(), zone))
        assertEquals(TransferPairing.Match.None, TransferPairing.find(sent, listOf(sent, into("diff", 999.0, day)), emptyList(), zone))
        assertEquals(TransferPairing.Match.None, TransferPairing.find(sent, listOf(sent, into("cash", 1000.0, day, Accounts.CASH)), emptyList(), zone))
        // spending from the main account that was not sent to someone (a card payment) is not half of a transfer
        val card = item("card", 1000.0, 0, account = MAIN)
        assertEquals(TransferPairing.Match.None, TransferPairing.find(card, listOf(card, into("in", 1000.0, day)), emptyList(), zone))
        // nor is money arriving on the main account itself
        val onMain = into("q", 1000.0, 0, MAIN)
        assertEquals(TransferPairing.Match.None, TransferPairing.find(onMain, listOf(onMain, sent), emptyList(), zone))
    }

    @Test fun pairingFindsTheHalfAlreadySaved() {
        val arrived = into("in", 750.0, 0, CARD)
        val saved = listOf(
            expense("cash", 750.0, "2026-11-29", account = Accounts.CASH),
            expense("main", 750.0, "2026-11-28", account = MAIN),
        )
        val m = TransferPairing.find(arrived, listOf(arrived), saved, zone) as TransferPairing.Match.Saved
        assertEquals("main", m.expense.id)
        assertEquals(CARD, m.to)

        val sent = out("out", 750.0, 0)
        val income = listOf(expense("salary", 750.0, "2026-11-29", category = Calc.INCOME, account = SAVINGS))
        val n = TransferPairing.find(sent, listOf(sent), income, zone) as TransferPairing.Match.Saved
        assertEquals("salary", n.expense.id)
        assertEquals(SAVINGS, n.to)
    }

    @Test fun waitingHalfWinsOverSavedHalf() {
        val sent = out("out", 300.0, 0)
        val m = TransferPairing.find(
            sent, listOf(sent, into("in", 300.0, 2 * day)),
            listOf(expense("saved", 300.0, "2026-11-30", category = Calc.INCOME, account = SAVINGS)), zone,
        )
        assertTrue(m is TransferPairing.Match.Waiting)
    }
}
