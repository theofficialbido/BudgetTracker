package app.budgetsync.data

import java.util.Locale

/** What a review card will save. */
enum class ReviewMode { EXPENSE, INCOME, TRANSFER }

/** The values a review card currently holds: what Confirm (single, swipe or bulk) will save. */
data class ReviewDraft(
    val mode: ReviewMode,
    val amount: String,
    val description: String,
    val category: String,
    /** Null when the message came from a sender with no account set: the card must be given one before it can be saved. */
    val account: String?,
    val from: String?,
    val to: String?,
) {
    val value: Double? get() = Amounts.parse(amount)?.takeIf { it > 0 }
    val ready: Boolean get() = value != null &&
        (if (mode == ReviewMode.TRANSFER) from != null && to != null && from != to else account != null)
    /** An account must be chosen first: it is never guessed, so balances stay right. */
    val needsAccount: Boolean get() = mode != ReviewMode.TRANSFER && account == null
    val savedCategory: String
        get() = when (mode) {
            ReviewMode.INCOME -> Calc.INCOME
            ReviewMode.TRANSFER -> Calc.TRANSFER
            ReviewMode.EXPENSE -> category
        }
}

/** One item to save from To review. */
data class ReviewConfirm(
    val p: PendingSms, val amount: Double, val description: String, val category: String, val account: String?, val toAccount: String?,
)

object ReviewLogic {
    const val DUPLICATE_WINDOW_MS = 2 * 60 * 1000L

    /**
     * The starting values of a card. An item with no amount ([PendingSms.needsAmount]) starts with an empty amount field, so
     * Confirm stays off until the user types one. If it names one of your own accounts as the recipient, it starts as a
     * transfer from [startAccount] to that account.
     */
    fun initialDraft(p: PendingSms, startAccount: String?, category: String): ReviewDraft {
        val own = ownRecipient(p, startAccount)
        val transfer = p.isTransfer || own != null
        return ReviewDraft(
            mode = if (transfer) ReviewMode.TRANSFER else if (p.incoming) ReviewMode.INCOME else ReviewMode.EXPENSE,
            amount = if (p.needsAmount) "" else java.math.BigDecimal.valueOf(p.amount).stripTrailingZeros().toPlainString(),
            description = if (own != null) "" else startDescription(p),
            category = category,
            account = startAccount,
            from = if (own != null) startAccount else if (p.isTransfer) p.account ?: Accounts.HUB else null,
            to = if (own != null) own else if (p.isTransfer) p.toAccount ?: Accounts.cash ?: Accounts.ALL.firstOrNull { it != (p.account ?: Accounts.HUB) } else null,
        )
    }

    /** For an item with no amount: the account of yours it was sent to, when the recipient is named like one (and is not [from] itself). */
    fun ownRecipient(p: PendingSms, from: String?): String? {
        if (!p.needsAmount || p.incoming || p.isTransfer) return null
        val to = Accounts.normalize(p.merchant) ?: return null
        return to.takeIf { !it.equals(from ?: p.account, ignoreCase = true) }
    }

    /** The starting description (prefill only; the stored merchant stays raw). */
    fun startDescription(p: PendingSms): String {
        val name = MerchantName.clean(p.merchant)
        return when {
            p.isTransfer && Accounts.isCash(p.toAccount) && p.merchant.isBlank() -> "Cash withdrawal"
            p.isTransfer -> name
            p.incoming -> when {
                p.ipn && name.isNotBlank() -> "IPN from $name"
                p.ipn -> "IPN transfer"
                else -> name
            }
            else -> name
        }
    }

    /** A saved entry that is the other half of a move between own accounts: only "Yes, it's a transfer" is safe for it. */
    fun isPairing(p: PendingSms, savedIds: Set<String>): Boolean =
        !p.isReversal && !p.isTransfer && p.toAccount != null && p.matchedExpenseId != null && p.matchedExpenseId in savedIds

    /**
     * Whether "Confirm all", a selection's Confirm or a swipe may save this item with the values it holds. Reversals and
     * transfer pairings have their own buttons, and a missing-expense card needs a decision (what was it, or only fix the
     * balance), so none of them is ever saved in passing. An item with no amount yet needs one typed in first.
     */
    fun quickConfirmable(p: PendingSms, savedIds: Set<String>): Boolean = !p.isReversal && !p.needsAmount && !p.isMissing && !isPairing(p, savedIds)

