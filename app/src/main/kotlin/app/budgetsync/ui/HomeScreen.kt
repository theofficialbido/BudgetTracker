package app.budgetsync.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.IconButton
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import app.budgetsync.data.CategoryOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.budgetsync.MainViewModel
import app.budgetsync.data.AccountBalance
import app.budgetsync.data.Calc
import app.budgetsync.data.CategorySummary
import app.budgetsync.data.Entry
import app.budgetsync.data.MerchantName
import app.budgetsync.data.MonthSummary
import java.time.LocalDate
import kotlin.math.floor

/** Side margin for everything below the banner, which itself runs edge to edge. */
private val Side = Modifier.padding(horizontal = Spacing.screen)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: MainViewModel,
    categories: List<String>,
    onAdd: (income: Boolean) -> Unit,
    onCategory: (String) -> Unit,
    onStatistics: () -> Unit,
    onReview: () -> Unit,
    onAccount: (String) -> Unit,
    onSettings: () -> Unit,
) {
    val summary by vm.summary.collectAsState()
    val forecast by vm.forecast.collectAsState()
    val bounds by vm.bounds.collectAsState()
    var editingMonth by remember { mutableStateOf(false) }
    val leftToSpend by vm.leftToSpend.collectAsState()
    val templates by vm.expenseTemplates.collectAsState()
    val allEntries by vm.entries.collectAsState()
    val pending by vm.pending.collectAsState()
    val update by vm.updateNotice.collectAsState()
    val sampleLoaded by vm.sampleLoaded.collectAsState()
    val reminderHour by vm.reminderHour.collectAsState()
    val balances by vm.balances.collectAsState()
    val haptics = LocalHapticFeedback.current

    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var fabOpen by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = fabOpen) { fabOpen = false }
    var editing by remember { mutableStateOf<Entry?>(null) }
    var addingCategory by remember { mutableStateOf(false) }
    // Category cards: the order shown follows the saved one; a drag reorders it live and saves on drop.
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val drag = remember { CategoryDrag(listState, scope, haptics) { vm.setCategoryOrder(it) } }
    val categoryNames = summary.categories.map { it.name }
    LaunchedEffect(categoryNames) { if (drag.dragging == null) drag.names = categoryNames }
    if (drag.names.isEmpty() && categoryNames.isNotEmpty() && drag.dragging == null) drag.names = categoryNames
    val linesByName = summary.categories.associateBy { it.name }
    var reorderMode by rememberSaveable { mutableStateOf(false) }

    // Newest first.
    val entries = allEntries.sortedWith(
        compareByDescending<Entry> { it.date ?: LocalDate.MIN }.thenByDescending { it.createdAt },
    )
    val filtered = entries.filter { filter == null || it.category.equals(filter, ignoreCase = true) }
    val shown = filtered.take(40)
    // Each day's total counts all of that day's entries in the filter, even ones past the 40 shown.
    val dayTotals by vm.dayTotals.collectAsState()
    val dayNets = remember(allEntries, filter, dayTotals) {
        if (dayTotals) filtered.filter { it.date != null }.groupBy { it.date }.mapValues { Calc.dayNet(it.value) } else emptyMap()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // it sits above the + button, which already clears the tab bar
        snackbarHost = { SnackbarHost(LocalSnackbar.current) },
        floatingActionButton = {
            Column(Modifier.padding(bottom = LocalTabBarPadding.current), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                AnimatedVisibility(fabOpen, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        ExtendedFloatingActionButton(
                            onClick = { fabOpen = false; onAdd(true) },
                            icon = { Icon(categoryIcon(MainViewModel.INCOME), null) },
                            text = { Text("Add income") },
                            containerColor = incomeColor(),
                            contentColor = MaterialTheme.colorScheme.surface,
                        )
                        ExtendedFloatingActionButton(
                            onClick = { fabOpen = false; onAdd(false) },
                            icon = { Icon(Icons.Rounded.Add, null) },
                            text = { Text("Add expense") },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
                FloatingActionButton(
                    onClick = { fabOpen = !fabOpen },
                    containerColor = if (fabOpen) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (fabOpen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Icon(if (fabOpen) Icons.Rounded.Close else Icons.Rounded.Add, if (fabOpen) "Close menu" else "Add")
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding())) {
            LazyColumn(
                state = listState,
                // Room under the last item for the floating button, so it never covers a button or an amount.
                contentPadding = PaddingValues(bottom = Spacing.fabClearance + LocalTabBarPadding.current),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                item(key = "summary") { BalanceBanner(summary, forecast, leftToSpend, balances.size, Calc.hasOpeningBalances(balances), onSettings, onMonthDates = { editingMonth = true }) }
                item(key = "accounts") { AccountsRow(balances, onAccount, onSetUp = onSettings, modifier = Side) }

                // The bank said an account holds less than the app expected: an expense was probably never entered.
                pending.filter { it.isMissing }.forEach { m ->
                    item(key = "missing-${m.key}") {
                        // Left to spend is the accounts added up, so until this is fixed it shows the gap as still there.
                        NoticeRow(
                            Icons.Rounded.Warning, MaterialTheme.colorScheme.error,
                            title = "Did you forget an expense?",
                            subtitle = "${m.account ?: m.sender} has ${moneyPrecise(m.amount)} EGP less than the app expected",
                            onClick = onReview, modifier = Side,
                        )
                    }
                }

                val messages = pending.count { !it.isMissing }
                if (messages > 0) {
                    item(key = "pending") {
                        NoticeRow(
                            Icons.Rounded.MarkEmailUnread, MaterialTheme.colorScheme.tertiary,
                            title = "$messages to review",
                            subtitle = "Bank message${if (messages == 1) "" else "s"} waiting for you to confirm",
                            onClick = onReview, modifier = Side,
                        )
                    }
                }

                update?.let { available ->
                    item(key = "update") {
                        NoticeRow(
                            Icons.Rounded.SystemUpdate, MaterialTheme.colorScheme.secondary,
                            title = "Update available (${available.versionName})",
                            subtitle = "Your data is kept. Tap to install.",
                            onClick = onSettings, modifier = Side,
                        )
                    }
                }

                if (sampleLoaded) {
                    item(key = "sample") {
                        NoticeRow(
                            Icons.Rounded.Science, MaterialTheme.colorScheme.tertiary,
                            title = "Sample data",
                            subtitle = "Everything here is invented. Tap to clear it in Settings.",
                            onClick = onSettings, modifier = Side,
                        )
                    }
                }

                if (forecast.plannedTotal > 0 || forecast.leftToSpend != 0.0) {
                    item(key = "pace") { PaceCard(forecast, Side) }
                }

                if (templates.isNotEmpty()) {
                    item(key = "quick") {
                        Column {
                            SectionHeader("Quick add", Side)
                            LazyRow(contentPadding = PaddingValues(horizontal = Spacing.screen), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                items(templates.take(5)) { t ->
                                    AssistChip(
                                        onClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); vm.quickAdd(t) },
                                        label = { Text(t.displayLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        leadingIcon = { CategoryGlyph(t.category) },
                                        shape = CircleShape,
                                        colors = AssistChipDefaults.assistChipColors(containerColor = cardColor()),
                                        border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.widthIn(max = 240.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "cat-title") { SectionHeader("Categories", Side, action = "Statistics", onAction = onStatistics) }
                items(drag.names, key = { "cat-$it" }) { name ->
                    val t = linesByName[name] ?: return@items
                    val index = drag.names.indexOf(name)
                    val isDragged = drag.dragging == name
                    val reorder = CardReorder(
                        dragging = isDragged, showArrows = reorderMode,
                        canUp = index > 0, canDown = index < drag.names.lastIndex,
                        onUp = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); vm.moveCategory(name, -1) },
                        onDown = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); vm.moveCategory(name, 1) },
                        onStart = { drag.start(name) }, onDrag = { drag.drag(it) }, onEnd = { drag.end() },
                    )
                    val m = if (isDragged) {
                        Side.zIndex(1f).graphicsLayer { translationY = drag.delta; scaleX = 1.02f; scaleY = 1.02f; shadowElevation = 16f }
                    } else {
                        Side.animateItem()
                    }
                    CategoryCard(t, m, reorder) { if (!reorderMode && !drag.justDropped()) onCategory(t.name) }
                }
                item(key = "cat-add") {
                    Row(Side.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { addingCategory = true }) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(Spacing.xs))
                            Text("Add category")
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { reorderMode = !reorderMode }) {
                            Icon(if (reorderMode) Icons.Rounded.Check else Icons.Rounded.SwapVert, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(Spacing.xs))
                            Text(if (reorderMode) "Done" else "Reorder")
                        }
                    }
                }

                item(key = "recent-title") { SectionHeader("Recent", Side) }
                item(key = "filters") {
                    val options = listOf<String?>(null, MainViewModel.INCOME, MainViewModel.TRANSFER) + categories
                    LazyRow(contentPadding = PaddingValues(horizontal = Spacing.screen), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        items(options) { o ->
                            FilterChip(selected = filter == o, onClick = { filter = o }, label = { Text(o ?: "All") })
                        }
                    }
                }

                if (shown.isEmpty()) {
                    item(key = "empty") {
                        if (entries.isEmpty()) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                EmptyState(Icons.AutoMirrored.Rounded.ReceiptLong, "Nothing here yet", "Tap + to add your first expense.")
                                if (!sampleLoaded) {
                                    OutlinedButton(onClick = { vm.loadSampleData() }, modifier = Modifier.heightIn(min = 48.dp)) {
                                        Icon(Icons.Rounded.Science, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(Spacing.sm))
                                        Text("Try with sample data")
                                    }
                                    Text(
                                        "Invented accounts and entries to look around. Clear them any time in Settings.",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = Spacing.xxl, vertical = Spacing.sm),
                                    )
                                }
                            }
                        } else {
                            EmptyState(Icons.AutoMirrored.Rounded.ReceiptLong, "Nothing here", "Nothing in this filter.")
                        }
                    }
                }
                var lastLabel = ""
                shown.forEach { e ->
                    val label = dateLabel(e.date?.toString() ?: "")
                    if (label != lastLabel) {
                        lastLabel = label
                        val net = dayNets[e.date]
                        item(key = "h-$label-${e.key}") { DayHeader(label, Side, net) }
                    }
                    item(key = e.key) {
                        EntryRow(e, Side.animateItem()) { editing = e }
                    }
                }
            }
        }
    }

    editing?.let { EntryEditor(vm, it, categories, onDismiss = { editing = null }) }

    if (editingMonth) {
        MonthDatesDialog(
            bounds, summary.month, onStart = vm::startMonthOn, onEnd = vm::endMonthOn,
            onReset = vm::resetMonthDates, onDismiss = { editingMonth = false },
        )
    }

    // Ask once for permission to send the 9pm reminder (Android 13 and later need it to be granted).
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var askNotifications by remember {
        mutableStateOf(!app.budgetsync.data.Prefs(ctx).askedNotifications && !app.budgetsync.data.Alerts.hasPermission(ctx))
    }
    val notificationPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { askNotifications = false }
    if (askNotifications) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { app.budgetsync.data.Prefs(ctx).askedNotifications = true; askNotifications = false },
            title = { Text("Remind you at ${hourLabel(reminderHour)}?") },
            text = { Text("Every evening at ${hourLabel(reminderHour)} the app can remind you to log the day's expenses, so nothing gets forgotten. It needs permission to send notifications.") },
            confirmButton = {
                TextButton(onClick = {
                    app.budgetsync.data.Prefs(ctx).askedNotifications = true
                    notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { app.budgetsync.data.Prefs(ctx).askedNotifications = true; askNotifications = false }) { Text("Not now") }
            },
        )
    }

    if (addingCategory) {
        AddCategoryDialog(onAdd = vm::addCategory, onDismiss = { addingCategory = false })
    }
}

