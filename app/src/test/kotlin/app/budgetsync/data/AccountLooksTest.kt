package app.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountLooksTest {
    @Test fun everyAccountHasADefaultFromTheCuratedSets() {
        listOf(Accounts.MAIN, Accounts.CASH, "Savings", "Sample Card", "x", "").forEach { a ->
            val d = AccountLooks.default(a)
            assertTrue(d.icon in AccountLooks.ICONS)
            assertTrue(d.color in AccountLooks.COLORS)
        }
        assertEquals(AccountLook("account_balance_wallet", "amber"), AccountLooks.default("Cash"))
        assertEquals(AccountLook("account_balance_wallet", "amber"), AccountLooks.default(" cash "))
        assertEquals("credit_card", AccountLooks.default("Sample Card").icon)
        assertEquals("credit_card", AccountLooks.default("Prepaid").icon)
        assertEquals("account_balance", AccountLooks.default(Accounts.MAIN).icon)
        // the same name always gets the same colour, and only Cash is amber
        assertEquals(AccountLooks.default("Savings"), AccountLooks.default("savings"))
        listOf(Accounts.MAIN, "Savings", "Sample Card", "Travel").forEach { assertNotEquals("amber", AccountLooks.default(it).color) }
    }

    @Test fun resolveKeepsValidChoicesAndRepairsTheRest() {
        val main = AccountLooks.default(Accounts.MAIN)
        assertEquals(AccountLook("savings", "blue"), AccountLooks.resolve(Accounts.MAIN, "savings", "blue"))
        assertEquals(AccountLook(main.icon, "blue"), AccountLooks.resolve(Accounts.MAIN, "gone_icon", "blue"))
        assertEquals(AccountLook("star", main.color), AccountLooks.resolve(Accounts.MAIN, "star", null))
        assertEquals(AccountLooks.default("Cash"), AccountLooks.resolve("Cash", null, null))
    }

    @Test fun curatedSetsAreDistinctAndSized() {
        assertEquals(24, AccountLooks.ICONS.size)
        assertEquals(AccountLooks.ICONS.size, AccountLooks.ICONS.toSet().size)
        assertEquals(10, AccountLooks.COLORS.size)
        assertEquals(AccountLooks.COLORS.size, AccountLooks.COLORS.toSet().size)
    }

    @Test fun storageKeysAreStable() {
        assertEquals("accountIcon.Savings", AccountLooks.iconKey("Savings"))
        assertEquals("accountColor.Sample Card", AccountLooks.colorKey("Sample Card"))
    }
}
