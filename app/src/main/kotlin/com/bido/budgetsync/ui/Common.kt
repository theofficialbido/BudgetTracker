package com.bido.budgetsync.ui

import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BreakfastDining
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material3.FilterChip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import com.bido.budgetsync.MainViewModel
import com.bido.budgetsync.data.Accounts
import com.bido.budgetsync.data.Amounts
import com.bido.budgetsync.data.Calc
import com.bido.budgetsync.data.CategoryEmoji
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

fun monthLabel(month: YearMonth): String = month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))

/** Name, optional monthly plan and optional emoji for a new category. [onAdd] returns an error to show, or null when it was accepted. */
@Composable
fun AddCategoryDialog(onAdd: (name: String, planned: Double, emoji: String) -> String?, onDismiss: () -> Unit) {
    CategoryDialog("New category", "Add", "It counts toward your totals.", onSave = onAdd, onDismiss = onDismiss)
}

/** Changes a category's name, monthly plan and emoji. [onSave] returns an error to show, or null when it was accepted. */
@Composable
fun EditCategoryDialog(
    category: String, planned: Double,
    onSave: (name: String, planned: Double, emoji: String) -> String?, onDismiss: () -> Unit,
) {
    val locked = category.equals(Calc.OTHER, ignoreCase = true)
    CategoryDialog(
        title = "Edit category", confirm = "Save",
        note = if (locked) "${Calc.OTHER} keeps its name because it collects entries whose category no longer exists."
        else "A new name also applies to all of this category's past entries.",
        initialName = category, nameLocked = locked,
        initialPlanned = if (planned > 0) java.math.BigDecimal.valueOf(planned).stripTrailingZeros().toPlainString() else "",
        initialEmoji = LocalCategoryEmojis.current[category.trim().lowercase()] ?: "",
        onSave = onSave, onDismiss = onDismiss,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryDialog(
    title: String, confirm: String, note: String,
    initialName: String = "", nameLocked: Boolean = false, initialPlanned: String = "", initialEmoji: String = "",
    onSave: (name: String, planned: Double, emoji: String) -> String?, onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var planned by remember { mutableStateOf(initialPlanned) }
    var emoji by remember { mutableStateOf(initialEmoji) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            // This dialog is tall, so it has to shrink and scroll when the keyboard opens rather than sit behind it.
            val view = LocalView.current
            SideEffect { (view.parent as? DialogWindowProvider)?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE) }
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it; error = null }, label = { Text("Name") },
                    enabled = !nameLocked, singleLine = true, isError = error != null, supportingText = error?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = planned, onValueChange = { planned = Amounts.clean(it) },
                    label = { Text("Monthly plan in EGP (optional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = emoji,
                    onValueChange = { typed ->
                        val found = CategoryEmoji.clean(typed)
                        if (found.isNotEmpty() || typed.isEmpty()) emoji = found
                    },
                    label = { Text("Emoji (optional)") }, placeholder = { Text("Tap one or type your own") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                FlowRow {
                    CategoryEmoji.CHOICES.forEach { choice ->
                        val selected = choice == emoji
                        Box(
                            Modifier.size(38.dp).clip(CircleShape)
                                .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else Color.Transparent)
                                .selectable(selected) { emoji = if (selected) "" else choice },
                            contentAlignment = Alignment.Center,
                        ) { Text(choice, fontSize = 22.sp, maxLines = 1, softWrap = false) }
                    }
                }
                Text(
                    note,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val result = onSave(name, Amounts.parse(planned) ?: 0.0, emoji)
                if (result == null) onDismiss() else error = result
            }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

fun money(v: Double): String = String.format(Locale.US, "%,.0f", v)

fun moneyPrecise(v: Double): String =
    if (v % 1.0 == 0.0) money(v) else String.format(Locale.US, "%,.2f", v)

@Composable
fun incomeColor(): Color = if (isSystemInDarkTheme()) Color(0xFF81C784) else Color(0xFF2E7D32)

@Composable
fun statusColor(status: String): Color {
    val dark = isSystemInDarkTheme()
    return when (status) {
        "OVER", "UNPLANNED" -> if (dark) Color(0xFFEF9A9A) else Color(0xFFC62828)
        "WATCH" -> if (dark) Color(0xFFFFCC80) else Color(0xFFB26A00)
        else -> incomeColor()
    }
}

@Composable
fun accentFor(category: String): Color = categoryColor(category)

/** A transfer between your own accounts: neither income nor spending, so neither green nor a category colour. */
@Composable
fun transferColor(): Color = if (isSystemInDarkTheme()) Color(0xFFB0BEC5) else Color(0xFF607D8B)

fun accountIcon(account: String): ImageVector = when (account) {
    Accounts.CASH -> Icons.Default.AccountBalanceWallet
    Accounts.TELDA -> Icons.Default.CreditCard
    else -> Icons.Default.AccountBalance
}

/** "QNB → HSBC". */
fun transferLabel(from: String?, to: String?): String = "${from ?: "?"} → ${to ?: "?"}"

/**
 * The four accounts as a row of chips. [disabled] greys one out, for example the From account in a To row.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountChips(selected: String?, onSelect: (String) -> Unit, modifier: Modifier = Modifier, disabled: String? = null) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Accounts.ALL.forEach { a ->
            FilterChip(
                selected = a == selected, onClick = { onSelect(a) }, enabled = a != disabled, label = { Text(a) },
                leadingIcon = { Icon(accountIcon(a), null, Modifier.size(18.dp)) },
            )
        }
    }
}

fun categoryIcon(category: String): ImageVector = when (category) {
    MainViewModel.INCOME -> Icons.Default.Payments
    MainViewModel.TRANSFER -> Icons.Default.SwapHoriz
    "Claude subscription" -> Icons.Default.AutoAwesome
    "Breakfast" -> Icons.Default.BreakfastDining
    "Going out" -> Icons.Default.Restaurant
    "Other" -> Icons.Default.MoreHoriz
    else -> Icons.Default.ShoppingBag
}

/** The emoji chosen for each category, by lower-case name. Provided once for the whole app. */
val LocalCategoryEmojis = compositionLocalOf { emptyMap<String, String>() }

/** A category's emoji if it has one, otherwise its standard icon in [tint]. Stays [size] whatever the phone's font size. */
@Composable
fun CategoryGlyph(category: String, size: Dp = 18.dp, tint: Color = categoryColor(category)) {
    val emoji = LocalCategoryEmojis.current[category.trim().lowercase()]
    if (emoji == null) {
        Icon(categoryIcon(category), null, Modifier.size(size), tint = tint)
    } else {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Text(emoji, fontSize = with(LocalDensity.current) { (size * 0.8f).toSp() }, maxLines = 1, softWrap = false)
        }
    }
}

/** "Today", "Yesterday", otherwise "Mon 28 Sep". */
fun dateLabel(iso: String): String {
    val d = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return "No date"
    val today = LocalDate.now()
    return when (d) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH))
    }
}