/**
 * "Today", "Yesterday", "Mon 28 Sep" above a day's entries. With [net] ([Calc.dayNet]) the day's total is at the end:
 * green when more came in than went out, red when less.
 */
@Composable
fun DayHeader(label: String, modifier: Modifier = Modifier, net: Double? = null) {
    val spoken = if (net == null) Modifier else Modifier.clearAndSetSemantics { contentDescription = "$label, ${dayTotalSpoken(net)}" }
    Row(modifier.fillMaxWidth().padding(top = Spacing.xs).then(spoken), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (net != null) {
            Text(
                dayTotalText(net), style = MaterialTheme.typography.labelLarge, maxLines = 1,
                color = when {
                    net > 0 -> incomeColor()
                    net < 0 -> negativeColor()
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

/**
 * The banner: the month, one hero number (left to spend: the total of the accounts, with a quiet caption saying so), a slim bar of spent against planned, and one quiet line
 * with money in, money out and the days left.
 */
@Composable
private fun BalanceBanner(summary: MonthSummary, forecast: Calc.Forecast, left: Double, accounts: Int, balancesSet: Boolean, onSettings: () -> Unit, onMonthDates: () -> Unit) {
    GradientHeader(
        title = monthLabel(summary.month),
        actions = {
            HeaderAction(Icons.Rounded.CalendarMonth, "Month dates", onMonthDates)
            HeaderAction(Icons.Rounded.Settings, "Settings", onSettings)
        },
    ) {
        Text("Left to spend", color = OnBannerMuted, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = Spacing.sm))
        val animated by animateFloatAsState(left.toFloat(), tween(700), label = "left")
        Row(verticalAlignment = Alignment.Bottom) {
            FitText(
                money(animated.toDouble()),
                style = MaterialTheme.typography.displaySmall,
                color = if (left < 0) onBannerStatus("OVER") else OnBanner,
                minFontSize = MaterialTheme.typography.titleLarge.fontSize,
                modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
            )
            Text(
                " EGP", color = OnBannerMuted, style = MaterialTheme.typography.titleMedium,
                maxLines = 1, modifier = Modifier.alignByBaseline(),
            )
        }
        Text(
            if (balancesSet) (if (accounts == 1) "From your account" else "From your $accounts accounts") else "From your accounts · set starting balances",
            color = OnBannerMuted, style = MaterialTheme.typography.bodySmall,
        )

        val planned = summary.total.planned
        val spent = summary.total.actual
        val spentFrac = if (planned <= 0) (if (spent > 0) 1f else 0f) else (spent / planned).toFloat().coerceIn(0f, 1f)
        val animFrac by animateFloatAsState(spentFrac, tween(700), label = "spent")
        Row(Modifier.padding(top = Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
            HeaderProgress(animFrac, onBannerStatus(summary.total.status), Modifier.weight(1f))
            Spacer(Modifier.width(Spacing.md))
            Text(
                if (planned > 0) "${money(spent)} / ${money(planned)}" else "${money(spent)} spent",
                color = OnBannerMuted, style = MaterialTheme.typography.labelMedium, maxLines = 1,
            )
        }
        StatLine(
            listOf(
                "${money(summary.incomeReceived)} in",
                "${money(spent)} out",
                "${forecast.daysLeft} day${if (forecast.daysLeft == 1) "" else "s"} left",
            ),
            color = OnBannerMuted,
            modifier = Modifier.padding(top = Spacing.sm),
        )
        if (planned <= 0) {
            Text(
                "Set a plan in each category below to see spent against planned.",
                color = OnBannerMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = Spacing.sm),
            )
        }
    }
}

/** What you can spend per day to last the month, in two short lines, plus a warning only when something is off pace. */
@Composable
private fun PaceCard(f: Calc.Forecast, modifier: Modifier = Modifier) {
    val days = "${f.daysLeft} day${if (f.daysLeft == 1) "" else "s"}"
    AppCard(modifier) {
        Row(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
            TonalIcon(Icons.Rounded.Speed, MaterialTheme.colorScheme.primary, size = 36.dp, iconSize = 20.dp)
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                if (f.leftToSpend <= 0) {
                    Text("Nothing left to spend", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "$days to go. Add income when it arrives and this updates.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        buildAnnotatedString {
                            // rounded down, as in BaseCamp: never suggest more than there is
                            append("About ")
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(money(floor(f.safePerDay))) }
                            append(" EGP a day")
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Normal),
                    )
                    Text(
                        "to last the $days left",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                f.projectedTotal?.let { projected ->
                    val over = f.plannedTotal > 0 && projected > f.plannedTotal
                    Text(
                        "At this pace: ${money(projected)} " + if (f.plannedTotal > 0) "of ${money(f.plannedTotal)} planned" else "this month",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (over) statusColor("WATCH") else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                f.atRisk.firstOrNull()?.let { c ->
                    val more = f.atRisk.size - 1
                    Text(
                        "${c.name} heading for ${money(c.projected)} of ${money(c.planned)}" + if (more > 0) " (+$more more)" else "",
                        style = MaterialTheme.typography.bodySmall, color = statusColor("WATCH"),
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}


/**
 * Drag-to-reorder state for the category cards in Home's LazyColumn. [names] is the order shown (updated live while a
 * card is dragged); [onDrop] gets the final order. The dragged card follows the finger through [delta], a pixel
 * offset from where its slot is; every swap shifts [delta] by the distance the slot moved so the card stays under it.
 */
private class CategoryDrag(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    private val haptics: HapticFeedback,
    private val onDrop: (List<String>) -> Unit,
) {
    var names by mutableStateOf<List<String>>(emptyList())
    var dragging by mutableStateOf<String?>(null)
    var delta by mutableFloatStateOf(0f)
    private var before: List<String> = emptyList()
    private var lastEndMs = 0L

    /** True just after a drop, so the lift of the finger is not also taken as a tap on the card. */
    fun justDropped() = System.currentTimeMillis() - lastEndMs < 500

    fun start(name: String) {
        before = names; dragging = name; delta = 0f
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun drag(dy: Float) {
        val name = dragging ?: return
        delta += dy
        val keys = names.map { "cat-$it" }.toSet()
        val info = list.layoutInfo
        val me = info.visibleItemsInfo.firstOrNull { it.key == "cat-$name" } ?: return
        val center = me.offset + me.size / 2f + delta
        val target = info.visibleItemsInfo.firstOrNull {
            it.key != me.key && it.key in keys && center >= it.offset && center <= it.offset + it.size
        }
        if (target != null) {
            val to = names.indexOf((target.key as String).removePrefix("cat-"))
            val from = names.indexOf(name)
            if (to >= 0 && from >= 0 && to != from) {
                names = CategoryOrder.move(names, from, to)
                delta -= if (to > from) (target.offset + target.size - (me.offset + me.size)).toFloat() else (target.offset - me.offset).toFloat()
            }
        }
        val edge = 96f
        val step = when {
            center < info.viewportStartOffset + edge -> -28f
            center > info.viewportEndOffset - edge -> 28f
            else -> 0f
        }
        if (step != 0f) scope.launch { delta += list.scrollBy(step) }
    }

    fun end() {
        if (dragging == null) return
        dragging = null; delta = 0f; lastEndMs = System.currentTimeMillis()
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (names != before) onDrop(names)
    }
}

/** What a category card needs to be reordered: the drag callbacks, and the up/down actions used by Reorder mode and screen readers. */
private class CardReorder(
    val dragging: Boolean, val showArrows: Boolean, val canUp: Boolean, val canDown: Boolean,
    val onUp: () -> Unit, val onDown: () -> Unit,
    val onStart: () -> Unit, val onDrag: (Float) -> Unit, val onEnd: () -> Unit,
)

@Composable
private fun CategoryCard(t: CategorySummary, modifier: Modifier = Modifier, reorder: CardReorder, onClick: () -> Unit) {
    val color = statusColor(t.status)
    val frac = if (t.planned <= 0) (if (t.actual > 0) 1f else 0f) else (t.actual / t.planned).toFloat().coerceIn(0f, 1f)
    val anim by animateFloatAsState(frac, tween(700), label = "cat")
    val actions = buildList {
        if (reorder.canUp) add(CustomAccessibilityAction("Move up") { reorder.onUp(); true })
        if (reorder.canDown) add(CustomAccessibilityAction("Move down") { reorder.onDown(); true })
    }
    AppCard(
        modifier
            .animateContentSize()
            .semantics { customActions = actions }
            .pointerInput(t.name) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { reorder.onStart() },
                    onDrag = { change, amount -> change.consume(); reorder.onDrag(amount.y) },
                    onDragEnd = { reorder.onEnd() },
                    onDragCancel = { reorder.onEnd() },
                )
            },
        onClick = onClick,
    ) {
        Column(Modifier.padding(start = Spacing.lg, end = Spacing.xs, top = Spacing.md, bottom = Spacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(t.name)
                Spacer(Modifier.width(Spacing.md))
                Column(Modifier.weight(1f)) {
                    Text(t.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (t.planned > 0) "${money(t.actual)} of ${money(t.planned)} EGP" else "${money(t.actual)} EGP · no plan",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                }
                Spacer(Modifier.width(Spacing.sm))
                Pill(t.status, color)
                if (reorder.showArrows) {
                    IconButton(onClick = reorder.onUp, enabled = reorder.canUp) { Icon(Icons.Rounded.KeyboardArrowUp, "Move ${t.name} up") }
                    IconButton(onClick = reorder.onDown, enabled = reorder.canDown) { Icon(Icons.Rounded.KeyboardArrowDown, "Move ${t.name} down") }
                } else {
                    // Drag from here at once; anywhere else on the card, press and hold first.
                    Icon(
                        Icons.Rounded.DragHandle, "Reorder ${t.name}: drag, or use the actions menu",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(40.dp)
                            .padding(Spacing.sm)
                            .pointerInput(t.name) {
                                detectDragGestures(
                                    onDragStart = { reorder.onStart() },
                                    onDrag = { change, amount -> change.consume(); reorder.onDrag(amount.y) },
                                    onDragEnd = { reorder.onEnd() },
                                    onDragCancel = { reorder.onEnd() },
                                )
                            },
                    )
                }
            }
            CardProgress(anim, color, Modifier.padding(top = Spacing.md, end = Spacing.sm))
        }
    }
}

/** A category's icon (or emoji) in a soft circle of its colour. */
@Composable
fun IconBadge(category: String, size: Dp = 40.dp) {
    val color = categoryColor(category)
    Box(Modifier.size(size).clip(CircleShape).background(color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        CategoryGlyph(category, size * 0.55f, color)
    }
}

/**
 * One line per entry: what it was (merchant names tidied for display), its category and account, and the amount.
 * A transfer shows "Main account → Cash" in grey, as neither income nor spending.
 */
@Composable
fun EntryRow(e: Entry, modifier: Modifier = Modifier, onClick: () -> Unit) {
    AppCard(modifier, onClick = onClick) {
        Row(Modifier.padding(horizontal = Spacing.md, vertical = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(e.category)
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(
                    MerchantName.clean(e.description).ifBlank { e.category },
                    style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Row(Modifier.padding(top = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    if (e.isTransfer) {
                        TransferLabel(e.account, e.toAccount, person = e.place)
                    } else {
                        CategoryTag(e.category, Modifier.weight(1f, fill = false))
                        e.account?.let {
                            Spacer(Modifier.width(Spacing.sm))
                            AccountLabel(it)
                        }
                    }
                }
            }
            Text(
                (if (e.isIncome) "+" else "") + moneyPrecise(e.amount),
                style = MaterialTheme.typography.titleSmall,
                color = when {
                    e.isIncome -> incomeColor()
                    e.isTransfer -> transferColor()
                    else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                modifier = Modifier.padding(start = Spacing.sm),
            )
        }
    }
}

/**
 * The accounts as small tiles just under the banner: each one's badge in its colour, its name and balance. Up to four
 * share the width; more scroll sideways. Tap one to open it. Until any balance is set, a quiet line opens Settings to set
 * up the accounts and their starting balances.
 */
@Composable
private fun AccountsRow(balances: List<AccountBalance>, onAccount: (String) -> Unit, onSetUp: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        if (balances.size <= 4) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                balances.forEach { b ->
                    AccountTile(b.name, b.balance, Modifier.weight(1f), onClick = { onAccount(b.name) })
                }
            }
        } else {
            LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                items(balances, key = { it.name }) { b ->
                    AccountTile(b.name, b.balance, Modifier.width(96.dp), onClick = { onAccount(b.name) })
                }
            }
        }
        val neverSet = balances.isNotEmpty() && !Calc.hasOpeningBalances(balances)
        if (neverSet) {
            Row(
                Modifier
                    .padding(top = Spacing.xs)
                    .clip(RoundedCornerShape(Corners.chip))
                    .clickable(role = Role.Button, onClick = onSetUp)
                    .padding(horizontal = Spacing.xs, vertical = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Edit, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(Spacing.sm))
                Text("Set up your accounts and starting balances", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
