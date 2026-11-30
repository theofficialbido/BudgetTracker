package com.bido.budgetsync.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bido.budgetsync.MainViewModel
import com.bido.budgetsync.data.Accounts
import com.bido.budgetsync.data.Amounts
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the Add screen saves. */
enum class AddKind { EXPENSE, INCOME, TRANSFER }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddExpenseScreen(
    vm: MainViewModel,
    categories: List<String>,
    startAsIncome: Boolean,
    onSave: (amount: Double, category: String, description: String, date: LocalDate, account: String?, toAccount: String?) -> Unit,
    onBack: () -> Unit,
) {
    var kind by remember { mutableStateOf(if (startAsIncome) AddKind.INCOME else AddKind.EXPENSE) }
    val income = kind == AddKind.INCOME
    val transfer = kind == AddKind.TRANSFER
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(categories.firstOrNull() ?: "Other") }
    var description by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var picking by remember { mutableStateOf(false) }
    var addingCategory by remember { mutableStateOf(false) }
    // each kind starts on the account it used last time (Cash for spending, QNB for income the first time)
    var expenseAccount by remember { mutableStateOf(vm.lastAccount(income = false)) }
    var incomeAccount by remember { mutableStateOf(vm.lastAccount(income = true)) }
    var fromAccount by remember { mutableStateOf(Accounts.HUB) }
    var toAccount by remember { mutableStateOf(Accounts.CASH) }
    val value = Amounts.parse(amount)
    val effectiveCategory = when (kind) {
        AddKind.INCOME -> MainViewModel.INCOME
        AddKind.TRANSFER -> MainViewModel.TRANSFER
        AddKind.EXPENSE -> category
    }
    val accent = accentFor(effectiveCategory)
    val suggestions = vm.suggestions(effectiveCategory).filter { !it.equals(description.trim(), ignoreCase = true) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val canSave = value != null && value > 0 && (!transfer || fromAccount != toAccount)

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
        ) {
            GradientHeader(
                title = when (kind) {
                    AddKind.INCOME -> "Add income"
                    AddKind.TRANSFER -> "Add transfer"
                    AddKind.EXPENSE -> "Add expense"
                },
                subtitle = when (kind) {
                    AddKind.INCOME -> "Money coming in"
                    AddKind.TRANSFER -> "Money moving between your accounts"
                    AddKind.EXPENSE -> "Money going out"
                },
                onBack = onBack,
            ) {
                // A live preview of what is about to be saved.
                Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.Bottom) {
                    Text(
                        (if (income) "+" else "") + (value?.let { moneyPrecise(it) } ?: "0"),
                        color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold,
                    )
                    Text(" EGP", color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp, modifier = Modifier.padding(bottom = 6.dp))
                }
                Text(
                    listOf(
                        when (kind) {
                            AddKind.TRANSFER -> transferLabel(fromAccount, toAccount)
                            AddKind.INCOME -> "$effectiveCategory · $incomeAccount"
                            AddKind.EXPENSE -> "$effectiveCategory · $expenseAccount"
                        },
                        dayLabel(date),
                    ).joinToString("  ·  "),
                    color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp,
                )
            }

            Column(
                Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(AddKind.EXPENSE to "Expense", AddKind.INCOME to "Income", AddKind.TRANSFER to "Transfer")
                        .forEachIndexed { i, (k, label) ->
                            SegmentedButton(
                                selected = kind == k,
                                onClick = { kind = k },
                                shape = SegmentedButtonDefaults.itemShape(i, 3),
                            ) { Text(label) }
                        }
                }

                if (!transfer) {
                    val templates by (if (income) vm.incomeTemplates else vm.expenseTemplates).collectAsState()
                    if (templates.isNotEmpty()) {
                        Text("Your usual ones", style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            templates.forEach { t ->
                                AssistChip(
                                    onClick = {
                                        amount = java.math.BigDecimal.valueOf(t.amount).stripTrailingZeros().toPlainString()
                                        description = t.description
                                        if (!income) category = t.category
                                        t.account?.let { if (income) incomeAccount = it else expenseAccount = it }
                                    },
                                    label = { Text(t.displayLabel, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                                    leadingIcon = { CategoryGlyph(t.category) },
                                    shape = CircleShape,
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = amount, onValueChange = { amount = Amounts.clean(it) },
                    label = { Text("Amount") }, prefix = { Text("EGP ") },
                    textStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold, color = accent),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )

                when (kind) {
                    AddKind.TRANSFER -> {
                        Text("From", style = MaterialTheme.typography.titleSmall)
                        AccountChips(fromAccount, { fromAccount = it; if (toAccount == it) toAccount = Accounts.ALL.first { a -> a != it } })
                        Text("To", style = MaterialTheme.typography.titleSmall)
                        AccountChips(toAccount, { toAccount = it }, disabled = fromAccount)
                    }
                    AddKind.INCOME -> {
                        Text("Received in", style = MaterialTheme.typography.titleSmall)
                        AccountChips(incomeAccount, { incomeAccount = it })
                    }
                    AddKind.EXPENSE -> {
                        Text("Paid from", style = MaterialTheme.typography.titleSmall)
                        AccountChips(expenseAccount, { expenseAccount = it })
                    }
                }

                AnimatedVisibility(kind == AddKind.EXPENSE) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Category", style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            categories.forEach { c ->
                                FilterChip(
                                    selected = c == category, onClick = { category = c }, label = { Text(c) },
                                    leadingIcon = { CategoryGlyph(c) },
                                )
                            }
                            AssistChip(
                                onClick = { addingCategory = true },
                                label = { Text("New category") },
                                leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) },
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = description, onValueChange = { description = it },
                    label = {
                        Text(
                            when (kind) {
                                AddKind.INCOME -> "Source (e.g. salary, freelance)"
                                AddKind.TRANSFER -> "Description (optional)"
                                AddKind.EXPENSE -> "Description"
                            }
                        )
                    },
                    singleLine = true, shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (suggestions.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        suggestions.forEach { s -> AssistChip(onClick = { description = s }, label = { Text(s) }, shape = CircleShape) }
                    }
                }

                Text("Date", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val today = LocalDate.now()
                    FilterChip(selected = date == today, onClick = { date = today }, label = { Text("Today") })
                    FilterChip(selected = date == today.minusDays(1), onClick = { date = today.minusDays(1) }, label = { Text("Yesterday") })
                    val custom = date != today && date != today.minusDays(1)
                    FilterChip(
                        selected = custom,
                        onClick = { picking = true },
                        leadingIcon = { Icon(Icons.Default.CalendarMonth, null, Modifier.size(18.dp)) },
                        label = { Text(if (custom) date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH)) else "Pick date") },
                    )
                }

                Button(
                    onClick = {
                        when (kind) {
                            AddKind.TRANSFER -> onSave(value!!, effectiveCategory, description.trim(), date, fromAccount, toAccount)
                            AddKind.INCOME -> onSave(value!!, effectiveCategory, description.trim(), date, incomeAccount, null)
                            AddKind.EXPENSE -> onSave(value!!, effectiveCategory, description.trim(), date, expenseAccount, null)
                        }
                    },
                    enabled = canSave,
                    colors = if (income) ButtonDefaults.buttonColors(containerColor = accent, contentColor = MaterialTheme.colorScheme.surface) else ButtonDefaults.buttonColors(),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp).height(52.dp),
                ) {
                    Text(
                        when (kind) {
                            AddKind.INCOME -> "Save income"
                            AddKind.TRANSFER -> "Save transfer"
                            AddKind.EXPENSE -> "Save expense"
                        }
                    )
                }
            }
        }
    }

    if (addingCategory) {
        AddCategoryDialog(
            onAdd = { name, planned, emoji -> vm.addCategory(name, planned, emoji).also { error -> if (error == null) category = name.trim() } },
            onDismiss = { addingCategory = false },
        )
    }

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

private fun dayLabel(d: LocalDate): String = dateLabel(d.toString())
