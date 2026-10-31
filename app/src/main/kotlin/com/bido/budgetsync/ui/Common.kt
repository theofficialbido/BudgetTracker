package com.bido.budgetsync.ui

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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BreakfastDining
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bido.budgetsync.MainViewModel
import com.bido.budgetsync.data.Amounts
import com.bido.budgetsync.data.CategoryEmoji
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

fun monthLabel(month: YearMonth): String = month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))

/** Name, optional monthly plan and optional emoji for a new category. [onAdd] returns an error to show, or null when it was accepted. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddCategoryDialog(onAdd: (name: String, planned: Double, emoji: String) -> String?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var planned by remember { mutableStateOf("") }
    var emoji by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New category") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it; error = null }, label = { Text("Name") },
                    singleLine = true, isError = error != null, supportingText = error?.let { { Text(it) } },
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
                    "It counts toward your totals.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val result = onAdd(name, Amounts.parse(planned) ?: 0.0, emoji)
                if (result == null) onDismiss() else error = result
            }) { Text("Add") }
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

fun categoryIcon(category: String): ImageVector = when (category) {
    MainViewModel.INCOME -> Icons.Default.Payments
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
