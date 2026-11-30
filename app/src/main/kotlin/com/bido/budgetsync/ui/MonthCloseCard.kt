package com.bido.budgetsync.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.bido.budgetsync.data.PendingClose
import java.time.format.TextStyle
import java.util.Locale

private fun YearMonthName(m: java.time.YearMonth) = m.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

/**
 * Shown on Home once a month has ended with a decision still open: carry what is left into the new month, or use it
 * (invest, treat yourself) and start the new month at 0.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MonthCloseCard(p: PendingClose, onDecide: (reset: Boolean, invested: Double, splurged: Double) -> Unit, modifier: Modifier = Modifier) {
    var choosing by remember(p.month) { mutableStateOf(false) }
    val name = YearMonthName(p.month)
    val next = YearMonthName(p.month.plusMonths(1))
    val left = p.balance > 0

    NoticeCard(Icons.Rounded.EventRepeat, if (left) incomeColor() else statusColor("OVER"), modifier) {
        Column(Modifier.padding(end = Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(
                if (left) "$name: ${money(p.balance)} EGP left" else "$name: ${money(-p.balance)} EGP over",
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                if (left) "Carry it into $next, or put it to use and start $next at 0?"
                else "Carry the shortfall into $next, or start $next fresh at 0?",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Button(onClick = { onDecide(false, 0.0, 0.0) }) { Text(if (left) "Carry it over" else "Carry the shortfall") }
                FilledTonalButton(onClick = { if (left) choosing = true else onDecide(true, 0.0, 0.0) }) {
                    Text(if (left) "Invest or treat" else "Start at 0")
                }
            }
        }
    }

    if (choosing && left) {
        var invest by remember(p.month) { mutableStateOf((p.balance / 2).toFloat()) }
        val investAmount = invest.toDouble().let { Math.round(it).toDouble() }.coerceIn(0.0, p.balance)
        val treat = (p.balance - investAmount).coerceAtLeast(0.0)
        val half = Math.round(p.balance / 2).toDouble()
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text("Put ${money(p.balance)} EGP to use") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    Text("$next will start at 0. Decide how the $name leftover is split.", style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        Column(Modifier.weight(1f)) {
                            Text("Invest", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            FitText(money(investAmount) + " EGP", style = MaterialTheme.typography.titleLarge, color = incomeColor())
                        }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text("Treat myself", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            FitText(money(treat) + " EGP", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    Slider(
                        value = invest, onValueChange = { invest = it }, valueRange = 0f..p.balance.toFloat(),
                        modifier = Modifier.semantics {
                            contentDescription = "Split between investing and treating yourself"
                            stateDescription = "Invest ${money(investAmount)} EGP, treat ${money(treat)} EGP"
                        },
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        val chip = RoundedCornerShape(Corners.chip)
                        FilterChip(selected = investAmount == p.balance, onClick = { invest = p.balance.toFloat() }, shape = chip, label = { Text("All invest") })
                        FilterChip(selected = investAmount == half, onClick = { invest = (p.balance / 2).toFloat() }, shape = chip, label = { Text("Half and half") })
                        FilterChip(selected = investAmount == 0.0, onClick = { invest = 0f }, shape = chip, label = { Text("All treat") })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { choosing = false; onDecide(true, investAmount, treat) }) { Text("Start $next at 0") }
            },
            dismissButton = { TextButton(onClick = { choosing = false }) { Text("Cancel") } },
        )
    }
}
