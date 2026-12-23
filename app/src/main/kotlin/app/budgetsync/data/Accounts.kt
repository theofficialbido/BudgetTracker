package app.budgetsync.data

import android.content.Context
import java.time.LocalDate

/**
 * The user's accounts. They live in the `accounts` table ([AccountSetting]): any name, any order, one of them marked as
 * the main account (the hub that usually receives income and funds the others), and each with an optional default category.
 * A fresh install starts with [MAIN] and [CASH]; the user renames, adds and removes accounts in Settings, Accounts.
 *
 * Code without a database handle (SMS parsing, review logic) reads the current list from here. It is kept in step with the
 * table: [AppDatabase] loads it when the database opens and after every change, and background entry points call
 * [refresh] first. Unit tests set it with [use].
 */
object Accounts {
    /** The starting accounts of a fresh install. */
    const val MAIN = "Main account"
    const val CASH = "Cash"

    /** Longest account name allowed. */
    const val MAX_NAME = 30

    @Volatile private var rows: List<AccountSetting> = defaults(LocalDate.now())

    /** A fresh install's accounts: [MAIN] (the hub) and [CASH], both at 0 from [day]. */
    fun defaults(day: LocalDate): List<AccountSetting> = listOf(
        AccountSetting(MAIN, 0.0, day.toString(), position = 0, hub = true),
        AccountSetting(CASH, 0.0, day.toString(), position = 1),
    )

    /** Replaces the current list (from the database, or a test). An empty list means the defaults. */
    fun use(list: List<AccountSetting>) {
        rows = ordered(list).ifEmpty { defaults(LocalDate.now()) }
    }

    /** Reads the accounts from the database into [current]. Call before using [ALL], [HUB] or [normalize] in the background. */
    suspend fun refresh(context: Context) {
        runCatching { use(AppDatabase.get(context).accountDao().allNow()) }
    }

    /** The accounts in their order. */
    val current: List<AccountSetting> get() = rows

    /** The account names in their order. */
    val ALL: List<String> get() = rows.map { it.name }

    /** The main account: the one marked as hub, or the first. */
    val HUB: String get() = hubOf(rows)

    /** The account named "Cash", if there is one: a cash (ATM) withdrawal from another account is money moving into it. */
    val cash: String? get() = rows.firstOrNull { isCash(it.name) }?.name

    fun isCash(name: String?): Boolean = name?.trim().equals(CASH, ignoreCase = true)

    /** Sorted by position, then name. */
    fun ordered(list: List<AccountSetting>): List<AccountSetting> =
        list.sortedWith(compareBy<AccountSetting> { it.position }.thenBy { it.name.lowercase() })

    /** The hub of [list]: the one marked, or else the first; [MAIN] for an empty list. */
    fun hubOf(list: List<AccountSetting>): String =
        list.firstOrNull { it.hub }?.name ?: ordered(list).firstOrNull()?.name ?: MAIN

    /** The account's proper name for any spelling of it, or null if there is no such account. */
    fun normalize(raw: String?): String? = raw?.trim()?.let { r -> ALL.firstOrNull { it.equals(r, ignoreCase = true) } }

    /**
     * A first guess for an SMS sender or app: an account whose name the sender contains (an account named "QNB" for the
     * sender "QNB-EG"). Cash and names under 3 letters are never guessed. Anything else is left for the user to choose.
     */
    fun guessForSender(sender: String): String? =
        ALL.filter { it.length >= 3 && !isCash(it) }.firstOrNull { sender.contains(it, ignoreCase = true) }

    /** Where new entries go the first time: income arrives in the main account, spending is cash if there is a Cash account. */
    fun firstDefault(income: Boolean): String = if (income) HUB else cash ?: HUB

    /** The category set for [account] in Settings, which its spending starts on; null when none is set. */
    fun defaultCategory(account: String?): String? =
        account?.trim()?.let { a -> rows.firstOrNull { it.name.equals(a, ignoreCase = true) } }?.defaultCategory?.ifBlank { null }

    /** The accounts of [rows] in order, or the defaults (from [fallbackDay]) when there are none. */
    fun settings(rows: List<AccountSetting>, fallbackDay: LocalDate): List<AccountSetting> =
        ordered(rows).ifEmpty { defaults(fallbackDay) }

    /** Why [raw] cannot be a new name for an account ([except] is the account being renamed), or null if it can. */
    fun nameError(raw: String, existing: List<String>, except: String? = null): String? {
        val name = raw.trim()
        return when {
            name.isEmpty() || name.length > MAX_NAME -> "Use 1 to $MAX_NAME characters"
            name.contains('→') || name.contains('=') || name.contains('\n') -> "Use letters, digits and spaces"
            existing.any { it.equals(name, ignoreCase = true) && !it.equals(except, ignoreCase = true) } -> "There is already an account with that name"
            else -> existing.firstOrNull {
                // their photos would share one file
                !it.equals(except, ignoreCase = true) && AccountLooks.photoFileName(it).equals(AccountLooks.photoFileName(name), ignoreCase = true)
            }?.let { "Too similar to $it. Use different letters or digits." }
        }
    }
}
