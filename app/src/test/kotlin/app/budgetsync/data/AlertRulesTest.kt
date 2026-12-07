package app.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.YearMonth

class AlertRulesTest {
    private val oct = YearMonth.of(2026, 10)
    private fun line(name: String, status: String) = CategorySummary(name, 100.0, 90.0, 0.9, status)

    @Test fun aStepUpIsAnnouncedOnce() {
        val first = AlertRules.newlyReached(emptyMap(), oct, listOf(line("Dining out", "WATCH"), line("Groceries", "OK")))
        assertEquals(listOf("Dining out"), first.map { it.name })
        val remembered = AlertRules.nextState(emptyMap(), oct, listOf(line("Dining out", "WATCH"), line("Groceries", "OK")))
        // still WATCH: quiet. Then OVER: announced again.
        assertTrue(AlertRules.newlyReached(remembered, oct, listOf(line("Dining out", "WATCH"))).isEmpty())
        assertEquals(listOf("Dining out"), AlertRules.newlyReached(remembered, oct, listOf(line("Dining out", "OVER"))).map { it.name })
    }

    @Test fun droppingBackAndOkAreQuiet() {
        val remembered = mapOf("2026-10|Dining out" to "OVER")
        assertTrue(AlertRules.newlyReached(remembered, oct, listOf(line("Dining out", "WATCH"))).isEmpty())
        assertTrue(AlertRules.newlyReached(remembered, oct, listOf(line("Dining out", "OK"))).isEmpty())
    }

    @Test fun aNewMonthStartsFresh() {
        val old = mapOf("2026-09|Dining out" to "OVER")
        assertEquals(1, AlertRules.newlyReached(old, oct, listOf(line("Dining out", "WATCH"))).size)
        // last month's remembered statuses are dropped
        assertEquals(setOf("2026-10|Dining out"), AlertRules.nextState(old, oct, listOf(line("Dining out", "WATCH"))).keys)
    }

    @Test fun unplannedSpendingIsNotAnAlert() {
        assertTrue(AlertRules.newlyReached(emptyMap(), oct, listOf(line("Other", "UNPLANNED"))).isEmpty())
    }

    @Test fun theReminderGoesOutEveryEveningOnceWhateverWasLogged() {
        val evening = LocalDateTime.of(2026, 10, 6, 21, 0, 30)
        assertTrue(AlertRules.shouldRemind(evening, ""))
        assertTrue(AlertRules.shouldRemind(LocalDateTime.of(2026, 10, 6, 23, 40), "2026-10-05"))   // yesterday's does not count
        assertFalse(AlertRules.shouldRemind(evening, "2026-10-06"))                               // already sent today
        assertFalse(AlertRules.shouldRemind(LocalDateTime.of(2026, 10, 6, 20, 59), ""))           // not 9pm yet
        assertFalse(AlertRules.shouldRemind(LocalDateTime.of(2026, 10, 6, 15, 0), ""))
    }

    @Test fun theNextReminderIsTonightOrTomorrowAt9pm() {
        assertEquals(LocalDateTime.of(2026, 10, 6, 21, 0, 30), AlertRules.nextReminder(LocalDateTime.of(2026, 10, 6, 8, 0)))
        assertEquals(LocalDateTime.of(2026, 10, 6, 21, 0, 30), AlertRules.nextReminder(LocalDateTime.of(2026, 10, 6, 20, 59, 59)))
        // once it has passed, the next one is tomorrow
        assertEquals(LocalDateTime.of(2026, 10, 7, 21, 0, 30), AlertRules.nextReminder(LocalDateTime.of(2026, 10, 6, 21, 0, 30)))
        assertEquals(LocalDateTime.of(2026, 10, 7, 21, 0, 30), AlertRules.nextReminder(LocalDateTime.of(2026, 10, 6, 23, 59)))
        // across a month end
        assertEquals(LocalDateTime.of(2026, 11, 1, 21, 0, 30), AlertRules.nextReminder(LocalDateTime.of(2026, 10, 31, 22, 0)))
    }

    @Test fun theReminderFollowsTheChosenHour() {
        val eight = java.time.LocalTime.of(20, 0)
        assertTrue(AlertRules.shouldRemind(LocalDateTime.of(2026, 10, 6, 20, 5), "", eight))
        assertFalse(AlertRules.shouldRemind(LocalDateTime.of(2026, 10, 6, 19, 59), "", eight))
        assertEquals(LocalDateTime.of(2026, 10, 6, 20, 0, 30), AlertRules.nextReminder(LocalDateTime.of(2026, 10, 6, 8, 0), eight))
        assertEquals(LocalDateTime.of(2026, 10, 7, 20, 0, 30), AlertRules.nextReminder(LocalDateTime.of(2026, 10, 6, 20, 30), eight))
    }

    @Test fun reminderTextMentionsWhatIsAlreadyLogged() {
        val none = AlertRules.reminderText(0, 0.0)
        assertEquals("Log today's expenses", none.first)
        assertTrue(none.second.contains("Nothing logged"))
        val one = AlertRules.reminderText(1, 45.0)
        assertEquals("Anything else to log today?", one.first)
        assertTrue(one.second.contains("1 expense (45 EGP)"))
        assertTrue(AlertRules.reminderText(3, 1250.0).second.contains("3 expenses (1,250 EGP)"))
    }
}
