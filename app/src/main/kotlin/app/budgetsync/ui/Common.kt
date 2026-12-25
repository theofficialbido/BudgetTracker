package app.budgetsync.ui

import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.FilterChip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import app.budgetsync.MainViewModel
import app.budgetsync.data.AccountLook
import app.budgetsync.data.AccountLooks
import app.budgetsync.data.Accounts
import app.budgetsync.data.Amounts
import app.budgetsync.data.Calc
import app.budgetsync.data.CategoryEmoji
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
    var plannedError by remember { mutableStateOf(false) }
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
                    value = planned, onValueChange = { planned = Amounts.clean(it); plannedError = false },
                    label = { Text("Monthly plan in EGP (optional)") }, singleLine = true,
                    isError = plannedError, supportingText = if (plannedError) ({ Text("Enter a valid amount") }) else null,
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
                            Modifier.size(48.dp).clip(CircleShape)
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
                val plan = if (planned.isBlank()) 0.0 else Amounts.parse(planned)
                if (plan == null) plannedError = true
                else {
                    val result = onSave(name, plan, emoji)
                    if (result == null) onDismiss() else error = result
                }
            }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** To the pound; never "-0". */
fun money(v: Double): String = String.format(Locale.US, "%,.0f", if (kotlin.math.abs(v) < 0.5) 0.0 else v)

fun moneyPrecise(v: Double): String {
    val r = Math.round(v * 100) / 100.0
    return if (r % 1.0 == 0.0) money(r) else String.format(Locale.US, "%,.2f", r)
}

/** A day's total ([Calc.dayNet]) as shown: "+205", "−265.50", or "0" when income and spending cancel out. */
fun dayTotalText(net: Double): String {
    val piastres = Math.round(net * 100)
    return when {
        piastres > 0 -> "+" + moneyPrecise(net)
        piastres < 0 -> "−" + moneyPrecise(-net)
        else -> "0"
    }
}

/** The same total for TalkBack, which reads neither the sign nor the colour in a way that tells what it means. */
fun dayTotalSpoken(net: Double): String {
    val piastres = Math.round(net * 100)
    return when {
        piastres > 0 -> moneyPrecise(net) + " EGP more received than spent"
        piastres < 0 -> moneyPrecise(-net) + " EGP more spent than received"
        else -> "received and spent the same"
    }
}

/** A short figure for narrow tiles: "9,999", "12.3k", "123k", "1.2M". Use [money] wherever there is room. */
fun moneyShort(v: Double): String {
    val a = kotlin.math.abs(v)
    val sign = if (v < 0 && a >= 0.5) "-" else ""
    fun trim(x: Double, digits: Int) = String.format(Locale.US, "%.${digits}f", x).removeSuffix(".0")
    return when {
        a < 10_000 -> money(v)
        a < 99_950 -> sign + trim(a / 1_000, 1) + "k"
        a < 999_500 -> sign + trim(a / 1_000, 0) + "k"
        else -> sign + trim(a / 1_000_000, 1) + "M"
    }
}

@Composable
fun incomeColor(): Color = if (LocalBrand.current.dark) Color(0xFF81C784) else Color(0xFF2E7D32)

/** OK is green, WATCH amber, OVER and UNPLANNED a soft coral (never a shouting red). */
@Composable
fun statusColor(status: String): Color {
    val dark = LocalBrand.current.dark
    return when (status) {
        "OVER", "UNPLANNED" -> negativeColor()
        "WATCH" -> if (dark) Color(0xFFFFCC80) else Color(0xFFA35F00)
        else -> incomeColor()
    }
}

@Composable
fun accentFor(category: String): Color = categoryColor(category)

/** A transfer between your own accounts: neither income nor spending, so neither green nor a category colour. */
@Composable
fun transferColor(): Color = if (LocalBrand.current.dark) Color(0xFFB0BEC5) else Color(0xFF607D8B)

// ---- accounts: each one's icon and colour ----------------------------------------------------------------------

/** The icon and colour chosen for each account, by name. Provided once for the whole app from [MainViewModel.accountLooks]. */
val LocalAccountLooks = compositionLocalOf { emptyMap<String, AccountLook>() }

