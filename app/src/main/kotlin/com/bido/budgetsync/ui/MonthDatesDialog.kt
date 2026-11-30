package com.bido.budgetsync.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.bido.budgetsync.data.MonthBounds
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

private fun LocalDate.utcMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.utcDate() = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

/**
 * Lets a month start or end on a day other than the 1st / last day. The month keeps its name and its statistics; only the
 * days it covers change. [onStart] and [onEnd] return an error to show, or null when the change was made.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthDatesDialog(
    bounds: MonthBounds, initial: YearMonth,
    onStart: (YearMonth, LocalDate) -> String?, onEnd: (YearMonth, LocalDate) -> String?,
    onReset: (YearMonth) -> Unit, onDismiss: () -> Unit,
) {
    var month by remember { mutableStateOf(initial) }
    var picking by remember { mutableStateOf<String?>(null) }   // "start" or "end"
    var error by remember { mutableStateOf<String?>(null) }

    val start = bounds.start(month)
    val end = bounds.end(month)
    val custom = start != month.atDay(1) || end != month.atEndOfMonth()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Month dates") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { month = month.minusMonths(1); error = null }) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous month")
                    }
                    Text(
                        monthLabel(month), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                        maxLines = 1, modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { month = month.plusMonths(1); error = null }) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next month")
                    }
                }
                Text(
                    "${start.format(dayFormat)} to ${end.format(dayFormat)}",
                    style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Start it early, or end it early. Its numbers stay under the month's name; the month before or after " +
                        "simply picks up the days.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    FilledTonalButton(onClick = { picking = "start"; error = null }, modifier = Modifier.weight(1f)) { Text("Change start", maxLines = 1) }
                    FilledTonalButton(onClick = { picking = "end"; error = null }, modifier = Modifier.weight(1f)) { Text("Change end", maxLines = 1) }
                }
                if (custom) TextButton(onClick = { onReset(month); error = null }) { Text("Back to the 1st – last day") }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )

    picking?.let { which ->
        val starting = which == "start"
        // The start of this month is the day after the previous month's end, so both pickers choose from the same set of days.
        val allowed = bounds.allowedStarts(if (starting) month else month.plusMonths(1))
        val range = if (starting) allowed else allowed.start.minusDays(1)..allowed.endInclusive.minusDays(1)
        val initialDate = (if (starting) start else end).coerceIn(range.start, range.endInclusive)
        val state = rememberDatePickerState(
            initialSelectedDateMillis = initialDate.utcMillis(),
            initialDisplayedMonthMillis = initialDate.utcMillis(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis.utcDate() in range
                override fun isSelectableYear(year: Int) = year in range.start.year..range.endInclusive.year
            },
        )
        DatePickerDialog(
            onDismissRequest = { picking = null },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.utcDate()?.let { d ->
                        error = if (starting) onStart(month, d) else onEnd(month, d)
                    }
                    picking = null
                }) { Text(if (starting) "Start here" else "End here") }
            },
            dismissButton = { TextButton(onClick = { picking = null }) { Text("Cancel") } },
        ) { DatePicker(state = state, title = { Text("  ${monthLabel(month)} ${if (starting) "starts" else "ends"} on") }) }
    }
}
