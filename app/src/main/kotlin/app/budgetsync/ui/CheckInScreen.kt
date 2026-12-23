package app.budgetsync.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.budgetsync.MainViewModel
import app.budgetsync.data.AccountBalance
import app.budgetsync.data.Amounts
import app.budgetsync.data.CheckIn
import app.budgetsync.data.Entry
import app.budgetsync.data.MerchantName
import app.budgetsync.data.PendingSms
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val Side = Modifier.padding(horizontal = Spacing.screen)

/** How many entries a step lists before "Show all". */
private const val SHORT_LIST = 5

private fun plain(v: Double) = BigDecimal.valueOf(v).stripTrailingZeros().toPlainString()

/**
 * The weekly check-in: the last seven days of bank messages, the week's cash spending and every account's balance, each
 * ticked once it is right. Anything wrong is put right from here: tap an entry to change it, add what is missing, put back
 * a message dismissed by mistake, or correct a balance.
 */
@Composable
fun CheckInScreen(
    vm: MainViewModel, categories: List<String>, onReview: () -> Unit,
    onAdd: (income: Boolean, account: String?, amount: String) -> Unit, onBack: () -> Unit,
) {
    val entries by vm.entries.collectAsState()
    val pending by vm.pending.collectAsState()
    val recent by vm.recentMessages.collectAsState()
    val balances by vm.balances.collectAsState()
    val progress by vm.checkIn.collectAsState()
    val today = LocalDate.now()
    val week = CheckIn.week(today)
    val cash = cashAccount()
    val messages = remember(entries, today) { CheckIn.fromMessages(entries, week) }
    val dismissed = remember(recent, today) { CheckIn.dismissed(recent, week) }
    val cashSpent = remember(entries, cash, today) { cash?.let { CheckIn.cashSpending(entries, it, week) } ?: emptyList() }
    val waiting = pending.size
    val steps = if (cash != null) 3 else 2
    val done = progress.done(waiting, cash != null, balances)
    var editing by remember { mutableStateOf<Entry?>(null) }
    var correcting by rememberSaveable { mutableStateOf<String?>(null) }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.messages.collect { m ->
            val result = snackbar.showSnackbar(m.text, actionLabel = if (m.undo != null) "Undo" else null, duration = if (m.undo != null) SnackbarDuration.Long else SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) m.undo?.invoke()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Button(
                onClick = { vm.finishCheckIn(); onBack() }, enabled = done == steps,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Spacing.screen, vertical = Spacing.sm).heightIn(min = 52.dp),
            ) { Text(if (done == steps) "Finish check-in" else "$done of $steps checked") }
        },
    ) { pad ->
        LazyColumn(
            Modifier.padding(bottom = pad.calculateBottomPadding()),
            contentPadding = PaddingValues(bottom = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item(key = "header") {
                val format = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
                GradientHeader("Weekly check-in", subtitle = "${week.start.format(format)} to ${week.endInclusive.format(format)}", onBack = onBack) {
                    HeaderProgress(done / steps.toFloat())
                }
            }
            item(key = "messages") {
                StepCard("Bank messages", "${messages.size} saved · ${money(messages.filter { it.isSpending }.sumOf { it.amount })} EGP spent") {
                    if (waiting > 0) {
                        NoticeRow(
                            Icons.Rounded.MarkEmailUnread, MaterialTheme.colorScheme.tertiary,
                            title = "$waiting to review", subtitle = "Confirm or dismiss first", onClick = onReview,
                            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                        )
                    }
                    ShortEntries(messages, "No entries from messages this week.") { editing = it }
                    if (dismissed.isNotEmpty()) DismissedList(dismissed, vm::putBack)
                    StepTick(progress.messagesDone(waiting), "All correct", enabled = waiting == 0, onChange = vm::setMessagesChecked)
                }
            }
            if (cash != null) {
                item(key = "cash") {
                    StepCard("Cash spending", "${money(cashSpent.sumOf { it.amount })} EGP spent") {
                        ShortEntries(cashSpent, "No cash spending this week.") { editing = it }
                        StepTick(progress.cashOk, "Nothing missing", onChange = vm::setCashChecked) {
                            TextButton(onClick = { onAdd(false, cash, "") }) {
                                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(Spacing.xs))
                                Text("Add cash")
                            }
                        }
                    }
                }
            }
            item(key = "balances") {
                StepCard(
                    "Balances",
                    if (waiting > 0) "Review the waiting messages first; they change these." else "Compare each with your bank app or wallet.",
                ) {
                    balances.forEach { b ->
                        BalanceRow(
                            b, ok = progress.balanceOk(b), enabled = waiting == 0,
                            onOk = { vm.setBalanceChecked(b.name, b.balance) },
                            onWrong = { correcting = b.name },
                        )
                    }
                }
            }
        }
    }

    editing?.let { EntryEditor(vm, it, categories, onDismiss = { editing = null }) }
    balances.firstOrNull { it.name == correcting }?.let { b ->
        BalanceDialog(
            b,
            onSame = { vm.setBalanceChecked(b.name, b.balance); correcting = null },
            // the figure typed is kept, so the account is ticked by itself once the missing entry is saved
            onLog = { actual ->
                vm.setBalanceChecked(b.name, actual)
                correcting = null
                onAdd(actual > b.balance, b.name, plain(CheckIn.cents(abs(actual - b.balance)) / 100.0))
            },
            onFix = { actual -> vm.correctBalance(b.name, actual); correcting = null },
            onDismiss = { correcting = null },
        )
    }
}