/** The user's accounts in their order (Settings, Accounts). Provided once for the whole app. */
val LocalAccounts = compositionLocalOf { Accounts.current }

/** The account names in their order. */
@Composable
fun accountNames(): List<String> = LocalAccounts.current.map { it.name }

/** The main account. */
@Composable
fun hubAccount(): String = Accounts.hubOf(LocalAccounts.current)

/** The account named Cash, if there is one. */
@Composable
fun cashAccount(): String? = LocalAccounts.current.firstOrNull { Accounts.isCash(it.name) }?.name

/** The category set for [account] in Settings as one of [categories], or null when it has none (or it no longer exists). */
fun accountCategoryIn(rows: List<app.budgetsync.data.AccountSetting>, account: String?, categories: List<String>): String? {
    val set = account?.let { a -> rows.firstOrNull { it.name.equals(a, ignoreCase = true) } }?.defaultCategory?.ifBlank { null }
        ?: return null
    return categories.firstOrNull { it.equals(set, ignoreCase = true) }
}

/** One icon the user can pick for an account: its stored id, the Material Symbols Rounded glyph, and a spoken name. */
data class AccountIconChoice(val id: String, val icon: ImageVector, val label: String)

/** One colour the user can pick: its stored id, a deeper shade for light theme, a lighter one for dark, and its name. */
data class AccountColorChoice(val id: String, val light: Color, val dark: Color, val label: String)

val AccountIconChoices: List<AccountIconChoice> = listOf(
    AccountIconChoice("account_balance", Icons.Rounded.AccountBalance, "Bank"),
    AccountIconChoice("credit_card", Icons.Rounded.CreditCard, "Card"),
    AccountIconChoice("account_balance_wallet", Icons.Rounded.AccountBalanceWallet, "Wallet"),
    AccountIconChoice("payments", Icons.Rounded.Payments, "Banknotes"),
    AccountIconChoice("savings", Icons.Rounded.Savings, "Piggy bank"),
    AccountIconChoice("smartphone", Icons.Rounded.Smartphone, "Phone"),
    AccountIconChoice("store", Icons.Rounded.Store, "Shop"),
    AccountIconChoice("lock", Icons.Rounded.Lock, "Safe"),
    AccountIconChoice("currency_exchange", Icons.Rounded.CurrencyExchange, "Exchange"),
    AccountIconChoice("attach_money", Icons.Rounded.AttachMoney, "Money"),
    AccountIconChoice("card_membership", Icons.Rounded.CardMembership, "Membership card"),
    AccountIconChoice("monetization_on", Icons.Rounded.MonetizationOn, "Coin"),
    AccountIconChoice("euro", Icons.Rounded.Euro, "Euro"),
    AccountIconChoice("currency_pound", Icons.Rounded.CurrencyPound, "Pound"),
    AccountIconChoice("home", Icons.Rounded.Home, "Home"),
    AccountIconChoice("work", Icons.Rounded.Work, "Work"),
    AccountIconChoice("school", Icons.Rounded.School, "School"),
    AccountIconChoice("flight", Icons.Rounded.Flight, "Travel"),
    AccountIconChoice("shopping_bag", Icons.Rounded.ShoppingBag, "Shopping"),
    AccountIconChoice("local_atm", Icons.Rounded.LocalAtm, "ATM"),
    AccountIconChoice("contactless", Icons.Rounded.Contactless, "Contactless"),
    AccountIconChoice("qr_code", Icons.Rounded.QrCode, "QR code"),
    AccountIconChoice("receipt", Icons.Rounded.Receipt, "Receipt"),
    AccountIconChoice("star", Icons.Rounded.Star, "Star"),
)

