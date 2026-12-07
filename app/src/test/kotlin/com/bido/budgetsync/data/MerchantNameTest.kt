package com.bido.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Test

class MerchantNameTest {
    @Test fun dropsKnownProcessorPrefixes() {
        assertEquals("Deutsch Rest", MerchantName.clean("GEIDEA*DEUTSCH REST"))
        assertEquals("Deutsch Rest", MerchantName.clean("GEIDEAE*DEUTSCH REST"))
        assertEquals("Talabat", MerchantName.clean("KASHIER*TALABAT"))
        assertEquals("Vodafone Cash", MerchantName.clean("PAYMOB*VODAFONE CASH"))
        assertEquals("Etisalat", MerchantName.clean("FAWRY*ETISALAT"))
        assertEquals("Shop Name", MerchantName.clean("Paymob*Shop Name"))
    }

    @Test fun dropsKnownProcessorPrefixesOnly() {
        assertEquals("Coffee Lab", MerchantName.clean("SQ *COFFEE LAB"))
    }

    @Test fun keepsMerchantPrefixesThatAreNotProcessors() {
        // an unknown prefix is usually the merchant itself, so both halves stay and the '*' becomes a space
        assertEquals("Uber Trip", MerchantName.clean("UBER*TRIP"))
        assertEquals("Netflix Com", MerchantName.clean("NETFLIX*COM"))
        assertEquals("Abcdefghijk Spotify", MerchantName.clean("ABCDEFGHIJK*SPOTIFY"))
        assertEquals("Amazon Prime", MerchantName.clean("Amazon*Prime"))
        assertEquals("Deutsch Rest Cairo", MerchantName.clean("DEUTSCH REST*CAIRO"))
    }

    @Test fun repeatedPrefixesAllGo() {
        assertEquals("Store", MerchantName.clean("PAYMOB*FAWRY*STORE"))
    }

    @Test fun keepsTextWhenNothingWouldBeLeft() {
        assertEquals("Geidea", MerchantName.clean("GEIDEA*"))
        assertEquals("Geidea", MerchantName.clean("*GEIDEA*"))
        assertEquals("", MerchantName.clean("   "))
        assertEquals("", MerchantName.clean(""))
        assertEquals("", MerchantName.clean("***"))
    }

    @Test fun collapsesWhitespace() {
        assertEquals("Deutsch Rest Cairo", MerchantName.clean("  GEIDEA*DEUTSCH   REST\t CAIRO  "))
        assertEquals("Deutsch Rest", MerchantName.clean("GEIDEA * DEUTSCH REST"))
    }

    @Test fun titleCasesShoutingWordsOnly() {
        assertEquals("Carrefour Maadi", MerchantName.clean("CARREFOUR MAADI"))
        assertEquals("iPhone case", MerchantName.clean("iPhone case"))
        assertEquals("Talabat", MerchantName.clean("Talabat"))
        assertEquals("Al-Ahly Club", MerchantName.clean("AL-AHLY CLUB"))
        assertEquals("Lunch with Ahmed", MerchantName.clean("Lunch with AHMED"))
    }

    @Test fun keepsAcronymsAndCodes() {
        assertEquals("IPN from Ahmed Mohamed", MerchantName.clean("IPN from AHMED MOHAMED"))
        assertEquals("KFC Zamalek", MerchantName.clean("KFC ZAMALEK"))
        assertEquals("QNB ATM", MerchantName.clean("QNB ATM"))
        assertEquals("Store 24 B2B", MerchantName.clean("STORE 24 B2B"))
        assertEquals("H&M City Stars", MerchantName.clean("H&M CITY STARS"))
    }

    @Test fun leavesArabicAlone() {
        assertEquals("مطعم الشام", MerchantName.clean("مطعم   الشام"))
        assertEquals("مطعم", MerchantName.clean("GEIDEA*مطعم"))
    }

    @Test fun cleanIsStable() {
        listOf("GEIDEA*DEUTSCH REST", "IPN from AHMED", "SQ *COFFEE", "Talabat", "AL-AHLY").forEach {
            val once = MerchantName.clean(it)
            assertEquals(once, MerchantName.clean(once))
        }
    }

    @Test fun processorPrefixWithDash() {
        assertEquals("Ben H for proj", MerchantName.clean("PAYMOB-*Ben H for proj"))
    }

    @Test fun keyMatchesTheSamePlaceAcrossBanks() {
        // QNB writes "KASHIER*C Z COFF", Telda shows "Kashier C Z Coff"
        assertEquals("c z coff", MerchantName.key("KASHIER*C Z COFF"))
        assertEquals("c z coff", MerchantName.key("Kashier C Z Coff"))
        assertEquals("ben h for proj", MerchantName.key("PAYMOB-*Ben H for proj"))
        assertEquals("a processor name alone stays", "kashier", MerchantName.key("Kashier"))
        assertEquals("talabat", MerchantName.key("TALABAT"))
        assertEquals("", MerchantName.key("  "))
    }
}
