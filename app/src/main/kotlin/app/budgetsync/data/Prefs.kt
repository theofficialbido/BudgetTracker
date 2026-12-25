package app.budgetsync.data

import android.content.Context

/**
 * Small settings store: BaseCamp address and code (for app updates and the budget copy), SMS options and each sender's
 * account, the accounts last used, reminders and month dates. Opening balances are in the database ([AccountSetting]).
 */
class Prefs(context: Context, private val secrets: SecretBox = KeystoreBox) {
    private val sp = context.applicationContext.getSharedPreferences("budgetsync", Context.MODE_PRIVATE)

    // ---- appearance (Settings, Appearance) ---------------------------------------------------------------------

    /** "SYSTEM", "LIGHT" or "DARK". */
    var themeMode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(sp.getString("themeMode", null) ?: "") }.getOrDefault(ThemeMode.SYSTEM)
        set(v) = sp.edit().putString("themeMode", v.name).apply()

    /** A preset id from [Themes.PRESETS] ("emerald" unless changed) or "custom". */
    var themePreset: String
        get() = sp.getString("themePreset", Themes.DEFAULT) ?: Themes.DEFAULT
        set(v) = sp.edit().putString("themePreset", v).apply()

    /** The Custom theme's accent and banner stops as 0xAARRGGBB; a stop of 0 means "from the accent". */
    var themeAccent: Int
        get() = sp.getInt("themeAccent", Themes.DEFAULT_CUSTOM_ACCENT)
        set(v) = sp.edit().putInt("themeAccent", v).apply()

    var themeBannerStart: Int
        get() = sp.getInt("themeBannerStart", 0)
        set(v) = sp.edit().putInt("themeBannerStart", v).apply()

    var themeBannerEnd: Int
        get() = sp.getInt("themeBannerEnd", 0)
        set(v) = sp.edit().putInt("themeBannerEnd", v).apply()

    /** Take the colours from the wallpaper (Android 12 and later). */
    var dynamicColor: Boolean
        get() = sp.getBoolean("dynamicColor", false)
        set(v) = sp.edit().putBoolean("dynamicColor", v).apply()

    var themeChoice: ThemeChoice
        get() = ThemeChoice(themeMode, themePreset, themeAccent, themeBannerStart, themeBannerEnd, dynamicColor)
        set(v) {
            sp.edit()
                .putString("themeMode", v.mode.name).putString("themePreset", v.preset)
                .putInt("themeAccent", v.accent).putInt("themeBannerStart", v.bannerStart).putInt("themeBannerEnd", v.bannerEnd)
                .putBoolean("dynamicColor", v.dynamicColor)
                .apply()
        }

    var host: String
        get() = sp.getString("host", DEFAULT_HOST) ?: DEFAULT_HOST
        set(v) = sp.edit().putString("host", v.trim()).apply()

    /** Look for BaseCamp on the current network instead of relying on one saved address. */
    var autoDiscover: Boolean
        get() = sp.getBoolean("autoDiscover", true)
        set(v) = sp.edit().putBoolean("autoDiscover", v).apply()

    /** The address that last worked, tried first next time. */
    var lastHost: String
        get() = sp.getString("lastHost", "") ?: ""
        set(v) = sp.edit().putString("lastHost", v).apply()

    /**
     * The BaseCamp pairing code, sealed with a key that never leaves the Android Keystore. One saved by an earlier version is
     * sealed the first time it is read. Only on a phone whose Keystore does not work does it stay readable in the app's private storage.
     */
    var token: String
        get() {
            sp.getString(TOKEN_SEALED, null)?.let { return secrets.open(it) ?: "" }
            val plain = sp.getString("token", "") ?: ""
            if (plain.isNotEmpty()) token = plain
            return plain
        }
        set(v) {
            val code = v.trim()
            val sealed = if (code.isEmpty()) null else secrets.seal(code)
            sp.edit().apply {
                if (sealed != null) { putString(TOKEN_SEALED, sealed); remove("token") }
                else { putString("token", code); remove(TOKEN_SEALED) }
            }.apply()
        }

    var smsEnabled: Boolean
        get() = sp.getBoolean("smsEnabled", false)
        set(v) = sp.edit().putBoolean("smsEnabled", v).apply()

    /** Read Telda's notifications (needs Notification access, given in Android's settings). */
    var teldaEnabled: Boolean
        get() = sp.getBoolean("teldaEnabled", false)
        set(v) = sp.edit().putBoolean("teldaEnabled", v).apply()

    /** Show each day's total (income minus spending) next to the day in the lists of entries. */
    var dayTotals: Boolean
        get() = sp.getBoolean("dayTotals", true)
        set(v) = sp.edit().putBoolean("dayTotals", v).apply()

    /** Keep the text of messages read, and what became of them, until exported or cleared (Settings, Message log). Off unless switched on. */
    var trainingLog: Boolean
        get() = sp.getBoolean("trainingLog", false)
        set(v) = sp.edit().putBoolean("trainingLog", v).apply()

    /** Also offer incoming money (IPN transfers, salary, deposits) from the chosen senders as income. */
    var smsIncome: Boolean
        get() = sp.getBoolean("smsIncome", true)
        set(v) = sp.edit().putBoolean("smsIncome", v).apply()

    /**
     * The parser version the inbox was last looked back over with. When the parser learns a new kind of message
     * ([app.budgetsync.sms.SmsInboxScanner.PARSER_VERSION] goes up), the last week is read again once.
     */
    var parserBackfillVersion: Int
        get() = sp.getInt("parserBackfillVersion", 1)
        set(v) = sp.edit().putInt("parserBackfillVersion", v).apply()

    /** The inbox has been looked back over for incoming money since income detection was switched on. */
    var incomeBackfilled: Boolean
        get() = sp.getBoolean("incomeBackfilled", false)
        set(v) = sp.edit().putBoolean("incomeBackfilled", v).apply()

    var senders: Set<String>
        get() = sp.getStringSet("senders", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("senders", v).apply()

    /** Notify when a category reaches WATCH or OVER. */
    var alertsCategory: Boolean
        get() = sp.getBoolean("alertsCategory", false)
        set(v) = sp.edit().putBoolean("alertsCategory", v).apply()

    /** The 9pm reminder to log the day's expenses. On unless switched off; it stays silent until notifications are allowed. */
    var alertsReminder: Boolean
        get() = sp.getBoolean("alertsReminder", true)
        set(v) = sp.edit().putBoolean("alertsReminder", v).apply()

    /** The hour of the evening reminder, 9pm unless changed in Settings. */
    var reminderHour: Int
        get() = sp.getInt("reminderHour", 21)
        set(v) = sp.edit().putInt("reminderHour", v).apply()

    /** The one-time "allow notifications?" question has been shown. */
    var askedNotifications: Boolean
        get() = sp.getBoolean("askedNotifications", false)
        set(v) = sp.edit().putBoolean("askedNotifications", v).apply()

    /** Last status notified per month and category, so each step up (OK, WATCH, OVER) is announced once. Stored as lines "key=STATUS". */
    var alertState: Map<String, String>
        get() = (sp.getString("alertState", "") ?: "").lines().mapNotNull { l -> l.lastIndexOf('=').takeIf { it > 0 }?.let { i -> l.substring(0, i) to l.substring(i + 1) } }.toMap()
        set(v) = sp.edit().putString("alertState", v.entries.joinToString("\n") { "${it.key}=${it.value}" }).apply()

    /** Months that start on a day other than the 1st, as "2026-10=2026-09-25;..." (see [MonthBounds]). */
    var monthStarts: String
        get() = sp.getString("monthStarts", "") ?: ""
        set(v) = sp.edit().putString("monthStarts", v).apply()

    val monthBounds: MonthBounds get() = MonthBounds.decode(monthStarts)

    var lastReminderDate: String
        get() = sp.getString("lastReminderDate", "") ?: ""
        set(v) = sp.edit().putString("lastReminderDate", v).apply()

    /** The day the last weekly check-in was finished (yyyy-MM-dd), empty for never. */
    var lastCheckIn: String
        get() = sp.getString("lastCheckIn", "") ?: ""
        set(v) = sp.edit().putString("lastCheckIn", v).apply()

    var lastScanMs: Long
        get() = sp.getLong("lastScanMs", 0L)
        set(v) = sp.edit().putLong("lastScanMs", v).apply()

    /** The account each ticked SMS sender's messages are about, as lines "sender=ACCOUNT". */
    var senderAccounts: Map<String, String>
        get() = (sp.getString("senderAccounts", "") ?: "").lines().mapNotNull { l ->
            l.lastIndexOf('=').takeIf { it > 0 }?.let { i -> l.substring(0, i) to l.substring(i + 1) }
        }.toMap()
        set(v) = sp.edit().putString("senderAccounts", v.entries.joinToString("\n") { "${it.key}=${it.value}" }).apply()

    /** The account chosen for [sender] in Settings, or an account whose name the sender contains, or null. */
    fun accountFor(sender: String): String? =
        senderAccounts.entries.firstOrNull { it.key.trim().equals(sender.trim(), ignoreCase = true) }?.value?.let { Accounts.normalize(it) }
            ?: Accounts.guessForSender(sender)

    fun setAccountFor(sender: String, account: String?) {
        val rest = senderAccounts.filterKeys { !it.trim().equals(sender.trim(), ignoreCase = true) }
        senderAccounts = if (account == null) rest else rest + (sender.trim() to account)
    }

    /**
     * Card and account numbers linked to an account, by their last digits, as lines "1234=ACCOUNT". A message naming a
     * linked number goes to that account whatever its sender; one naming an unlinked number is linked when it is confirmed.
     */
    var cardAccounts: Map<String, String>
        get() = (sp.getString("cardAccounts", "") ?: "").lines().mapNotNull { l ->
            l.lastIndexOf('=').takeIf { it > 0 }?.let { i -> l.substring(0, i) to l.substring(i + 1) }
        }.toMap()
        set(v) = sp.edit().putString("cardAccounts", v.entries.joinToString("\n") { "${it.key}=${it.value}" }).apply()

    /** The account [cardRef] is linked to, or null when it is not linked (or the account no longer exists). */
    fun accountForCard(cardRef: String): String? =
        cardRef.trim().takeIf { it.isNotEmpty() }?.let { ref -> cardAccounts[ref]?.let { Accounts.normalize(it) } }

    fun setCardAccount(cardRef: String, account: String?) {
        val ref = cardRef.trim()
        if (ref.isEmpty()) return
        val rest = cardAccounts - ref
        cardAccounts = if (account == null) rest else rest + (ref to account)
    }

    /**
     * Moves everything stored under an account's name to [to] (a rename), or forgets it when [to] is null (the account was
     * removed): its look, sender and card links, the last-used accounts and when its balance was last compared.
     */
    fun renameAccount(from: String, to: String?) {
        fun same(v: String) = v.trim().equals(from.trim(), ignoreCase = true)
        senderAccounts = senderAccounts.mapNotNull { (k, v) -> if (same(v)) to?.let { k to it } else k to v }.toMap()
        cardAccounts = cardAccounts.mapNotNull { (k, v) -> if (same(v)) to?.let { k to it } else k to v }.toMap()
        if (same(sp.getString("lastExpenseAccount", "") ?: "")) sp.edit().apply { if (to == null) remove("lastExpenseAccount") else putString("lastExpenseAccount", to) }.apply()
        if (same(sp.getString("lastIncomeAccount", "") ?: "")) sp.edit().apply { if (to == null) remove("lastIncomeAccount") else putString("lastIncomeAccount", to) }.apply()
        val look = accountLook(from)
        val checkedAt = balanceCheckedAt(from)
        sp.edit().apply {
            listOf(
                AccountLooks.iconKey(from), AccountLooks.colorKey(from), AccountLooks.kindKey(from), AccountLooks.emojiKey(from),
                AccountLooks.appKey(from), AccountLooks.photoVersionKey(from), "balanceCheckedAt.$from",
            ).forEach { remove(it) }
        }.apply()
        if (to != null) {
            setAccountLook(to, look)
            if (checkedAt > 0) setBalanceCheckedAt(to, checkedAt)
        }
    }

    /** When the newest message whose balance was compared with [account]'s was received; older ones are not compared again. */
    fun balanceCheckedAt(account: String): Long = sp.getLong("balanceCheckedAt.$account", 0L)

    fun setBalanceCheckedAt(account: String, at: Long) = sp.edit().putLong("balanceCheckedAt.$account", at).apply()

    /** The account last used for spending and for income, offered first next time (Cash and the main account until then). */
    var lastExpenseAccount: String
        get() = Accounts.normalize(sp.getString("lastExpenseAccount", null)) ?: Accounts.firstDefault(income = false)
        set(v) = sp.edit().putString("lastExpenseAccount", v).apply()

    var lastIncomeAccount: String
        get() = Accounts.normalize(sp.getString("lastIncomeAccount", null)) ?: Accounts.firstDefault(income = true)
        set(v) = sp.edit().putString("lastIncomeAccount", v).apply()

    fun lastAccount(income: Boolean) = if (income) lastIncomeAccount else lastExpenseAccount

    /**
     * The look chosen for [account]: keys accountIcon.<name>, accountColor.<name>, accountLookKind.<name> (icon|emoji|app|photo),
     * accountEmoji.<name>, accountApp.<name> (a package name) and accountPhotoVersion.<name>, or its default look.
     */
    fun accountLook(account: String): AccountLook =
        AccountLooks.resolve(
            account, sp.getString(AccountLooks.iconKey(account), null), sp.getString(AccountLooks.colorKey(account), null),
            kind = sp.getString(AccountLooks.kindKey(account), null),
            emoji = sp.getString(AccountLooks.emojiKey(account), null),
            app = sp.getString(AccountLooks.appKey(account), null),
            photoVersion = sp.getLong(AccountLooks.photoVersionKey(account), 0L),
        )

    fun setAccountLook(account: String, look: AccountLook) {
        sp.edit()
            .putString(AccountLooks.iconKey(account), look.icon)
            .putString(AccountLooks.colorKey(account), look.color)
            .putString(AccountLooks.kindKey(account), look.kind)
            .putString(AccountLooks.emojiKey(account), look.emoji)
            .putString(AccountLooks.appKey(account), look.app)
            .putLong(AccountLooks.photoVersionKey(account), look.photoVersion)
            .apply()
    }

    /** The order the user gave the categories on Home, one name per line (see [CategoryOrder]). Empty until first reordered. */
    var categoryOrder: List<String>
        get() = CategoryOrder.decode(sp.getString("categoryOrder", "") ?: "")
        set(v) = sp.edit().putString("categoryOrder", CategoryOrder.encode(v)).apply()

    /**
     * This install's built-in categories, one per line; empty for [Calc.STANDARD_CATEGORIES]. Set by Import from old version
     * to [Calc.LEGACY_CATEGORIES], and read into [Calc] when the database opens.
     */
    var builtInCategories: List<String>
        get() = (sp.getString(BUILT_IN_CATEGORIES, "") ?: "").lines().filter { it.isNotBlank() }
        set(v) = sp.edit().putString(BUILT_IN_CATEGORIES, v.joinToString("\n")).apply()

    /** Send a copy of the budget to BaseCamp after each change and every hour. On unless switched off. */
    var syncEnabled: Boolean
        get() = sp.getBoolean("syncEnabled", true)
        set(v) = sp.edit().putBoolean("syncEnabled", v).apply()

    /** When BaseCamp last stored a copy, and when the last try was (0 = never). */
    var lastSyncOkMs: Long
        get() = sp.getLong("lastSyncOkMs", 0L)
        set(v) = sp.edit().putLong("lastSyncOkMs", v).apply()

    var lastSyncTryMs: Long
        get() = sp.getLong("lastSyncTryMs", 0L)
        set(v) = sp.edit().putLong("lastSyncTryMs", v).apply()


    // ---- app updates (Settings, Updates) -----------------------------------------------------------------------

    /** Where updates come from: GitHub releases unless BaseCamp was chosen. */
    var updateSource: UpdateSource
        get() = runCatching { UpdateSource.valueOf(sp.getString("updateSource", null) ?: "") }.getOrDefault(UpdateSource.GITHUB)
        set(v) = sp.edit().putString("updateSource", v.name).apply()

    /** Look for a newer version once a day. On unless switched off. */
    var updateAuto: Boolean
        get() = sp.getBoolean("updateAuto", true)
        set(v) = sp.edit().putBoolean("updateAuto", v).apply()

    /** When the last successful check was made (0 = never). */
    var updateCheckedMs: Long
        get() = sp.getLong("updateCheckedMs", 0L)
        set(v) = sp.edit().putLong("updateCheckedMs", v).apply()

    /** A version the user chose "Skip this version" for; it is not offered or notified again. */
    var updateSkipped: String
        get() = sp.getString("updateSkipped", "") ?: ""
        set(v) = sp.edit().putString("updateSkipped", v).apply()

    /** The version a notification was last shown for, so each version is announced once. */
    var updateNotified: String
        get() = sp.getString("updateNotified", "") ?: ""
        set(v) = sp.edit().putString("updateNotified", v).apply()

    /** The newer build found by the last check as [UpdateInfo] JSON, empty when up to date. */
    var updateFound: String
        get() = sp.getString("updateFound", "") ?: ""
        set(v) = sp.edit().putString("updateFound", v).apply()

    // ---- sample data (Settings, Sample data) ---------------------------------------------------------------------

    /** The sample data is loaded; entries made by it are marked in the database and are removed by "Clear sample data". */
    var sampleLoaded: Boolean
        get() = sp.getBoolean("sampleLoaded", false)
        set(v) = sp.edit().putBoolean("sampleLoaded", v).apply()

    /** The opening day the sample accounts were given, so clearing finds them under any name. Empty when not known (loaded by an older version). */
    var sampleOpeningDay: String
        get() = sp.getString("sampleOpeningDay", "") ?: ""
        set(v) = sp.edit().putString("sampleOpeningDay", v).apply()

    /** Calls [onChange] with the key whenever a setting changes, until the returned function is called. */
    fun listen(onChange: (String) -> Unit): () -> Unit {
        val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key -> key?.let(onChange) }
        sp.registerOnSharedPreferenceChangeListener(l)
        return { sp.unregisterOnSharedPreferenceChangeListener(l) }
    }

    companion object {
        /** Used only when automatic discovery finds nothing; the user enters BaseCamp's address in Settings. */
        const val DEFAULT_HOST = ""

        /** The key of the sealed [token]. */
        const val TOKEN_SEALED = "tokenSealed"

        /** The key of [builtInCategories]. */
        const val BUILT_IN_CATEGORIES = "builtInCategories"
    }
}
