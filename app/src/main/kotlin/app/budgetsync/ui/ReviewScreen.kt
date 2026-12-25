package app.budgetsync.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.budgetsync.MainViewModel
import app.budgetsync.data.Amounts
import app.budgetsync.data.Calc
import app.budgetsync.data.Entry
import app.budgetsync.data.MerchantName
import app.budgetsync.data.PendingSms
import app.budgetsync.data.ReviewConfirm
import app.budgetsync.data.ReviewDraft
import app.budgetsync.data.ReviewLogic
import app.budgetsync.data.ReviewMode
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

private enum class BulkAction { CONFIRM, DISMISS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(vm: MainViewModel, categories: List<String>, onBack: () -> Unit) {
    val pending by vm.pending.collectAsState()
    val entries by vm.entries.collectAsState()
    val byId = remember(entries) { entries.associateBy { it.key } }
    val savedIds = remember(entries) { entries.map { it.key }.toSet() }
    val known = remember(entries) { ReviewLogic.merchantCategories(entries) }
    val duplicates = remember(pending) { ReviewLogic.duplicateKeys(pending) }
    val accountRows = LocalAccounts.current

    // The values each card holds. Untouched cards use their starting values, remembered so they do not shift while you work.
    val edits = remember { mutableStateMapOf<String, ReviewDraft>() }
    val starts = remember { HashMap<String, ReviewDraft>() }
    fun draftOf(p: PendingSms): ReviewDraft = edits[p.key] ?: starts.getOrPut(p.key) {
        // The account comes from the message (its linked card number or its sender's setting), never a guess: a card without
        // one waits for a choice.
        val account = p.account ?: vm.cardAccount(p.cardRef) ?: vm.senderAccount(p.sender)
        val usual = account?.let { a -> accountRows.firstOrNull { it.name.equals(a, ignoreCase = true) } }?.defaultCategory
        val category =
            if (p.incoming || p.isTransfer) Calc.OTHER else ReviewLogic.suggestCategory(p.merchant, known, categories, usual)
        ReviewLogic.initialDraft(p, account, category)
    }

