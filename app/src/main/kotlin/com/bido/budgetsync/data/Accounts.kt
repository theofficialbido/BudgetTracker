package com.bido.budgetsync.data

import java.time.LocalDate

/**
 * The four fixed accounts, always in this order. QNB is the hub: salary arrives there and it funds the others.
 * Opening balances live in the `accounts` table ([AccountSetting]); an account without a row starts at 0 from [fallbackDay].
 */
object Accounts {
    const val QNB = "QNB"
    const val HSBC = "HSBC"
    const val TELDA = "Telda"
    const val CASH = "Cash"
    val ALL = listOf(QNB, HSBC, TELDA, CASH)
    const val HUB = QNB

    /** The account's proper name for any spelling of it, or null if it is not one of the four. */
    fun normalize(raw: String?): String? = raw?.trim()?.let { r -> ALL.firstOrNull { it.equals(r, ignoreCase = true) } }

    /** A first guess for an SMS sender: its name says QNB or HSBC. Anything else is left for the user to choose. */
    fun guessForSender(sender: String): String? = when {
        sender.contains("QNB", ignoreCase = true) -> QNB
        sender.contains("HSBC", ignoreCase = true) -> HSBC
        else -> null
    }

    /** Where new entries go the first time: income arrives in QNB, spending is cash. */
    fun firstDefault(income: Boolean): String = if (income) QNB else CASH

    /** One row per account, in order, filling in the ones never set. */
    fun settings(rows: List<AccountSetting>, fallbackDay: LocalDate): List<AccountSetting> = ALL.map { name ->
        rows.firstOrNull { it.name.equals(name, ignoreCase = true) }?.copy(name = name)
            ?: AccountSetting(name, 0.0, fallbackDay.toString())
    }
}
