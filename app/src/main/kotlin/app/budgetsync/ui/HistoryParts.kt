package app.budgetsync.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import app.budgetsync.data.HistoryFilter
import app.budgetsync.data.HistoryPeriod
import app.budgetsync.data.HistoryType
import app.budgetsync.data.MerchantName
import app.budgetsync.data.MonthReport
import kotlin.math.abs

/**
 * The search box and filters of Statistics, shown by its search button. One scrolling row holds a Filters chip (with how many are set) and the
 * type chips; Filters opens the period, account and category rows, each scrolling sideways like the chip rows on Home.
 * Typing searches the description, place and category. Changes are reported through [onChange].
 */
@Composable
internal fun HistoryFilterBar(
    filter: HistoryFilter, categories: List<String>, onChange: (HistoryFilter) -> Unit, modifier: Modifier = Modifier,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val extra = listOf(filter.period != null, filter.account != null, filter.category != null).count { it }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        OutlinedTextField(
            value = filter.query, onValueChange = { onChange(filter.copy(query = it)) },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Search shop, note or category") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (filter.query.isNotEmpty()) {
                    IconButton(onClick = { onChange(filter.copy(query = "")) }) { Icon(Icons.Rounded.Close, contentDescription = "Clear search") }
                }
            },
            shape = RoundedCornerShape(Corners.tile),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )
        ChipRow {
            FilterChip(
                selected = open || extra > 0, onClick = { open = !open },
                label = { Text(if (extra > 0) "Filters · $extra" else "Filters") },
                leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null, Modifier.size(18.dp)) },
                trailingIcon = { Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, Modifier.size(18.dp)) },
            )
            HistoryType.entries.forEach { t ->
                FilterChip(selected = filter.type == t, onClick = { onChange(filter.copy(type = t)) }, label = { Text(t.label) })
            }
            if (filter.isActive) TextButton(onClick = { onChange(HistoryFilter()) }) { Text("Clear") }
        }
        AnimatedVisibility(open) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                HistoryChipGroup("Period") {
                    HistoryPeriod.entries.forEach { p ->
                        FilterChip(
                            selected = filter.period == p, onClick = { onChange(filter.copy(period = if (filter.period == p) null else p)) },
                            label = { Text(p.label) },
                        )
                    }
                }
                HistoryChipGroup("Account") {
                    accountNames().forEach { a ->
                        FilterChip(
                            selected = filter.account == a, onClick = { onChange(filter.copy(account = if (filter.account == a) null else a)) },
                            label = { Text(a, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
                HistoryChipGroup("Category") {
                    categories.forEach { c ->
                        FilterChip(
                            selected = filter.category == c, onClick = { onChange(filter.copy(category = if (filter.category == c) null else c)) },
                            label = { Text(c, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChipRow(chips: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically,
    ) { chips() }
}

@Composable
private fun HistoryChipGroup(label: String, chips: @Composable () -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChipRow(chips)
    }
}

/** There is something to say about the month beyond the banner's figures. */
internal val MonthReport.hasHighlights: Boolean get() = hasData && (planned > 0 || income > 0 || biggest != null)

/**
 * What stands out in one month: spent against planned with its status, what was saved, anything over plan and the biggest
 * expense. Income, the change from the month before and the categories are in the banner and the list, so not repeated here.
 */
@Composable
internal fun MonthReportCard(report: MonthReport, modifier: Modifier = Modifier) {
    AppCard(modifier) {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            if (report.planned > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${money(report.spent)} of ${money(report.planned)} EGP planned",
                        style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f),
                    )
                    Pill(report.status, statusColor(report.status))
                }
            }
            if (report.income > 0) {
                HistoryStat(
                    if (report.saved >= 0) "Saved" else "Spent more than came in", "${money(abs(report.saved))} EGP",
                    if (report.saved >= 0) incomeColor() else statusColor("OVER"),
                )
            }
            report.overPlan.forEach { o ->
                if (o.actual > o.planned) HistoryStat("${o.name} over plan", "${money(o.actual - o.planned)} EGP", statusColor("OVER"))
                else HistoryStat("${o.name} plan", "All used", statusColor("OVER"))
            }
            report.biggest?.let { b ->
                HistoryStat("Biggest", "${MerchantName.clean(b.description).ifBlank { b.category }} · ${money(b.amount)}", MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun HistoryStat(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
