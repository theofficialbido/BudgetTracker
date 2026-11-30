package com.bido.budgetsync.sms

import com.bido.budgetsync.data.Accounts
import com.bido.budgetsync.data.Calc
import com.bido.budgetsync.data.Expense
import com.bido.budgetsync.data.PendingSms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class MatchingTest {
    private val zone = ZoneOffset.UTC
    private val day = 24 * 3600 * 1000L
    private val now = LocalDate.of(2026, 11, 30).atTime(12, 0).toInstant(zone).toEpochMilli()

    private fun item(
        key: String, amount: Double, ago: Long, sender: String = "QNB", merchant: String = "", incoming: Boolean = false,
        status: String = PendingSms.PENDING, account: String? = null, sent: Boolean = false, kind: String = PendingSms.KIND_NORMAL,
    ) = PendingSms(key, sender, amount, merchant, now - ago, status, incoming = incoming, account = account, sent = sent, kind = kind)

    private fun expense(id: String, amount: Double, date: String, category: String = "Going out", account: String? = null, place: String = "", createdAt: Long = 0) =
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
            item("same-sender-merchant", 200.0, 6 * day, sender = "QNB", merchant = "Talabat"),
        )
        assertEquals("same-sender-merchant", (reversal(200.0, pending, merchant = "TALABAT") as ReversalMatch.Result.Waiting).item.key)
        assertEquals("same-sender-old", (reversal(200.0, pending) as ReversalMatch.Result.Waiting).item.key)
        assertEquals("other-bank-newest", (reversal(200.0, pending, sender = "CIB") as ReversalMatch.Result.Waiting).item.key)
        // the same account counts as the same sender (Telda notifications, or a renamed sender)
        val byAccount = listOf(item("x", 50.0, day, sender = "A"), item("y", 50.0, 3 * day, sender = "B", account = Accounts.TELDA))
        assertEquals("y", (reversal(50.0, byAccount, sender = "Telda", account = Accounts.TELDA) as ReversalMatch.Result.Waiting).item.key)
    }

    @Test fun reversalFallsBackToASavedExpenseInTheLastTwoWeeks() {
        val expenses = listOf(
            expense("income", 500.0, "2026-11-29", category = Calc.INCOME),
            expense("transfer", 500.0, "2026-11-29", category = Calc.TRANSFER),
            expense("too-old", 500.0, "2026-11-15"),
            expense("cash", 500.0, "2026-11-20", account = Accounts.CASH),
            expense("telda-talabat", 500.0, "2026-11-18", account = Accounts.TELDA, place = "Talabat"),
            expense("telda", 500.0, "2026-11-25", account = Accounts.TELDA),
        )
        val r = reversal(500.0, emptyList(), expenses, sender = "Telda", merchant = "Talabat", account = Accounts.TELDA)
        assertEquals("telda-talabat", (r as ReversalMatch.Result.Saved).expense.id)
        assertEquals("telda", (reversal(500.0, emptyList(), expenses, account = Accounts.TELDA) as ReversalMatch.Result.Saved).expense.id)
        assertEquals("telda", (reversal(500.0, emptyList(), expenses) as ReversalMatch.Result.Saved).expense.id)   // newest
        assertEquals(ReversalMatch.Result.None, reversal(501.0, emptyList(), expenses))
    }

    @Test fun waitingItemWinsOverSavedExpense() {
        val r = reversal(80.0, listOf(item("w", 80.0, 3 * day)), listOf(expense("e", 80.0, "2026-11-30")))
        assertTrue(r is ReversalMatch.Result.Waiting)
    }

    @Test fun anExpenseAlreadyAskedAboutIsLeftToThatCard() {
        val card = item("card", 80.0, day, kind = PendingSms.KIND_REVERSAL).copy(matchedExpenseId = "e1")
        val r = reversal(80.0, listOf(card), listOf(expense("e1", 80.0, "2026-11-29"), expense("e2", 80.0, "2026-11-28")))
        assertEquals("e2", (r as ReversalMatch.Result.Saved).expense.id)
    }

    // ---- transfers between your own accounts ---------------------------------------------------------------------

    private fun out(key: String, amount: Double, ago: Long) = item(key, amount, ago, account = Accounts.QNB, sent = true)
    private fun into(key: String, amount: Double, ago: Long, account: String = Accounts.HSBC) =
        item(key, amount, ago, sender = account, incoming = true, account = account)

    @Test fun qnbTransferOutPairsWithMoneyArrivingOnHsbcEitherOrder() {
        val sent = out("out", 1000.0, 0)
        val arrived = into("in", 1000.0, 2 * day)
        val m = TransferPairing.find(sent, listOf(sent, arrived), emptyList(), zone) as TransferPairing.Match.Waiting
        assertEquals("in", m.item.key)
        assertEquals(Accounts.QNB, m.from)
        assertEquals(Accounts.HSBC, m.to)
        val back = TransferPairing.find(arrived, listOf(sent, arrived), emptyList(), zone) as TransferPairing.Match.Waiting
        assertEquals("out", back.item.key)
        assertEquals(Accounts.HSBC, back.to)
    }

    @Test fun pairingNeedsSameAmountWithinThreeDaysAndTheRightAccounts() {
        val sent = out("out", 1000.0, 0)
        assertEquals(TransferPairing.Match.None, TransferPairing.find(sent, listOf(sent, into("late", 1000.0, 4 * day)), emptyList(), zone))
        assertEquals(TransferPairing.Match.None, TransferPairing.find(sent, listOf(sent, into("diff", 999.0, day)), emptyList(), zone))
        assertEquals(TransferPairing.Match.None, TransferPairing.find(sent, listOf(sent, into("cash", 1000.0, day, Accounts.CASH)), emptyList(), zone))
        // spending from QNB that was not sent to someone (a card payment) is not half of a transfer
        val card = item("card", 1000.0, 0, account = Accounts.QNB)
        assertEquals(TransferPairing.Match.None, TransferPairing.find(card, listOf(card, into("in", 1000.0, day)), emptyList(), zone))
        // nor is money arriving on QNB itself
        val onQnb = into("q", 1000.0, 0, Accounts.QNB)
        assertEquals(TransferPairing.Match.None, TransferPairing.find(onQnb, listOf(onQnb, sent), emptyList(), zone))
    }

    @Test fun pairingFindsTheHalfAlreadySaved() {
        val arrived = into("in", 750.0, 0, Accounts.TELDA)
        val saved = listOf(
            expense("cash", 750.0, "2026-11-29", account = Accounts.CASH),
            expense("qnb", 750.0, "2026-11-28", account = Accounts.QNB),
        )
        val m = TransferPairing.find(arrived, listOf(arrived), saved, zone) as TransferPairing.Match.Saved
        assertEquals("qnb", m.expense.id)
        assertEquals(Accounts.TELDA, m.to)

        val sent = out("out", 750.0, 0)
        val income = listOf(expense("salary", 750.0, "2026-11-29", category = Calc.INCOME, account = Accounts.HSBC))
        val n = TransferPairing.find(sent, listOf(sent), income, zone) as TransferPairing.Match.Saved
        assertEquals("salary", n.expense.id)
        assertEquals(Accounts.HSBC, n.to)
    }

    @Test fun waitingHalfWinsOverSavedHalf() {
        val sent = out("out", 300.0, 0)
        val m = TransferPairing.find(
            sent, listOf(sent, into("in", 300.0, 2 * day)),
            listOf(expense("saved", 300.0, "2026-11-30", category = Calc.INCOME, account = Accounts.HSBC)), zone,
        )
        assertTrue(m is TransferPairing.Match.Waiting)
    }
}