@Composable
private fun StepCard(title: String, summary: String, content: @Composable ColumnScope.() -> Unit) {
    AppCard(Side) {
        Column(Modifier.padding(vertical = Spacing.md)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = Spacing.lg).semantics { heading() })
            Text(
                summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.xs),
            )
            content()
        }
    }
}

/** The step's "it is right" button, or a green tick with Undo once pressed. [extra] sits on the left. */
@Composable
private fun StepTick(done: Boolean, label: String, enabled: Boolean = true, onChange: (Boolean) -> Unit, extra: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = Spacing.sm, end = Spacing.lg, top = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        extra()
        Spacer(Modifier.weight(1f))
        if (done) Checked { onChange(false) } else FilledTonalButton(onClick = { onChange(true) }, enabled = enabled) { Text(label) }
    }
}

@Composable
private fun Checked(onUndo: () -> Unit) {
    TextButton(onClick = onUndo) {
        Icon(Icons.Rounded.CheckCircle, null, Modifier.size(20.dp), tint = incomeColor())
        Spacer(Modifier.width(Spacing.xs))
        Text("Checked", color = incomeColor())
    }
}

/** Slim rows, the first few until "Show all"; tap one to change or delete it. */
@Composable
private fun ShortEntries(entries: List<Entry>, empty: String, onEdit: (Entry) -> Unit) {
    var all by rememberSaveable { mutableStateOf(false) }
    if (entries.isEmpty()) {
        Text(
            empty, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        )
    }
    (if (all) entries else entries.take(SHORT_LIST)).forEach { e ->
        SlimRow(
            MerchantName.clean(e.description).ifBlank { e.category },
            listOfNotNull(dateLabel(e.date.toString()), if (e.isTransfer) transferLabel(e.account ?: e.place, e.toAccount ?: e.place) else e.category).joinToString(" · "),
            Modifier.clickable(onClickLabel = "Edit") { onEdit(e) },
            leading = { IconBadge(e.category, 32.dp) },
        ) {
            Text(
                (if (e.isIncome) "+" else "") + moneyPrecise(e.amount), style = MaterialTheme.typography.titleSmall, maxLines = 1,
                color = if (e.isIncome) incomeColor() else if (e.isTransfer) transferColor() else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
    if (entries.size > SHORT_LIST) {
        TextButton(onClick = { all = !all }, Modifier.padding(start = Spacing.sm)) { Text(if (all) "Show fewer" else "Show all ${entries.size}") }
    }
}

/** Messages dismissed this week, folded away until asked for. */
@Composable
private fun DismissedList(items: List<PendingSms>, onPutBack: (PendingSms) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = !open }, Modifier.padding(start = Spacing.sm)) {
        Text(if (open) "Hide dismissed" else "${items.size} dismissed")
    }
    if (open) items.forEach { p ->
        val day = Instant.ofEpochMilli(p.receivedAt).atZone(ZoneId.systemDefault()).toLocalDate()
        val amount = if (p.needsAmount) "Amount not given" else (if (p.incoming) "+" else "") + moneyPrecise(p.amount) + " EGP"
        SlimRow(MerchantName.clean(p.merchant).ifBlank { p.sender }, "${dateLabel(day.toString())} · $amount") {
            TextButton(onClick = { onPutBack(p) }) { Text("Put back") }
        }
    }
}

@Composable
private fun SlimRow(
    title: String, subtitle: String, modifier: Modifier = Modifier, leading: @Composable () -> Unit = {}, trailing: @Composable () -> Unit,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md), verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@Composable
private fun BalanceRow(b: AccountBalance, ok: Boolean, enabled: Boolean, onOk: () -> Unit, onWrong: () -> Unit) {
    SlimRow(b.name, "${moneyPrecise(b.balance)} EGP", leading = { AccountBadge(b.name) }) {
        if (ok) Checked(onWrong)
        else Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onWrong, enabled = enabled) { Text("Wrong") }
            FilledTonalButton(onClick = onOk, enabled = enabled) { Text("Correct") }
        }
    }
}

/** Asks what the account really holds, then offers to add the missing entry or only correct the balance. */
@Composable
private fun BalanceDialog(b: AccountBalance, onSame: () -> Unit, onLog: (Double) -> Unit, onFix: (Double) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val negative = text.startsWith("-")
    val actual = Amounts.parse(text.removePrefix("-"))?.let { if (negative) -it else it }
    val gap = actual?.let { CheckIn.cents(it) - CheckIn.cents(b.balance) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("What does ${b.name} hold?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { t -> text = (if (t.trim().startsWith("-")) "-" else "") + Amounts.clean(t) },
                    label = { Text("Balance now (EGP)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(Corners.tile), modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    when {
                        gap == null -> "The app says ${moneyPrecise(b.balance)} EGP."
                        gap == 0L -> "The same as the app."
                        gap < 0 -> "${moneyPrecise(-gap / 100.0)} EGP less than the app. An expense may be missing."
                        else -> "${moneyPrecise(gap / 100.0)} EGP more than the app. Some income may be missing."
                    },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (gap != null && gap != 0L) {
                    Button(onClick = { onLog(actual) }, Modifier.fillMaxWidth()) { Text(if (gap < 0) "Add the expense" else "Add the income") }
                    FilledTonalButton(onClick = { onFix(actual) }, Modifier.fillMaxWidth()) { Text("Only correct the balance") }
                }
            }
        },
        confirmButton = { if (gap == 0L) TextButton(onClick = onSame) { Text("Correct") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
