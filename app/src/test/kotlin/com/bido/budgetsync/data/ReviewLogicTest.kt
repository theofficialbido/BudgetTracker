package com.bido.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewLogicTest {
    private fun p(key: String, amount: Double, merchant: String, at: Long, incoming: Boolean = false, kind: String = PendingSms.KIND_NORMAL) =
        PendingSms(key = key, sender = "QNB", amount = amount, merchant = merchant, receivedAt = at, incoming = incoming, kind = kind)

    private fun e(cat: String, place: String, at: Long, desc: String = "") =
        Entry(key = "k$at", date = null, category = cat, description = desc, amount = 10.0, createdAt = at, place = place)

    @Test fun suggestsMostRecentCategoryForSameCleanedMerchant() {
        val known = ReviewLogic.merchantCategories(
            listOf(e("Going out", "GEIDEA*TALABAT", 1), e("Breakfast", "TALABAT", 5), e("Income", "TALABAT", 9)),
        )
        val cats = listOf("Breakfast", "Going out", "Other")
        assertEquals("Breakfast", ReviewLogic.suggestCategory("KASHIER*TALABAT", known, cats))
        assertEquals("Other", ReviewLogic.suggestCategory("UNKNOWN SHOP", known, cats))
        // a category that no longer exists falls back to Other
        assertEquals("Other", ReviewLogic.suggestCategory("TALABAT", known, listOf("Going out", "Other")))
    }

    @Test fun suggestionFallsBackToFirstWhenNoOther() {
        assertEquals("A", ReviewLogic.suggestCategory("X", emptyMap(), listOf("A", "B")))
    }

    @Test fun duplicatesNeedSameAmountMerchantAndTwoMinutes() {
        val list = listOf(
            p("a", 50.0, "GEIDEA*TALABAT", 1_000_000),
            p("b", 50.0, "TALABAT", 1_000_000 + 90_000),
            p("c", 50.0, "TALABAT", 1_000_000 + 600_000),
            p("d", 51.0, "TALABAT", 1_000_000 + 10_000),
            p("e", 50.0, "OTHER", 1_000_000 + 10_000),
        )
        assertEquals(setOf("a", "b"), ReviewLogic.duplicateKeys(list))
    }

    @Test fun prefillUsesCleanedMerchantButIncomeKeepsIpnWording() {
        assertEquals("Talabat", ReviewLogic.startDescription(p("a", 1.0, "GEIDEA*TALABAT", 0)))
        val ipn = p("b", 1.0, "AHMED HASSAN", 0, incoming = true).copy(ipn = true)
        assertEquals("IPN from Ahmed Hassan", ReviewLogic.startDescription(ipn))
        val atm = p("c", 1.0, "", 0, kind = PendingSms.KIND_TRANSFER).copy(toAccount = Accounts.CASH)
        assertEquals("Cash withdrawal", ReviewLogic.startDescription(atm))
    }

    @Test fun draftReadinessAndConversion() {
        val sp = p("a", 120.5, "SHOP", 0)
        val d = ReviewLogic.initialDraft(sp, Accounts.QNB, "Other")
        assertTrue(d.ready)
        val c = ReviewLogic.toConfirm(sp, d)!!
        assertEquals(120.5, c.amount, 0.0)
        assertEquals("Other", c.category)
        assertEquals(Accounts.QNB, c.account)
        assertNull(c.toAccount)
        assertNull(ReviewLogic.toConfirm(sp, d.copy(amount = "")))
        assertNull(ReviewLogic.toConfirm(sp, d.copy(amount = "0")))

        val inc = ReviewLogic.initialDraft(p("i", 5.0, "X", 0, incoming = true), Accounts.HSBC, "Other")
        assertEquals(Calc.INCOME, inc.savedCategory)

        val tr = ReviewLogic.initialDraft(p("t", 5.0, "", 0, kind = PendingSms.KIND_TRANSFER).copy(account = "QNB", toAccount = "Telda"), "QNB", "Other")
        val tc = ReviewLogic.toConfirm(p("t", 5.0, "", 0), tr)!!
        assertEquals(Calc.TRANSFER, tc.category)
        assertEquals("QNB", tc.account)
        assertEquals("Telda", tc.toAccount)
        assertFalse(tr.copy(to = "QNB").ready)
    }

    @Test fun pairingOnlyWhenTheSavedHalfStillExists() {
        val pair = p("a", 5.0, "X", 0).copy(toAccount = "HSBC", matchedExpenseId = "e1")
        assertTrue(ReviewLogic.isPairing(pair, setOf("e1")))
        assertFalse(ReviewLogic.isPairing(pair, emptySet()))
        assertFalse(ReviewLogic.isPairing(p("r", 5.0, "X", 0, kind = PendingSms.KIND_REVERSAL).copy(toAccount = "HSBC", matchedExpenseId = "e1"), setOf("e1")))
    }

    @Test fun missingExpensesReversalsAndPairingsAreNeverConfirmedInPassing() {
        assertTrue(ReviewLogic.quickConfirmable(p("a", 5.0, "X", 0), emptySet()))
        assertFalse(ReviewLogic.quickConfirmable(p("r", 5.0, "X", 0, kind = PendingSms.KIND_REVERSAL), emptySet()))
        val missing = p("m", 120.0, "", 0, kind = PendingSms.KIND_MISSING).copy(account = "QNB", bankBalance = 880.0)
        assertFalse(ReviewLogic.quickConfirmable(missing, emptySet()))
        val pair = p("t", 5.0, "X", 0).copy(toAccount = "HSBC", matchedExpenseId = "e1")
        assertFalse(ReviewLogic.quickConfirmable(pair, setOf("e1")))
        // opened on its own, a missing card still saves as spending from its account, starting on Other
        val c = ReviewLogic.toConfirm(missing, ReviewLogic.initialDraft(missing, missing.account, "Other"))
        assertEquals(ReviewConfirm(missing, 120.0, "", "Other", "QNB", null), c)
    }

    @Test fun summaryListsEachKind() {
        val s = p("a", 1.0, "", 0)
        val items = listOf(
            ReviewConfirm(s, 1000.0, "", "Other", "QNB", null),
            ReviewConfirm(s, 2450.0, "", "Breakfast", "QNB", null),
            ReviewConfirm(s, 5000.0, "", Calc.INCOME, "QNB", null),
            ReviewConfirm(s, 200.0, "", Calc.TRANSFER, "QNB", "Cash"),
        )
        assertEquals("2 spending (3,450 EGP), 1 income (5,000 EGP), 1 transfer (200 EGP)", ReviewLogic.summary(items))
    }

    @Test fun aCardWithNoAccountIsNeverConfirmedByGuessing() {
        // a bank sender with no account set: the card waits for a choice, so Confirm all and swipe skip it
        val sp = p("n", 120.0, "GEIDEA*TALABAT", 0)
        val d = ReviewLogic.initialDraft(sp, null, "Going out")
        assertTrue(d.needsAccount)
        assertFalse(d.ready)
        assertNull(ReviewLogic.toConfirm(sp, d))
        val chosen = d.copy(account = Accounts.QNB)
        assertFalse(chosen.needsAccount)
        assertEquals(Accounts.QNB, ReviewLogic.toConfirm(sp, chosen)?.account)
    }

    @Test fun suggestionMatchesNamesCutShortAndProcessorWords() {
        val cats = listOf("Breakfast", "Going out", "Other")
        // Telda saved "Ben H Fo" and "Kashier C Z Coff"; QNB later sends the longer names
        val known = ReviewLogic.merchantCategories(listOf(e("Breakfast", "Ben H Fo", 1), e("Going out", "Kashier C Z Coff", 2)))
        assertEquals("Breakfast", ReviewLogic.suggestCategory("PAYMOB-*Ben H for proj", known, cats))
        assertEquals("Going out", ReviewLogic.suggestCategory("KASHIER*C Z COFFEE", known, cats))
        // the other way round: a longer saved name, a shorter new one
        val longer = ReviewLogic.merchantCategories(listOf(e("Breakfast", "PAYMOB*COFFEE CAKE CORNER", 1)))
        assertEquals("Breakfast", ReviewLogic.suggestCategory("Coffee Cake C", longer, cats))
    }

    @Test fun shortNamesAndBlankMerchantsDoNotMatchByPrefix() {
        val cats = listOf("Breakfast", "Other")
        val known = ReviewLogic.merchantCategories(listOf(e("Breakfast", "Cafe", 1)))
        assertEquals("Other", ReviewLogic.suggestCategory("CAFE NILE", known, cats))
        assertEquals("Breakfast", ReviewLogic.suggestCategory("CAFE", known, cats))
        assertEquals("Other", ReviewLogic.suggestCategory("", known, cats))
    }

    @Test fun unknownMerchantStartsOnTheAccountsUsualCategory() {
        val cats = listOf("Breakfast", "Going out", "Moto", "Other")
        assertEquals("Going out", ReviewLogic.suggestCategory("NEW PLACE", emptyMap(), cats, Accounts.QNB))
        assertEquals("Breakfast", ReviewLogic.suggestCategory("NEW PLACE", emptyMap(), cats, "telda"))
        assertEquals("Moto", ReviewLogic.suggestCategory("", emptyMap(), cats, Accounts.HSBC))
        assertEquals("no usual category for Cash", "Other", ReviewLogic.suggestCategory("NEW PLACE", emptyMap(), cats, Accounts.CASH))
        assertEquals("Other", ReviewLogic.suggestCategory("NEW PLACE", emptyMap(), cats, null))
        // a merchant seen before keeps its own category
        val known = ReviewLogic.merchantCategories(listOf(e("Breakfast", "TALABAT", 1)))
        assertEquals("Breakfast", ReviewLogic.suggestCategory("TALABAT", known, cats, Accounts.QNB))
        // a usual category that does not exist (yet) falls back to Other
        assertEquals("Other", ReviewLogic.suggestCategory("NEW PLACE", emptyMap(), listOf("Breakfast", "Other"), Accounts.HSBC))
    }
}
