package com.bido.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountLooksTest {
    @Test fun everyAccountHasADefaultFromTheCuratedSets() {
        Accounts.ALL.forEach { a ->
            val d = AccountLooks.default(a)
            assertTrue(d.icon in AccountLooks.ICONS)
            assertTrue(d.color in AccountLooks.COLORS)
        }
        assertEquals(AccountLook("account_balance", "purple"), AccountLooks.default("QNB"))
        assertEquals(AccountLook("account_balance", "crimson"), AccountLooks.default("hsbc"))
        assertEquals(AccountLook("credit_card", "cyan"), AccountLooks.default("Telda"))
        assertEquals(AccountLook("account_balance_wallet", "amber"), AccountLooks.default("Cash"))
    }

    @Test fun resolveKeepsValidChoicesAndRepairsTheRest() {
        assertEquals(AccountLook("savings", "blue"), AccountLooks.resolve("QNB", "savings", "blue"))
        assertEquals(AccountLook("account_balance", "blue"), AccountLooks.resolve("QNB", "gone_icon", "blue"))
        assertEquals(AccountLook("star", "purple"), AccountLooks.resolve("QNB", "star", null))
        assertEquals(AccountLooks.default("Cash"), AccountLooks.resolve("Cash", null, null))
    }

    @Test fun curatedSetsAreDistinctAndSized() {
        assertEquals(24, AccountLooks.ICONS.size)
        assertEquals(AccountLooks.ICONS.size, AccountLooks.ICONS.toSet().size)
        assertEquals(10, AccountLooks.COLORS.size)
        assertEquals(AccountLooks.COLORS.size, AccountLooks.COLORS.toSet().size)
    }

    @Test fun storageKeysAreStable() {
        assertEquals("accountIcon.QNB", AccountLooks.iconKey("QNB"))
        assertEquals("accountColor.Telda", AccountLooks.colorKey("Telda"))
    }
}