    var expanded by remember { mutableStateOf<String?>(null) }
    // A card with no amount opens by itself so the amount can be typed; this holds the ones the user closed again.
    var closedByUser by remember { mutableStateOf(setOf<String>()) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var dialog by remember { mutableStateOf<Pair<BulkAction, Boolean>?>(null) } // action, applies to the selection
    var pickCategory by remember { mutableStateOf(false) }
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()

    val chosen = pending.filter { it.key in selected && !it.isReversal }
    val selecting = chosen.isNotEmpty()
    BackHandler(enabled = selecting) { selected = emptySet() }
    fun confirmable(list: List<PendingSms>): List<ReviewConfirm> =
        list.filter { ReviewLogic.quickConfirmable(it, savedIds) }.mapNotNull { ReviewLogic.toConfirm(it, draftOf(it)) }

    fun toggle(p: PendingSms) { selected = if (p.key in selected) selected - p.key else selected + p.key }
    fun tell(text: String) { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(text) } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (selecting) {
                SelectionBar(
                    count = chosen.size,
                    canCategorise = chosen.any { draftOf(it).mode == ReviewMode.EXPENSE },
                    onConfirm = { dialog = BulkAction.CONFIRM to true },
                    onDismiss = { dialog = BulkAction.DISMISS to true },
                    onCategory = { pickCategory = true },
                    onClear = { selected = emptySet() },
                )
            }
        },
    ) { pad ->
        val days = pending.groupBy { dayOf(it) }
        val actionable = pending.filter { !it.isReversal }
        val confirmAll = confirmable(actionable)
        LazyColumn(
            Modifier.padding(bottom = pad.calculateBottomPadding()).imePadding(),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "header") {
                GradientHeader(title = "To review", subtitle = reviewSubtitle(pending), onBack = onBack)
            }
            if (pending.isEmpty()) {
                item(key = "empty") {
                    EmptyState(Icons.Default.DoneAll, "All caught up", "New spending and incoming money found in bank SMS will show up here.")
                }
            }
            if (actionable.isNotEmpty() && !selecting) {
                item(key = "bulk") {
                    BulkBar(
                        confirmCount = confirmAll.size,
                        dismissCount = actionable.size,
                        needAccount = actionable.count { !it.isMissing && draftOf(it).needsAccount },
                        onConfirmAll = { dialog = BulkAction.CONFIRM to false },
                        onDismissAll = { dialog = BulkAction.DISMISS to false },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
            days.forEach { (iso, list) ->
                item(key = "day-$iso") {
                    Text(
                        dateLabel(iso), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 20.dp, end = 16.dp, top = 6.dp).semantics { heading() },
                    )
                }
                items(list.size, key = { list[it].key }) { i ->
                    val p = list[i]
                    val cardModifier = Modifier.padding(horizontal = 16.dp).animateItem()
                    if (p.isReversal) {
                        ReversalCard(
                            p, p.matchedExpenseId?.let { byId[it] },
                            onDelete = { vm.applyReversal(p) },
                            onKeep = { vm.dismissPending(p) },
                            modifier = cardModifier,
                        )
                    } else {
                        val d = draftOf(p)
                        val pairing = ReviewLogic.isPairing(p, savedIds)
                        ReviewItem(
                            p = p, draft = d, categories = categories,
                            paired = p.matchedExpenseId?.let { byId[it] },
                            pairing = pairing,
                            duplicate = p.key in duplicates,
                            expanded = expanded == p.key || (p.needsAmount && p.key !in closedByUser),
                            selecting = selecting,
                            isSelected = p.key in selected,
                            onDraft = { edits[p.key] = it },
                            onToggleExpand = {
                                val open = expanded == p.key || (p.needsAmount && p.key !in closedByUser)
                                if (open) { if (expanded == p.key) expanded = null; closedByUser = closedByUser + p.key }
                                else { closedByUser = closedByUser - p.key; expanded = p.key }
                            },
                            onSelect = { toggle(p) },
                            onConfirm = {
                                val c = ReviewLogic.toConfirm(p, d)
                                if (c == null || pairing) {
                                    tell(if (pairing) "Use \"Yes, it's a transfer\" for this one" else if (p.needsAmount) "Enter the amount first" else "Enter a valid amount first")
                                    false
                                } else { vm.confirmPendingBatch(listOf(c)); true }
                            },
                            onDismiss = { vm.dismissPending(p) },
                            onTransferPair = { vm.acceptTransferPair(p) },
                            onFixBalance = { vm.fixBalanceOnly(p) },
                            modifier = cardModifier,
                        )
                    }
                }
            }
        }
    }

    dialog?.let { (action, forSelection) ->
        val source = if (forSelection) chosen else pending.filter { !it.isReversal }
        val items = confirmable(source)
        val skipped = source.size - items.size
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(if (action == BulkAction.CONFIRM) "Confirm ${items.size} item${if (items.size == 1) "" else "s"}" else "Dismiss ${source.size} item${if (source.size == 1) "" else "s"}") },
            text = {
                Text(
                    if (action == BulkAction.CONFIRM) {
                        ReviewLogic.summary(items) + "." +
                            (if (skipped > 0) "\n\n$skipped item${if (skipped == 1) "" else "s"} will stay (no account chosen, invalid or missing amount, needs a transfer check, or a missing expense to explain)." else "") +
                            "\n\nReversal cards are never included. You can undo afterwards."
                    } else {
                        "Nothing is saved for these messages. Reversal cards stay in the list. You can undo afterwards."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    enabled = if (action == BulkAction.CONFIRM) items.isNotEmpty() else source.isNotEmpty(),
                    onClick = {
                        if (action == BulkAction.CONFIRM) vm.confirmPendingBatch(items) else vm.dismissPendingBatch(source)
                        selected = emptySet(); dialog = null
                    },
                ) { Text(if (action == BulkAction.CONFIRM) "Confirm" else "Dismiss") }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
        )
    }

    if (pickCategory) {
        CategoryPickerDialog(
            categories = categories,
            onPick = { c ->
                chosen.forEach { p -> draftOf(p).takeIf { it.mode == ReviewMode.EXPENSE }?.let { edits[p.key] = it.copy(category = c) } }
                pickCategory = false
            },
            onClose = { pickCategory = false },
        )
    }
}

private fun dayOf(p: PendingSms): String = Instant.ofEpochMilli(p.receivedAt).atZone(ZoneId.systemDefault()).toLocalDate().toString()


@Composable
private fun BulkBar(
    confirmCount: Int, dismissCount: Int, needAccount: Int, onConfirmAll: () -> Unit, onDismissAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AppCard(modifier) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = onConfirmAll, enabled = confirmCount > 0, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(Icons.Default.DoneAll, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Confirm $confirmCount", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(onClick = onDismissAll, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(Icons.Default.Close, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Dismiss $dismissCount", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (needAccount > 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Info, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary)
                    Text(
                        "$needAccount need an account first: open one, or set your bank's account in Settings, Bank SMS.",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
            Text(
                "Swipe a card left to confirm, right to dismiss. Press and hold to select several.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SelectionBar(
    count: Int, canCategorise: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit, onCategory: () -> Unit, onClear: () -> Unit,
) {
    Surface(tonalElevation = 6.dp, shadowElevation = 8.dp) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClear, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.Close, "Clear selection") }
                Text("$count selected", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = onConfirm, modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Confirm") }
                if (canCategorise) {
                    OutlinedButton(onClick = onCategory, modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Category") }
                }
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Dismiss") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryPickerDialog(categories: List<String>, onPick: (String) -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Set category") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Applies to the selected spending items.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.forEach { c ->
                        FilterChip(selected = false, onClick = { onPick(c) }, label = { Text(c) }, leadingIcon = { CategoryGlyph(c) })
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

/** One card with swipe gestures: right confirms with the current values, left dismisses. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun ReviewItem(
    p: PendingSms,
    draft: ReviewDraft,
    categories: List<String>,
    paired: Entry?,
    pairing: Boolean,
    duplicate: Boolean,
    expanded: Boolean,
    selecting: Boolean,
    isSelected: Boolean,
    onDraft: (ReviewDraft) -> Unit,
    onToggleExpand: () -> Unit,
    onSelect: () -> Unit,
    onConfirm: () -> Boolean,
    onDismiss: () -> Unit,
    onTransferPair: () -> Unit,
    onFixBalance: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val onConfirmNow by rememberUpdatedState(onConfirm)
    val onDismissNow by rememberUpdatedState(onDismiss)
    val swipeOn = !expanded && !selecting
    // A missing-expense card needs a decision (what was it, or only fix the balance), so it never confirms on a swipe.
    // A card with no amount cannot be confirmed until one is typed in.
    val quickConfirm = !pairing && !p.isMissing && !(p.needsAmount && draft.value == null)
    // Not rememberSwipeToDismissBoxState: it is saved with the list, so a card brought back by Undo would still be swiped away.
    val density = LocalDensity.current
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    val state = remember {
        var done = false   // asked twice per swipe, when the finger lifts and when the card has left
        SwipeToDismissBoxState(
            SwipeToDismissBoxValue.Settled, density,
            confirmValueChange = { v ->
                when (v) {
                    // swipe left confirms, swipe right dismisses (the user's choice)
                    SwipeToDismissBoxValue.EndToStart -> { if (!done) done = onConfirmNow(); done }
                    SwipeToDismissBoxValue.StartToEnd -> { if (!done) onDismissNow(); done = true; true }
                    else -> false
                }
            },
            positionalThreshold = threshold,
        )
    }
    val accent = when {
        p.isMissing -> MaterialTheme.colorScheme.error
        draft.mode == ReviewMode.INCOME -> categoryColor(MainViewModel.INCOME)
        draft.mode == ReviewMode.TRANSFER -> transferColor()
        else -> MaterialTheme.colorScheme.tertiary
    }
    val title = draft.description.ifBlank { MerchantName.clean(p.merchant) }
        .ifBlank { if (p.isMissing) "Missing from ${p.account ?: p.sender}" else p.sender }
    val amountText =
        if (p.needsAmount && draft.value == null) "Amount needed"
        else (if (draft.mode == ReviewMode.INCOME) "+" else "") + moneyPrecise(draft.value ?: p.amount)
    val time = Instant.ofEpochMilli(p.receivedAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH))
    val shape = RoundedCornerShape(18.dp)
    var menu by remember { mutableStateOf(false) }

    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromStartToEnd = swipeOn,
        enableDismissFromEndToStart = swipeOn && quickConfirm,
        backgroundContent = {
            val dir = state.dismissDirection
            if (dir == SwipeToDismissBoxValue.EndToStart) {
                SwipeBackground(incomeColor().copy(alpha = 0.28f), Icons.Default.Done, "Confirm", Alignment.CenterEnd)
            } else if (dir == SwipeToDismissBoxValue.StartToEnd) {
                SwipeBackground(MaterialTheme.colorScheme.errorContainer, Icons.Default.Delete, "Dismiss", Alignment.CenterStart)
            }
        },
    ) {
        AppCard(Modifier.then(if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .combinedClickable(
                        onClickLabel = if (selecting) "Toggle selection" else if (expanded) "Collapse" else "Edit details",
                        onLongClickLabel = "Select",
                        onClick = { if (selecting) onSelect() else onToggleExpand() },
                        onLongClick = onSelect,
                    )
                    .semantics {
                        contentDescription = "$title, $amountText" + (if (p.needsAmount && draft.value == null) "" else " EGP") + ", ${draft.category}, $time" +
                            (if (duplicate) ", possible duplicate" else "") + (if (p.isMissing) ", missing expense" else "")
                        customActions = buildList {
                            if (quickConfirm) add(CustomAccessibilityAction("Confirm") { onConfirm() })
                            if (p.isMissing) add(CustomAccessibilityAction("Only fix the balance") { onFixBalance(); true })
                            add(CustomAccessibilityAction("Dismiss") { onDismiss(); true })
                            add(CustomAccessibilityAction("Select") { onSelect(); true })
                        }
                    }
                    .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selecting) {
                    Icon(
                        if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        if (isSelected) "Selected" else "Not selected",
                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(40.dp).padding(8.dp),
                    )
                } else {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(accent.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                        Icon(
                            when {
                                p.isMissing -> Icons.Default.Warning
                                draft.mode == ReviewMode.INCOME -> Icons.Default.Payments
                                draft.mode == ReviewMode.TRANSFER -> Icons.Default.SwapHoriz
                                else -> Icons.Default.Sms
                            },
                            null, tint = accent,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(time, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        AccountBadge(
                            if (draft.mode == ReviewMode.TRANSFER) transferLabel(draft.from, draft.to) else draft.account ?: "Choose account",
                            if (draft.mode == ReviewMode.TRANSFER) null else draft.account,
                        )
                    }
                    when {
                        p.needsAmount && draft.value == null -> Text(
                            "Telda didn't say how much. Enter the amount.", fontSize = 12.sp, color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Medium,
                        )
                        p.isMissing -> Text(
                            "Did you forget an expense?", fontSize = 12.sp, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Medium,
                        )
                        pairing -> Text("Looks like a transfer to ${p.toAccount}", fontSize = 12.sp, color = transferColor())
                        duplicate -> Text("Possible duplicate", fontSize = 12.sp, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Medium)
                    }
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        amountText, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                        color = if (draft.mode == ReviewMode.EXPENSE) MaterialTheme.colorScheme.onSurface else accent,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        val chipCategory = draft.savedCategory
                        CategoryGlyph(chipCategory, size = 14.dp)
                        Text(chipCategory, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.MoreVert, "More actions for $title") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (quickConfirm) DropdownMenuItem(text = { Text("Confirm") }, leadingIcon = { Icon(Icons.Default.Done, null) }, onClick = { menu = false; onConfirm() })
                        if (p.isMissing) DropdownMenuItem(text = { Text("Only fix the balance") }, leadingIcon = { Icon(Icons.Default.AccountBalance, null) }, onClick = { menu = false; onFixBalance() })
                        DropdownMenuItem(text = { Text("Dismiss") }, leadingIcon = { Icon(Icons.Default.Delete, null) }, onClick = { menu = false; onDismiss() })
                        DropdownMenuItem(text = { Text(if (expanded) "Collapse" else "Edit details") }, leadingIcon = { Icon(Icons.Default.Sms, null) }, onClick = { menu = false; onToggleExpand() })
                        DropdownMenuItem(text = { Text(if (isSelected) "Deselect" else "Select") }, leadingIcon = { Icon(Icons.Default.CheckCircle, null) }, onClick = { menu = false; onSelect() })
                    }
                }
            }
            if (expanded) {
                Editor(
                    p, draft, categories, paired, pairing, onDraft, onConfirm = { onConfirm() }, onDismiss = onDismiss,
                    onTransferPair = onTransferPair, onFixBalance = onFixBalance,
                )
            }
        }
    }
}

@Composable
private fun SwipeBackground(color: Color, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, align: Alignment) {
    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(color).padding(horizontal = 20.dp),
        contentAlignment = align,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null)
            Text(label, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun AccountBadge(text: String, account: String?) {
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (account != null) AccountGlyph(account, 12.dp, MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** The full editor shown when a card is expanded. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Editor(
    p: PendingSms,
    d: ReviewDraft,
    categories: List<String>,
    paired: Entry?,
    pairing: Boolean,
    onDraft: (ReviewDraft) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onTransferPair: () -> Unit,
    onFixBalance: () -> Unit,
) {
    val hub = hubAccount()
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "${p.sender}, " + (if (p.cardRef.isNotEmpty()) "card ••${p.cardRef}, " else "") + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(p.receivedAt)),
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // The bank said this account holds less than the app expected: an expense was probably never entered.
        if (p.isMissing) {
            val account = p.account ?: p.sender
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.error.copy(alpha = 0.10f), RoundedCornerShape(14.dp)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Did you forget an expense?", fontWeight = FontWeight.SemiBold)
                Text(
                    "$account says it holds ${p.bankBalance?.let { moneyPrecise(it) } ?: "?"} EGP, but the app expected " +
                        "${p.bankBalance?.let { moneyPrecise(it + p.amount) } ?: "?"} EGP. Save what the ${moneyPrecise(p.amount)} EGP " +
                        "went on below, or only correct the balance.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onFixBalance, modifier = Modifier.heightIn(min = 48.dp)) { Text("Only fix the balance") }
            }
        }
        // The other half of a move between your own accounts is already saved: offer to turn it into the transfer.
        if (paired != null && d.mode != ReviewMode.TRANSFER && p.toAccount != null) {
            Column(
                Modifier.fillMaxWidth().background(transferColor().copy(alpha = 0.12f), RoundedCornerShape(14.dp)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("This is a transfer from ${(if (p.incoming) paired.account else p.account) ?: hub} to ${p.toAccount}", fontWeight = FontWeight.SemiBold)
                Text(
                    "It matches ${entrySummary(paired)}, already saved. Saying yes turns that into the transfer; nothing new is added.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onTransferPair, modifier = Modifier.heightIn(min = 48.dp)) { Text("Yes, it's a transfer") }
            }
        }

        OutlinedTextField(
            value = d.amount, onValueChange = { onDraft(d.copy(amount = Amounts.clean(it))) }, label = { Text(if (p.needsAmount && d.value == null) "Amount (EGP), needed" else "Amount (EGP)") },
            supportingText = if (p.needsAmount && d.value == null) ({ Text("Telda didn't say how much. Enter the amount.") }) else null,
            isError = p.needsAmount && d.value == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true,
            shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = d.description, onValueChange = { onDraft(d.copy(description = it)) },
            label = {
                Text(
                    when (d.mode) {
                        ReviewMode.INCOME -> "Where is it from?"
                        ReviewMode.TRANSFER -> "Description (optional)"
                        ReviewMode.EXPENSE -> "What was it?"
                    }
                )
            },
            singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
        )

        when (d.mode) {
            ReviewMode.TRANSFER -> {
                Text("From", style = MaterialTheme.typography.titleSmall)
                AccountChips(d.from, { onDraft(d.copy(from = it, to = if (d.to == it) null else d.to)) })
                Text("To", style = MaterialTheme.typography.titleSmall)
                AccountChips(d.to, { onDraft(d.copy(to = it)) }, disabled = d.from)
                Text(
                    "A move between your own accounts: not spending and not income.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = {
                        // back to what the message looked like: spending from the account it left, or income
                        if (p.incoming) onDraft(d.copy(mode = ReviewMode.INCOME, account = d.to ?: d.account))
                        else onDraft(d.copy(mode = ReviewMode.EXPENSE, account = d.from ?: d.account))
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(if (p.incoming) "It's income instead" else "It's spending instead") }
            }
            ReviewMode.INCOME -> {
                Text("Received in", style = MaterialTheme.typography.titleSmall)
                AccountChips(d.account, { onDraft(d.copy(account = it)) })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CategoryGlyph(MainViewModel.INCOME)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (p.ipn) "Incoming IPN transfer, saved as Income" else "Incoming money, saved as Income",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            ReviewMode.EXPENSE -> {
                Text("Paid from", style = MaterialTheme.typography.titleSmall)
                AccountChips(d.account, { onDraft(d.copy(account = it)) })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.forEach { c ->
                        FilterChip(
                            selected = c == d.category, onClick = { onDraft(d.copy(category = c)) }, label = { Text(c) },
                            leadingIcon = { CategoryGlyph(c) },
                        )
                    }
                }
            }
        }
        if (d.mode != ReviewMode.TRANSFER) {
            TextButton(
                onClick = {
                    // the other account is picked on the card; this message's account stays on its side
                    if (d.mode == ReviewMode.INCOME) {
                        onDraft(d.copy(mode = ReviewMode.TRANSFER, to = d.account, from = if (d.account != hub) hub else null))
                    } else {
                        onDraft(d.copy(mode = ReviewMode.TRANSFER, from = d.account, to = null))
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Default.SwapHoriz, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("It's a transfer between your accounts")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onConfirm, enabled = d.ready && !pairing, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(
                    when (d.mode) {
                        ReviewMode.INCOME -> "Add as income"
                        ReviewMode.TRANSFER -> "Save transfer"
                        ReviewMode.EXPENSE -> "Confirm"
                    }
                )
            }
            OutlinedButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Dismiss") }
        }
    }
}

/**
 * A reversal whose transaction was already saved: "Reversal of 500 EGP. Delete the matching expense (Dinner, Sample Cafe, 28 Nov)?"
 * Delete removes that expense; Keep only puts the card away. Never part of a bulk action and not swipeable.
 */
@Composable
private fun ReversalCard(p: PendingSms, expense: Entry?, onDelete: () -> Unit, onKeep: () -> Unit, modifier: Modifier = Modifier) {
    NoticeCard(Icons.AutoMirrored.Filled.Undo, MaterialTheme.colorScheme.tertiary, modifier) {
        Text("Reversal of ${moneyPrecise(p.amount)} EGP", fontWeight = FontWeight.SemiBold)
        Text(
            "${p.sender}, " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(p.receivedAt)),
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            if (expense != null) "Delete the matching expense (${entrySummary(expense)})?"
            else "The matching expense is no longer saved.",
            fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp),
        )
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (expense != null) {
                Button(
                    onClick = onDelete,
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = Color.White),
                ) { Text("Delete expense") }
            }
            OutlinedButton(onClick = onKeep, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (expense != null) "Keep" else "OK") }
        }
    }
}

/** "Dinner, Sample Cafe, 28 Nov". */
private fun entrySummary(e: Entry): String = listOf(
    e.description.ifBlank { e.category },
    e.place.takeIf { it.isNotBlank() && !it.equals(e.description, ignoreCase = true) },
    e.date?.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)),
).filterNotNull().joinToString(", ")

/** "3 bank messages detected, 1 incoming". */
private fun reviewSubtitle(pending: List<PendingSms>): String {
    if (pending.isEmpty()) return "All caught up"
    val missing = pending.count { it.isMissing }
    val messages = pending.size - missing
    val incoming = pending.count { it.incoming && !it.isTransfer }
    return listOfNotNull(
        if (messages == 0) null else "$messages bank message${if (messages == 1) "" else "s"} detected",
        if (incoming == 0) null else "$incoming incoming",
        if (missing == 0) null else "$missing missing expense${if (missing == 1) "" else "s"}",
    ).joinToString(", ")
}
