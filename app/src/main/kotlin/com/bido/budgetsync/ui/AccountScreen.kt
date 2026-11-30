package com.bido.budgetsync.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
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
    var editingLook by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Entry?>(null) }
    val mine = remember(all, b.name) {
        Calc.entriesOf(all, b.name).sortedWith(compareByDescending<Entry> { it.date ?: LocalDate.MIN }.thenByDescending { it.createdAt })
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { pad ->
        LazyColumn(
            Modifier.padding(bottom = pad.calculateBottomPadding()),
            contentPadding = PaddingValues(bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item(key = "header") {
                GradientHeader(
                    title = b.name,
                    subtitle = if (b.hub) "Main account, funds the others" else "Account",
                    onBack = onBack,
                    actions = { HeaderAction(Icons.Rounded.Palette, "Change ${b.name} icon and colour") { editingLook = true } },
                ) {
                    Row(Modifier.padding(top = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
                        AccountBadge(
                            b.name, size = 48.dp, onBanner = true,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClickLabel = "Change icon and colour", role = Role.Button) { editingLook = true },
                        )
                        Spacer(Modifier.width(Spacing.md))
                        Column(Modifier.weight(1f)) {
                            Text("Balance", color = OnBannerMuted, style = MaterialTheme.typography.labelLarge)
                            Row(verticalAlignment = Alignment.Bottom) {
                                FitText(
                                    moneyPrecise(b.balance),
                                    style = MaterialTheme.typography.displaySmall,
                                    color = if (b.balance < 0) onBannerStatus("OVER") else OnBanner,
                                    minFontSize = MaterialTheme.typography.titleLarge.fontSize,
                                    modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                                )
                                Text(" EGP", color = OnBannerMuted, style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.alignByBaseline())
                            }
                        }
                    }
                    Text(
                        "From ${moneyPrecise(b.openingBalance)} EGP on ${b.openingDay.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))}",
                        color = OnBannerMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = Spacing.sm),
                    )
                }
            }
            item(key = "opening") {
                AppCard(Side) {
                    Row(Modifier.padding(start = Spacing.lg, end = Spacing.sm, top = Spacing.md, bottom = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Opening balance", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "What ${b.name} held at the start of its opening day. Entries from that day on are added.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { editingOpening = true }) {
                            Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(Spacing.xs))
                            Text("Change")
                        }
                    }
                }
            }
            item(key = "title") { SectionHeader("Entries", Side) }
            if (mine.isEmpty()) {
                item(key = "empty") { EmptyState(Icons.AutoMirrored.Rounded.ReceiptLong, "Nothing here yet", "Entries paid from or into ${b.name} show up here.") }
            }
            mine.forEach { e ->
                item(key = e.key) {
                    val counted = e.date != null && !e.date.isBefore(b.openingDay)
                    Column {
                        EntryRow(e, Side) { editing = e }
                        if (!counted) {
                            Text(
                                "Before the opening day, not counted",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Side.padding(start = Spacing.md, top = Spacing.xxs),
                            )
                        }
                    }
                }
            }
        }
    }

    editing?.let { EntryEditor(vm, it, categories, onDismiss = { editing = null }) }
    if (editingLook) {
        AccountLookSheet(b.name, b.balance, onSave = { vm.setAccountLook(b.name, it) }, onDismiss = { editingLook = false })
    }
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
                    leadingIcon = { Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp)) },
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
    var editingLook by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(
            "${Accounts.HUB} is the main account that funds the others. Each balance is its opening balance plus every entry " +
                "from its opening day on. Entries saved before accounts existed are not counted. Tap an icon to change its look.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        settings.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs)) {
                AccountBadge(
                    s.name, size = 40.dp,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClickLabel = "Change ${s.name} icon and colour", role = Role.Button) { editingLook = s.name },
                )
                Column(Modifier.weight(1f).padding(start = Spacing.md)) {
                    Text(s.name, style = MaterialTheme.typography.titleSmall)
                    val day = runCatching { LocalDate.parse(s.openingDay) }.getOrNull()
                    Text(
                        "${moneyPrecise(s.openingBalance)} EGP from ${day?.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)) ?: s.openingDay}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { editingLook = s.name }) {
                    Icon(Icons.Rounded.Palette, "Change ${s.name} icon and colour", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { editing = s.name }) { Text("Change") }
            }
        }
    }
    editingLook?.let { name ->
        AccountLookSheet(name, balance = null, onSave = { vm.setAccountLook(name, it) }, onDismiss = { editingLook = null })
    }
    editing?.let { name ->
        val s = settings.first { it.name == name }
        OpeningDialog(
            name, s.openingBalance, runCatching { LocalDate.parse(s.openingDay) }.getOrDefault(LocalDate.now()),
            onSave = { amount, day -> vm.setOpening(name, amount, day) }, onDismiss = { editing = null },
        )
    }
}
