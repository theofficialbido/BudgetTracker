package app.budgetsync.sms

import app.budgetsync.TestDb
import app.budgetsync.data.Accounts
import app.budgetsync.data.AppDatabase
import app.budgetsync.data.PendingSms
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Messages delivered twice (the broadcast and the inbox scan), or together, against the real database. All wording is invented. */
@RunWith(RobolectricTestRunner::class)
class MessageIntakeTest {
    private lateinit var db: AppDatabase
    private val now = System.currentTimeMillis()

    @Before fun open() { db = TestDb.open() }
    @After fun close() = TestDb.forget()

    private suspend fun sms(text: String, at: Long = now, account: String = Accounts.MAIN) {
        val hash = text.hashCode()
        MessageIntake.take(TestDb.context, "SMS", "SampleBank-$account", "SampleBank", "SampleBank|$account|$at|$hash", text, at, hash, SmsParser.analyze(text, true), account)
    }

    private suspend fun waiting() = db.pendingSmsDao().pendingNow()

    private suspend fun balance() = db.accountDao().find(Accounts.MAIN)!!.openingBalance

    @Test fun theSameMessageSeenTwiceIsOneCard() = runBlocking {
        val text = "Purchase of EGP 120.50 at Sample Shop"
        (0 until 8).map { i -> async(Dispatchers.IO) { sms(text, now + i * 1000L) } }.awaitAll()
        assertEquals(listOf(120.5), waiting().map { it.amount })
    }

    @Test fun aReversalSeenTwiceTakesBackOnePayment() = runBlocking {
        sms("Purchase of EGP 75 at Sample Shop on 01/02 10:00", now - 60_000)
        sms("Purchase of EGP 75 at Sample Shop on 01/02 10:01", now - 50_000)
        val reversal = "Your purchase of EGP 75 at Sample Shop has been reversed"
        (0 until 4).map { i -> async(Dispatchers.IO) { sms(reversal, now + i * 1000L) } }.awaitAll()
        assertEquals(1, waiting().size)
    }

    @Test fun twoHalvesOfATransferArrivingTogetherAreOneCard() = runBlocking {
        listOf(
            async(Dispatchers.IO) { sms("You sent EGP 500 to Sample Name") },
            async(Dispatchers.IO) { sms("EGP 500 was credited to your account", account = "Savings") },
        ).awaitAll()
        val card = waiting().single()
        assertEquals(PendingSms.KIND_TRANSFER, card.kind)
        assertEquals(Accounts.MAIN to "Savings", card.account to card.toAccount)
    }

    @Test fun aReportedBalanceIsAppliedOnce() = runBlocking {
        val text = "Purchase of EGP 100 at Sample Shop. Available balance EGP 900.25"
        repeat(3) { sms(text, now + it * 1000L) }
        assertEquals("900.25 now plus the 100 still waiting", 1000.25, balance(), 0.0)
        assertEquals(1, waiting().size)
    }

    @Test fun aFigureTooLargeToBeMoneyIsIgnored() = runBlocking {
        val huge = "9".repeat(400)
        sms("Purchase of EGP $huge at Sample Shop")
        assertTrue(waiting().isEmpty())
        sms("Purchase of EGP 10 at Sample Shop. Available balance EGP $huge")
        assertEquals(0.0, balance(), 0.0)
    }
}