    fun toConfirm(p: PendingSms, d: ReviewDraft): ReviewConfirm? {
        val v = d.value ?: return null
        if (!d.ready) return null
        return if (d.mode == ReviewMode.TRANSFER) ReviewConfirm(p, v, d.description.trim(), Calc.TRANSFER, d.from, d.to)
        else ReviewConfirm(p, v, d.description.trim(), d.savedCategory, d.account, null)
    }

    /** Keys of items that look like the same payment twice: same amount and cleaned merchant within two minutes. */
    fun duplicateKeys(pending: List<PendingSms>): Set<String> {
        val out = HashSet<String>()
        pending.filter { !it.isReversal && !it.needsAmount && MerchantName.clean(it.merchant).isNotBlank() }
            .groupBy { Pair(Math.round(it.amount * 100), MerchantName.clean(it.merchant).lowercase()) }
            .values.forEach { group ->
                val sorted = group.sortedBy { it.receivedAt }
                for (i in 1 until sorted.size) {
                    if (sorted[i].receivedAt - sorted[i - 1].receivedAt <= DUPLICATE_WINDOW_MS) {
                        out += sorted[i].key; out += sorted[i - 1].key
                    }
                }
            }
        return out
    }

    /** The category the user last confirmed for each merchant ([MerchantName.key]), newest entry wins. */
    fun merchantCategories(expenses: List<Entry>): Map<String, String> {
        val out = HashMap<String, String>()
        expenses.filter { it.isSpending }
            .sortedByDescending { it.createdAt }
            .forEach { e ->
                for (name in listOf(e.place, e.description)) {
                    val key = MerchantName.key(name)
                    if (key.isNotBlank()) out.putIfAbsent(key, e.category)
                }
            }
        return out
    }

    /** Names shorter than this are never matched by their start alone. */
    private const val MIN_PREFIX = 5

    /**
     * The category to start a spending item on: the [accountCategory] (the category set in Settings for the account it was
     * paid from, so every payment from that account starts there) if it exists; else what was used last for this merchant
     * if it still exists; else Other. Banks cut names short in different places ("Sample Ca" and "PAYMOB-*Sample Cafe
     * Mall"), so when no name matches exactly, a known name that one of them starts with counts too, the longest first.
     */
    fun suggestCategory(merchant: String, known: Map<String, String>, categories: List<String>, accountCategory: String? = null): String {
        accountCategory?.takeIf { it.isNotBlank() }
            ?.let { u -> categories.firstOrNull { it.equals(u, ignoreCase = true) } }
            ?.let { return it }
        val fallback = categories.firstOrNull { it == Calc.OTHER } ?: categories.firstOrNull() ?: Calc.OTHER
        val key = MerchantName.key(merchant)
        if (key.isBlank()) return fallback
        val hit = known[key]
            ?: known.entries
                .filter { (k, _) -> minOf(k.length, key.length) >= MIN_PREFIX && (k.startsWith(key) || key.startsWith(k)) }
                .maxByOrNull { minOf(it.key.length, key.length) }?.value
            ?: return fallback
        return categories.firstOrNull { it.equals(hit, ignoreCase = true) } ?: fallback
    }

    /** "20 spending (3,450 EGP), 3 income (5,000 EGP), 1 transfer (200 EGP)". */
    fun summary(items: List<ReviewConfirm>): String {
        fun fmt(v: Double) = String.format(Locale.US, "%,.0f", v)
        val transfers = items.filter { it.category == Calc.TRANSFER }
        val income = items.filter { it.category == Calc.INCOME }
        val spending = items.filter { it.category != Calc.TRANSFER && it.category != Calc.INCOME }
        return listOfNotNull(
            spending.takeIf { it.isNotEmpty() }?.let { "${it.size} spending (${fmt(it.sumOf { i -> i.amount })} EGP)" },
            income.takeIf { it.isNotEmpty() }?.let { "${it.size} income (${fmt(it.sumOf { i -> i.amount })} EGP)" },
            transfers.takeIf { it.isNotEmpty() }?.let { "${it.size} transfer${if (it.size == 1) "" else "s"} (${fmt(it.sumOf { i -> i.amount })} EGP)" },
        ).joinToString(", ")
    }
}
