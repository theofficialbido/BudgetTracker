package com.bido.budgetsync.data

/**
 * The icon and colour chosen for one account. Both are stable string ids (never resource numbers), so a choice
 * survives every new build. The UI maps them to a Material icon and a colour pair for light and dark.
 */
data class AccountLook(val icon: String, val color: String)

object AccountLooks {
    /** The curated icons, in the order the picker shows them. */
    val ICONS = listOf(
        "account_balance", "credit_card", "account_balance_wallet", "payments", "savings", "smartphone",
        "store", "lock", "currency_exchange", "attach_money", "card_membership", "monetization_on",
        "euro", "currency_pound", "home", "work", "school", "flight",
        "shopping_bag", "local_atm", "contactless", "qr_code", "receipt", "star",
    )

    /** The colours, in the order the picker shows them. None is green or coral, which mean income and overspending. */
    val COLORS = listOf("purple", "indigo", "blue", "cyan", "amber", "orange", "brown", "crimson", "magenta", "graphite")

    /** Plain icons only, no bank artwork: banks get a bank, Telda a card, Cash a wallet. */
    fun default(account: String): AccountLook = when (Accounts.normalize(account)) {
        Accounts.QNB -> AccountLook("account_balance", "purple")
        Accounts.HSBC -> AccountLook("account_balance", "crimson")
        Accounts.TELDA -> AccountLook("credit_card", "cyan")
        Accounts.CASH -> AccountLook("account_balance_wallet", "amber")
        else -> AccountLook("account_balance", "graphite")
    }

    /** The stored choice, falling back to the default for anything missing or no longer offered. */
    fun resolve(account: String, icon: String?, color: String?): AccountLook {
        val d = default(account)
        return AccountLook(
            icon = icon?.takeIf { it in ICONS } ?: d.icon,
            color = color?.takeIf { it in COLORS } ?: d.color,
        )
    }

    fun iconKey(account: String) = "accountIcon.$account"
    fun colorKey(account: String) = "accountColor.$account"
}
