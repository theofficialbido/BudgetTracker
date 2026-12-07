package com.bido.budgetsync

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.bido.budgetsync.data.AccountBalance
import com.bido.budgetsync.data.AccountLook
import com.bido.budgetsync.data.AccountPhotos
import com.bido.budgetsync.data.AccountSetting
import com.bido.budgetsync.data.CategoryOrder
import com.bido.budgetsync.data.Accounts
import com.bido.budgetsync.data.Alerts
import com.bido.budgetsync.data.AppDatabase
import com.bido.budgetsync.data.BaseCampSync
import com.bido.budgetsync.data.Calc
import com.bido.budgetsync.data.CategoryEmoji
import com.bido.budgetsync.data.CustomCategory
import com.bido.budgetsync.data.Entry
import com.bido.budgetsync.data.Expense
import com.bido.budgetsync.data.LegacyImport
import com.bido.budgetsync.data.MonthBounds
import com.bido.budgetsync.data.MonthSummary
import com.bido.budgetsync.data.PlanOverride
import com.bido.budgetsync.data.PendingSms
import com.bido.budgetsync.data.ReviewConfirm
import com.bido.budgetsync.data.Prefs
import com.bido.budgetsync.data.SmsScanScheduler
import com.bido.budgetsync.data.UpdateCheck
import com.bido.budgetsync.data.Updater
import com.bido.budgetsync.data.TrainingExport
import com.bido.budgetsync.data.TrainingLog
import com.bido.budgetsync.data.ThemeChoice
import com.bido.budgetsync.data.ThemeMode
import com.bido.budgetsync.data.Themes
import com.bido.budgetsync.notify.TeldaNotifications
import com.bido.budgetsync.sms.SmsInboxScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val db = AppDatabase.get(app)
    private val prefs = Prefs(app)

    // ---- appearance: mode and colour theme (Settings, Appearance) ----------------------------------------------

    private val _theme = MutableStateFlow(prefs.themeChoice)
    /** The chosen mode, colour theme and custom colours; MainActivity hands it to BudgetTheme, so changes show at once. */
    val theme: StateFlow<ThemeChoice> = _theme.asStateFlow()

    private fun saveTheme(t: ThemeChoice, redrawWidget: Boolean = false) {
        _theme.value = t
        prefs.themeChoice = t
        BaseCampSync.changed(getApplication())   // theme lives in Prefs, which Room's observer does not see
        if (redrawWidget) com.bido.budgetsync.widget.BudgetWidget.refresh(getApplication())
    }

    fun setThemeMode(mode: ThemeMode) = saveTheme(_theme.value.copy(mode = mode))

    /** Picks a preset (or "custom"); this also turns wallpaper colours off, since a picked theme is what you want to see. */
    fun setThemePreset(id: String) = saveTheme(_theme.value.copy(preset = id, dynamicColor = false), redrawWidget = true)

    /** The Custom theme's accent and banner stops (0 = from the accent). Selects Custom. */
    fun setCustomTheme(accent: Int, bannerStart: Int, bannerEnd: Int) = saveTheme(
        _theme.value.copy(preset = Themes.CUSTOM, accent = accent, bannerStart = bannerStart, bannerEnd = bannerEnd, dynamicColor = false),
        redrawWidget = true,
    )

    fun setDynamicColor(on: Boolean) = saveTheme(_theme.value.copy(dynamicColor = on))

    val expenses: StateFlow<List<Expense>> = db.expenseDao().recent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val pending: StateFlow<List<PendingSms>> = db.pendingSmsDao().pending()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customCategories: StateFlow<List<CustomCategory>> = db.customCategoryDao().all()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** The stored account rows as they are (no row for an account never set), which is what [Calc.balances] and [Calc.totalAsOf] expect. */
    val accountRows: StateFlow<List<AccountSetting>> = db.accountDao().all()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Every dated entry, stored on the phone. */
    val entries: StateFlow<List<Entry>> = db.expenseDao().all().map { Calc.entries(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _categoryOrder = MutableStateFlow(prefs.categoryOrder)

    /** The order the user gave the categories (drag on Home); empty until they do. */
    val categoryOrder: StateFlow<List<String>> = _categoryOrder.asStateFlow()

    /** Category names to offer everywhere (Home, Add, editors): the built-in ones and the ones made here, in the saved order. */
    val categories: StateFlow<List<String>> = combine(customCategories, _categoryOrder) { c, o -> Calc.ordered(Calc.categoryNames(c), o) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Calc.DEFAULT_CATEGORIES)

    /** The emoji chosen for each category that has one, by lower-case name. */
    val categoryEmojis: StateFlow<Map<String, String>> = customCategories.map { Calc.emojiMap(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _bounds = MutableStateFlow(prefs.monthBounds)

    /** Where each month starts and ends (the 1st to the last day unless changed with [startMonthOn] or [endMonthOn]). */
    val bounds: StateFlow<MonthBounds> = _bounds.asStateFlow()

    /** The month the home screen is about. Refreshed whenever the app comes to the front, so it rolls over at month end. */
    private val currentMonth = MutableStateFlow(_bounds.value.monthOf(LocalDate.now()))

    /** Plans set in the app, and what was decided at each month end. */
    val plans: StateFlow<Map<String, Double>> = db.planDao().all().map { Calc.planMap(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
    private val bookkeeping = combine(plans, _bounds) { p, b -> p to b }

    /** Monthly totals for the current month: income received, spending against the plans. (Left to spend is [leftToSpend].) */
    val summary: StateFlow<MonthSummary> = combine(entries, customCategories, currentMonth, bookkeeping, _categoryOrder) { e, c, m, b, o ->
        Calc.summarize(e, c, m, b.first, b.second).let { s ->
            // Home lists the category cards in the user's order; totals do not depend on it.
            val rank = Calc.ordered(s.categories.map { it.name }, o).withIndex().associate { it.value.lowercase() to it.index }
            s.copy(categories = s.categories.sortedBy { rank[it.name.lowercase()] ?: Int.MAX_VALUE })
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Calc.summarize(emptyList(), emptyList(), YearMonth.now()))

    private val _autoDiscover = MutableStateFlow(prefs.autoDiscover)
    val autoDiscover = _autoDiscover.asStateFlow()
    private val _host = MutableStateFlow(prefs.host)
    val host = _host.asStateFlow()
    private val _token = MutableStateFlow(prefs.token)
    val token = _token.asStateFlow()
    private val _smsEnabled = MutableStateFlow(prefs.smsEnabled)
    val smsEnabled = _smsEnabled.asStateFlow()
    private val _trainingLog = MutableStateFlow(prefs.trainingLog)
    val trainingLog = _trainingLog.asStateFlow()
    /** How many messages the training log holds. */
    val trainingCount: StateFlow<Int> = db.messageLogDao().count()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
    private val _teldaEnabled = MutableStateFlow(prefs.teldaEnabled)
    val teldaEnabled = _teldaEnabled.asStateFlow()
    private val _smsIncome = MutableStateFlow(prefs.smsIncome)
    val smsIncome = _smsIncome.asStateFlow()
    private val _senders = MutableStateFlow(prefs.senders)
    val senders = _senders.asStateFlow()
    private val _foundSenders = MutableStateFlow<List<String>>(emptyList())
    val foundSenders = _foundSenders.asStateFlow()

    companion object {
        const val INCOME = Calc.INCOME
        const val TRANSFER = Calc.TRANSFER
    }

    fun onOpen() {
        currentMonth.value = _bounds.value.monthOf(LocalDate.now())
        SmsScanScheduler.ensurePeriodic(getApplication())
        BaseCampSync.ensurePeriodic(getApplication())
        BaseCampSync.soon(getApplication())   // a fresh copy for BaseCamp; never waits for it
        Alerts.reschedule(getApplication())   // keeps the 9pm reminder alarm set, also right after an update
        viewModelScope.launch {
            // brings the old cached copy of Budget.xlsx into the phone's own storage, once
            runCatching { LegacyImport.run(getApplication()) }
            runCatching { SmsInboxScanner.scan(getApplication()) }
            refreshWidget()
            runCatching { Alerts.evaluate(getApplication()) }
            checkForUpdateNow()
        }
    }

    // ---- app updates from BaseCamp -------------------------------------------------------------------------------

    private val _update = MutableStateFlow<UpdateCheck?>(null)
    val update = _update.asStateFlow()
    private val _checkingUpdate = MutableStateFlow(false)
    val checkingUpdate = _checkingUpdate.asStateFlow()

    /** Asks BaseCamp whether it has a newer build of this app. */
    fun checkForUpdate() {
        viewModelScope.launch { checkForUpdateNow() }
    }

    private suspend fun checkForUpdateNow() {
        _checkingUpdate.value = true
        try {
            _update.value = Updater.check(getApplication())
        } finally {
            _checkingUpdate.value = false
        }
    }

    /** Downloads the published build and opens Android's installer; the install keeps all app data. */
    fun installUpdate() {
        viewModelScope.launch {
            _checkingUpdate.value = true
            Updater.downloadAndInstall(getApplication())?.let { say(it) }
            _checkingUpdate.value = false
        }
    }

    /** A snackbar message, optionally with an Undo action. */
    data class UiMessage(val text: String, val undo: (() -> Unit)? = null)

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    private fun say(text: String, undo: (() -> Unit)? = null) {
        _messages.tryEmit(UiMessage(text, undo))
    }

    private fun refreshWidget() = com.bido.budgetsync.widget.BudgetWidget.refresh(getApplication())

    // ---- the entries you repeat, and what you can spend ---------------------------------------------------------

    val expenseTemplates: StateFlow<List<Calc.Template>> = entries.map { Calc.templates(it, LocalDate.now(), income = false) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val incomeTemplates: StateFlow<List<Calc.Template>> = entries.map { Calc.templates(it, LocalDate.now(), income = true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val forecast: StateFlow<Calc.Forecast> = combine(entries, customCategories, currentMonth, bookkeeping, accountRows) { e, c, _, b, a ->
        Calc.forecast(e, c, LocalDate.now(), b.first, b.second, a)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Calc.forecast(emptyList(), emptyList(), LocalDate.now()))

    // ---- moving where a month starts and ends ------------------------------------------------------------------

    /** Stores new month boundaries and re-aims Home at whichever month today now falls in. */
    private fun saveBounds(b: MonthBounds) {
        prefs.monthStarts = b.encode()
        _bounds.value = b
        currentMonth.value = b.monthOf(LocalDate.now())
        refreshWidget()
        BaseCampSync.changed(getApplication())   // the summary BaseCamp holds covers different days now
    }

    /** Starts [month] on [date] (e.g. October from 25 September); the month before ends the day before. Returns an error, or null. */
    fun startMonthOn(month: YearMonth, date: LocalDate): String? {
        val next = _bounds.value.withStart(month, date)
            ?: return "${monthName(month)} can only start between ${_bounds.value.allowedStarts(month).let { "${it.start} and ${it.endInclusive}" }}."
        saveBounds(next)
        say(if (date == month.atDay(1)) "${monthName(month)} starts on the 1st again" else "${monthName(month)} now starts on $date")
        return null
    }

    /** Ends [month] on [date] (e.g. October on the 27th): the next month starts the day after. Returns an error, or null. */
    fun endMonthOn(month: YearMonth, date: LocalDate): String? {
        val following = month.plusMonths(1)
        val next = _bounds.value.withStart(following, date.plusDays(1))
            ?: return "${monthName(month)} can only end between ${_bounds.value.allowedStarts(following).let { "${it.start.minusDays(1)} and ${it.endInclusive.minusDays(1)}" }}."
        saveBounds(next)
        say(if (date == month.atEndOfMonth()) "${monthName(month)} ends on its last day again" else "${monthName(month)} now ends on $date")
        return null
    }

    /** Puts [month] back to running from its 1st to its last day. */
    fun resetMonthDates(month: YearMonth) {
        saveBounds(_bounds.value.reset(month).reset(month.plusMonths(1)))
        say("${monthName(month)} runs from the 1st to the last day")
    }

    private fun monthName(m: YearMonth) = m.month.name.lowercase().replaceFirstChar { it.uppercase() }

    /** Sets the monthly plan for one category. */
    fun setPlan(category: String, planned: Double) {
        viewModelScope.launch {
            db.planDao().upsert(PlanOverride(category, planned.coerceAtLeast(0.0)))
            say("Plan saved")
        }
    }

    /** One-tap logging of a repeated entry, dated today. Undo takes it back. */
    fun quickAdd(t: Calc.Template) {
        viewModelScope.launch {
            val income = t.category == INCOME
            val e = Expense(
                date = LocalDate.now().toString(), category = t.category, description = t.description, amount = t.amount,
                account = t.account ?: prefs.lastAccount(income), source = Expense.SOURCE_QUICK_ADD,
            )
            db.expenseDao().insert(e)
            refreshWidget()
            say("Added ${t.displayLabel}") {
                viewModelScope.launch {
                    db.expenseDao().delete(e.id)
                    say("Removed")
                    refreshWidget()
                }
            }
        }
    }

    // ---- changing entries that are already saved ---------------------------------------------------------------

    /** Returns an error to show, or null when the change was made. */
    suspend fun saveEdit(
        entry: Entry, date: LocalDate, category: String, description: String, amount: Double, account: String?, toAccount: String?,
    ): String? {
        val transfer = category == TRANSFER
        if (transfer && (account == null || toAccount == null || account == toAccount)) return "Pick two different accounts."
        val to = if (transfer) toAccount else null
        if (db.expenseDao().edit(entry.key, date.toString(), category, description, amount, account, to) == 0) return "This entry no longer exists."
        say("Saved")
        refreshWidget()
        return null
    }

    suspend fun deleteEntry(entry: Entry): String? {
        if (db.expenseDao().delete(entry.key) == 0) return "This entry no longer exists."
        say("Deleted")
        refreshWidget()
        return null
    }

    // ---- alerts -------------------------------------------------------------------------------------------------

    private val _alertsCategory = MutableStateFlow(prefs.alertsCategory)
    val alertsCategory = _alertsCategory.asStateFlow()
    private val _alertsReminder = MutableStateFlow(prefs.alertsReminder)
    val alertsReminder = _alertsReminder.asStateFlow()

    private val _reminderHour = MutableStateFlow(prefs.reminderHour)
    val reminderHour = _reminderHour.asStateFlow()

    fun setReminderHour(hour: Int) {
        prefs.reminderHour = hour
        _reminderHour.value = hour
        Alerts.reschedule(getApplication())
    }

    fun sendTestReminder() {
        viewModelScope.launch { runCatching { Alerts.sendTestReminder(getApplication()) } }
    }

    fun setAlerts(category: Boolean? = null, reminder: Boolean? = null) {
        category?.let { prefs.alertsCategory = it; _alertsCategory.value = it }
        reminder?.let { prefs.alertsReminder = it; _alertsReminder.value = it }
        Alerts.reschedule(getApplication())
        // start from where things stand now, so switching alerts on does not announce what was already true
        viewModelScope.launch { runCatching { Alerts.snapshot(getApplication()) } }
    }

    /**
     * Expenses, income and transfers share one path; income and transfers are just the categories "Income" and "Transfer".
     * [account] is where it was paid from / arrived in / left, [toAccount] where a transfer arrived.
     */
    fun addEntry(amount: Double, category: String, description: String, date: LocalDate, account: String?, toAccount: String? = null) {
        val transfer = category == TRANSFER
        if (!transfer && account != null) rememberAccount(category == INCOME, account)
        viewModelScope.launch {
            val e = Expense(
                date = date.toString(), category = category, description = description, amount = amount,
                account = account, toAccount = if (transfer) toAccount else null,
            )
            db.expenseDao().insert(e)
            // "Saved 120 EGP · Breakfast", with Undo
            val figure = if (amount % 1.0 == 0.0) amount.toLong().toString() else String.format(java.util.Locale.US, "%.2f", amount)
            val what = if (transfer) "${account ?: "?"} → ${toAccount ?: "?"}"
            else com.bido.budgetsync.data.MerchantName.clean(description).ifBlank { category }
            say("Saved $figure EGP · $what") {
                viewModelScope.launch {
                    db.expenseDao().delete(e.id)
                    say("Removed")
                    refreshWidget()
                }
            }
            refreshWidget()
            runCatching { Alerts.evaluate(getApplication()) }
        }
    }

    // ---- accounts -----------------------------------------------------------------------------------------------

    /** Opening balance and day of each account (the four fixed ones, filled in when never set). */
    val accountSettings: StateFlow<List<AccountSetting>> = db.accountDao().all().map { Accounts.settings(it, LocalDate.now()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Accounts.settings(emptyList(), LocalDate.now()))

    /** The four balances, as on Home. */
    val balances: StateFlow<List<AccountBalance>> = combine(entries, accountRows) { e, a -> Calc.balances(e, a, LocalDate.now()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Calc.balances(emptyList(), emptyList(), LocalDate.now()))

    /** Left to spend: the sum of the four [balances] ([Calc.totalBalance]). */
    val leftToSpend: StateFlow<Double> = combine(entries, accountRows) { e, a -> Calc.totalBalance(e, a, LocalDate.now()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    private val _accountLooks = MutableStateFlow(Accounts.ALL.associateWith { prefs.accountLook(it) })

    /** The icon and colour chosen for each account, by name. Every screen reads this, so a change shows everywhere. */
    val accountLooks: StateFlow<Map<String, AccountLook>> = _accountLooks.asStateFlow()

    fun setAccountLook(account: String, look: AccountLook) {
        prefs.setAccountLook(account, look)
        BaseCampSync.changed(getApplication())
        if (look.kind != com.bido.budgetsync.data.AccountLooks.KIND_PHOTO) {
            AccountPhotos.delete(getApplication(), account)   // a photo is only kept while it is the look
        }
        _accountLooks.value = _accountLooks.value + (account to look)
    }

    /** The account offered first for new income or spending: the one used last time. */
    fun lastAccount(income: Boolean): String = prefs.lastAccount(income)

    private fun rememberAccount(income: Boolean, account: String) {
        if (income) prefs.lastIncomeAccount = account else prefs.lastExpenseAccount = account
    }

    fun setOpening(account: String, balance: Double, day: LocalDate) {
        viewModelScope.launch {
            db.accountDao().upsert(AccountSetting(account, balance, day.toString()))
            say("$account opening balance saved")
        }
    }

    private val _senderAccounts = MutableStateFlow(prefs.senderAccounts)
    /** The account each ticked SMS sender is about. */
    val senderAccounts = _senderAccounts.asStateFlow()

    fun senderAccount(sender: String): String? = prefs.accountFor(sender)

    fun setSenderAccount(sender: String, account: String?) {
        prefs.setAccountFor(sender, account)
        _senderAccounts.value = prefs.senderAccounts
    }

    /** Returns an error message to show, or null when the category was saved. */
    fun addCategory(rawName: String, planned: Double, emoji: String): String? {
        val name = rawName.trim()
        nameError(name)?.let { return it }
        viewModelScope.launch {
            db.customCategoryDao().insert(CustomCategory(name, planned.coerceAtLeast(0.0), CategoryEmoji.clean(emoji)))
            say("Category \"$name\" added")
        }
        return null
    }

    /** Saves a new category order (a permutation of the names on Home). Names not listed keep their place at the end. */
    fun setCategoryOrder(order: List<String>) {
        val saved = Calc.ordered(categories.value, order)
        prefs.categoryOrder = saved
        _categoryOrder.value = saved
        BaseCampSync.changed(getApplication())
    }

    /** Moves [name] [delta] places up (negative) or down in the category order. */
    fun moveCategory(name: String, delta: Int) {
        val list = categories.value
        val from = list.indexOfFirst { it.equals(name, ignoreCase = true) }
        if (from >= 0) setCategoryOrder(CategoryOrder.move(list, from, from + delta))
    }

    /** Changes a category's name, plan and emoji. A new name carries its entries and plan with it. Returns an error to show, or null. */
    fun editCategory(oldName: String, rawName: String, planned: Double, emoji: String): String? {
        val name = rawName.trim()
        nameError(name, except = oldName)?.let { return it }
        val renamed = name != oldName
        if (renamed && oldName.equals(Calc.OTHER, ignoreCase = true)) return "${Calc.OTHER} keeps its name"
        val plan = planned.coerceAtLeast(0.0)
        // A renamed category keeps its place: save the order as shown now, with the new name in it.
        if (renamed) {
            val shown = categories.value
            val renamedOrder = CategoryOrder.rename(Calc.ordered(shown, _categoryOrder.value), oldName, name)
            prefs.categoryOrder = renamedOrder
            _categoryOrder.value = renamedOrder
            BaseCampSync.changed(getApplication())
        }
        viewModelScope.launch {
            db.withTransaction {
                val row = db.customCategoryDao().find(oldName)
                db.customCategoryDao().delete(oldName)
                db.customCategoryDao().insert(Calc.editedRow(oldName, row, name, plan, CategoryEmoji.clean(emoji)))
                if (renamed) {
                    db.expenseDao().renameCategory(oldName, name)
                    db.planDao().rename(oldName, name)
                }
                db.planDao().upsert(PlanOverride(name, plan))
            }
            say("Category saved")
            refreshWidget()
            // alerts remember categories by name, so a new name must not count as a new warning
            if (renamed) runCatching { Alerts.snapshot(getApplication()) }
        }
        return null
    }

    private fun nameError(name: String, except: String? = null): String? = when {
        name.isEmpty() || name.length > 40 -> "Use 1 to 40 characters"
        name.equals(INCOME, ignoreCase = true) || name.equals(TRANSFER, ignoreCase = true) -> "That category already exists"
        categories.value.any { it.equals(name, ignoreCase = true) && !it.equals(except, ignoreCase = true) } -> "That category already exists"
        else -> null
    }

    /** Descriptions used before, most recent first, to offer as one-tap suggestions. */
    fun suggestions(category: String): List<String> =
        entries.value.filter { it.category == category }.sortedByDescending { it.createdAt }
            .map { it.description.trim() }.filter { it.isNotBlank() }.distinct().take(5)

    /**
     * Saves a reviewed bank message. Incoming money is always saved as Income unless it was turned into a transfer;
     * [category] "Transfer" saves a move from [account] to [toAccount].
     */
    fun confirmPending(p: PendingSms, amount: Double, description: String, category: String, account: String?, toAccount: String?) {
        confirmPendingBatch(listOf(ReviewConfirm(p, amount, description, category, account, toAccount)))
    }

    /**
     * Saves several reviewed items in one transaction (single confirm, swipe, selection and "Confirm all" all come here).
     * The snackbar offers Undo, which deletes exactly the entries created and puts the items back in To review.
     */
    fun confirmPendingBatch(items: List<ReviewConfirm>) {
        val valid = items.filter { it.amount > 0 && !it.p.isReversal }
        if (valid.isEmpty()) return
        val saved = valid.map { c ->
            val transfer = c.category == TRANSFER
            val saveAs = when {
                transfer -> TRANSFER
                c.p.incoming -> INCOME
                else -> c.category
            }
            val date = Instant.ofEpochMilli(c.p.receivedAt).atZone(ZoneId.systemDefault()).toLocalDate()
            c to Expense(
                date = date.toString(), category = saveAs, description = c.description, amount = c.amount,
                account = c.account, toAccount = if (transfer) c.toAccount else null, place = c.p.merchant,
                source = when {
                    c.p.isMissing -> Expense.SOURCE_MANUAL      // a forgotten expense you are entering now
                    c.p.sender == TeldaNotifications.SENDER -> Expense.SOURCE_TELDA
                    else -> Expense.SOURCE_SMS
                },
            )
        }
        saved.lastOrNull { (c, e) -> e.category != TRANSFER && c.account != null }
            ?.let { (c, e) -> rememberAccount(e.category == INCOME, c.account!!) }
        viewModelScope.launch {
            // Only items still waiting are saved, each once: a card confirmed twice (double tap, swipe and tap, the same
            // card twice in one list) must never become two entries.
            val done = db.withTransaction {
                saved.filter { (c, e) ->
                    val claimed = db.pendingSmsDao().claim(c.p.key) == 1
                    if (claimed) db.expenseDao().insert(e)
                    claimed
                }
            }
            if (done.isEmpty()) return@launch
            done.forEach { (c, e) ->
                runCatching { TrainingLog.outcome(getApplication(), c.p.key, PendingSms.CONFIRMED, c.amount, c.description, e.category) }
            }
            val ids = done.map { it.second.id }
            val keys = done.map { it.first.p.key }
            say(
                if (done.size > 1) "${done.size} items confirmed"
                else when (done[0].second.category) {
                    TRANSFER -> "Transfer saved"
                    INCOME -> "Income confirmed"
                    else -> "Expense confirmed"
                },
                undo = { undoReviewConfirm(ids, keys) },
            )
            refreshWidget()
        }
    }

    /** Takes back a confirm: removes the entries it created and re-opens the items as PENDING, in one transaction. */
    private fun undoReviewConfirm(entryIds: List<String>, pendingKeys: List<String>) {
        viewModelScope.launch {
            db.withTransaction {
                entryIds.forEach { db.expenseDao().delete(it) }
                pendingKeys.forEach { db.pendingSmsDao().setStatus(it, PendingSms.PENDING) }
            }
            pendingKeys.forEach { runCatching { TrainingLog.outcome(getApplication(), it, "", null, "", "") } }
            refreshWidget()
        }
    }

    /** A reversal card's "Delete expense": the reversed expense is removed, like any other delete. */
    fun applyReversal(p: PendingSms) {
        val id = p.matchedExpenseId ?: return dismissPending(p)
        viewModelScope.launch {
            db.expenseDao().delete(id)
            db.pendingSmsDao().setStatus(p.key, PendingSms.CONFIRMED)
            runCatching { TrainingLog.outcome(getApplication(), p.key, com.bido.budgetsync.sms.MessageIntake.REVERSED, p.amount, "", "") }
            say("Expense deleted")
            refreshWidget()
            runCatching { Alerts.snapshot(getApplication()) }
        }
    }

    /**
     * "This is a transfer from QNB to HSBC": the half already saved (an expense from QNB or income on the other account)
     * becomes the transfer, and this message is done.
     */
    fun acceptTransferPair(p: PendingSms) {
        val id = p.matchedExpenseId ?: return
        val to = p.toAccount ?: return
        viewModelScope.launch {
            db.expenseDao().makeTransfer(id, Accounts.HUB, to)
            db.pendingSmsDao().setStatus(p.key, PendingSms.CONFIRMED)
            runCatching { TrainingLog.outcome(getApplication(), p.key, PendingSms.CONFIRMED, p.amount, "", TRANSFER) }
            say("Saved as a transfer from ${Accounts.HUB} to $to")
            refreshWidget()
        }
    }

    /**
     * A "missing expense" card's "Only fix the balance": nothing is added as spending, the account's opening balance goes
     * down by the gap so the app matches what the bank said. Like a confirm, it only happens if the card is still waiting
     * ([PendingSmsDao.claim]), so a double tap or a tap plus a swipe lowers the balance once.
     */
    fun fixBalanceOnly(p: PendingSms) {
        val account = Accounts.normalize(p.account) ?: return dismissPending(p)
        viewModelScope.launch {
            val before = db.withTransaction {
                if (db.pendingSmsDao().claim(p.key) != 1) return@withTransaction null
                val b = Calc.balances(Calc.entries(db.expenseDao().allNow()), db.accountDao().allNow(), LocalDate.now())
                    .first { it.name == account }
                AccountSetting(account, b.openingBalance, b.openingDay.toString()).also {
                    db.accountDao().upsert(it.copy(openingBalance = b.openingBalance - p.amount))
                }
            } ?: return@launch
            refreshWidget()
            say(
                "$account balance lowered by ${moneyText(p.amount)} EGP",
                undo = {
                    viewModelScope.launch {
                        db.withTransaction {
                            db.accountDao().upsert(before)
                            db.pendingSmsDao().setStatus(p.key, PendingSms.PENDING)
                        }
                        refreshWidget()
                    }
                },
            )
        }
    }

    private fun moneyText(v: Double) = java.math.BigDecimal.valueOf(v).stripTrailingZeros().toPlainString()

    fun dismissPending(p: PendingSms) = dismissPendingBatch(listOf(p))

    /** Dismisses items in one transaction; the snackbar offers Undo, which puts them back in To review. */
    fun dismissPendingBatch(items: List<PendingSms>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            db.withTransaction { items.forEach { db.pendingSmsDao().setStatus(it.key, PendingSms.DISMISSED) } }
            items.forEach { runCatching { TrainingLog.outcome(getApplication(), it.key, PendingSms.DISMISSED, null, "", "") } }
            val keys = items.map { it.key }
            say(
                if (items.size == 1) "Dismissed" else "${items.size} items dismissed",
                undo = {
                    viewModelScope.launch {
                        db.withTransaction { keys.forEach { db.pendingSmsDao().setStatus(it, PendingSms.PENDING) } }
                        keys.forEach { runCatching { TrainingLog.outcome(getApplication(), it, "", null, "", "") } }
                    }
                },
            )
        }
    }

    /** Saves where to find BaseCamp, then checks it for a newer build of the app. */
    fun saveConnection(host: String, token: String) {
        prefs.host = host; prefs.token = token
        _host.value = prefs.host; _token.value = prefs.token
        checkForUpdate()
        BaseCampSync.soon(getApplication())
    }

    fun setAutoDiscover(on: Boolean) {
        prefs.autoDiscover = on
        _autoDiscover.value = on
    }

    // ---- the copy of the budget BaseCamp keeps -------------------------------------------------------------------

    private val _syncEnabled = MutableStateFlow(prefs.syncEnabled)
    val syncEnabled = _syncEnabled.asStateFlow()

    private fun syncLine() = BaseCampSync.statusLine(prefs.lastSyncOkMs, prefs.lastSyncTryMs, LocalDate.now())
    private val _syncStatus = MutableStateFlow(syncLine())
    /** "Last sent: today 14:32", "Not sent yet" or "Couldn't reach BaseCamp (last tried 14:32)". */
    val syncStatus = _syncStatus.asStateFlow()

    // the background job writes the times; follow them so Settings shows the latest
    private val stopListening = prefs.listen { key -> if (key == "lastSyncOkMs" || key == "lastSyncTryMs") _syncStatus.value = syncLine() }

    override fun onCleared() {
        stopListening()
        super.onCleared()
    }

    fun setSyncEnabled(on: Boolean) {
        prefs.syncEnabled = on
        _syncEnabled.value = on
        if (on) BaseCampSync.soon(getApplication())
    }

    fun setSmsEnabled(on: Boolean) {
        prefs.smsEnabled = on
        _smsEnabled.value = on
        if (on) {
            refreshSenders()
            viewModelScope.launch { runCatching { SmsInboxScanner.scan(getApplication()) } }
        }
    }

    fun setTrainingLog(on: Boolean) {
        prefs.trainingLog = on
        _trainingLog.value = on
    }

    /** Builds the export zip, then hands it to [onReady] to share. */
    fun exportTraining(onReady: (java.io.File) -> Unit) {
        viewModelScope.launch {
            runCatching { TrainingExport.build(getApplication()) }
                .onSuccess(onReady)
                .onFailure { say("Couldn't build the export") }
        }
    }

    fun clearTraining() {
        viewModelScope.launch {
            db.messageLogDao().clear()
            say("Training log cleared")
        }
    }

    /** Turning Telda on re-reads the Telda notifications still showing, once Notification access is allowed. */
    fun setTeldaEnabled(on: Boolean) {
        prefs.teldaEnabled = on
        _teldaEnabled.value = on
        if (on) TeldaNotifications.rebind(getApplication())
    }

    /** Switching income detection on looks back over the last week so recent IPN transfers show up straight away. */
    fun setSmsIncome(on: Boolean) {
        prefs.smsIncome = on
        _smsIncome.value = on
        if (on) {
            prefs.incomeBackfilled = false
            viewModelScope.launch { runCatching { SmsInboxScanner.scan(getApplication()) } }
            if (prefs.teldaEnabled) TeldaNotifications.rebind(getApplication())
        }
    }

    fun toggleSender(sender: String, on: Boolean) {
        val next = _senders.value.filterNot { SmsInboxScanner.sameSender(it, sender) }.toSet() + (if (on) setOf(sender) else emptySet())
        prefs.senders = next
        _senders.value = next
        if (on) {
            // look back over the last week for messages from a newly ticked sender
            prefs.lastScanMs = 0L
            // QNB and HSBC senders get their account straight away; the rest wait for a choice in Settings
            if (prefs.senderAccounts.keys.none { SmsInboxScanner.sameSender(it, sender) }) {
                Accounts.guessForSender(sender)?.let { setSenderAccount(sender, it) }
            }
            viewModelScope.launch { runCatching { SmsInboxScanner.scan(getApplication()) } }
        }
    }

    fun refreshSenders() {
        viewModelScope.launch {
            _foundSenders.value = withContext(Dispatchers.IO) { SmsInboxScanner.listSenders(getApplication()) }
        }
    }
}
