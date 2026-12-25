package app.budgetsync.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** How a day's total is written and what TalkBack reads instead. */
class DayTotalTest {
    @Test fun theSignShowsWhichWayTheDayWent() {
        assertEquals("+1,250", dayTotalText(1250.0))
        assertEquals("−265.50", dayTotalText(-265.5))
        assertEquals("0", dayTotalText(0.0))
    }

    @Test fun talkBackHearsWordsInsteadOfASign() {
        assertEquals("1,250 EGP more received than spent", dayTotalSpoken(1250.0))
        assertEquals("265.50 EGP more spent than received", dayTotalSpoken(-265.5))
        assertEquals("received and spent the same", dayTotalSpoken(0.0))
    }
}
