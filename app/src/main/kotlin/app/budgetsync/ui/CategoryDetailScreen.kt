package app.budgetsync.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.budgetsync.MainViewModel
import app.budgetsync.data.Calc
import app.budgetsync.data.Entry
import java.time.LocalDate
import java.time.YearMonth

private val Side = Modifier.padding(horizontal = Spacing.screen)

/** What one expense group (same description) added up to inside a category. */
private data class Group(val label: String, val entries: List<Entry>) {
    val total get() = entries.sumOf { it.amount }
}

/** Tap a category on Home to land here: where the money in it went, grouped by what it was spent on, then every entry. */
@Composable
fun CategoryDetailScreen(
    vm: MainViewModel, category: String, categories: List<String>, initialMonth: String?,
    onRenamed: (String) -> Unit, onBack: () -> Unit,
) {
    val allEntries by vm.entries.collectAsState()
    val custom by vm.customCategories.collectAsState()
    var editing by remember { mutableStateOf<Entry?>(null) }

    val bounds by vm.bounds.collectAsState()
    val thisMonth = bounds.monthOf(LocalDate.now())
    var monthText by rememberSaveable { mutableStateOf(initialMonth ?: thisMonth.toString()) }
    val month = YearMonth.parse(monthText)
    val isIncome = category.equals(Calc.INCOME, ignoreCase = true)

    val plans by vm.plans.collectAsState()
    var changingPlan by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf(false) }
    val summary = remember(allEntries, custom, month, plans, bounds) {
        Calc.summarize(allEntries, custom, month, plans, bounds)
    }
    val line = summary.categories.firstOrNull { it.name.equals(category, ignoreCase = true) }
    val items = remember(allEntries, category, month, bounds) {
        allEntries
            .filter { it.category.equals(category, ignoreCase = true) && it.date?.let { d -> bounds.monthOf(d) } == month }
            .sortedWith(compareByDescending<Entry> { it.date ?: LocalDate.MIN }.thenByDescending { it.createdAt })
    }
    val total = items.sumOf { it.amount }
    val groups = remember(items) {
        items.groupBy { it.description.trim().lowercase() }
            .map { (_, list) -> Group(list.first().description.trim().ifBlank { "(no description)" }, list) }
            .sortedByDescending { it.total }
    }
    val days = remember(items) { items.groupBy { it.date?.toString() ?: "" }.toList() }
    val dayTotals by vm.dayTotals.collectAsState()
    val expanded = remember { mutableStateOf(setOf<String>()) }

    Scaffold(containerColor = MaterialTheme.colorScheme.background, snackbarHost = { SnackbarHost(LocalSnackbar.current) }) { pad ->
        LazyColumn(
            Modifier.padding(bottom = pad.calculateBottomPadding()),
            contentPadding = PaddingValues(bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item(key = "header") {
                GradientHeader(
                    title = category, subtitle = if (isIncome) "Income" else "Category", onBack = onBack,
                    actions = { if (line != null) HeaderAction(Icons.Rounded.Edit, "Edit category") { editingCategory = true } },
                ) {
                    // Month switcher: two compact buttons with the month between.
                    Row(Modifier.fillMaxWidth().padding(top = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                        HeaderAction(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous month") { monthText = month.minusMonths(1).toString() }
                        Text(
                            monthLabel(month), color = OnBanner, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                        )
                        if (month < thisMonth) {
                            HeaderAction(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next month") { monthText = month.plusMonths(1).toString() }
                        } else {
                            Spacer(Modifier.size(48.dp))
                        }
                    }

                    Row(Modifier.padding(top = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(category, 48.dp)
                        Spacer(Modifier.width(Spacing.md))
                        Column(Modifier.weight(1f)) {
                            Text(if (isIncome) "Received" else "Spent", color = OnBannerMuted, style = MaterialTheme.typography.labelLarge)
                            Row(verticalAlignment = Alignment.Bottom) {
                                FitText(
                                    money(total), style = MaterialTheme.typography.displaySmall, color = OnBanner,
                                    minFontSize = MaterialTheme.typography.titleLarge.fontSize,
                                    modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                                )
                                Text(" EGP", color = OnBannerMuted, style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.alignByBaseline())
                            }
                        }
                        if (line != null) {
                            Pill(line.status, onBannerStatus(line.status), Modifier.padding(start = Spacing.sm))
                        }
                    }
                    if (line != null) {
                        val frac = if (line.planned <= 0) (if (line.actual > 0) 1f else 0f) else (line.actual / line.planned).toFloat().coerceIn(0f, 1f)
                        val anim by animateFloatAsState(frac, tween(600), label = "detail")
                        Row(Modifier.padding(top = Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
                            HeaderProgress(anim, onBannerStatus(line.status), Modifier.weight(1f))
                            Spacer(Modifier.width(Spacing.md))
                            Text(
                                if (line.planned > 0) "${money(line.actual)} / ${money(line.planned)}" else "No plan set",
                                color = OnBannerMuted, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                            )
                        }
                        if (line.planned > 0) {
                            StatLine(
                                listOf("${(line.percent * 100).toInt()}% of plan used"),
                                color = OnBannerMuted, modifier = Modifier.padding(top = Spacing.sm),
                            )
                        }
                    }
                    if (items.isNotEmpty()) {
                        StatLine(
                            listOf("${items.size} ${if (items.size == 1) "entry" else "entries"}", "average ${moneyPrecise(total / items.size)} EGP"),
                            color = OnBannerMuted, modifier = Modifier.padding(top = Spacing.xs),
                        )
                    }
                }
            }

            if (line != null) {
                item(key = "plan") {
                    AppCard(Side) {
                        Row(Modifier.padding(start = Spacing.lg, end = Spacing.xs, top = Spacing.xs, bottom = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(vertical = Spacing.sm)) {
                                Text("Monthly plan", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(if (line.planned > 0) "${money(line.planned)} EGP" else "Not set", style = MaterialTheme.typography.titleMedium)
                            }
                            IconButton(onClick = { changingPlan = true }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Change plan", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }

            if (items.isEmpty()) {
                item(key = "empty") {
                    EmptyState("Nothing here", "Nothing in $category in ${monthLabel(month)}.") { CategoryGlyph(category, 52.dp, emptyStateTint()) }
                }
            } else {
                item(key = "where-title") { SectionHeader("Where it went", Side) }
                items(groups, key = { "g-${it.label}" }) { g ->
                    val open = g.label in expanded.value
                    val share = if (total <= 0) 0f else (g.total / total).toFloat().coerceIn(0f, 1f)
                    val animShare by animateFloatAsState(share, tween(600), label = "share")
                    AppCard(
                        Side.animateContentSize().semantics { stateDescription = if (open) "Expanded" else "Collapsed" },
                        onClick = { expanded.value = if (open) expanded.value - g.label else expanded.value + g.label },
                    ) {
                        Column(Modifier.padding(horizontal = Spacing.md, vertical = Spacing.md)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(g.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${g.entries.size}× · ${(share * 100).toInt()}% of ${category.lowercase()}",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(moneyPrecise(g.total), style = MaterialTheme.typography.titleSmall, maxLines = 1, modifier = Modifier.padding(start = Spacing.sm))
                                Icon(
                                    if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    if (open) "Collapse" else "Expand",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = Spacing.xs),
                                )
                            }
                            CardProgress(animShare, accentFor(category), Modifier.padding(top = Spacing.md))
                            AnimatedVisibility(open) {
                                Column(Modifier.padding(top = Spacing.sm)) {
                                    g.entries.forEach { e ->
                                        Row(
                                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { editing = e },
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(dateLabel(e.date?.toString() ?: ""), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                            Text(moneyPrecise(e.amount), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "all-title") { SectionHeader("All entries", Side) }
                days.forEach { (day, list) ->
                    item(key = "d-$day") { DayHeader(dateLabel(day), Side, if (dayTotals && day.isNotEmpty()) Calc.dayNet(list) else null) }
                    items(list, key = { "e-${it.key}" }) { e ->
                        EntryRow(e, Side) { editing = e }
                    }
                }
            }
        }
    }

    editing?.let { EntryEditor(vm, it, categories, onDismiss = { editing = null }) }

    if (editingCategory && line != null) {
        EditCategoryDialog(
            line.name, line.planned,
            onSave = { name, planned, emoji ->
                vm.editCategory(line.name, name, planned, emoji).also { error -> if (error == null) onRenamed(name.trim()) }
            },
            onDismiss = { editingCategory = false },
        )
    }

    if (changingPlan && line != null) {
        var text by remember(line.name) { mutableStateOf(java.math.BigDecimal.valueOf(line.planned).stripTrailingZeros().toPlainString()) }
        val value = app.budgetsync.data.Amounts.parse(text)
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { changingPlan = false },
            title = { Text("Plan for ${line.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    androidx.compose.material3.OutlinedTextField(
                        value = text, onValueChange = { text = app.budgetsync.data.Amounts.clean(it) },
                        label = { Text("EGP a month") }, singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "Used for this category's progress and alerts.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = { vm.setPlan(line.name, value!!); changingPlan = false },
                    enabled = value != null && value >= 0,
                ) { Text("Save") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { changingPlan = false }) { Text("Cancel") } },
        )
    }
}
