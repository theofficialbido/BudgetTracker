package app.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Test

class MerchantNameTest {
    @Test fun dropsKnownProcessorPrefixes() {
        assertEquals("Sample Bistro", MerchantName.clean("GEIDEA*SAMPLE BISTRO"))
        assertEquals("Sample Bistro", MerchantName.clean("GEIDEAE*SAMPLE BISTRO"))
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
        assertEquals("Sample Bistro Cairo", MerchantName.clean("SAMPLE BISTRO*CAIRO"))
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
        assertEquals("Sample Bistro Cairo", MerchantName.clean("  GEIDEA*SAMPLE   BISTRO\t CAIRO  "))
        assertEquals("Sample Bistro", MerchantName.clean("GEIDEA * SAMPLE BISTRO"))
    }

    @Test fun titleCasesShoutingWordsOnly() {
        assertEquals("Sample Market Main", MerchantName.clean("SAMPLE MARKET MAIN"))
        assertEquals("iPhone case", MerchantName.clean("iPhone case"))
        assertEquals("Talabat", MerchantName.clean("Talabat"))
        assertEquals("Al-Sample Club", MerchantName.clean("AL-SAMPLE CLUB"))
        assertEquals("Lunch with Ahmed", MerchantName.clean("Lunch with AHMED"))
    }

    @Test fun keepsAcronymsAndCodes() {
        assertEquals("IPN from Sample Name", MerchantName.clean("IPN from SAMPLE NAME"))
        assertEquals("KFC Downtown", MerchantName.clean("KFC DOWNTOWN"))
        assertEquals("QNB ATM", MerchantName.clean("QNB ATM"))
        assertEquals("Store 24 B2B", MerchantName.clean("STORE 24 B2B"))
        assertEquals("H&M Sample Mall", MerchantName.clean("H&M SAMPLE MALL"))
    }

    @Test fun leavesArabicAlone() {
        assertEquals("مطعم الشام", MerchantName.clean("مطعم   الشام"))
        assertEquals("مطعم", MerchantName.clean("GEIDEA*مطعم"))
    }

    @Test fun cleanIsStable() {
        listOf("GEIDEA*SAMPLE BISTRO", "IPN from AHMED", "SQ *COFFEE", "Talabat", "AL-SAMPLE").forEach {
            val once = MerchantName.clean(it)
            assertEquals(once, MerchantName.clean(once))
        }
    }

    @Test fun processorPrefixWithDash() {
        assertEquals("Demo Shop for proj", MerchantName.clean("PAYMOB-*Demo Shop for proj"))
    }

    @Test fun keyMatchesTheSamePlaceAcrossBanks() {
        // a bank writes "KASHIER*SAMPLE CAF", a wallet shows "Kashier Sample Caf"
        assertEquals("sample caf", MerchantName.key("KASHIER*SAMPLE CAF"))
        assertEquals("sample caf", MerchantName.key("Kashier Sample Caf"))
        assertEquals("demo shop for proj", MerchantName.key("PAYMOB-*Demo Shop for proj"))
        assertEquals("a processor name alone stays", "kashier", MerchantName.key("Kashier"))
        assertEquals("talabat", MerchantName.key("TALABAT"))
        assertEquals("", MerchantName.key("  "))
    }
}
