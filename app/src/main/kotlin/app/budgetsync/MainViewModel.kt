package app.budgetsync

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import app.budgetsync.data.AccountBalance
import app.budgetsync.data.AccountLook
import app.budgetsync.data.AccountPhotos
import app.budgetsync.data.AccountSetting
import app.budgetsync.data.CategoryOrder
import app.budgetsync.data.Accounts
import app.budgetsync.data.Alerts
import app.budgetsync.data.AppDatabase
import app.budgetsync.data.BaseCampSync
import app.budgetsync.data.Calc
import app.budgetsync.data.CheckIn
import app.budgetsync.data.CheckInProgress
import app.budgetsync.data.CategoryEmoji
import app.budgetsync.data.CustomCategory
import app.budgetsync.data.Entry
import app.budgetsync.data.Expense
import app.budgetsync.data.MonthBounds
import app.budgetsync.data.MonthSummary
import app.budgetsync.data.PlanOverride
import app.budgetsync.data.PendingSms
import app.budgetsync.data.ReviewActions
import app.budgetsync.data.ReviewConfirm
import app.budgetsync.data.Prefs
import app.budgetsync.data.SampleData
import app.budgetsync.data.SmsScanScheduler
import app.budgetsync.data.UpdateCheck
import app.budgetsync.data.UpdateInfo
import app.budgetsync.data.UpdateScheduler
import app.budgetsync.data.UpdateSource
import app.budgetsync.data.Updater
import app.budgetsync.data.TrainingExport
import app.budgetsync.data.TrainingLog
import app.budgetsync.data.ThemeChoice
import app.budgetsync.data.ThemeMode
import app.budgetsync.data.Themes
import app.budgetsync.notify.TeldaNotifications
import app.budgetsync.sms.SmsInboxScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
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
        if (redrawWidget) app.budgetsync.widget.BudgetWidget.refresh(getApplication())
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

    /** The stored accounts in their order, which is what [Calc.balances] and [Calc.totalAsOf] expect. Keeps [Accounts] in step. */
    val accountRows: StateFlow<List<AccountSetting>> = db.accountDao().all().onEach { Accounts.use(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Every dated entry, stored on the phone. */
    val entries: StateFlow<List<Entry>> = db.expenseDao().all().map { Calc.entries(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Every debt row, newest first: who owes you and whom you owe (see [app.budgetsync.data.Debts]). */
    val debts: StateFlow<List<app.budgetsync.data.Debt>> = db.debtDao().all()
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

    /** Today, refreshed the same way, so the days left and what is safe per day move on with the date. */
    private val today = MutableStateFlow(LocalDate.now())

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
    private val _dayTotals = MutableStateFlow(prefs.dayTotals)
    /** Whether each day in a list of entries shows its total. */
    val dayTotals = _dayTotals.asStateFlow()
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
        today.value = LocalDate.now()
        currentMonth.value = _bounds.value.monthOf(LocalDate.now())
        SmsScanScheduler.ensurePeriodic(getApplication())
        BaseCampSync.ensurePeriodic(getApplication())
        BaseCampSync.soon(getApplication())   // a fresh copy for BaseCamp; never waits for it
        UpdateScheduler.ensure(getApplication())
        Alerts.reschedule(getApplication())   // keeps the 9pm reminder alarm set, also right after an update
        viewModelScope.launch {
            runCatching { SmsInboxScanner.scan(getApplication()) }
            refreshWidget()
            runCatching { Alerts.evaluate(getApplication()) }
            autoCheckForUpdate()
        }
    }

    // ---- app updates (GitHub by default, or BaseCamp) --------------------------------------------------------------

    private val _update = MutableStateFlow<UpdateCheck?>(Updater.remembered(app))
    val update = _update.asStateFlow()
    private val _checkingUpdate = MutableStateFlow(false)
    val checkingUpdate = _checkingUpdate.asStateFlow()
    private val _installingUpdate = MutableStateFlow(false)
    /** The new version is being downloaded, checked and handed to Android's installer. */
    val installingUpdate = _installingUpdate.asStateFlow()
    private val _updateProgress = MutableStateFlow<Float?>(null)
    /** Download progress 0..1; null while unknown. */
    val updateProgress = _updateProgress.asStateFlow()
    private val _updateError = MutableStateFlow<String?>(null)
    val updateError = _updateError.asStateFlow()
    private val _updateAuto = MutableStateFlow(prefs.updateAuto)
    val updateAuto = _updateAuto.asStateFlow()
    private val _updateSource = MutableStateFlow(prefs.updateSource)
    val updateSource = _updateSource.asStateFlow()
    private val _updateCheckedMs = MutableStateFlow(prefs.updateCheckedMs)
    val updateCheckedMs = _updateCheckedMs.asStateFlow()
    private val _updateSkipped = MutableStateFlow(prefs.updateSkipped)
    private val _promptDismissed = MutableStateFlow(false)

    /** The new version to offer in the in-app prompt: found, not skipped, and not put off with Later this time. */
    val updatePrompt: StateFlow<UpdateInfo?> = combine(_update, _updateSkipped, _promptDismissed) { u, skipped, later ->
        (u as? UpdateCheck.Available)?.info?.takeIf { it.versionName != skipped && !later }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The new version to mention on Home: found and not skipped. Later keeps it there. */
    val updateNotice: StateFlow<UpdateInfo?> = combine(_update, _updateSkipped) { u, skipped ->
        (u as? UpdateCheck.Available)?.info?.takeIf { it.versionName != skipped }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Asks the chosen source (Settings, Updates) whether it has a newer build of this app. */
    fun checkForUpdate() {
        viewModelScope.launch { checkForUpdateNow(force = true) }
    }

    private suspend fun checkForUpdateNow(force: Boolean = false) {
        _checkingUpdate.value = true
        _updateError.value = null
        try {
            val result = Updater.check(getApplication(), force)
            _update.value = result
            _updateCheckedMs.value = prefs.updateCheckedMs
            if (result is UpdateCheck.Available) _promptDismissed.value = false
        } finally {
            _checkingUpdate.value = false
        }
    }

    /** The automatic check when the app opens: only when due, and a failure is not shown. */
    private suspend fun autoCheckForUpdate() {
        val result = Updater.autoCheck(getApplication()) ?: return
        if (result !is UpdateCheck.Failed) {
            _update.value = result
            _updateCheckedMs.value = prefs.updateCheckedMs
        }
    }

    fun setUpdateAuto(on: Boolean) {
        prefs.updateAuto = on
        _updateAuto.value = on
        UpdateScheduler.ensure(getApplication())
    }

    fun setUpdateSource(source: UpdateSource) {
        prefs.updateSource = source
        _updateSource.value = source
        _update.value = null
        prefs.updateFound = ""
        prefs.updateCheckedMs = 0
        _updateCheckedMs.value = 0
        checkForUpdate()
    }

    /** "Later": the prompt goes away until the app is opened again. */
    fun dismissUpdatePrompt() { _promptDismissed.value = true }

    /** "Skip this version": it is not offered or notified again (a newer one still is). */
    fun skipUpdate(version: String) {
        prefs.updateSkipped = version
        _updateSkipped.value = version
    }

    /** Downloads the new build, checks it is this app signed by the same key, and opens Android's installer; the install keeps all app data. */
    fun installUpdate() {
        val info = (_update.value as? UpdateCheck.Available)?.info ?: return
        if (_installingUpdate.value) return
        viewModelScope.launch {
            _installingUpdate.value = true
            _updateError.value = null
            _updateProgress.value = null
            Updater.downloadAndInstall(getApplication(), info) { _updateProgress.value = it }?.let { _updateError.value = it; say(it) }
            _installingUpdate.value = false
            _updateProgress.value = null
        }
    }

    /** Android must allow this app to install apps first; tell the user what to do on the screen that opens. */
    fun explainInstallPermission() = say("Allow installs from BudgetSync, then tap Update again")

    // ---- sample data (Settings, Sample data; "Try with sample data" on Home) --------------------------------------

    private val _sampleLoaded = MutableStateFlow(prefs.sampleLoaded)
    /** Invented sample data is in the app (and can be cleared). */
    val sampleLoaded = _sampleLoaded.asStateFlow()

    fun loadSampleData() {
        viewModelScope.launch {
            if (SampleData.load(getApplication())) {
                _sampleLoaded.value = true
                refreshWidget()
                say("Sample data loaded. Clear it in Settings, Data and privacy.")
            } else say("Sample data can only be loaded into an empty app")
        }
    }

    fun clearSampleData() {
        viewModelScope.launch {
            SampleData.clear(getApplication())
            _sampleLoaded.value = false
            refreshWidget()
            say("Sample data cleared")
        }
    }

    /** A snackbar message, optionally with an Undo action. */
    data class UiMessage(val text: String, val undo: (() -> Unit)? = null)

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    private fun say(text: String, undo: (() -> Unit)? = null) {
        _messages.tryEmit(UiMessage(text, undo))
    }

    private fun refreshWidget() = app.budgetsync.widget.BudgetWidget.refresh(getApplication())

    // ---- the entries you repeat, and what you can spend ---------------------------------------------------------

    val expenseTemplates: StateFlow<List<Calc.Template>> = entries.map { Calc.templates(it, LocalDate.now(), income = false) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val incomeTemplates: StateFlow<List<Calc.Template>> = entries.map { Calc.templates(it, LocalDate.now(), income = true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val forecast: StateFlow<Calc.Forecast> = combine(entries, customCategories, today, bookkeeping, accountRows) { e, c, day, b, a ->
        Calc.forecast(e, c, day, b.first, b.second, a)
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
            ?: return "${monthName(month)} can only start between ${_bounds.value.allowedStarts(month).let { "${dayText(it.start)} and ${dayText(it.endInclusive)}" }}."
        saveBounds(next)
        say(if (date == month.atDay(1)) "${monthName(month)} starts on the 1st again" else "${monthName(month)} now starts on ${dayText(date)}")
        return null
    }

    /** Ends [month] on [date] (e.g. October on the 27th): the next month starts the day after. Returns an error, or null. */
    fun endMonthOn(month: YearMonth, date: LocalDate): String? {
        val following = month.plusMonths(1)
        val next = _bounds.value.withStart(following, date.plusDays(1))
            ?: return "${monthName(month)} can only end between ${_bounds.value.allowedStarts(following).let { "${dayText(it.start.minusDays(1))} and ${dayText(it.endInclusive.minusDays(1))}" }}."
        saveBounds(next)
        say(if (date == month.atEndOfMonth()) "${monthName(month)} ends on its last day again" else "${monthName(month)} now ends on ${dayText(date)}")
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
            runCatching { Alerts.evaluate(getApplication()) }
        }
    }

    // ---- changing entries that are already saved ---------------------------------------------------------------

    /** Returns an error to show, or null when the change was made. */
    suspend fun saveEdit(
        entry: Entry, date: LocalDate, category: String, description: String, amount: Double, account: String?, toAccount: String?,
    ): String? {
        val transfer = category == TRANSFER
        // Money lent to or paid back by someone keeps its one account and its person (Debts); other transfers need two accounts.
        if (entry.isWithPerson) {
            if ((entry.account == null) != (account == null) || (entry.toAccount == null) != (toAccount == null)) return "Change this in Debts."
        } else if (transfer && (account == null || toAccount == null || account == toAccount)) return "Pick two different accounts."
        val to = if (transfer) toAccount else null
        val changed = db.withTransaction {
            val n = db.expenseDao().edit(entry.key, date.toString(), category, description, amount, account, to)
            if (n > 0) db.debtDao().followEntry(entry.key, amount, date.toString())
            n
        }
        if (changed == 0) return "This entry no longer exists."
        say("Saved")
        refreshWidget()
        viewModelScope.launch { runCatching { Alerts.evaluate(getApplication()) } }
        return null
    }

    suspend fun deleteEntry(entry: Entry): String? {
        // a debt that goes with the entry (money lent, a share of a bill) goes with it
        val deleted = db.withTransaction { db.expenseDao().delete(entry.key).also { if (it > 0) db.debtDao().deleteForEntry(entry.key) } }
        if (deleted == 0) return "This entry no longer exists."
        say("Deleted")
        refreshWidget()
        viewModelScope.launch { runCatching { Alerts.evaluate(getApplication()) } }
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

    // ---- debts and splitting a bill ---------------------------------------------------------------------------------

    /**
     * Money you lent [person] ([lent] true) or borrowed from them. [account] is where it left or arrived; with one, a
     * transfer to or from that person moves its balance. Null when it did not go through one of your accounts.
     */
    fun addLoan(person: String, amount: Double, date: LocalDate, lent: Boolean, account: String?, note: String) {
        val name = person.trim()
        viewModelScope.launch {
            val entry = account?.let {
                Expense(
                    date = date.toString(), category = TRANSFER, amount = amount, place = name,
                    description = note.trim().ifBlank { if (lent) "Lent to $name" else "Borrowed from $name" },
                    account = if (lent) it else null, toAccount = if (lent) null else it,
                )
            }
            val debt = app.budgetsync.data.Debt(
                person = name, amount = if (lent) amount else -amount, date = date.toString(), note = note.trim(),
                kind = if (lent) app.budgetsync.data.Debts.LENT else app.budgetsync.data.Debts.BORROWED, entryId = entry?.id,
            )
            db.withTransaction { entry?.let { db.expenseDao().insert(it) }; db.debtDao().insert(debt) }
            say(if (lent) "$name owes you ${figure(amount)} EGP more" else "You owe $name ${figure(amount)} EGP more")
            refreshWidget()
        }
    }

    /**
     * [person] paid you back ([toMe] true) or you paid them back. [account] is where the money arrived or left, or null
     * when it did not go through one of your accounts (or the debt was let go).
     */
    fun settleDebt(person: String, amount: Double, date: LocalDate, toMe: Boolean, account: String?) {
        val name = person.trim()
        viewModelScope.launch {
            val entry = account?.let {
                Expense(
                    date = date.toString(), category = TRANSFER, amount = amount, place = name,
                    description = if (toMe) "$name paid back" else "Paid back $name",
                    account = if (toMe) null else it, toAccount = if (toMe) it else null,
                )
            }
            val debt = app.budgetsync.data.Debt(
                person = name, amount = if (toMe) -amount else amount, date = date.toString(), note = "",
                kind = if (toMe) app.budgetsync.data.Debts.PAID_BACK_TO_ME else app.budgetsync.data.Debts.I_PAID_BACK,
                entryId = entry?.id,
            )
            db.withTransaction { entry?.let { db.expenseDao().insert(it) }; db.debtDao().insert(debt) }
            say(if (toMe) "$name paid back ${figure(amount)} EGP" else "You paid $name back ${figure(amount)} EGP")
            refreshWidget()
        }
    }

    /** Removes one debt row and the entry that went with it. */
    fun deleteDebt(debt: app.budgetsync.data.Debt) {
        viewModelScope.launch {
            db.withTransaction {
                db.debtDao().delete(debt.id)
                debt.entryId?.let { db.expenseDao().delete(it) }
            }
            say("Deleted")
            refreshWidget()
        }
    }

    /** Gives a person a new name everywhere: their debts and the transfers with them. */
    fun renamePerson(from: String, to: String): String? {
        app.budgetsync.data.Debts.nameError(to)?.let { return it }
        viewModelScope.launch {
            db.withTransaction {
                val ids = db.debtDao().allNow().filter { it.person.equals(from, ignoreCase = true) }.mapNotNull { it.entryId }.toSet()
                db.debtDao().renamePerson(from, to.trim())
                ids.forEach { id -> db.expenseDao().get(id)?.let { e ->
                    if (e.place.equals(from, true)) db.expenseDao().insert(
                        e.copy(place = to.trim(), description = app.budgetsync.data.Debts.renamedDescription(e.description, e.place, to.trim())),
                    )
                } }
            }
        }
        return null
    }

    /**
     * A bill split with friends. [shares] is each friend's share by name; [myShare] is yours.
     * - You paid ([paidBy] null) from [account]: your share is an expense in [category], and each friend's share is money
     *   that left [account] for them (a transfer), which they now owe you.
     * - [paidBy] (a friend) paid: your share is an expense in [category] from none of your accounts, and you owe them it.
     *   The other friends' shares are between them.
     */
    fun addSplit(
        total: Double, myShare: Double, shares: List<Pair<String, Double>>, paidBy: String?, category: String,
        description: String, date: LocalDate, account: String?,
    ) {
        val what = description.trim().ifBlank { category }
        viewModelScope.launch {
            val entryIds = mutableListOf<String>()
            val debtIds = mutableListOf<String>()
            suspend fun add(e: Expense) { db.expenseDao().insert(e); entryIds += e.id }
            suspend fun add(d: app.budgetsync.data.Debt) { db.debtDao().insert(d); debtIds += d.id }
            db.withTransaction {
                if (paidBy == null) {
                    if (myShare > 0) {
                        add(Expense(date = date.toString(), category = category, description = description.trim(), amount = myShare, account = account))
                    }
                    shares.filter { it.second > 0 }.forEach { (person, share) ->
                        val name = person.trim()
                        val entry = account?.let {
                            Expense(
                                date = date.toString(), category = TRANSFER, amount = share, place = name,
                                description = "$name's share · $what", account = it, toAccount = null,
                            )
                        }
                        entry?.let { add(it) }
                        add(
                            app.budgetsync.data.Debt(
                                person = name, amount = share, date = date.toString(), note = what,
                                kind = app.budgetsync.data.Debts.THEIR_SHARE, entryId = entry?.id,
                            ),
                        )
                    }
                } else if (myShare > 0) {
                    val name = paidBy.trim()
                    val mine = Expense(
                        date = date.toString(), category = category, description = description.trim(), amount = myShare,
                        account = null, place = name,
                    )
                    add(mine)
                    add(
                        app.budgetsync.data.Debt(
                            person = name, amount = -myShare, date = date.toString(), note = what,
                            kind = app.budgetsync.data.Debts.MY_SHARE, entryId = mine.id,
                        ),
                    )
                }
            }
            if (paidBy == null && account != null) rememberAccount(false, account)
            say(
                if (paidBy == null) "Split saved · your share ${figure(myShare)} EGP of ${figure(total)}"
                else "Split saved · you owe ${paidBy.trim()} ${figure(myShare)} EGP",
                undo = {
                    viewModelScope.launch {
                        db.withTransaction {
                            entryIds.forEach { db.expenseDao().delete(it) }
                            debtIds.forEach { db.debtDao().delete(it) }
                        }
                        say("Removed")
                        refreshWidget()
                    }
                },
            )
            refreshWidget()
            runCatching { Alerts.evaluate(getApplication()) }
        }
    }

    /** An amount and a date in a message, written as on the screens. */
    private fun figure(v: Double) = app.budgetsync.ui.moneyPrecise(v)
    private fun dayText(d: LocalDate) = d.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.ENGLISH))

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
            // "Saved 120 EGP · Groceries", with Undo
            val what = if (transfer) "${account ?: "?"} → ${toAccount ?: "?"}"
            else app.budgetsync.data.MerchantName.clean(description).ifBlank { category }
            say("Saved ${figure(amount)} EGP · $what") {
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

    /** The accounts in their order: name, opening balance and day, main-account mark and default category. */
    val accountSettings: StateFlow<List<AccountSetting>> = accountRows.map { Accounts.settings(it, LocalDate.now()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Accounts.current)

    /** Every account's balance, as on Home. */
    val balances: StateFlow<List<AccountBalance>> = combine(entries, accountRows) { e, a -> Calc.balances(e, a, LocalDate.now()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Calc.balances(emptyList(), emptyList(), LocalDate.now()))

    /** Left to spend: the sum of the [balances] ([Calc.totalBalance]). */
    val leftToSpend: StateFlow<Double> = combine(entries, accountRows) { e, a -> Calc.totalBalance(e, a, LocalDate.now()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    /** Goes up whenever an account's look is changed, so [accountLooks] reads them again. */
    private val looksVersion = MutableStateFlow(0)

    /** The icon and colour chosen for each account, by name. Every screen reads this, so a change shows everywhere. */
    val accountLooks: StateFlow<Map<String, AccountLook>> = combine(accountRows, looksVersion) { rows, _ ->
        Accounts.settings(rows, LocalDate.now()).associate { it.name to prefs.accountLook(it.name) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Accounts.ALL.associateWith { prefs.accountLook(it) })

    fun setAccountLook(account: String, look: AccountLook) {
        prefs.setAccountLook(account, look)
        BaseCampSync.changed(getApplication())
        if (look.kind != app.budgetsync.data.AccountLooks.KIND_PHOTO) {
            AccountPhotos.delete(getApplication(), account)   // a photo is only kept while it is the look
        }
        looksVersion.value++
    }

    /** The account offered first for new income or spending: the one used last time. */
    fun lastAccount(income: Boolean): String = prefs.lastAccount(income)

    private fun rememberAccount(income: Boolean, account: String) {
        if (income) prefs.lastIncomeAccount = account else prefs.lastExpenseAccount = account
    }

    fun setOpening(account: String, balance: Double, day: LocalDate) {
        viewModelScope.launch {
            db.accountDao().setOpening(account, balance, day.toString())
            say("$account opening balance saved")
        }
    }

    /** Adds an account at the end of the list, at 0 from today. Returns an error to show, or null when it was added. */
    fun addAccount(rawName: String): String? {
        val name = rawName.trim()
        Accounts.nameError(name, accountSettings.value.map { it.name })?.let { return it }
        viewModelScope.launch {
            val rows = db.accountDao().allNow()
            if (rows.any { it.name.equals(name, ignoreCase = true) }) return@launch
            val position = (rows.maxOfOrNull { it.position } ?: -1) + 1
            db.accountDao().upsert(AccountSetting(name, 0.0, LocalDate.now().toString(), position = position, hub = rows.isEmpty()))
            say("Account \"$name\" added")
        }
        return null
    }

    /**
     * Renames an account everywhere: its entries, waiting items, sender and card links, look and photo. Returns an error to
     * show, or null when it was renamed.
     */
    fun renameAccount(oldName: String, rawName: String): String? {
        val name = rawName.trim()
        if (name == oldName) return null
        Accounts.nameError(name, accountSettings.value.map { it.name }, except = oldName)?.let { return it }
        viewModelScope.launch {
            val done = db.withTransaction {
                val row = db.accountDao().find(oldName) ?: return@withTransaction false
                db.accountDao().delete(oldName)
                db.accountDao().upsert(row.copy(name = name))
                db.expenseDao().renameAccountFrom(oldName, name)
                db.expenseDao().renameAccountTo(oldName, name)
                db.pendingSmsDao().renameAccountFrom(oldName, name)
                db.pendingSmsDao().renameAccountTo(oldName, name)
                true
            }
            if (!done) return@launch
            AccountPhotos.rename(getApplication(), oldName, name)
            prefs.renameAccount(oldName, name)
            _senderAccounts.value = prefs.senderAccounts
            _cardAccounts.value = prefs.cardAccounts
            looksVersion.value++
            say("Renamed to $name")
            refreshWidget()
        }
        return null
    }

    /**
     * Removes an account that no entry uses (rename it instead to keep its history). Items waiting on it ask for an
     * account again; if it was the main account, the first one left becomes the main account. Returns an error, or null.
     */
    suspend fun deleteAccount(name: String): String? {
        // checked and removed in one transaction, so an entry saved meanwhile is never left without its account
        val problem = db.withTransaction {
            val rows = db.accountDao().allNow()
            if (rows.size <= 1) return@withTransaction "Keep at least one account."
            val used = db.expenseDao().countForAccount(name)
            if (used > 0) return@withTransaction "$used entr${if (used == 1) "y uses" else "ies use"} $name. Rename it instead, or move those entries first."
            db.accountDao().delete(name)
            db.pendingSmsDao().renameAccountFrom(name, null)
            db.pendingSmsDao().renameAccountTo(name, null)
            if (Accounts.hubOf(rows).equals(name, ignoreCase = true)) db.accountDao().allNow().firstOrNull()?.let { db.accountDao().setHub(it.name) }
            null
        }
        if (problem != null) return problem
        AccountPhotos.delete(getApplication(), name)
        prefs.renameAccount(name, null)
        _senderAccounts.value = prefs.senderAccounts
        _cardAccounts.value = prefs.cardAccounts
        looksVersion.value++
        say("$name removed")
        refreshWidget()
        return null
    }

    /** Makes [name] the main account: income is offered there first and transfers from it are recognised. */
    fun setHubAccount(name: String) {
        viewModelScope.launch {
            db.accountDao().setHub(name)
            say("$name is now the main account")
        }
    }

    /** The category spending paid from [name] starts on, in To review and in Add expense; null for none. */
    fun setAccountCategory(name: String, category: String?) {
        viewModelScope.launch { db.accountDao().setDefaultCategory(name, category?.trim().orEmpty()) }
    }

    /** Moves [name] [delta] places up (negative) or down in the account list. */
    fun moveAccount(name: String, delta: Int) {
        viewModelScope.launch {
            val list = db.accountDao().allNow().map { it.name }
            val from = list.indexOfFirst { it.equals(name, ignoreCase = true) }
            if (from < 0) return@launch
            val moved = CategoryOrder.move(list, from, from + delta)
            db.withTransaction { moved.forEachIndexed { i, n -> db.accountDao().setPosition(n, i) } }
        }
    }

    /** Puts the accounts in the order of [names]; any account left out keeps its order after them. */
    fun setAccountOrder(names: List<String>) {
        viewModelScope.launch {
            val list = db.accountDao().allNow().map { it.name }
            val ordered = names.mapNotNull { n -> list.firstOrNull { it.equals(n, ignoreCase = true) } }.distinct()
            val all = ordered + list.filter { it !in ordered }
            db.withTransaction { all.forEachIndexed { i, n -> db.accountDao().setPosition(n, i) } }
        }
    }

    private val _cardAccounts = MutableStateFlow(prefs.cardAccounts)
    /** Card and account numbers (last digits) linked to an account. */
    val cardAccounts = _cardAccounts.asStateFlow()

    /** The account [cardRef] is linked to, or null. */
    fun cardAccount(cardRef: String): String? = prefs.accountForCard(cardRef)

    fun setCardAccount(cardRef: String, account: String?) {
        prefs.setCardAccount(cardRef, account)
        _cardAccounts.value = prefs.cardAccounts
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
                    db.accountDao().renameDefaultCategory(oldName, name)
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
                id = SampleData.entryId(c.p.key), date = date.toString(), category = saveAs, description = c.description, amount = c.amount,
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
        // A card or account number seen for the first time is linked to the account it was confirmed on, so its next
        // messages go there straight away. A number already linked keeps its link (change it in Settings).
        val newLinks = saved.mapNotNull { (c, e) ->
            val ref = c.p.cardRef.trim()
            // a transfer card may carry either side's number, so only plain spending and income teach a link
            val account = if (e.category == TRANSFER) null else c.account
            if (ref.isEmpty() || account == null || SampleData.isSample(c.p.key) || prefs.accountForCard(ref) != null) null else ref to account
        }.distinctBy { it.first }
        if (newLinks.isNotEmpty()) {
            newLinks.forEach { (ref, account) -> prefs.setCardAccount(ref, account) }
            _cardAccounts.value = prefs.cardAccounts
        }
        viewModelScope.launch {
            // Only items still waiting are saved, each once: a card confirmed twice (double tap, swipe and tap, the same
            // card twice in one list) must never become two entries.
            val done = ReviewActions.confirm(db, saved)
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
                undo = { undoReviewConfirm(ids, keys, newLinks) },
            )
            refreshWidget()
            runCatching { Alerts.evaluate(getApplication()) }
        }
    }

    /** Takes back a confirm: forgets the card [links] it taught, removes the entries it created and re-opens the items as PENDING. */
    private fun undoReviewConfirm(entryIds: List<String>, pendingKeys: List<String>, links: List<Pair<String, String>>) {
        links.forEach { (ref, account) -> if (prefs.accountForCard(ref).equals(account, ignoreCase = true)) setCardAccount(ref, null) }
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
        if (p.matchedExpenseId == null) return dismissPending(p)
        viewModelScope.launch {
            val (expense, debts) = ReviewActions.takeBack(db, p) ?: return@launch
            runCatching { TrainingLog.outcome(getApplication(), p.key, app.budgetsync.sms.MessageIntake.REVERSED, p.amount, "", "") }
            say("Expense deleted", undo = { reopenCard(p, expense, debts) })
            refreshWidget()
            runCatching { Alerts.snapshot(getApplication()) }
        }
    }

    /** Undo for a card's action that changed a saved entry: puts [entry] and its [debts] back as they were and the card in To review. */
    private fun reopenCard(p: PendingSms, entry: Expense?, debts: List<app.budgetsync.data.Debt> = emptyList()) {
        viewModelScope.launch {
            db.withTransaction {
                entry?.let { db.expenseDao().insert(it) }
                debts.forEach { db.debtDao().insert(it) }
                db.pendingSmsDao().setStatus(p.key, PendingSms.PENDING)
            }
            runCatching { TrainingLog.outcome(getApplication(), p.key, "", null, "", "") }
            refreshWidget()
            runCatching { Alerts.snapshot(getApplication()) }
        }
    }

    /**
     * "This is a transfer from the main account to another": the half already saved (an expense from the main account or
     * income on the other account)
     * becomes the transfer, and this message is done.
     */
    fun acceptTransferPair(p: PendingSms) {
        val to = p.toAccount ?: return
        viewModelScope.launch {
            when (val r = ReviewActions.pair(db, p)) {
                ReviewActions.Pairing.AlreadyHandled -> {}
                ReviewActions.Pairing.NoMatch -> say("The entry it matched has changed. Save this one on its own instead.")
                is ReviewActions.Pairing.Done -> {
                    runCatching { TrainingLog.outcome(getApplication(), p.key, PendingSms.CONFIRMED, p.amount, "", TRANSFER) }
                    say("Saved as a transfer from ${r.from} to $to", undo = { reopenCard(p, r.before) })
                    refreshWidget()
                }
            }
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
                val b = Calc.balances(Calc.entries(db.expenseDao().allNow()), db.accountDao().allNow(), LocalDate.now())
                    .firstOrNull { it.name == account } ?: return@withTransaction null
                val row = db.accountDao().find(account) ?: return@withTransaction null
                if (db.pendingSmsDao().claim(p.key) != 1) return@withTransaction null
                db.accountDao().setOpening(account, b.openingBalance - p.amount, b.openingDay.toString())
                row.copy(openingBalance = b.openingBalance, openingDay = b.openingDay.toString())
            } ?: return@launch
            refreshWidget()
            say(
                "$account balance lowered by ${figure(p.amount)} EGP",
                undo = {
                    viewModelScope.launch {
                        db.withTransaction {
                            db.accountDao().setOpening(account, before.openingBalance, before.openingDay)
                            db.pendingSmsDao().setStatus(p.key, PendingSms.PENDING)
                        }
                        refreshWidget()
                    }
                },
            )
        }
    }

    // ---- the weekly check-in (Statistics) -------------------------------------------------------------------------

    private val _lastCheckIn = MutableStateFlow(runCatching { LocalDate.parse(prefs.lastCheckIn) }.getOrNull())
    /** The day the last check-in was finished, or null for never. */
    val lastCheckIn: StateFlow<LocalDate?> = _lastCheckIn.asStateFlow()

    private val _checkIn = MutableStateFlow(CheckInProgress())
    /** What is ticked so far. Kept here so it survives going to To review or Add expense and back. */
    val checkIn: StateFlow<CheckInProgress> = _checkIn.asStateFlow()

    /** Every bank message item of the last weeks, whatever became of it: the week itself and what may explain it. */
    val recentMessages: StateFlow<List<PendingSms>> =
        db.pendingSmsDao().sinceFlow(System.currentTimeMillis() - 30L * 24 * 3600 * 1000)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Starts with nothing ticked, and reads the week's inbox again in case a message was missed. */
    fun startCheckIn() {
        _checkIn.value = CheckInProgress()
        viewModelScope.launch { runCatching { SmsInboxScanner.scan(getApplication(), wholeWeek = true) } }
    }

    fun setMessagesChecked(ok: Boolean) { _checkIn.value = _checkIn.value.copy(messagesOk = ok) }

    fun setCashChecked(ok: Boolean) { _checkIn.value = _checkIn.value.copy(cashOk = ok) }

    /** [account] really holds [actual]; it counts as checked once the app's balance is the same. Null takes that back. */
    fun setBalanceChecked(account: String, actual: Double?) {
        val rest = _checkIn.value.balances - account
        _checkIn.value = _checkIn.value.copy(balances = if (actual == null) rest else rest + (account to CheckIn.cents(actual)))
    }

    /** Makes [account]'s balance [actual] by moving its opening balance; nothing is added as spending or income. */
    fun correctBalance(account: String, actual: Double) {
        viewModelScope.launch {
            val before = db.withTransaction {
                val rows = db.accountDao().allNow()
                val b = Calc.balances(Calc.entries(db.expenseDao().allNow()), rows, LocalDate.now()).firstOrNull { it.name == account }
                    ?: return@withTransaction null
                val opening = CheckIn.cents(b.openingBalance) + CheckIn.cents(actual) - CheckIn.cents(b.balance)
                db.accountDao().setOpening(account, opening / 100.0, b.openingDay.toString())
                b
            } ?: return@launch
            setBalanceChecked(account, actual)
            refreshWidget()
            say("$account is now ${app.budgetsync.ui.moneyPrecise(actual)} EGP") {
                viewModelScope.launch {
                    db.accountDao().setOpening(account, before.openingBalance, before.openingDay.toString())
                    setBalanceChecked(account, null)
                    refreshWidget()
                }
            }
        }
    }

    /** Puts a dismissed message back in To review. */
    fun putBack(p: PendingSms) {
        viewModelScope.launch {
            if (db.pendingSmsDao().putBack(p.key) == 0) return@launch
            runCatching { TrainingLog.outcome(getApplication(), p.key, "", null, "", "") }
            say("Back in To review")
        }
    }

    fun finishCheckIn() {
        val today = LocalDate.now()
        prefs.lastCheckIn = today.toString()
        _lastCheckIn.value = today
        _checkIn.value = CheckInProgress()
    }

    fun dismissPending(p: PendingSms) = dismissPendingBatch(listOf(p))

    /** Dismisses items in one transaction; the snackbar offers Undo, which puts them back in To review. */
    fun dismissPendingBatch(items: List<PendingSms>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val keys = ReviewActions.dismiss(db, items.map { it.key })
            if (keys.isEmpty()) return@launch
            keys.forEach { runCatching { TrainingLog.outcome(getApplication(), it, PendingSms.DISMISSED, null, "", "") } }
            say(
                if (keys.size == 1) "Dismissed" else "${keys.size} items dismissed",
                undo = {
                    viewModelScope.launch {
                        db.withTransaction { keys.forEach { db.pendingSmsDao().setStatus(it, PendingSms.PENDING) } }
                        keys.forEach { runCatching { TrainingLog.outcome(getApplication(), it, "", null, "", "") } }
                    }
                },
            )
        }
    }

    /** Saves where to find BaseCamp, then checks it for a newer build of the app if BaseCamp is the update source. */
    fun saveConnection(host: String, token: String) {
        prefs.host = host; prefs.token = token
        _host.value = prefs.host; _token.value = prefs.token
        viewModelScope.launch {
            _testingConnection.value = true
            _connectionTest.value = Updater.checkBaseCamp(getApplication(), force = true)
            _testingConnection.value = false
            if (prefs.updateSource == UpdateSource.BASECAMP) checkForUpdateNow()
        }
        BaseCampSync.soon(getApplication())
    }

    private val _connectionTest = MutableStateFlow<UpdateCheck?>(null)
    /** The result of the last "Save and test connection" in Settings. */
    val connectionTest = _connectionTest.asStateFlow()
    private val _testingConnection = MutableStateFlow(false)
    val testingConnection = _testingConnection.asStateFlow()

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

    fun setDayTotals(on: Boolean) {
        prefs.dayTotals = on
        _dayTotals.value = on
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
            say("Message log cleared")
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
            // a sender named after one of the accounts gets it straight away; the rest wait for a choice in Settings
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
