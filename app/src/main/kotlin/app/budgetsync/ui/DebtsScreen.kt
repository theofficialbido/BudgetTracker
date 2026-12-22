package app.budgetsync.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallMade
import androidx.compose.material.icons.rounded.CallReceived
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Handshake
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.budgetsync.MainViewModel
import app.budgetsync.data.Amounts
import app.budgetsync.data.Debt
import app.budgetsync.data.Debts
import app.budgetsync.data.PersonBalance
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What a sheet on the Debts screen is for. */
private sealed interface DebtSheet {
    /** Money you lent ([lent] true) or borrowed, to or from [person] when it is already known. */
    data class Loan(val lent: Boolean, val person: String = "") : DebtSheet
    /** [person] paid you back ([toMe] true) or you paid them back, [amount] suggested. */
    data class Settle(val person: String, val toMe: Boolean, val amount: Double) : DebtSheet
}

/**
 * Who owes you and whom you owe. Each person's balance is everything lent, borrowed, split and paid back between you
 * ([Debts]). Money that went through one of your accounts also shows there as a transfer to or from that person.
 */
@Composable
fun DebtsScreen(vm: MainViewModel) {
    val debts by vm.debts.collectAsState()
    val people = remember(debts) { Debts.balances(debts) }
    val totals = remember(debts) { Debts.totals(debts) }
    val known = remember(debts) { Debts.knownPeople(debts) }
    var sheet by remember { mutableStateOf<DebtSheet?>(null) }
    var openPerson by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(LocalSnackbar.current, Modifier.padding(bottom = LocalTabBarPadding.current)) },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding())) {
            item {
                GradientHeader("Debts", subtitle = "Money between you and other people") {
                    Row(Modifier.fillMaxWidth().padding(top = Spacing.md), horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                        DebtTotal("Owed to you", totals.first, Modifier.weight(1f))
                        DebtTotal("You owe", totals.second, Modifier.weight(1f))
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.lg),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Button(onClick = { sheet = DebtSheet.Loan(lent = true) }, Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(Icons.Rounded.CallMade, null, Modifier.size(18.dp)); Spacer(Modifier.width(Spacing.sm)); Text("Lend")
                    }
                    OutlinedButton(onClick = { sheet = DebtSheet.Loan(lent = false) }, Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(Icons.Rounded.CallReceived, null, Modifier.size(18.dp)); Spacer(Modifier.width(Spacing.sm)); Text("Borrowed")
                    }
                }
            }
            if (people.isEmpty()) {
                item {
                    EmptyState(
                        Icons.Rounded.Handshake, "No debts yet",
                        "Add money you lent or borrowed, or split a bill from Add expense. Who owes what shows up here.",
                        Modifier.padding(Spacing.screen),
                    )
                }
            }
            val groups = listOf(
                "Owe you" to people.filter { it.owesYou },
                "You owe" to people.filter { it.youOwe },
                "Settled" to people.filter { it.settled },
            )
            groups.forEach { (title, list) ->
                if (list.isNotEmpty()) {
                    item(key = "h-$title") { SectionTitle(title, Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.sm)) }
                    items(list, key = { "p-" + it.person.lowercase(Locale.ROOT) }) { p ->
                        PersonRow(p, Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.xs)) { openPerson = p.person }
                    }
                }
            }
            item { Spacer(Modifier.heightIn(min = Spacing.xl + LocalTabBarPadding.current)) }
        }
    }

    openPerson?.let { name ->
        val p = people.firstOrNull { it.person.equals(name, ignoreCase = true) }
        if (p == null) openPerson = null
        else PersonSheet(
            vm, p, known,
            onSettle = { sheet = DebtSheet.Settle(p.person, toMe = p.owesYou, amount = kotlin.math.abs(p.net)) },
            onLoan = { lent -> sheet = DebtSheet.Loan(lent, p.person) },
            onDismiss = { openPerson = null },
        )
    }
    when (val s = sheet) {
        is DebtSheet.Loan -> LoanSheet(vm, s, known, onDismiss = { sheet = null })
        is DebtSheet.Settle -> SettleSheet(vm, s, onDismiss = { sheet = null })
        null -> {}
    }
}

@Composable
private fun DebtTotal(label: String, amount: Double, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, color = OnBannerMuted, style = MaterialTheme.typography.bodySmall)
        FitText("${moneyPrecise(kotlin.math.abs(amount))} EGP", color = OnBanner, style = MaterialTheme.typography.headlineSmall)
    }
}

