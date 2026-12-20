package app.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ReviewLogicTest {
    @Before fun accounts() {
        Accounts.use(
            listOf(
                AccountSetting(MAIN, 0.0, "2026-01-01", position = 0, hub = true),
                AccountSetting(CARD, 0.0, "2026-01-01", position = 1),
                AccountSetting(Accounts.CASH, 0.0, "2026-01-01", position = 2),
            )
        )
    }

    private fun p(key: String, amount: Double, merchant: String, at: Long, incoming: Boolean = false, kind: String = PendingSms.KIND_NORMAL) =
        PendingSms(key = key, sender = "SAMPLEBANK", amount = amount, merchant = merchant, receivedAt = at, incoming = incoming, kind = kind)

    private fun e(cat: String, place: String, at: Long, desc: String = "") =
        Entry(key = "k$at", date = null, category = cat, description = desc, amount = 10.0, createdAt = at, place = place)

    @Test fun suggestsMostRecentCategoryForSameCleanedMerchant() {
        val known = ReviewLogic.merchantCategories(
            listOf(e("Dining out", "GEIDEA*SAMPLE CAFE", 1), e("Groceries", "SAMPLE CAFE", 5), e("Income", "SAMPLE CAFE", 9)),
        )
        val cats = listOf("Groceries", "Dining out", "Other")
        assertEquals("Groceries", ReviewLogic.suggestCategory("KASHIER*SAMPLE CAFE", known, cats))
        assertEquals("Other", ReviewLogic.suggestCategory("UNKNOWN SHOP", known, cats))
        // a category that no longer exists falls back to Other
        assertEquals("Other", ReviewLogic.suggestCategory("SAMPLE CAFE", known, listOf("Dining out", "Other")))
    }

    @Test fun suggestionFallsBackToFirstWhenNoOther() {
        assertEquals("A", ReviewLogic.suggestCategory("X", emptyMap(), listOf("A", "B")))
    }

    @Test fun duplicatesNeedSameAmountMerchantAndTwoMinutes() {
        val list = listOf(
            p("a", 50.0, "GEIDEA*SAMPLE CAFE", 1_000_000),
            p("b", 50.0, "SAMPLE CAFE", 1_000_000 + 90_000),
            p("c", 50.0, "SAMPLE CAFE", 1_000_000 + 600_000),
            p("d", 51.0, "SAMPLE CAFE", 1_000_000 + 10_000),
            p("e", 50.0, "OTHER", 1_000_000 + 10_000),
        )
        assertEquals(setOf("a", "b"), ReviewLogic.duplicateKeys(list))
    }

    @Test fun prefillUsesCleanedMerchantButIncomeKeepsIpnWording() {
        assertEquals("Sample Cafe", ReviewLogic.startDescription(p("a", 1.0, "GEIDEA*SAMPLE CAFE", 0)))
        val ipn = p("b", 1.0, "SAMPLE PAYER", 0, incoming = true).copy(ipn = true)
        assertEquals("IPN from Sample Payer", ReviewLogic.startDescription(ipn))
        val atm = p("c", 1.0, "", 0, kind = PendingSms.KIND_TRANSFER).copy(toAccount = Accounts.CASH)
        assertEquals("Cash withdrawal", ReviewLogic.startDescription(atm))
    }

    @Test fun draftReadinessAndConversion() {
        val sp = p("a", 120.5, "SHOP", 0)
        val d = ReviewLogic.initialDraft(sp, MAIN, "Other")
        assertTrue(d.ready)
        val c = ReviewLogic.toConfirm(sp, d)!!
        assertEquals(120.5, c.amount, 0.0)
        assertEquals("Other", c.category)
        assertEquals(MAIN, c.account)
        assertNull(c.toAccount)
        assertNull(ReviewLogic.toConfirm(sp, d.copy(amount = "")))
        assertNull(ReviewLogic.toConfirm(sp, d.copy(amount = "0")))

        val inc = ReviewLogic.initialDraft(p("i", 5.0, "X", 0, incoming = true), CARD, "Other")
        assertEquals(Calc.INCOME, inc.savedCategory)

        val tr = ReviewLogic.initialDraft(p("t", 5.0, "", 0, kind = PendingSms.KIND_TRANSFER).copy(account = MAIN, toAccount = CARD), MAIN, "Other")
        val tc = ReviewLogic.toConfirm(p("t", 5.0, "", 0), tr)!!
        assertEquals(Calc.TRANSFER, tc.category)
        assertEquals(MAIN, tc.account)
        assertEquals(CARD, tc.toAccount)
        assertFalse(tr.copy(to = MAIN).ready)
    }

    @Test fun aTransferWithoutAccountsStartsFromTheMainAccountToCash() {
        val tr = ReviewLogic.initialDraft(p("t", 5.0, "", 0, kind = PendingSms.KIND_TRANSFER), null, "Other")
        assertEquals(MAIN, tr.from)
        assertEquals(Accounts.CASH, tr.to)
    }

    @Test fun pairingOnlyWhenTheSavedHalfStillExists() {
        val pair = p("a", 5.0, "X", 0).copy(toAccount = CARD, matchedExpenseId = "e1")
        assertTrue(ReviewLogic.isPairing(pair, setOf("e1")))
        assertFalse(ReviewLogic.isPairing(pair, emptySet()))
        assertFalse(ReviewLogic.isPairing(p("r", 5.0, "X", 0, kind = PendingSms.KIND_REVERSAL).copy(toAccount = CARD, matchedExpenseId = "e1"), setOf("e1")))
    }

    @Test fun missingExpensesReversalsAndPairingsAreNeverConfirmedInPassing() {
        assertTrue(ReviewLogic.quickConfirmable(p("a", 5.0, "X", 0), emptySet()))
        assertFalse(ReviewLogic.quickConfirmable(p("r", 5.0, "X", 0, kind = PendingSms.KIND_REVERSAL), emptySet()))
        val missing = p("m", 120.0, "", 0, kind = PendingSms.KIND_MISSING).copy(account = MAIN, bankBalance = 880.0)
        assertFalse(ReviewLogic.quickConfirmable(missing, emptySet()))
        val pair = p("t", 5.0, "X", 0).copy(toAccount = CARD, matchedExpenseId = "e1")
        assertFalse(ReviewLogic.quickConfirmable(pair, setOf("e1")))
        // opened on its own, a missing card still saves as spending from its account, starting on Other
        val c = ReviewLogic.toConfirm(missing, ReviewLogic.initialDraft(missing, missing.account, "Other"))
        assertEquals(ReviewConfirm(missing, 120.0, "", "Other", MAIN, null), c)
    }

    @Test fun summaryListsEachKind() {
        val s = p("a", 1.0, "", 0)
        val items = listOf(
            ReviewConfirm(s, 1000.0, "", "Other", MAIN, null),
            ReviewConfirm(s, 2450.0, "", "Groceries", MAIN, null),
            ReviewConfirm(s, 5000.0, "", Calc.INCOME, MAIN, null),
            ReviewConfirm(s, 200.0, "", Calc.TRANSFER, MAIN, "Cash"),
        )
        assertEquals("2 spending (3,450 EGP), 1 income (5,000 EGP), 1 transfer (200 EGP)", ReviewLogic.summary(items))
    }

    @Test fun aCardWithNoAccountIsNeverConfirmedByGuessing() {
        // a bank sender with no account set: the card waits for a choice, so Confirm all and swipe skip it
        val sp = p("n", 120.0, "GEIDEA*SAMPLE CAFE", 0)
        val d = ReviewLogic.initialDraft(sp, null, "Dining out")
        assertTrue(d.needsAccount)
        assertFalse(d.ready)
        assertNull(ReviewLogic.toConfirm(sp, d))
        val chosen = d.copy(account = MAIN)
        assertFalse(chosen.needsAccount)
        assertEquals(MAIN, ReviewLogic.toConfirm(sp, chosen)?.account)
    }

    @Test fun suggestionMatchesNamesCutShortAndProcessorWords() {
        val cats = listOf("Groceries", "Dining out", "Other")
        // a wallet saved "Demo Sh Fo" and "Kashier Sample Caf"; a bank later sends the longer names
        val known = ReviewLogic.merchantCategories(listOf(e("Groceries", "Demo Sh Fo", 1), e("Dining out", "Kashier Sample Caf", 2)))
        assertEquals("Groceries", ReviewLogic.suggestCategory("PAYMOB-*Demo Sh for proj", known, cats))
        assertEquals("Dining out", ReviewLogic.suggestCategory("KASHIER*SAMPLE CAFE", known, cats))
        // the other way round: a longer saved name, a shorter new one
        val longer = ReviewLogic.merchantCategories(listOf(e("Groceries", "PAYMOB*SAMPLE MARKET CORNER", 1)))
        assertEquals("Groceries", ReviewLogic.suggestCategory("Sample Market C", longer, cats))
    }

    @Test fun shortNamesAndBlankMerchantsDoNotMatchByPrefix() {
        val cats = listOf("Dining out", "Other")
        val known = ReviewLogic.merchantCategories(listOf(e("Dining out", "Cafe", 1)))
        assertEquals("Other", ReviewLogic.suggestCategory("CAFE NILE", known, cats))
        assertEquals("Dining out", ReviewLogic.suggestCategory("CAFE", known, cats))
        assertEquals("Other", ReviewLogic.suggestCategory("", known, cats))
    }

    @Test fun paymentsStartOnTheAccountsDefaultCategory() {
        val cats = listOf("Groceries", "Dining out", "Transport", "Other")
        assertEquals("Dining out", ReviewLogic.suggestCategory("NEW PLACE", emptyMap(), cats, "Dining out"))
        assertEquals("matched whatever the case", "Transport", ReviewLogic.suggestCategory("", emptyMap(), cats, "transport"))
        assertEquals("no default category", "Other", ReviewLogic.suggestCategory("NEW PLACE", emptyMap(), cats, null))
        assertEquals("Other", ReviewLogic.suggestCategory("NEW PLACE", emptyMap(), cats, ""))
        // the account's category comes before a merchant seen before; with none set, the merchant keeps its own
        val known = ReviewLogic.merchantCategories(listOf(e("Groceries", "SAMPLE MARKET", 1)))
        assertEquals("Dining out", ReviewLogic.suggestCategory("SAMPLE MARKET", known, cats, "Dining out"))
        assertEquals("Groceries", ReviewLogic.suggestCategory("SAMPLE MARKET", known, cats, null))
        // a default category that no longer exists leaves the merchant's own
        assertEquals("Groceries", ReviewLogic.suggestCategory("SAMPLE MARKET", known, listOf("Groceries", "Other"), "Transport"))
        // a default category that does not exist (any more) falls back to Other
        assertEquals("Other", ReviewLogic.suggestCategory("NEW PLACE", emptyMap(), listOf("Groceries", "Other"), "Transport"))
    }

    @Test fun eachAccountsDefaultCategoryComesFromItsSettings() {
        Accounts.use(listOf(AccountSetting(MAIN, 0.0, "2026-01-01", hub = true, defaultCategory = "Bills"), AccountSetting(CARD, 0.0, "2026-01-01", position = 1)))
        assertEquals("Bills", Accounts.defaultCategory("main ACCOUNT"))
        assertNull(Accounts.defaultCategory(CARD))
        assertNull(Accounts.defaultCategory(null))
    }

    private fun needsAmount(merchant: String, account: String? = null) =
        PendingSms(key = "n", sender = "Telda", amount = 0.0, merchant = merchant, receivedAt = 1, sent = true, account = account)

    @Test fun itemWithoutAmountStartsEmptyAndIsNeverQuickConfirmed() {
        val item = needsAmount("Sample Name")
        assertTrue(item.needsAmount)
        assertFalse(ReviewLogic.quickConfirmable(item, emptySet()))
        val d = ReviewLogic.initialDraft(item, MAIN, "Other")
        assertEquals("", d.amount)
        assertEquals(ReviewMode.EXPENSE, d.mode)
        assertFalse(d.ready)
        assertNull(ReviewLogic.toConfirm(item, d))
        assertEquals(50.0, ReviewLogic.toConfirm(item, d.copy(amount = "50"))!!.amount, 0.0)
        assertTrue(ReviewLogic.quickConfirmable(p("x", 10.0, "Shop", 1), emptySet()))
    }

    @Test fun transferToOwnAccountWithoutAmountStartsAsTransfer() {
        val d = ReviewLogic.initialDraft(needsAmount(CARD), MAIN, "Other")
        assertEquals(ReviewMode.TRANSFER, d.mode)
        assertEquals(MAIN, d.from)
        assertEquals(CARD, d.to)
        assertEquals("", d.amount)
        // to the account it came from: not a transfer
        assertEquals(ReviewMode.EXPENSE, ReviewLogic.initialDraft(needsAmount(MAIN), MAIN, "Other").mode)
    }

    @Test fun itemsWithoutAmountAreNeverDuplicates() {
        val a = needsAmount("Sample Name").copy(key = "a")
        val b = needsAmount("Sample Name").copy(key = "b", receivedAt = 2)
        assertTrue(ReviewLogic.duplicateKeys(listOf(a, b)).isEmpty())
    }

    private companion object {
        const val MAIN = "Main account"
        const val CARD = "Sample Card"
    }
}
