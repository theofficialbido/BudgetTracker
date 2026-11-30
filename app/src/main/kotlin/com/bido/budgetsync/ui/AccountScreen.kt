package com.bido.budgetsync.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bido.budgetsync.MainViewModel
import com.bido.budgetsync.data.Accounts
import com.bido.budgetsync.data.Amounts
import com.bido.budgetsync.data.Calc
import com.bido.budgetsync.data.Entry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Side = Modifier.padding(horizontal = 16.dp)

/** One account: its balance, its opening balance and day, and every entry that moved money in or out of it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(vm: MainViewModel, account: String, categories: List<String>, onBack: () -> Unit) {
    val balances by vm.balances.collectAsState()
    val all by vm.entries.collectAsState()
    val b = balances.firstOrNull { it.name == account } ?: balances.first()
    var editingOpening by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Entry?>(null) }
    val mine = remember(all, b.name) {
        Calc.entriesOf(all, b.name).sortedWith(compareByDescending<Entry> { it.date ?: LocalDate.MIN }.thenByDescending { it.createdAt })
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { pad ->
        LazyColumn(
            Modifier.padding(bottom = pad.calculateBottomPadding()),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") {
                GradientHeader(
                    title = b.name,
                    subtitle = if (b.hub) "Main account, funds the others" else "Account",
                    onBack = onBack,
                ) {
                    Text("Balance", color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, modifier = Modifier.padding(top = 16.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            moneyPrecise(b.balance), color = if (b.balance < 0) onBannerStatus("OVER") else Color.White,
                            fontSize = 36.sp, fontWeight = FontWeight.Bold,
                        )
                        Text(" EGP", color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp, modifier = Modifier.padding(bottom = 6.dp))
                    }
                    Text(
                        "From ${moneyPrecise(b.openingBalance)} EGP on ${b.openingDay.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))}",
                        color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp,
                    )
                }
            }
            item(key = "opening") {
                AppCard(Side) {
                    Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Opening balance", fontWeight = FontWeight.SemiBold)
                            Text(
                                "What ${b.name} held at the start of its opening day. Entries from that day on are added.",
                                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { editingOpening = true }) {
                            Icon(Icons.Default.Edit, null, Modifier.size(18.dp))
                            Text(" Change")
                        }
                    }
                }
            }
            item(key = "title") { SectionTitle("Entries", Side) }
            if (mine.isEmpty()) {
                item(key = "empty") { EmptyState(Icons.AutoMirrored.Filled.ReceiptLong, "Nothing here yet", "Entries paid from or into ${b.name} show up here.") }
            }
            mine.forEach { e ->
                item(key = e.key) {
                    val counted = e.date != null && !e.date.isBefore(b.openingDay)
                    Column {
                        EntryRow(e, Side) { editing = e }
                        if (!counted) {
                            Text(
                                "Before the opening day, not counted",
                                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Side.padding(start = 12.dp, top = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    editing?.let { EntryEditor(vm, it, categories, onDismiss = { editing = null }) }
    if (editingOpening) {
        OpeningDialog(b.name, b.openingBalance, b.openingDay, onSave = { amount, day -> vm.setOpening(b.name, amount, day) }, onDismiss = { editingOpening = false })
    }
}

/** Sets an account's opening balance and the day it applies from. Used here and in Settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpeningDialog(account: String, balance: Double, day: LocalDate, onSave: (Double, LocalDate) -> Unit, onDismiss: () -> Unit) {
    var amount by remember { mutableStateOf(java.math.BigDecimal.valueOf(balance).stripTrailingZeros().toPlainString()) }
    var date by remember { mutableStateOf(day) }
    var picking by remember { mutableStateOf(false) }
    // a negative opening balance (an overdrawn account) is allowed
    val value = if (amount.trim().startsWith("-")) Amounts.parse(amount.trim().removePrefix("-"))?.let { -it } else Amounts.parse(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$account opening balance") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = amount,
                    onValueChange = { t -> amount = (if (t.trim().startsWith("-")) "-" else "") + Amounts.clean(t.replace("-", "")) },
                    label = { Text("Balance (EGP)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
                )
                Text("On", style = MaterialTheme.typography.titleSmall)
                FilterChip(
                    selected = true, onClick = { picking = true },
                    leadingIcon = { Icon(Icons.Default.CalendarMonth, null, Modifier.size(18.dp)) },
                    label = { Text(date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH))) },
                )
                Text(
                    "Entries dated on or after this day are added to it.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(value ?: 0.0, date); onDismiss() }, enabled = value != null || amount.isBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (picking) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    picking = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) { DatePicker(state = pickerState) }
    }
}

/** Accounts in Settings: each one's opening balance and day, tap to change. */
@Composable
fun AccountsSettings(vm: MainViewModel) {
    val settings by vm.accountSettings.collectAsState()
    var editing by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "${Accounts.HUB} is the main account that funds the others. Each balance is its opening balance plus every entry " +
                "from its opening day on. Entries saved before accounts existed are not counted.",
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        settings.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(accountIcon(s.name), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(s.name, fontWeight = FontWeight.SemiBold)
                    val day = runCatching { LocalDate.parse(s.openingDay) }.getOrNull()
                    Text(
                        "${moneyPrecise(s.openingBalance)} EGP from ${day?.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)) ?: s.openingDay}",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { editing = s.name }) { Text("Change") }
            }
        }
    }
    editing?.let { name ->
        val s = settings.first { it.name == name }
        OpeningDialog(
            name, s.openingBalance, runCatching { LocalDate.parse(s.openingDay) }.getOrDefault(LocalDate.now()),
            onSave = { amount, day -> vm.setOpening(name, amount, day) }, onDismiss = { editing = null },
        )
    }
}
