package app.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DebtsTest {
    private fun d(person: String, amount: Double, date: String = "2026-12-01", kind: String = Debts.LENT, at: Long = 0) =
        Debt(person = person, amount = amount, date = date, note = "", kind = kind, entryId = null, createdAt = at)

    @Test fun balancesAddUpEachPersonWhateverTheCase() {
        val people = Debts.balances(
            listOf(
                d("Sample A", 500.0, at = 1), d("sample a", -200.0, kind = Debts.PAID_BACK_TO_ME, at = 2),
                d("Sample B", -100.0, kind = Debts.BORROWED), d("Sample C", 50.0), d("Sample C", -50.0, kind = Debts.PAID_BACK_TO_ME),
            ),
        )
        assertEquals(listOf("sample a", "Sample B", "Sample C"), people.map { it.person })
        assertEquals(300.0, people[0].net, 0.001)
        assertTrue(people[0].owesYou)
        assertTrue(people[1].youOwe)
        assertTrue(people[2].settled)
    }

    @Test fun renamingToAnotherPersonsNameIsAMergeButNewCapitalsAreNot() {
        val people = listOf("Sample A", "Sample B")
        assertEquals("Sample B", Debts.mergesWith("Sample A", " sample b ", people))
        assertNull(Debts.mergesWith("Sample A", "SAMPLE A", people))
        assertNull(Debts.mergesWith("Sample A", "Sample C", people))
    }

    @Test fun aRenameFollowsIntoTheDescriptionsTheAppWrote() {
        fun r(text: String) = Debts.renamedDescription(text, "Sam", "Sara")
        assertEquals(
            listOf("Lent to Sara", "Borrowed from Sara", "Sara paid back", "Paid back Sara", "Sara's share · Dinner with Sam"),
            listOf("Lent to Sam", "Borrowed from Sam", "Sam paid back", "Paid back Sam", "Sam's share · Dinner with Sam").map(::r),
        )
        assertEquals("Lent to Sam for the bus", r("Lent to Sam for the bus"))
    }

    @Test fun totalsSplitOwedToYouFromWhatYouOwe() {
        val (owed, owe) = Debts.totals(listOf(d("A", 400.0), d("B", 100.0), d("C", -75.5)))
        assertEquals(500.0, owed, 0.001)
        assertEquals(75.5, owe, 0.001)
    }

    @Test fun equalSharesAlwaysAddUpAndYouTakeTheLeftover() {
        assertEquals(listOf(200.0, 200.0, 200.0), Debts.equalShares(600.0, 3))
        val odd = Debts.equalShares(100.0, 3)
        assertEquals(listOf(33.34, 33.33, 33.33), odd)
        assertEquals(100.0, odd.sum(), 0.0001)
        assertEquals(emptyList<Double>(), Debts.equalShares(100.0, 0))
        // 64.10 * 100 is a hair under 6410 as a double
        assertEquals(listOf(32.05, 32.05), Debts.equalShares(64.10, 2))
        assertEquals(listOf(0.29, 0.29), Debts.equalShares(0.58, 2))
    }

    @Test fun splitSharesTheRestEquallyAfterFixedShares() {
        val equal = Debts.split(600.0, listOf("A", "B"), emptyMap())
        assertEquals(200.0, equal.myShare, 0.001)
        assertEquals(listOf("A" to 200.0, "B" to 200.0), equal.shares)
        assertNull(equal.error)

        val fixed = Debts.split(600.0, listOf("A", "B"), mapOf("a" to 300.0))
        assertEquals(listOf("A" to 300.0, "B" to 150.0), fixed.shares)
        assertEquals(150.0, fixed.myShare, 0.001)
    }

    @Test fun splitSaysWhatIsWrong() {
        assertNotNull(Debts.split(0.0, listOf("A"), emptyMap()).error)
        assertNotNull(Debts.split(100.0, emptyList(), emptyMap()).error)
        assertNotNull(Debts.split(100.0, listOf("A", " a "), mapOf("A" to 150.0)).error)
        // the same friend twice counts once
        assertEquals(1, Debts.split(100.0, listOf("A", " a "), emptyMap()).shares.size)
    }

    @Test fun knownPeopleNewestFirstOnce() {
        assertEquals(listOf("B", "a"), Debts.knownPeople(listOf(d("A", 1.0, at = 1), d("B", 1.0, at = 3), d("a", 1.0, at = 2))))
    }

    @Test fun moneyWithAPersonIsATransferThatIsNeitherSpendingNorIncome() {
        val lent = Entry("x", java.time.LocalDate.of(2026, 12, 1), Calc.TRANSFER, "Lent to A", 100.0, account = "Main", toAccount = null, place = "A")
        assertTrue(lent.isWithPerson)
        assertFalse(lent.isSpending)
        assertEquals(-100.0, Calc.effectOn(lent, "Main"), 0.001)
        val back = lent.copy(account = null, toAccount = "Main")
        assertEquals(100.0, Calc.effectOn(back, "Main"), 0.001)
        assertFalse(lent.copy(toAccount = "Cash").isWithPerson)
    }

    @Test fun namesMustNotBeEmptyOrTooLong() {
        assertNotNull(Debts.nameError(" "))
        assertNotNull(Debts.nameError("x".repeat(Debts.MAX_NAME + 1)))
        assertNull(Debts.nameError("Sample"))
    }
}