/** One person: their initial, name, and what is owed, in green when they owe you. */
@Composable
private fun PersonRow(p: PersonBalance, modifier: Modifier = Modifier, onClick: () -> Unit) {
    AppCard(modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(Spacing.md), verticalAlignment = Alignment.CenterVertically) {
            Initial(p.person)
            Column(Modifier.weight(1f).padding(horizontal = Spacing.md)) {
                Text(p.person, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        p.owesYou -> "Owes you"
                        p.youOwe -> "You owe them"
                        else -> "All settled"
                    } + " · ${p.rows.size} ${if (p.rows.size == 1) "entry" else "entries"}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                if (p.settled) "0" else moneyPrecise(kotlin.math.abs(p.net)),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                color = when {
                    p.owesYou -> incomeColor()
                    p.youOwe -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun Initial(name: String) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.trim().take(1).uppercase(Locale.getDefault()).ifEmpty { "?" },
            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

/** One person's page: what is owed, every row between you (each can be deleted), and the actions. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PersonSheet(
    vm: MainViewModel, p: PersonBalance, known: List<String>, onSettle: () -> Unit, onLoan: (Boolean) -> Unit, onDismiss: () -> Unit,
) {
    var deleting by remember { mutableStateOf<Debt?>(null) }
    var renaming by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screen).padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Initial(p.person)
                Column(Modifier.weight(1f).padding(horizontal = Spacing.md)) {
                    Text(p.person, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            p.owesYou -> "Owes you ${moneyPrecise(p.net)} EGP"
                            p.youOwe -> "You owe ${moneyPrecise(-p.net)} EGP"
                            else -> "All settled"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (p.owesYou) incomeColor() else if (p.youOwe) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { renaming = true }) { Text("Rename") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (!p.settled) {
                    Button(onClick = onSettle, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(if (p.owesYou) "They paid me back" else "I paid them back")
                    }
                }
                OutlinedButton(onClick = { onLoan(true) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Lend more") }
                OutlinedButton(onClick = { onLoan(false) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Borrowed") }
            }
            FieldLabel("Between you")
            p.rows.forEach { d ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(Debts.label(d), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            dayText(d.date) + if (d.entryId == null) "" else " · in your accounts",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        (if (d.amount >= 0) "+" else "−") + moneyPrecise(kotlin.math.abs(d.amount)),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (d.amount >= 0) incomeColor() else MaterialTheme.colorScheme.error,
                    )
                    IconButton(onClick = { deleting = d }) {
                        Icon(Icons.Rounded.Delete, "Delete ${Debts.label(d)}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text(
                "+ means they owe you more, − means you owe them more.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    deleting?.let { d ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this?") },
            text = {
                Text(
                    "${Debts.label(d)}, ${moneyPrecise(kotlin.math.abs(d.amount))} EGP." +
                        if (d.entryId != null) " The entry in your accounts that goes with it is deleted too." else "",
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.deleteDebt(d); deleting = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep") } },
        )
    }
    if (renaming) {
        var name by remember { mutableStateOf(p.person) }
        var error by remember { mutableStateOf<String?>(null) }
        var mergeWith by remember { mutableStateOf<String?>(null) }
        fun rename(to: String) {
            error = vm.renamePerson(p.person, to)
            if (error == null) { renaming = false; onDismiss() }
        }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename ${p.person}") },
            text = {
                OutlinedTextField(
                    name, { name = it; error = null }, label = { Text("Name") }, singleLine = true, isError = error != null,
                    supportingText = error?.let { e -> { Text(e) } }, shape = RoundedCornerShape(Corners.tile),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    mergeWith = Debts.mergesWith(p.person, name, known)
                    if (mergeWith == null) rename(name)
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
        mergeWith?.let { other ->
            AlertDialog(
                onDismissRequest = { mergeWith = null },
                title = { Text("Merge with $other?") },
                text = { Text("You already have debts with $other. Everything with ${p.person} is added to them as one balance. This can't be undone.") },
                confirmButton = { TextButton(onClick = { mergeWith = null; rename(other) }) { Text("Merge", color = MaterialTheme.colorScheme.error) } },
                dismissButton = { TextButton(onClick = { mergeWith = null }) { Text("Cancel") } },
            )
        }
    }
}

/** Money lent or borrowed: who, how much, which account it left or arrived in (or none), when, and a note. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun LoanSheet(vm: MainViewModel, s: DebtSheet.Loan, known: List<String>, onDismiss: () -> Unit) {
    var person by remember { mutableStateOf(s.person) }
    var amount by remember { mutableStateOf("") }
    var account by remember { mutableStateOf<String?>(hubOrLast(vm, s.lent)) }
    var note by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var picking by remember { mutableStateOf(false) }
    val value = Amounts.parse(amount)?.takeIf { it > 0 }
    val nameError = if (person.isBlank()) null else Debts.nameError(person)
    DebtSheetFrame(
        title = if (s.lent) "Lend" else "Borrowed",
        saveLabel = "Save", canSave = value != null && person.isNotBlank() && nameError == null, onDismiss = onDismiss,
        onSave = { vm.addLoan(person, value!!, date, s.lent, account, note); onDismiss() },
    ) {
        PersonField(person, { person = it }, known, if (s.lent) "Lent to" else "Borrowed from", nameError)
        MoneyField(amount) { amount = it }
        FieldLabel(if (s.lent) "Paid from" else "Received in")
        AccountOrNone(account) { account = it }
        OutlinedTextField(
            note, { note = it }, label = { Text("Note (optional)") }, singleLine = true,
            shape = RoundedCornerShape(Corners.tile), modifier = Modifier.fillMaxWidth(),
        )
        FieldLabel("Date")
        DateChips(date, onDate = { date = it }, onPickOther = { picking = true })
    }
    if (picking) DatePickerHost(date, onDate = { date = it }, onDismiss = { picking = false })
}

/** Paying back: how much (all of it to start with), into or out of which account, and when. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettleSheet(vm: MainViewModel, s: DebtSheet.Settle, onDismiss: () -> Unit) {
    var amount by remember { mutableStateOf(java.math.BigDecimal.valueOf(s.amount).stripTrailingZeros().toPlainString()) }
    var account by remember { mutableStateOf<String?>(hubOrLast(vm, !s.toMe)) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var picking by remember { mutableStateOf(false) }
    val value = Amounts.parse(amount)?.takeIf { it > 0 }
    DebtSheetFrame(
        title = if (s.toMe) "${s.person} paid me back" else "I paid ${s.person} back",
        saveLabel = "Save", canSave = value != null, onDismiss = onDismiss,
        onSave = { vm.settleDebt(s.person, value!!, date, s.toMe, account); onDismiss() },
    ) {
        MoneyField(amount) { amount = it }
        if (value != null && value < s.amount - Debts.CENT) {
            Text(
                "${moneyPrecise(Debts.cents(s.amount - value))} EGP stays " + if (s.toMe) "owed to you." else "owed.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (value != null && value > s.amount + Debts.CENT) {
            val extra = moneyPrecise(Debts.cents(value - s.amount))
            Text(
                "$extra EGP more than owed. " + if (s.toMe) "You will owe ${s.person} that much." else "${s.person} will owe you that much.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FieldLabel(if (s.toMe) "Received in" else "Paid from")
        AccountOrNone(account) { account = it }
        FieldLabel("Date")
        DateChips(date, onDate = { date = it }, onPickOther = { picking = true })
    }
    if (picking) DatePickerHost(date, onDate = { date = it }, onDismiss = { picking = false })
}

/** Where money for a debt starts: the account spending last used when it leaves you, the main account when it arrives. */
private fun hubOrLast(vm: MainViewModel, leaving: Boolean): String = vm.lastAccount(income = !leaving)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DebtSheetFrame(
    title: String, saveLabel: String, canSave: Boolean, onDismiss: () -> Unit, onSave: () -> Unit,
    content: @Composable () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screen),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                content()
            }
            SaveBar(saveLabel, enabled = canSave, onClick = onSave)
        }
    }
}

