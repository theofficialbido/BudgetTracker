package com.bido.budgetsync.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bido.budgetsync.MainViewModel
import com.bido.budgetsync.data.Accounts
import com.bido.budgetsync.data.Amounts
import com.bido.budgetsync.data.Entry
import com.bido.budgetsync.data.PendingSms
import java.text.DateFormat
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(vm: MainViewModel, categories: List<String>, onBack: () -> Unit) {
    val pending by vm.pending.collectAsState()
    val entries by vm.entries.collectAsState()
    val byId = remember(entries) { entries.associateBy { it.key } }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { pad ->
        LazyColumn(
            Modifier.padding(bottom = pad.calculateBottomPadding()).imePadding(),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") {
                GradientHeader(
                    title = "To review",
                    subtitle = reviewSubtitle(pending),
                    onBack = onBack,
                )
            }
            if (pending.isEmpty()) {
                item(key = "empty") { EmptyState(Icons.Default.MarkEmailRead, "Nothing to review", "Spending and incoming money found in bank SMS show up here.") }
            }
            items(pending, key = { it.key }) { p ->
                val cardModifier = Modifier.padding(horizontal = 16.dp).animateItem()
                if (p.isReversal) {
                    ReversalCard(
                        p, p.matchedExpenseId?.let { byId[it] },
                        onDelete = { vm.applyReversal(p) },
                        onKeep = { vm.dismissPending(p) },
                        modifier = cardModifier,
                    )
                } else {
                    PendingCard(
                        p, categories, p.matchedExpenseId?.let { byId[it] },
                        startAccount = p.account ?: vm.lastAccount(p.incoming),
                        onConfirm = { amount, desc, cat, account, to -> vm.confirmPending(p, amount, desc, cat, account, to) },
                        onTransferPair = { vm.acceptTransferPair(p) },
                        onFixBalance = { vm.fixBalanceOnly(p) },
                        onDismiss = { vm.dismissPending(p) },
                        modifier = cardModifier,
                    )
                }
            }
        }
    }
}

