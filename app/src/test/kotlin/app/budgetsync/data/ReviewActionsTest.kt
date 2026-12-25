package app.budgetsync.data

import app.budgetsync.TestDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Buttons in To review pressed twice, or on a card whose entry changed meanwhile. */
@RunWith(RobolectricTestRunner::class)
class ReviewActionsTest {
    private lateinit var db: AppDatabase

    @Before fun open() { db = TestDb.open() }
    @After fun close() = TestDb.forget()

    private suspend fun card(key: String, kind: String = PendingSms.KIND_NORMAL, incoming: Boolean = false, account: String = Accounts.MAIN, to: String? = null, match: String? = null) =
        PendingSms(key, "SampleBank", 200.0, "Shop", 1_000_000, kind = kind, incoming = incoming, account = account, toAccount = to, matchedExpenseId = match)
            .also { db.pendingSmsDao().insert(it) }

    private suspend fun entry(id: String, category: String, account: String) =
        Expense(id, "2026-02-01", category, "", 200.0, 1, account = account).also { db.expenseDao().insert(it) }

    private suspend fun status(key: String) = db.pendingSmsDao().since(0).single { it.key == key }.status

    @Test fun confirmingTwiceSavesOneEntry() = runBlocking {
        val p = card("k")
        val saved = (1..6).map { i ->
            async(Dispatchers.IO) {
                ReviewActions.confirm(db, listOf(ReviewConfirm(p, 200.0, "", "Other", Accounts.MAIN, null) to Expense("e$i", "2026-02-01", "Other", "", 200.0)))
            }
        }.awaitAll()
        assertEquals(1, saved.sumOf { it.size })
        assertEquals(1, db.expenseDao().allNow().size)
    }

    @Test fun deletingAReversedExpenseTwiceKeepsWhatUndoNeeds() = runBlocking {
        val e = entry("e", "Other", Accounts.MAIN)
        db.debtDao().insert(Debt("d", "Sam", 200.0, "2026-02-01", "", Debts.THEIR_SHARE, "e"))
        val p = card("k", kind = PendingSms.KIND_REVERSAL, match = "e")
        val first = ReviewActions.takeBack(db, p)
        assertEquals(e, first!!.first)
        assertEquals(1, first.second.size)
        assertNull("the second tap does nothing", ReviewActions.takeBack(db, p))
        assertTrue(db.expenseDao().allNow().isEmpty() && db.debtDao().allNow().isEmpty())
    }

    @Test fun dismissingAConfirmedCardLeavesItConfirmed() = runBlocking {
        card("k"); card("other")
        db.pendingSmsDao().claim("k")
        assertEquals(listOf("other"), ReviewActions.dismiss(db, listOf("k", "other")))
        assertEquals(PendingSms.CONFIRMED, status("k"))
        assertEquals("so the check-in cannot put it back and count it twice", 0, db.pendingSmsDao().putBack("k"))
    }

    @Test fun aTransferLeavesTheAccountThePaymentWasOn() = runBlocking {
        entry("e", "Other", Accounts.MAIN)
        val p = card("k", incoming = true, account = "Savings", to = "Savings", match = "e")
        db.accountDao().setHub("Savings")   // changed while the card was waiting
        Accounts.refresh(TestDb.context)
        val r = ReviewActions.pair(db, p) as ReviewActions.Pairing.Done
        assertEquals(Accounts.MAIN, r.from)
        val saved = db.expenseDao().get("e")!!
        assertEquals(Triple(Calc.TRANSFER, Accounts.MAIN, "Savings"), Triple(saved.category, saved.account, saved.toAccount))
        assertEquals(ReviewActions.Pairing.AlreadyHandled, ReviewActions.pair(db, p))
    }

    @Test fun aTransferWhoseSavedHalfIsGoneStaysInToReview() = runBlocking {
        val p = card("k", incoming = true, account = "Savings", to = "Savings", match = "deleted")
        assertEquals(ReviewActions.Pairing.NoMatch, ReviewActions.pair(db, p))
        assertEquals(PendingSms.PENDING, status("k"))
        assertNotNull(p.matchedExpenseId)
    }
}
