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
import app.budgetsync.data.MonthReport
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The search box and filters at the top of History. One scrolling row holds a Filters chip (with how many are set) and the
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

/** Plain-English comparison with the month before, e.g. "1,200 EGP more than November (+15%)". */
internal fun monthChangeText(r: MonthReport): String {
    val prev = r.month.minusMonths(1).month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    if (r.previousSpent <= 0) return "Nothing recorded in $prev to compare with."
    val pct = r.changePercent?.let { abs(it * 100).roundToInt() }
    return when {
        r.change > 0.5 -> "Spent ${money(r.change)} EGP more than $prev (+$pct%)."
        r.change < -0.5 -> "Spent ${money(-r.change)} EGP less than $prev (-$pct%)."
        else -> "About the same as $prev."
    }
}

/**
 * One month told on a card: spent against planned with its status, income, saved, the top three categories, anything over
 * plan, the biggest single expense and how it compares with the month before.
 */
@Composable
internal fun MonthReportCard(report: MonthReport, modifier: Modifier = Modifier, onCategory: (String) -> Unit = {}) {
    AppCard(modifier) {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text("${monthLabel(report.month)} summary", style = MaterialTheme.typography.titleMedium)
            if (!report.hasData) {
                Text("Nothing recorded this month.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (report.planned > 0) "Spent ${money(report.spent)} of ${money(report.planned)} EGP planned" else "Spent ${money(report.spent)} EGP",
                    style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f),
                )
                if (report.planned > 0) Text(report.status, style = MaterialTheme.typography.labelLarge, color = statusColor(report.status))
            }
            HistoryStat("Income", "${money(report.income)} EGP", incomeColor())
            HistoryStat(
                if (report.saved >= 0) "Saved" else "Overspent vs income", "${money(abs(report.saved))} EGP",
                if (report.saved >= 0) incomeColor() else statusColor("OVER"),
            )
            if (report.topCategories.isNotEmpty()) {
                Text("Top categories", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                report.topCategories.forEach { c ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(c.name)
                        Spacer(Modifier.width(Spacing.md))
                        Text(c.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${money(c.amount)} · ${(c.share * 100).roundToInt()}%", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (report.overPlan.isNotEmpty()) {
                Text("Over plan", style = MaterialTheme.typography.labelMedium, color = statusColor("OVER"))
                report.overPlan.forEach { o ->
                    Text(
                        "${o.name}: ${money(o.actual)} of ${money(o.planned)} (${if (o.actual > o.planned) "${money(o.actual - o.planned)} over" else "all used"})",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            report.biggest?.let { b ->
                val what = b.description.ifBlank { b.category }
                HistoryStat("Biggest expense", "${money(b.amount)} · $what", MaterialTheme.colorScheme.onSurface)
            }
            Text(monthChangeText(report), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
