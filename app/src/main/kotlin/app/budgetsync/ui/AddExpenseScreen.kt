package app.budgetsync.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.budgetsync.MainViewModel
import app.budgetsync.data.Amounts
import app.budgetsync.data.Debts
import app.budgetsync.data.Entry
import app.budgetsync.data.MerchantName
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the Add screen saves. */
enum class AddKind { EXPENSE, INCOME, TRANSFER }

@Composable
fun AddExpenseScreen(
    vm: MainViewModel,
    categories: List<String>,
    startAsIncome: Boolean,
    onSave: (amount: Double, category: String, description: String, date: LocalDate, account: String?, toAccount: String?) -> Unit,
    onBack: () -> Unit,
    /** Filled in already when the weekly check-in opens this screen: the account and the amount that is missing. */
    startAccount: String? = null,
    startAmount: String = "",
) {
    var kind by remember { mutableStateOf(if (startAsIncome) AddKind.INCOME else AddKind.EXPENSE) }
    val income = kind == AddKind.INCOME
    val transfer = kind == AddKind.TRANSFER
    val allEntries by vm.entries.collectAsState()
    // most recently used categories first; ones never used keep their own order after them
    val ordered = remember(categories, allEntries) { categoriesByRecentUse(categories, allEntries) }
    var amount by remember { mutableStateOf(startAmount) }
    var description by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var picking by remember { mutableStateOf(false) }
    var addingCategory by remember { mutableStateOf(false) }
    // each kind starts on the account it used last time (Cash for spending, the main account for income the first time)
    var expenseAccount by remember { mutableStateOf(startAccount ?: vm.lastAccount(income = false)) }
    var incomeAccount by remember { mutableStateOf(startAccount ?: vm.lastAccount(income = true)) }
    // Spending starts on the category set for its account in Settings, else the one used most recently. Choosing another
    // account switches to that account's category until a category is picked by hand (or from a usual one).
    val accountRows = LocalAccounts.current
    var category by remember {
        mutableStateOf(accountCategoryIn(accountRows, expenseAccount, categories) ?: ordered.firstOrNull() ?: "Other")
    }
    var categoryPicked by remember { mutableStateOf(false) }
    fun chooseExpenseAccount(account: String) {
        expenseAccount = account
        if (!categoryPicked) accountCategoryIn(accountRows, account, categories)?.let { category = it }
    }
    val hub = hubAccount()
    val names = accountNames()
    val cash = cashAccount()
    var fromAccount by remember { mutableStateOf(hub) }
    var toAccount by remember { mutableStateOf(cash?.takeIf { it != hub } ?: names.firstOrNull { it != hub }) }
    val value = Amounts.parse(amount)
    val effectiveCategory = when (kind) {
        AddKind.INCOME -> MainViewModel.INCOME
        AddKind.TRANSFER -> MainViewModel.TRANSFER
        AddKind.EXPENSE -> category
    }
    val suggestions = vm.suggestions(effectiveCategory).filter { !it.equals(description.trim(), ignoreCase = true) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // Split with friends (spending only): who it was shared with, shares typed in by hand, and who paid (null: you).
    var splitting by remember { mutableStateOf(false) }
    val friends = remember { mutableStateListOf<String>() }
    val fixedShares = remember { mutableStateMapOf<String, String>() }
    var paidBy by remember { mutableStateOf<String?>(null) }
    val debts by vm.debts.collectAsState()
    val split = Debts.split(
        value ?: 0.0, friends.toList(),
        fixedShares.mapNotNull { (k, v) -> Amounts.parse(v)?.let { k to it } }.toMap(),
    )
    val splitNow = splitting && kind == AddKind.EXPENSE
    val canSave = value != null && value > 0 && (!transfer || (toAccount != null && fromAccount != toAccount)) &&
        (!splitNow || split.error == null)

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        // The header and the Save bar stay put; only the fields in between scroll, and everything rides above the keyboard.
        Column(Modifier.fillMaxSize().imePadding()) {
            GradientHeader(
                title = when (kind) {
                    AddKind.INCOME -> "Add income"
                    AddKind.TRANSFER -> "Add transfer"
                    AddKind.EXPENSE -> "Add expense"
                },
                onBack = onBack,
            ) {
                KindSwitch(kind, { kind = it }, Modifier.padding(top = Spacing.xs))
                AmountInput(
                    value = amount, onChange = { amount = Amounts.clean(it) },
                    color = OnBanner, mutedColor = OnBannerMuted,
                    modifier = Modifier.padding(top = Spacing.md), focus = focus,
                )
            }

            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screen, vertical = Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                if (!transfer) {
                    val templates by (if (income) vm.incomeTemplates else vm.expenseTemplates).collectAsState()
                    if (templates.isNotEmpty()) {
                        FieldLabel("Your usual ones")
                        ChipScroller {
                            templates.forEach { t ->
                                AssistChip(
                                    onClick = {
                                        amount = java.math.BigDecimal.valueOf(t.amount).stripTrailingZeros().toPlainString()
                                        description = t.description
                                        if (!income) { category = t.category; categoryPicked = true }
                                        t.account?.let { if (income) incomeAccount = it else expenseAccount = it }
                                    },
                                    label = { Text(t.displayLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    leadingIcon = { CategoryGlyph(t.category) },
                                    shape = RoundedCornerShape(Corners.chip),
                                )
                            }
                        }
                    }
                }

                when (kind) {
                    AddKind.EXPENSE -> {
                        FieldLabel("Category")
                        CategoryChips(ordered, category, { category = it; categoryPicked = true }, onNew = { addingCategory = true })
                        FilterChip(
                            selected = splitting, onClick = { splitting = !splitting },
                            label = { Text("Split with friends") },
                            leadingIcon = { Icon(Icons.Rounded.Group, null, Modifier.size(18.dp)) },
                        )
                        if (splitting) {
                            SplitSection(
                                split = split, friends = friends, fixedShares = fixedShares, paidBy = paidBy,
                                onPaidBy = { paidBy = it }, known = Debts.knownPeople(debts),
                            )
                        }
                        if (!splitting || paidBy == null) {
                            FieldLabel("Paid from")
                            AccountChips(expenseAccount, { chooseExpenseAccount(it) })
                        }
                    }
                    AddKind.INCOME -> {
                        FieldLabel("Received in")
                        AccountChips(incomeAccount, { incomeAccount = it })
                    }
                    AddKind.TRANSFER -> {
                        FieldLabel("From")
                        AccountChips(fromAccount, { fromAccount = it; if (toAccount == it) toAccount = names.firstOrNull { a -> a != it } })
                        FieldLabel("To")
                        AccountChips(toAccount, { toAccount = it }, disabled = fromAccount)
                    }
                }

                DescriptionField(
                    value = description, onChange = { description = it },
                    label = when (kind) {
                        AddKind.INCOME -> "Source (e.g. salary, freelance)"
                        AddKind.TRANSFER -> "Note (optional)"
                        AddKind.EXPENSE -> "Description"
                    },
                    suggestions = suggestions,
                )

                FieldLabel("Date")
                DateChips(date, onDate = { date = it }, onPickOther = { picking = true })
            }

            SnackbarHost(LocalSnackbar.current)
            SaveBar(
                label = when (kind) {
                    AddKind.INCOME -> "Save income"
                    AddKind.TRANSFER -> "Save transfer"
                    AddKind.EXPENSE -> if (splitNow) "Save split" else "Save expense"
                },
                enabled = canSave,
            ) {
                if (splitNow) {
                    val payer = paidBy?.let { p -> friends.firstOrNull { it.equals(p, ignoreCase = true) } }
                    vm.addSplit(
                        total = value!!, myShare = split.myShare, shares = split.shares, paidBy = payer,
                        category = category, description = description.trim(), date = date, account = expenseAccount,
                    )
                    onBack()
                    return@SaveBar
                }
                when (kind) {
                    AddKind.TRANSFER -> onSave(value!!, effectiveCategory, description.trim(), date, fromAccount, toAccount)
                    AddKind.INCOME -> onSave(value!!, effectiveCategory, description.trim(), date, incomeAccount, null)
                    AddKind.EXPENSE -> onSave(value!!, effectiveCategory, description.trim(), date, expenseAccount, null)
                }
            }
        }
    }

    if (addingCategory) {
        AddCategoryDialog(
            onAdd = { name, planned, emoji -> vm.addCategory(name, planned, emoji).also { error -> if (error == null) { category = name.trim(); categoryPicked = true } } },
            onDismiss = { addingCategory = false },
        )
    }

    if (picking) DatePickerHost(date, onDate = { date = it }, onDismiss = { picking = false })
}

/**
 * Splitting the bill: who paid (you or one of the friends), the friends it was shared with, and each one's share. Shares
 * start equal; typing one fixes it and the rest share what is left. Your share is what counts as your spending.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SplitSection(
    split: Debts.Split, friends: MutableList<String>, fixedShares: MutableMap<String, String>, paidBy: String?,
    onPaidBy: (String?) -> Unit, known: List<String>,
) {
    var newFriend by remember { mutableStateOf("") }
    fun add(name: String) {
        val n = name.trim()
        if (n.isNotEmpty() && Debts.nameError(n) == null && friends.none { it.equals(n, ignoreCase = true) }) friends.add(n)
        newFriend = ""
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        FieldLabel("Shared with")
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                newFriend, { newFriend = it }, label = { Text("Friend's name") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                shape = RoundedCornerShape(Corners.tile), modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { add(newFriend) }, enabled = newFriend.isNotBlank()) { Text("Add") }
        }
        val picks = known.filter { k -> friends.none { it.equals(k, ignoreCase = true) } }.take(8)
        if (picks.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                picks.forEach { k -> AssistChip(onClick = { add(k) }, label = { Text(k) }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(16.dp)) }) }
            }
        }
        split.shares.forEach { (name, share) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // empty while it is an equal share (shown greyed); typing fixes it
                OutlinedTextField(
                    fixedShares[name] ?: "",
                    { typed -> Amounts.clean(typed).let { if (it.isBlank()) fixedShares.remove(name) else fixedShares[name] = it } },
                    label = { Text("Share") }, placeholder = { Text(moneyPrecise(share)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(Corners.tile), modifier = Modifier.width(120.dp),
                )
                IconButton(onClick = {
                    friends.removeAll { it.equals(name, ignoreCase = true) }
                    fixedShares.remove(name)
                    if (paidBy.equals(name, ignoreCase = true)) onPaidBy(null)
                }) { Icon(Icons.Rounded.Close, "Remove $name") }
            }
        }
        if (split.shares.isNotEmpty()) {
            Text(
                "Your share: ${moneyPrecise(split.myShare)} EGP",
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
            )
            FieldLabel("Who paid")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                FilterChip(selected = paidBy == null, onClick = { onPaidBy(null) }, label = { Text("Me") })
                split.shares.forEach { (name, _) ->
                    FilterChip(selected = paidBy.equals(name, ignoreCase = true), onClick = { onPaidBy(name) }, label = { Text(name) })
                }
            }
            Text(
                if (paidBy == null) "You paid it all. The others' shares are added to what they owe you, in Debts."
                else "$paidBy paid. Your share counts as your spending and is added to what you owe $paidBy, in Debts.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        split.error?.let {
            // with nobody added yet it is a hint of what comes next, not a mistake
            Text(it, color = if (friends.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

// ---- pieces shared with the entry editor -----------------------------------------------------------------------

/** Categories ordered by when each was last used for spending; the ones never used keep their given order after them. */
internal fun categoriesByRecentUse(categories: List<String>, entries: List<Entry>): List<String> {
    val last = HashMap<String, Long>()
    entries.forEach { e ->
        if (!e.isIncome && !e.isTransfer) last.merge(e.category.lowercase(), e.createdAt, ::maxOf)
    }
    return categories.sortedByDescending { last[it.lowercase()] ?: Long.MIN_VALUE }
}

/** A small caption above a group of chips or a field. */
@Composable
internal fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

/** A row of chips that scrolls sideways instead of taking several lines above the keyboard. */
@Composable
internal fun ChipScroller(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Category chips (with an optional "New category" chip at the end), scrolling sideways. */
@Composable
internal fun CategoryChips(categories: List<String>, selected: String, onSelect: (String) -> Unit, onNew: (() -> Unit)? = null) {
    ChipScroller {
        categories.forEach { c ->
            FilterChip(
                selected = c.equals(selected, ignoreCase = true), onClick = { onSelect(c) },
                label = { Text(c, maxLines = 1) }, leadingIcon = { CategoryGlyph(c) },
                shape = RoundedCornerShape(Corners.chip),
            )
        }
        if (onNew != null) {
            AssistChip(
                onClick = onNew, label = { Text("New category", maxLines = 1) },
                leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) },
                shape = RoundedCornerShape(Corners.chip),
            )
        }
    }
}

