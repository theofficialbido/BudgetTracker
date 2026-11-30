package com.bido.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Test

class MerchantNameTest {
    @Test fun stripsProcessorPrefixes() {
        assertEquals("Talabat", MerchantName.clean("GEIDEA*TALABAT"))
        assertEquals("Talabat Egypt", MerchantName.clean("GEIDEAE*TALABAT   EGYPT"))
        assertEquals("Uber", MerchantName.clean("KASHIER*UBER"))
        assertEquals("Shop", MerchantName.clean("PAYMOB * SHOP"))
        assertEquals("Vodafone", MerchantName.clean("FAWRY*VODAFONE"))
        assertEquals("Cafe", MerchantName.clean("XYZ*CAFE"))
    }

    @Test fun keepsNameWhenNothingFollowsTheStar() {
        assertEquals("Geidea", MerchantName.clean("GEIDEA*"))
    }

    @Test fun titleCasesAndKeepsAcronyms() {
        assertEquals("KFC", MerchantName.clean("KFC"))
        assertEquals("KFC Maadi", MerchantName.clean("KFC  MAADI"))
        assertEquals("Carrefour City", MerchantName.clean("CARREFOUR CITY"))
        assertEquals("Mcdonald's", MerchantName.clean("MCDONALD'S"))
        assertEquals("Al-Fath Market", MerchantName.clean("AL-FATH MARKET"))
        assertEquals("Bank Of IPN", MerchantName.clean("BANK OF IPN"))
    }

    @Test fun leavesMixedCaseAlone() {
        assertEquals("Costa Coffee", MerchantName.clean("  Costa   Coffee "))
        assertEquals("iTunes", MerchantName.clean("iTunes"))
        assertEquals("", MerchantName.clean("   "))
    }
}