/** A person's name, with the people already used as one-tap chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PersonField(value: String, onChange: (String) -> Unit, known: List<String>, label: String, error: String? = null) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true, isError = error != null,
        supportingText = error?.let { e -> { Text(e) } },
        shape = RoundedCornerShape(Corners.tile), modifier = Modifier.fillMaxWidth(),
    )
    val picks = known.filter { !it.equals(value.trim(), ignoreCase = true) }.take(8)
    if (picks.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            picks.forEach { name -> FilterChip(selected = false, onClick = { onChange(name) }, label = { Text(name) }) }
        }
    }
}

/** An amount in EGP, typed with the number keyboard. */
@Composable
internal fun MoneyField(value: String, label: String = "Amount (EGP)", modifier: Modifier = Modifier.fillMaxWidth(), onChange: (String) -> Unit) {
    OutlinedTextField(
        value, { onChange(Amounts.clean(it)) }, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        shape = RoundedCornerShape(Corners.tile), modifier = modifier,
    )
}

/** The account chips plus "None", for money that did not go through one of your accounts. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountOrNone(selected: String?, onSelect: (String?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        AccountChips(selected, { onSelect(it) })
        FilterChip(
            selected = selected == null, onClick = { onSelect(null) },
            label = { Text("Not through my accounts") },
        )
    }
}

private fun dayText(date: String): String =
    runCatching { LocalDate.parse(date).format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)) }.getOrDefault(date)