/** The description / source / note field with one-tap suggestions underneath. */
@Composable
internal fun DescriptionField(value: String, onChange: (String) -> Unit, label: String, suggestions: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        OutlinedTextField(
            value = value, onValueChange = onChange, label = { Text(label) },
            singleLine = true, shape = RoundedCornerShape(Corners.tile),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
        if (suggestions.isNotEmpty()) {
            ChipScroller {
                suggestions.forEach { s ->
                    AssistChip(
                        onClick = { onChange(s) },
                        label = { Text(MerchantName.clean(s).ifBlank { s }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        shape = RoundedCornerShape(Corners.chip),
                    )
                }
            }
        }
    }
}

/** Today, Yesterday, or a picked date. [onPickOther] opens the date picker. */
@Composable
internal fun DateChips(date: LocalDate, onDate: (LocalDate) -> Unit, onPickOther: () -> Unit) {
    val today = LocalDate.now()
    val custom = date != today && date != today.minusDays(1)
    ChipScroller {
        FilterChip(selected = date == today, onClick = { onDate(today) }, label = { Text("Today") }, shape = RoundedCornerShape(Corners.chip))
        FilterChip(selected = date == today.minusDays(1), onClick = { onDate(today.minusDays(1)) }, label = { Text("Yesterday") }, shape = RoundedCornerShape(Corners.chip))
        FilterChip(
            selected = custom, onClick = onPickOther, shape = RoundedCornerShape(Corners.chip),
            leadingIcon = { Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp)) },
            label = { Text(if (custom) date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH)) else "Pick date", maxLines = 1) },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DatePickerHost(date: LocalDate, onDate: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                pickerState.selectedDateMillis?.let { onDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) { DatePicker(state = pickerState) }
}

/**
 * The hero amount: a big number with "EGP" after it. [color] and [mutedColor] let it sit on the banner (white) or on a
 * plain sheet. The figure steps down a size as it grows so it never runs off a narrow screen.
 */
@Composable
internal fun AmountInput(
    value: String, onChange: (String) -> Unit, color: Color, mutedColor: Color,
    modifier: Modifier = Modifier, focus: FocusRequester? = null, cursor: Color = color,
) {
    val typography = MaterialTheme.typography
    val style = when {
        value.length <= 7 -> typography.displaySmall
        value.length <= 10 -> typography.headlineSmall
        else -> typography.titleLarge
    }
    val interaction = remember { MutableInteractionSource() }
    BasicTextField(
        value = value, onValueChange = onChange, singleLine = true,
        textStyle = style.copy(color = color), cursorBrush = SolidColor(cursor),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .semantics { contentDescription = "Amount in Egyptian pounds" },
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().clickable(interaction, indication = null) { focus?.let { runCatching { it.requestFocus() } } },
                verticalAlignment = Alignment.Bottom,
            ) {
                Box(Modifier.weight(1f, fill = false)) {
                    if (value.isEmpty()) Text("0", style = style, color = mutedColor.copy(alpha = 0.6f), maxLines = 1)
                    inner()
                }
                Text(
                    "EGP", style = typography.titleMedium, color = mutedColor, maxLines = 1, softWrap = false,
                    modifier = Modifier.padding(start = Spacing.sm, bottom = Spacing.sm),
                )
            }
        },
    )
}

/** Expense / Income / Transfer as three compact pills that sit on the banner. */
@Composable
private fun KindSwitch(kind: AddKind, onKind: (AddKind) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().selectableGroup().background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(Corners.tile)).padding(Spacing.xxs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
    ) {
        listOf(AddKind.EXPENSE to "Expense", AddKind.INCOME to "Income", AddKind.TRANSFER to "Transfer").forEach { (k, label) ->
            val selected = kind == k
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .background(if (selected) Color.White else Color.Transparent, RoundedCornerShape(Corners.chip))
                    .selectable(selected = selected, role = Role.RadioButton) { onKind(k) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                    color = if (selected) LocalBrand.current.accentOnWhite else OnBanner,
                    fontWeight = if (selected) FontWeight.Bold else null,
                )
            }
        }
    }
}

/** The Save button, pinned under the fields so it stays above the keyboard. */
@Composable
internal fun SaveBar(label: String, enabled: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).navigationBarsPadding()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Button(
            onClick = onClick, enabled = enabled, shape = RoundedCornerShape(Corners.tile),
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.md).heightIn(min = 52.dp),
        ) { Text(label, style = MaterialTheme.typography.titleMedium) }
    }
}
