package app.budgetsync.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.budgetsync.MainViewModel
import app.budgetsync.data.Amounts
import app.budgetsync.data.Entry
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Change or delete one entry. Same fields, in the same order and with the same chips, as the Add screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryEditor(vm: MainViewModel, entry: Entry, categories: List<String>, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val income = entry.isIncome
    val transfer = entry.isTransfer
    val allEntries by vm.entries.collectAsState()
    val ordered = remember(categories, allEntries) { categoriesByRecentUse(categories, allEntries) }
    // Old entries have no account; one can be picked now (spending defaults to the last used account).
    val names = accountNames()
    val hub = hubAccount()
    val cash = cashAccount()
    // Money lent to or paid back by someone (Debts) keeps its one account; the person's side stays empty.
    val withPerson = entry.isWithPerson
    var account by remember(entry.key) { mutableStateOf(entry.account ?: if (transfer && !withPerson) hub else null) }
    var toAccount by remember(entry.key) {
        mutableStateOf(
            entry.toAccount ?: if (transfer && !withPerson) cash?.takeIf { it != hub } ?: names.firstOrNull { it != hub } else null,
        )
    }
    var amount by remember(entry.key) { mutableStateOf(java.math.BigDecimal.valueOf(entry.amount).stripTrailingZeros().toPlainString()) }
    var description by remember(entry.key) { mutableStateOf(entry.description) }
    var category by remember(entry.key) { mutableStateOf(categories.firstOrNull { it.equals(entry.category, true) } ?: entry.category) }
    var date by remember(entry.key) { mutableStateOf(entry.date ?: LocalDate.now()) }
    var picking by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val value = Amounts.parse(amount)
    val suggestions = vm.suggestions(if (income || transfer) entry.category else category)
        .filter { !it.equals(description.trim(), ignoreCase = true) }

    fun run(block: suspend () -> String?) {
        scope.launch {
            busy = true
            error = block()
            busy = false
            if (error == null) onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !busy }),
    ) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.screen, vertical = Spacing.xs),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(if (income || transfer) entry.category else category)
                    Spacer(Modifier.width(Spacing.md))
                    Text(
                        when {
                            withPerson -> if (entry.account != null) "Money to ${entry.place.ifBlank { "someone" }}" else "Money from ${entry.place.ifBlank { "someone" }}"
                            transfer -> "Edit transfer"
                            income -> "Edit income"
                            else -> "Edit expense"
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                AmountInput(
                    value = amount, onChange = { amount = Amounts.clean(it); error = null },
                    color = MaterialTheme.colorScheme.onSurface, mutedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    cursor = MaterialTheme.colorScheme.primary,
                )
                if (!income && !transfer) {
                    FieldLabel("Category")
                    CategoryChips(ordered, category, { category = it })
                }
                if (withPerson) {
                    val person = entry.place.ifBlank { "someone" }
                    if (entry.account != null) {
                        FieldLabel("From (to $person)")
                        AccountChips(account, { account = it })
                    } else {
                        FieldLabel("To (from $person)")
                        AccountChips(toAccount, { toAccount = it })
                    }
                    Text(
                        "Part of what you and $person owe each other. A new amount changes the debt too; see Debts.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (transfer) {
                    FieldLabel("From")
                    AccountChips(account, { account = it; if (toAccount == it) toAccount = names.firstOrNull { a -> a != it } })
                    FieldLabel("To")
                    AccountChips(toAccount, { toAccount = it }, disabled = account)
                } else {
                    FieldLabel(if (income) "Received in" else "Paid from")
                    AccountChips(account, { account = it })
                }
                DescriptionField(
                    value = description, onChange = { description = it },
                    label = if (income) "Source" else if (transfer) "Note (optional)" else "Description",
                    suggestions = suggestions,
                )
                FieldLabel("Date")
                DateChips(date, onDate = { date = it }, onPickOther = { picking = true })
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
            Column(Modifier.fillMaxWidth()) {
                SaveBar(
                    label = if (busy) "Saving…" else "Save changes",
                    enabled = value != null && value > 0 && !busy,
                ) {
                    val saveAs = if (income || transfer) entry.category else category
                    run { vm.saveEdit(entry, date, saveAs, description.trim(), value!!, account, toAccount) }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Spacing.sm).padding(bottom = Spacing.sm),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(onClick = { confirmDelete = true }, enabled = !busy) {
                        Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(Spacing.sm))
                        Text("Delete this entry", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
                }
            }
        }
    }

    if (confirmDelete) {
        val debts by vm.debts.collectAsState()
        val debt = debts.firstOrNull { it.entryId == entry.key }
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this entry?") },
            text = {
                Text(
                    "${entry.description.ifBlank { entry.category }}, ${moneyPrecise(entry.amount)} EGP. It is removed completely." +
                        if (debt != null) " The debt with ${debt.person} that goes with it is deleted too." else "",
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; run { vm.deleteEntry(entry) } }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep") } },
        )
    }

    if (picking) DatePickerHost(date, onDate = { date = it }, onDismiss = { picking = false })
}
