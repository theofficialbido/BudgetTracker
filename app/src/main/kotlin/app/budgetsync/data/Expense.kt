package app.budgetsync.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * An expense, income or transfer entry ("Income" and "Transfer" are just categories). [account] is where an expense was
 * paid from, where income arrived, or where a transfer left; [toAccount] is where a transfer arrived. Entries made before
 * accounts existed have no account and move no balance.
 */
@Entity(tableName = "expenses")
data class Expense(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val date: String,          // yyyy-MM-dd
    val category: String,
    val description: String,
    val amount: Double,
    val createdAt: Long = System.currentTimeMillis(),
    val account: String? = null,
    val toAccount: String? = null,
    /** Where the money was spent, or who it came from, as the bank SMS or Telda named it. Empty when unknown. */
    @ColumnInfo(defaultValue = "''") val place: String = "",
    /** How the entry was made: MANUAL, SMS, TELDA, QUICK_ADD, ASSISTANT or LEGACY. */
    @ColumnInfo(defaultValue = "'MANUAL'") val source: String = SOURCE_MANUAL,
) {
    companion object {
        const val SOURCE_MANUAL = "MANUAL"
        const val SOURCE_SMS = "SMS"
        const val SOURCE_TELDA = "TELDA"
        const val SOURCE_QUICK_ADD = "QUICK_ADD"
        const val SOURCE_ASSISTANT = "ASSISTANT"
        const val SOURCE_LEGACY = "LEGACY"
    }
}

/**
 * One of the user's accounts: its name, opening balance and the day that applies from (the balance is this plus everything
 * dated on or after that day), its place in the list, whether it is the main account ([hub]) and the category new places
 * paid from it start on ([defaultCategory], empty for none). Kept in its own table (not Prefs) so a change is noticed like
 * any other data change and sent to BaseCamp.
 */
@Entity(tableName = "accounts")
data class AccountSetting(
    @PrimaryKey val name: String,
    val openingBalance: Double,
    val openingDay: String,    // yyyy-MM-dd
    @ColumnInfo(defaultValue = "0") val position: Int = 0,
    @ColumnInfo(defaultValue = "0") val hub: Boolean = false,
    @ColumnInfo(defaultValue = "''") val defaultCategory: String = "",
)

/** A month-end decision from earlier versions (no longer used; kept so the stored rows stay readable): [reset] true started the next month at 0. */
@Entity(tableName = "month_closings")
data class MonthClosing(
    @PrimaryKey val month: String,     // yyyy-MM
    val reset: Boolean,
    val invested: Double,
    val splurged: Double,
)

/** A monthly plan set in the app for one category. */
@Entity(tableName = "plans")
data class PlanOverride(
    @PrimaryKey val name: String,
    val planned: Double,
)

/**
 * A category the user added on the phone, or the details changed on a built-in one. A row named after a built-in category
 * only adds its emoji; [replaces] holds the built-in name when that category was renamed to this one.
 */
@Entity(tableName = "custom_categories")
data class CustomCategory(
    @PrimaryKey val name: String,
    val planned: Double = 0.0,
    val emoji: String = "",    // empty: the standard category icon
    val replaces: String = "",
)