/** Distinct from income green and the over coral, and readable as an icon tint in both themes (at least 3:1 on its badge). */
val AccountColorChoices: List<AccountColorChoice> = listOf(
    AccountColorChoice("purple", Color(0xFF6B3FB8), Color(0xFFC9AEF7), "Purple"),
    AccountColorChoice("indigo", Color(0xFF3C4BB8), Color(0xFFAEB8FA), "Indigo"),
    AccountColorChoice("blue", Color(0xFF1565C0), Color(0xFF90C2F7), "Blue"),
    AccountColorChoice("cyan", Color(0xFF00727D), Color(0xFF74D3DD), "Teal blue"),
    AccountColorChoice("amber", Color(0xFF9A6200), Color(0xFFF2C266), "Amber"),
    AccountColorChoice("orange", Color(0xFFB5531C), Color(0xFFFFB68A), "Orange"),
    AccountColorChoice("brown", Color(0xFF8A5A3B), Color(0xFFDDB79C), "Brown"),
    AccountColorChoice("crimson", Color(0xFFB0274B), Color(0xFFF59AB2), "Crimson"),
    AccountColorChoice("magenta", Color(0xFFA02B8C), Color(0xFFEFA2DF), "Magenta"),
    AccountColorChoice("graphite", Color(0xFF4E5A66), Color(0xFFC3CDD6), "Graphite"),
)

fun accountIconChoice(id: String): AccountIconChoice = AccountIconChoices.firstOrNull { it.id == id } ?: AccountIconChoices.first()
fun accountColorChoice(id: String): AccountColorChoice = AccountColorChoices.firstOrNull { it.id == id } ?: AccountColorChoices.last()

/** The account's chosen look, or its default. */
@Composable
fun accountLook(account: String): AccountLook {
    val looks = LocalAccountLooks.current
    return looks[account] ?: looks.entries.firstOrNull { it.key.equals(account.trim(), ignoreCase = true) }?.value ?: AccountLooks.default(account)
}

/** The colour of a look in the current theme. */
@Composable
fun lookColor(look: AccountLook): Color = accountColorChoice(look.color).let { if (LocalBrand.current.dark) it.dark else it.light }

/** The account's chosen colour in the current theme. */
@Composable
fun accountColor(account: String): Color = lookColor(accountLook(account))

/** The account's default icon. Not composable, so it cannot see the user's choice: prefer [AccountBadge] or [AccountGlyph]. */
fun accountIcon(account: String): ImageVector = accountIconChoice(AccountLooks.default(account).icon).icon

/**
 * The bitmap behind an app or photo look, or null for the other kinds, while it loads, and when it is gone (the app
 * was uninstalled, the photo file is missing): the caller then draws the icon kind instead. [photo] overrides the stored
 * photo (the picker's preview of one not saved yet).
 */
@Composable
private fun lookImage(account: String, look: AccountLook, photo: ImageBitmap?): ImageBitmap? = when (look.kind) {
    AccountLooks.KIND_APP -> rememberAppIcon(look.app)
    AccountLooks.KIND_PHOTO -> photo ?: rememberAccountPhoto(account, look.photoVersion)
    else -> null
}

/** An emoji sized to fill [size] whatever the phone's font size. */
@Composable
private fun EmojiGlyph(emoji: String, size: Dp, scale: Float = 0.8f) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Text(emoji, fontSize = with(LocalDensity.current) { (size * scale).toSp() }, maxLines = 1, softWrap = false)
    }
}

/** The account's chosen look, bare, in its colour: for chips and inline labels. Emoji, app icons and photos show as they are (a faded [tint] fades them too). */
@Composable
fun AccountGlyph(account: String, size: Dp = 18.dp, tint: Color = accountColor(account)) {
    val look = accountLook(account)
    val image = lookImage(account, look, null)
    when {
        image != null -> Image(
            image, contentDescription = null, contentScale = ContentScale.Crop, alpha = tint.alpha,
            modifier = Modifier.size(size).clip(CircleShape),
        )
        look.kind == AccountLooks.KIND_EMOJI && look.emoji.isNotEmpty() ->
            Box(Modifier.alpha(tint.alpha)) { EmojiGlyph(look.emoji, size) }
        else -> Icon(accountIconChoice(look.icon).icon, contentDescription = null, tint = tint, modifier = Modifier.size(size))
    }
}

/**
 * The account's chosen look in a circle of the given size: its icon in its colour, an emoji on its colour, or an app
 * icon or photo filling the circle. Use it wherever an account appears so a change of look shows everywhere at once.
 * [look] overrides the stored choice (the picker's live preview, with [photo] for a picked photo not saved yet);
 * [onBanner] draws it on a near-white disc so it stands out on the green banner.
 */
