package app.budgetsync.data

/**
 * How an account is drawn: a Material icon, an emoji, another app's launcher icon, or a photo.
 * Icon and colour are stable string ids (never resource numbers), so a choice survives every new build. The UI maps
 * them to a Material icon and a colour pair for light and dark. [icon] and [color] are always valid (the icon kind
 * and the emoji's background use them); the other fields only matter for their [kind].
 */
data class AccountLook(
    val icon: String,
    val color: String,
    val kind: String = AccountLooks.KIND_ICON,
    /** One emoji, for [AccountLooks.KIND_EMOJI]. */
    val emoji: String = "",
    /** The package name of the app whose icon is shown, for [AccountLooks.KIND_APP]. */
    val app: String = "",
    /** Changes whenever the photo is replaced, so cached bitmaps refresh. 0 = none. For [AccountLooks.KIND_PHOTO]. */
    val photoVersion: Long = 0L,
)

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

    const val KIND_ICON = "icon"
    const val KIND_EMOJI = "emoji"
    const val KIND_APP = "app"
    const val KIND_PHOTO = "photo"
    val KINDS = listOf(KIND_ICON, KIND_EMOJI, KIND_APP, KIND_PHOTO)

    /**
     * Plain icons only, no bank artwork: Cash gets an amber wallet, a name that sounds like a card or wallet app a card, every
     * other account a bank. The colour comes from the name, so accounts look different without anyone choosing.
     */
    fun default(account: String): AccountLook {
        val name = account.trim()
        if (Accounts.isCash(name)) return AccountLook("account_balance_wallet", "amber")
        val icon = if (CARD_WORDS.any { name.contains(it, ignoreCase = true) }) "credit_card" else "account_balance"
        val palette = COLORS.filter { it != "amber" }
        return AccountLook(icon, palette[Math.floorMod(name.lowercase().hashCode(), palette.size)])
    }

    private val CARD_WORDS = listOf("card", "wallet", "telda", "prepaid", "credit")

    /**
     * The stored choice, falling back to the default for anything missing or no longer offered. A kind whose data is
     * missing or invalid (no emoji, no package, no photo) becomes the icon kind, as does an unknown or absent kind,
     * so 1.17 data (icon and colour only) reads unchanged.
     */
    fun resolve(
        account: String, icon: String?, color: String?,
        kind: String? = null, emoji: String? = null, app: String? = null, photoVersion: Long? = null,
    ): AccountLook {
        val d = default(account)
        val e = emoji?.let { AccountEmoji.parse(it) } ?: ""
        val a = app?.trim().orEmpty()
        val v = photoVersion?.takeIf { it > 0 } ?: 0L
        val k = when (kind) {
            KIND_EMOJI -> if (e.isNotEmpty()) KIND_EMOJI else KIND_ICON
            KIND_APP -> if (a.isNotEmpty()) KIND_APP else KIND_ICON
            KIND_PHOTO -> if (v > 0) KIND_PHOTO else KIND_ICON
            else -> KIND_ICON
        }
        return AccountLook(
            icon = icon?.takeIf { it in ICONS } ?: d.icon,
            color = color?.takeIf { it in COLORS } ?: d.color,
            kind = k, emoji = if (k == KIND_EMOJI) e else "", app = if (k == KIND_APP) a else "",
            photoVersion = if (k == KIND_PHOTO) v else 0L,
        )
    }

    /**
     * What to actually draw: the look itself, or its icon kind when the thing it points at is gone (the app was
     * uninstalled, or the photo file is missing).
     */
    fun effective(look: AccountLook, appInstalled: (String) -> Boolean, photoExists: Boolean): AccountLook = when {
        look.kind == KIND_APP && !appInstalled(look.app) -> look.copy(kind = KIND_ICON)
        look.kind == KIND_PHOTO && !photoExists -> look.copy(kind = KIND_ICON)
        else -> look
    }

    fun iconKey(account: String) = "accountIcon.$account"
    fun colorKey(account: String) = "accountColor.$account"
    fun kindKey(account: String) = "accountLookKind.$account"
    fun emojiKey(account: String) = "accountEmoji.$account"
    fun appKey(account: String) = "accountApp.$account"
    fun photoVersionKey(account: String) = "accountPhotoVersion.$account"

    /** The private file name of an account's photo, inside filesDir/account_looks/. */
    fun photoFileName(account: String) = "${account.filter { it.isLetterOrDigit() }}.png"
}

/** The emoji an account can wear: a short list to pick from, and a check on anything typed from the keyboard. */
object AccountEmoji {
    val CHOICES = listOf(
        "💰", "💵", "💴", "💶", "💷", "💳", "🏦", "🪙",
        "💸", "🤑", "💎", "🧾", "📈", "📊", "🏧", "🔒",
        "🏠", "🚗", "✈️", "🛒", "🛍️", "🍔", "☕", "🎁",
        "🎓", "💼", "🏪", "📱", "🌍", "🐷", "⭐", "❤️",
        "🔥", "🌱", "👛", "🧳", "🎯", "🛡️", "🧿", "🌙",
    )

    /** The one emoji [text] consists of (spaces ignored), or null if it is empty, has letters or digits, or has several emoji. */
    fun parse(text: String): String? {
        val t = text.trim()
        if (t.isEmpty()) return null
        val e = CategoryEmoji.clean(t)
        return if (e.isNotEmpty() && e == t) e else null
    }

    /** What to keep in the text field after typing: the last whole emoji, ignoring letters and everything else. */
    fun accept(typed: String): String = CategoryEmoji.clean(typed)
}

/** A launchable app on the phone, for choosing its icon as an account's look. */
data class InstalledApp(val packageName: String, val label: String)

object AccountApps {
    /**
     * Official apps of supported banks and wallets, by a word an account named after them contains. Only used to suggest
     * "use the bank app's icon" in the look picker; nothing is chosen for the user.
     */
    val KNOWN = mapOf(
        "QNB" to listOf("com.qnbalahli.bebasata"),
        "HSBC" to listOf("com.htsu.hsbcpersonalbanking"),
        "Telda" to listOf("io.telda.app"),
    )

    private val FINANCE_WORDS = listOf(
        "bank", "banque", "pay", "wallet", "finance", "money", "cash", "card", "credit", "invest", "fawry", "instapay",
        "cib", "nbe", "بنك", "محفظة",
    )

    /** Higher is a better suggestion for [account]: its known package (3), its name in the label or package (2), any bank-like app (1). */
    fun score(account: String, app: InstalledApp): Int {
        val name = account.trim()
        val known = KNOWN.filterKeys { name.contains(it, ignoreCase = true) }.values.flatten()
        if (known.any { it.equals(app.packageName, ignoreCase = true) }) return 3
        if (name.isNotEmpty() && (app.label.contains(name, ignoreCase = true) || app.packageName.contains(name, ignoreCase = true))) return 2
        if (FINANCE_WORDS.any { app.label.contains(it, ignoreCase = true) || app.packageName.contains(it, ignoreCase = true) }) return 1
        return 0
    }

    /** All apps, best suggestions for [account] first, each group alphabetical. */
    fun rank(account: String, apps: List<InstalledApp>): List<InstalledApp> =
        apps.distinctBy { it.packageName }
            .sortedWith(compareByDescending<InstalledApp> { score(account, it) }.thenBy { it.label.lowercase() }.thenBy { it.packageName })

    /** The app to mark "Suggested" (an exact match for the account only), or null. */
    fun suggested(account: String, apps: List<InstalledApp>): InstalledApp? =
        rank(account, apps).firstOrNull()?.takeIf { score(account, it) >= 2 }
}