/** What a review card will save. */
private enum class Mode { EXPENSE, INCOME, TRANSFER }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PendingCard(
    p: PendingSms,
    categories: List<String>,
    paired: Entry?,
    startAccount: String,
    onConfirm: (amount: Double, description: String, category: String, account: String?, toAccount: String?) -> Unit,
    onTransferPair: () -> Unit,
    onFixBalance: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var mode by remember(p.key) { mutableStateOf(if (p.isTransfer) Mode.TRANSFER else if (p.incoming) Mode.INCOME else Mode.EXPENSE) }
    var amount by remember(p.key) { mutableStateOf(java.math.BigDecimal.valueOf(p.amount).stripTrailingZeros().toPlainString()) }
    var description by remember(p.key) { mutableStateOf(startDescription(p)) }
    // Spending messages are mostly unplanned, so they start on "Other" rather than whatever category was added last.
    var category by remember(p.key) { mutableStateOf(categories.firstOrNull { it == "Other" } ?: categories.firstOrNull() ?: "Other") }
    var account by remember(p.key) { mutableStateOf(startAccount) }
    var from by remember(p.key) { mutableStateOf<String?>(if (p.isTransfer) p.account ?: Accounts.HUB else null) }
    var to by remember(p.key) { mutableStateOf<String?>(if (p.isTransfer) p.toAccount ?: Accounts.CASH else null) }
    val shownAs = when (mode) {
        Mode.INCOME -> MainViewModel.INCOME
        Mode.TRANSFER -> MainViewModel.TRANSFER
        Mode.EXPENSE -> category
    }
    val accent = when (mode) {
        Mode.INCOME -> categoryColor(MainViewModel.INCOME)
        Mode.TRANSFER -> transferColor()
        Mode.EXPENSE -> MaterialTheme.colorScheme.tertiary
    }
    val value = Amounts.parse(amount)
    val ready = value != null && value > 0 && (mode != Mode.TRANSFER || (from != null && to != null && from != to))

    AppCard(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(accent.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        when (mode) {
                            Mode.INCOME -> Icons.Default.Payments
                            Mode.TRANSFER -> Icons.Default.SwapHoriz
                            Mode.EXPENSE -> Icons.Default.Sms
                        },
                        null, tint = accent,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (p.isMissing) "Missing from ${p.account ?: p.sender}" else p.sender, fontWeight = FontWeight.SemiBold)
                    Text(
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(p.receivedAt)),
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    (if (mode == Mode.INCOME) "+" else "") + moneyPrecise(p.amount), fontWeight = FontWeight.Bold, fontSize = 18.sp,
                    color = if (mode == Mode.EXPENSE) MaterialTheme.colorScheme.onSurface else accent,
                )
            }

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
                    OutlinedButton(onClick = onFixBalance) { Text("Only fix the balance") }
                }
            }

            // The other half of a move between your own accounts is already saved: offer to turn it into the transfer.
            if (paired != null && mode != Mode.TRANSFER && p.toAccount != null) {
                Column(
                    Modifier.fillMaxWidth().background(transferColor().copy(alpha = 0.12f), RoundedCornerShape(14.dp)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("This is a transfer from ${Accounts.HUB} to ${p.toAccount}", fontWeight = FontWeight.SemiBold)
                    Text(
                        "It matches ${entrySummary(paired)}, already saved. Saying yes turns that into the transfer; nothing new is added.",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onTransferPair) { Text("Yes, it's a transfer") }
                }
            }

            OutlinedTextField(
                value = amount, onValueChange = { amount = Amounts.clean(it) }, label = { Text("Amount (EGP)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true,
                shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = description, onValueChange = { description = it },
                label = {
                    Text(
                        when (mode) {
                            Mode.INCOME -> "Where is it from?"
                            Mode.TRANSFER -> "Description (optional)"
                            Mode.EXPENSE -> "What was it?"
                        }
                    )
                },
                singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
            )

            when (mode) {
                Mode.TRANSFER -> {
                    Text("From", style = MaterialTheme.typography.titleSmall)
                    AccountChips(from, { from = it; if (to == it) to = null })
                    Text("To", style = MaterialTheme.typography.titleSmall)
                    AccountChips(to, { to = it }, disabled = from)
                    Text(
                        "A move between your own accounts: not spending and not income.",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = {
                        // back to what the message looked like: spending from the account it left, or income
                        if (p.incoming) { mode = Mode.INCOME; to?.let { account = it } }
                        else { mode = Mode.EXPENSE; from?.let { account = it } }
                    }) { Text(if (p.incoming) "It's income instead" else "It's spending instead") }
                }
                Mode.INCOME -> {
                    Text("Received in", style = MaterialTheme.typography.titleSmall)
                    AccountChips(account, { account = it })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CategoryGlyph(MainViewModel.INCOME)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (p.ipn) "Incoming IPN transfer, saved as Income" else "Incoming money, saved as Income",
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Mode.EXPENSE -> {
                    Text("Paid from", style = MaterialTheme.typography.titleSmall)
                    AccountChips(account, { account = it })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        categories.forEach { c ->
                            FilterChip(
                                selected = c == category, onClick = { category = c }, label = { Text(c) },
                                leadingIcon = { CategoryGlyph(c) },
                            )
                        }
                    }
                }
            }
            if (mode != Mode.TRANSFER) {
                TextButton(onClick = {
                    // the other account is picked on the card; this message's account stays on its side
                    if (mode == Mode.INCOME) { to = account; from = if (account != Accounts.HUB) Accounts.HUB else null }
                    else { from = account; to = null }
                    mode = Mode.TRANSFER
                }) {
                    Icon(Icons.Default.SwapHoriz, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("It's a transfer between my accounts")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        when (mode) {
                            Mode.TRANSFER -> onConfirm(value!!, description.trim(), MainViewModel.TRANSFER, from, to)
                            else -> onConfirm(value!!, description.trim(), shownAs, account, null)
                        }
                    },
                    enabled = ready,
                ) {
                    Text(
                        when (mode) {
                            Mode.INCOME -> "Add as income"
                            Mode.TRANSFER -> "Save transfer"
                            Mode.EXPENSE -> "Confirm"
                        }
                    )
                }
                OutlinedButton(onClick = onDismiss) { Text("Dismiss") }
            }
        }
    }
}

/**
 * A reversal whose transaction was already saved: "Reversal of 500 EGP. Delete the matching expense (Dinner, Talabat, 28 Nov)?"
 * Delete removes that expense; Keep only puts the card away.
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
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = Color.White),
                ) { Text("Delete expense") }
            }
            OutlinedButton(onClick = onKeep) { Text(if (expense != null) "Keep" else "OK") }
        }
    }
}

/** "Dinner, Talabat, 28 Nov". */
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

/** The starting description: who sent incoming money (and whether by IPN), "Cash withdrawal" for ATM cash, else the merchant. */
private fun startDescription(p: PendingSms): String = when {
    p.isTransfer && p.toAccount == Accounts.CASH && p.merchant.isBlank() -> "Cash withdrawal"
    p.isTransfer -> p.merchant
    p.incoming -> incomingDescription(p)
    else -> p.merchant
}

/** The starting description for incoming money: who sent it, and whether it came by IPN. */
private fun incomingDescription(p: PendingSms): String = when {
    p.ipn && p.merchant.isNotBlank() -> "IPN from ${p.merchant}"
    p.ipn -> "IPN transfer"
    else -> p.merchant
}