@Composable
fun AccountBadge(
    account: String,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    look: AccountLook = accountLook(account),
    onBanner: Boolean = false,
    photo: ImageBitmap? = null,
) {
    val dark = LocalBrand.current.dark
    val choice = accountColorChoice(look.color)
    val tint = if (dark && !onBanner) choice.dark else choice.light
    val bg = if (onBanner) Color.White.copy(alpha = 0.94f) else tint.copy(alpha = if (dark) 0.22f else 0.14f)
    val image = lookImage(account, look, photo)
    when {
        image != null -> Image(
            image, contentDescription = null, contentScale = ContentScale.Crop,
            // Behind the picture so a transparent app icon is not left see-through.
            modifier = modifier.size(size).clip(CircleShape).background(if (onBanner) Color.White else MaterialTheme.colorScheme.surfaceVariant),
        )
        look.kind == AccountLooks.KIND_EMOJI && look.emoji.isNotEmpty() ->
            Box(modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) { EmojiGlyph(look.emoji, size, 0.56f) }
        else -> Box(modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
            Icon(accountIconChoice(look.icon).icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.56f))
        }
    }
}

/** "Main account → Cash". */
fun transferLabel(from: String?, to: String?): String = "${from ?: "?"} → ${to ?: "?"}"

/** "Main account → Cash" with each account's small icon in its colour, for rows and cards. */
@Composable
fun TransferLabel(
    from: String?, to: String?, modifier: Modifier = Modifier,
    color: Color = transferColor(), style: TextStyle = MaterialTheme.typography.labelMedium,
    /** The person on the side that is not one of your accounts (money lent or paid back, see Debts). */
    person: String = "",
) {
    val outside = person.trim().ifBlank { "?" }
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = "Transfer from ${from ?: outside} to ${to ?: outside}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (from != null) { AccountGlyph(from, 14.dp); Spacer(Modifier.width(3.dp)) }
        Text("${from ?: outside} → ", style = style, color = color, maxLines = 1)
        if (to != null) { AccountGlyph(to, 14.dp); Spacer(Modifier.width(3.dp)) }
        Text(to ?: outside, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The account's badge-sized icon and name, e.g. in an entry row: "[icon] Cash". */
@Composable
fun AccountLabel(account: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.labelMedium, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        AccountGlyph(account, 14.dp)
        Spacer(Modifier.width(3.dp))
        Text(account, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The accounts as a row of chips, each with its chosen icon in its colour. [disabled] greys one out, for example
 * the From account in a To row.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountChips(selected: String?, onSelect: (String) -> Unit, modifier: Modifier = Modifier, disabled: String? = null) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        accountNames().forEach { a ->
            val enabled = a != disabled
            FilterChip(
                selected = a == selected, onClick = { onSelect(a) }, enabled = enabled, label = { Text(a) },
                leadingIcon = {
                    AccountGlyph(a, 18.dp, if (enabled) accountColor(a) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
                },
            )
        }
    }
}

fun categoryIcon(category: String): ImageVector = when (category) {
    MainViewModel.INCOME -> Icons.Rounded.Payments
    MainViewModel.TRANSFER -> Icons.Rounded.SwapHoriz
    "Groceries" -> Icons.Rounded.LocalGroceryStore
    "Dining out" -> Icons.Rounded.Restaurant
    "Transport" -> Icons.Rounded.DirectionsCar
    "Bills" -> Icons.Rounded.Receipt
    "Shopping" -> Icons.Rounded.ShoppingBag
    "Health" -> Icons.Rounded.LocalHospital
    "Entertainment" -> Icons.Rounded.Movie
    "Subscriptions" -> Icons.Rounded.Autorenew
    "Other" -> Icons.Rounded.MoreHoriz
    else -> Icons.Rounded.ShoppingBag
}

/**
 * The app's one snackbar. MainActivity shows every [MainViewModel.messages] on it, so each screen only has to host it and a
 * message (with its Undo) is still there after moving to another screen.
 */
val LocalSnackbar = staticCompositionLocalOf { SnackbarHostState() }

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
