package app.budgetsync.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.budgetsync.data.Entry
import app.budgetsync.data.HistoryFilter
import app.budgetsync.data.MonthReport
import java.time.LocalDate
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.budgetsync.MainViewModel
import app.budgetsync.data.Calc
import app.budgetsync.data.CheckIn
import app.budgetsync.data.HistoryPeriod
import app.budgetsync.data.HistoryType
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val Side = Modifier.padding(horizontal = Spacing.screen)

private val FilterSaver = listSaver<HistoryFilter, String?>(
    save = { listOf(it.query, it.type.name, it.account, it.category, it.period?.name) },
    restore = { (query, type, account, category, period) ->
        HistoryFilter(query.orEmpty(), HistoryType.valueOf(type!!), account, category, period?.let { HistoryPeriod.valueOf(it) })
    },
)

/** How many categories show before "Show all". */
private const val TOP_CATEGORIES = 5

private fun shortMonth(m: YearMonth) = m.format(DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH))
private fun fullMonth(m: YearMonth) = m.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

/**
 * Statistics: the chosen month in the banner, the weekly check-in, a bar for each month, what stood out, and where the
 * money went. The search button swaps all that for the matching entries, grouped by day; tap one to edit it.
 */
@Composable
fun HistoryScreen(vm: MainViewModel, onCategory: (name: String, month: String) -> Unit, onCheckIn: () -> Unit) {
    val entries by vm.entries.collectAsState()
    val custom by vm.customCategories.collectAsState()

    val bounds by vm.bounds.collectAsState()
    val now = bounds.monthOf(java.time.LocalDate.now())
    var selectedText by rememberSaveable { mutableStateOf(now.toString()) }
    val selected = YearMonth.parse(selectedText)

    val plans by vm.plans.collectAsState()
    val accounts by vm.accountRows.collectAsState()
    val points = remember(entries, custom, now, plans, bounds, accounts) { Calc.history(entries, custom, now, 6, plans, bounds, accounts) }
    val current = remember(entries, custom, selected, plans, bounds) { Calc.summarize(entries, custom, selected, plans, bounds) }
    val previous = remember(entries, custom, selected, plans, bounds) { Calc.summarize(entries, custom, selected.minusMonths(1), plans, bounds) }
    // what the accounts held at the end of the selected month, or null for a month before any opening day
    val leftAtEnd = remember(entries, accounts, selected, bounds) { Calc.totalAsOf(entries, accounts, bounds.end(selected)) }
    val rows = current.categories.filter { it.actual > 0 || previous.categories.firstOrNull { p -> p.name == it.name }?.actual.let { a -> a != null && a > 0 } }
        .sortedByDescending { it.actual }
    val prevName = shortMonth(selected.minusMonths(1))
    val categoryNames by vm.categories.collectAsState()
    var filter by rememberSaveable(stateSaver = FilterSaver) { mutableStateOf(HistoryFilter()) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var allCategories by rememberSaveable { mutableStateOf(false) }
    val lastCheckIn by vm.lastCheckIn.collectAsState()
    var editing by remember { mutableStateOf<Entry?>(null) }
    val results = remember(entries, filter, bounds) { if (filter.isActive) filter.apply(entries, LocalDate.now(), bounds) else emptyList() }
    val totals = remember(results) { HistoryFilter.totals(results) }
    val days = remember(results) { results.groupBy { it.date }.toList() }
    val report = remember(entries, custom, selected, plans, bounds) { MonthReport.of(selected, entries, custom, plans, bounds) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(LocalSnackbar.current, Modifier.padding(bottom = LocalTabBarPadding.current)) },
    ) { pad ->
        LazyColumn(
            Modifier.padding(bottom = pad.calculateBottomPadding()).imePadding(),
            contentPadding = PaddingValues(bottom = Spacing.xxl + LocalTabBarPadding.current),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item(key = "summary") {
                GradientHeader(
                    title = "Statistics", subtitle = monthLabel(selected),
                    actions = {
                        if (searching) HeaderAction(Icons.Rounded.Close, "Close search") { searching = false; filter = HistoryFilter() }
                        else HeaderAction(Icons.Rounded.Search, "Search and filter entries") { searching = true }
                    },
                ) {
                    Text(
                        "Spent in ${fullMonth(selected)}", color = OnBannerMuted, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(top = Spacing.sm),
                    )
                    Row(verticalAlignment = Alignment.Bottom) {
                        FitText(
                            money(current.total.actual), style = MaterialTheme.typography.displaySmall, color = OnBanner,
                            minFontSize = MaterialTheme.typography.titleLarge.fontSize,
                            modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                        )
                        Text(" EGP", color = OnBannerMuted, style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.alignByBaseline())
                    }
                    StatLine(
                        listOf("${money(current.incomeReceived)} in", "${leftAtEnd?.let { money(it) } ?: "—"} left"),
                        color = OnBannerMuted, modifier = Modifier.padding(top = Spacing.sm),
                    )
                    val diff = current.total.actual - previous.total.actual
                    if (previous.total.actual > 0 || current.total.actual > 0) {
                        Text(
                            when {
                                previous.total.actual <= 0 -> "Nothing recorded in $prevName to compare with."
                                diff > 0.5 -> "${money(diff)} EGP more than $prevName."
                                diff < -0.5 -> "${money(-diff)} EGP less than $prevName."
                                else -> "About the same as $prevName."
                            },
                            color = OnBanner, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = Spacing.sm),
                        )
                    }
                }
            }

            if (searching) {
                item(key = "filters") { HistoryFilterBar(filter, categoryNames, { filter = it }, Side) }
            }

            if (filter.isActive) {
                item(key = "result-head") {
                    Text(
                        "${totals.count} ${if (totals.count == 1) "entry" else "entries"} · spent ${money(totals.spent)} · in ${money(totals.income)}",
                        style = MaterialTheme.typography.titleSmall, modifier = Side,
                    )
                }
                if (results.isEmpty()) {
                    item(key = "result-empty") {
                        EmptyState(Icons.Rounded.Search, "Nothing matches", "Try a different search, or tap Clear to reset the filters.")
                    }
                }
                days.forEach { (day, list) ->
                    item(key = "day-${day ?: "none"}") {
                        Text(
                            day?.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH)) ?: "No date",
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Side,
                        )
                    }
                    items(list, key = { "e-${it.key}" }) { e -> EntryRow(e, Side) { editing = e } }
                }
            } else {
            item(key = "check-in") {
                val due = CheckIn.due(lastCheckIn, LocalDate.now())
                NoticeRow(
                    Icons.Rounded.TaskAlt, if (due) MaterialTheme.colorScheme.primary else incomeColor(),
                    title = "Weekly check-in",
                    subtitle = lastCheckIn?.let { "Last done ${dateLabel(it.toString()).replaceFirstChar { c -> if (it >= LocalDate.now().minusDays(1)) c.lowercaseChar() else c }}" }
                        ?: "Check messages, cash and balances",
                    onClick = onCheckIn, modifier = Side,
                )
            }

            item(key = "chart") {
                AppCard(Side) {
                    Column(Modifier.padding(Spacing.lg)) {
                        Text("Spending by month", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = Spacing.md))
                        MonthBars(points, selected) { selectedText = it.toString() }
                        ChartLegend(Modifier.padding(top = Spacing.md))
                    }
                }
            }

            if (report.hasHighlights) item(key = "report") { MonthReportCard(report, Side) }

            if (rows.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        Icons.Rounded.BarChart, "Nothing to compare yet",
                        "Nothing recorded in ${monthLabel(selected)}. Pick another month above, or add an expense.",
                    )
                }
            } else {
                item(key = "cat-title") { SectionHeader("Where it went", Side) }
                val total = current.total.actual.coerceAtLeast(1.0)
                item(key = "categories") {
                    AppCard(Side) {
                        Column(Modifier.padding(vertical = Spacing.xs)) {
                            (if (allCategories) rows else rows.take(TOP_CATEGORIES)).forEach { c ->
                                CategoryShare(
                                    c.name, c.actual, (c.actual / total).toFloat().coerceIn(0f, 1f),
                                    before = previous.categories.firstOrNull { it.name == c.name }?.actual ?: 0.0, prevName = prevName,
                                ) { onCategory(c.name, selected.toString()) }
                            }
                            if (rows.size > TOP_CATEGORIES) {
                                TextButton(onClick = { allCategories = !allCategories }, Modifier.align(Alignment.CenterHorizontally)) {
                                    Text(if (allCategories) "Show fewer" else "Show all ${rows.size}")
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
    editing?.let { e -> EntryEditor(vm, e, categoryNames) { editing = null } }
}

/** One category of the month: its amount, a thin bar for its share, and the change from the month before when there is one. */
@Composable
private fun CategoryShare(name: String, actual: Double, share: Float, before: Double, prevName: String, onClick: () -> Unit) {
    val anim by animateFloatAsState(share, tween(600), label = "bar")
    val change = actual - before
    val changeText = when {
        before <= 0 && actual > 0 -> "New this month"
        change > 0.5 -> "${money(change)} more than $prevName"
        change < -0.5 -> "${money(-change)} less than $prevName"
        else -> null
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(name, 36.dp)
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Row {
                Text(
                    name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Text(money(actual), style = MaterialTheme.typography.titleSmall, maxLines = 1, modifier = Modifier.padding(start = Spacing.sm))
            }
            CardProgress(anim, accentFor(name), Modifier.padding(top = Spacing.xs))
            changeText?.let {
                Text(
                    it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.xs),
                )
            }
        }
    }
}

/** What the bars and the green tick mean, in words as well as shape. */
@Composable
private fun ChartLegend(modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 10.dp, height = 14.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(4.dp)))
            Spacer(Modifier.width(Spacing.xs))
            Text("Spent", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 14.dp, height = 3.dp).background(incomeColor(), RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(Spacing.xs))
            Text("Received", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A rounded bar for each month's spending, a green tick for income. The chosen month is wider, bolder and in the banner gradient. */
@Composable
private fun MonthBars(points: List<Calc.MonthPoint>, selected: YearMonth, onSelect: (YearMonth) -> Unit) {
    val top = points.maxOf { maxOf(it.spent, it.income) }.coerceAtLeast(1.0)
    val chartHeight = 130.dp
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
        points.forEach { p ->
            val isSelected = p.month == selected
            val bar by animateFloatAsState((p.spent / top).toFloat(), tween(600), label = "m-bar")
            val tick = (p.income / top).toFloat().coerceIn(0f, 1f)
            val description = "${fullMonth(p.month)}, spent ${money(p.spent)} EGP" +
                (if (p.income > 0) ", received ${money(p.income)} EGP" else "") + if (isSelected) ", selected" else ""
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(Corners.chip))
                    .clickable(onClickLabel = "Show ${fullMonth(p.month)}") { onSelect(p.month) }
                    .semantics(mergeDescendants = true) { contentDescription = description; this.selected = isSelected },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                FitText(
                    moneyShort(p.spent), style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    minFontSize = MaterialTheme.typography.labelSmall.fontSize * 0.8f,
                )
                Spacer(Modifier.height(Spacing.xs))
                Box(Modifier.fillMaxWidth().height(chartHeight), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier.width(if (isSelected) 32.dp else 22.dp).fillMaxHeight(bar.coerceIn(0.02f, 1f))
                            .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
                            .then(
                                if (isSelected) Modifier.background(HeaderGradient)
                                else Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                            ),
                    )
                    if (p.income > 0) {
                        Box(Modifier.fillMaxHeight(tick).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                            Box(Modifier.width(36.dp).height(3.dp).background(incomeColor(), RoundedCornerShape(2.dp)))
                        }
                    }
                }
                Text(
                    shortMonth(p.month), style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = Spacing.xs),
                )
            }
        }
    }
}
