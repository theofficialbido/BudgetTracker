package com.bido.budgetsync.data

import java.time.LocalDate
import java.time.YearMonth

/**
 * Where each month really begins. A month keeps its name (October stays October) but can start early, e.g. October from
 * the 25th of September; the month before it then ends the day before. Ending a month early on the 27th is the same thing
 * seen from the other side: the next month starts on the 28th. Months without an entry here start on their 1st.
 */
class MonthBounds(starts: Map<YearMonth, LocalDate> = emptyMap()) {
    /** Only starts that differ from the 1st, and that are inside the allowed window (see [allowedStarts]). */
    val starts: Map<YearMonth, LocalDate> = starts.filter { (m, d) -> d != m.atDay(1) }

    fun start(m: YearMonth): LocalDate = starts[m] ?: m.atDay(1)

    /** The last day of [m]: the day before the next month starts. */
    fun end(m: YearMonth): LocalDate = start(m.plusMonths(1)).minusDays(1)

    fun length(m: YearMonth): Int = (end(m).toEpochDay() - start(m).toEpochDay()).toInt() + 1

    /** The month a date belongs to. A start can only move within the neighbouring month, so one step either way is enough. */
    fun monthOf(date: LocalDate): YearMonth {
        val m = YearMonth.from(date)
        return when {
            date >= start(m.plusMonths(1)) -> m.plusMonths(1)
            date < start(m) -> m.minusMonths(1)
            else -> m
        }
    }

    /** Dates that [m] may start on: after the previous month's start, before the next month's, and no earlier than the 1st of the month before. */
    fun allowedStarts(m: YearMonth): ClosedRange<LocalDate> {
        val earliest = maxOf(m.minusMonths(1).atDay(1), start(m.minusMonths(1)).plusDays(1))
        val latest = minOf(m.atEndOfMonth(), start(m.plusMonths(1)).minusDays(1))
        return earliest..latest
    }

    /** A copy with [m] starting on [date] (or back to the 1st). Returns null if [date] is not allowed for [m]. */
    fun withStart(m: YearMonth, date: LocalDate): MonthBounds? =
        if (date in allowedStarts(m)) MonthBounds(starts + (m to date)) else null

    fun reset(m: YearMonth) = MonthBounds(starts - m)

    fun encode(): String = starts.entries.joinToString(";") { "${it.key}=${it.value}" }

    companion object {
        val CALENDAR = MonthBounds()

        fun decode(s: String): MonthBounds = MonthBounds(
            s.split(';').mapNotNull { part ->
                val i = part.indexOf('=')
                if (i <= 0) null else runCatching { YearMonth.parse(part.substring(0, i)) to LocalDate.parse(part.substring(i + 1)) }.getOrNull()
            }.toMap(),
        )
    }
}
