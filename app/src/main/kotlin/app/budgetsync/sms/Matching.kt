package app.budgetsync.sms

import app.budgetsync.data.Accounts
import app.budgetsync.data.Calc
import app.budgetsync.data.Expense
import app.budgetsync.data.PendingSms
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private const val DAY_MS = 24 * 3600 * 1000L

/** Amounts compared to the piastre. */
internal fun cents(v: Double): Long = Math.round(v * 100)

private fun sameText(a: String, b: String): Boolean {
    val x = a.trim().lowercase()
    val y = b.trim().lowercase()
    return x.isNotEmpty() && y.isNotEmpty() && (x.contains(y) || y.contains(x))
}

private fun isSpending(e: Expense) = !e.category.equals(Calc.INCOME, true) && !e.category.equals(Calc.TRANSFER, true)

private fun dayOf(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

/**
 * Which earlier transaction a reversal takes back. An item still waiting in To review (spending, not incoming, not known to
 * be another account's) with the same amount from the last [WINDOW_DAYS] days: same sender or account first, then same
 * merchant, then the newest. Or a saved expense (not income or a transfer) with the same amount dated in the same window,
 * preferring the same account, then the same place, then the newest. The waiting item wins unless the saved expense fits
 * better, because it is dismissed without asking. Expenses in [exclude] are never matched: the shares of bills a friend paid,
 * which no bank of yours can take back. Pure, so it is tested on the JVM.
 */
object ReversalMatch {
    const val WINDOW_DAYS = 14L

    sealed interface Result {
        /** Still waiting in To review: it is dismissed straight away. */
        data class Waiting(val item: PendingSms) : Result
        /** Already saved: the user is asked whether to delete it. */
        data class Saved(val expense: Expense) : Result
        data object None : Result
    }

    fun find(
        amount: Double, sender: String, account: String?, merchant: String, at: Long,
        pending: List<PendingSms>, expenses: List<Expense>, zone: ZoneId = ZoneId.systemDefault(), exclude: Set<String> = emptySet(),
    ): Result {
        val since = at - WINDOW_DAYS * DAY_MS
        val target = cents(amount)
        fun sameSource(p: PendingSms) =
            p.sender.trim().equals(sender.trim(), ignoreCase = true) || (account != null && p.account.equals(account, ignoreCase = true))

        fun otherAccount(p: PendingSms) = account != null && p.account != null && !sameSource(p)

        val waiting = pending
            .filter {
                it.status == PendingSms.PENDING && !it.incoming && !it.isReversal && !it.isMissing && !it.needsAmount && cents(it.amount) == target &&
                    it.receivedAt >= since && it.receivedAt <= at + PendingSms.SAME_MESSAGE_WINDOW_MS && !otherAccount(it)
            }
            .sortedWith(
                compareByDescending<PendingSms> { sameSource(it) }.thenByDescending { sameText(it.merchant, merchant) }.thenByDescending { it.receivedAt }
            )
            .firstOrNull()

        val day = dayOf(at, zone)
        val first = day.minusDays(WINDOW_DAYS)
        // an expense another reversal card is already asking about is left to that card
        val claimed = pending.filter { it.isReversal && it.status == PendingSms.PENDING }.mapNotNull { it.matchedExpenseId }.toSet()
        fun sameAccount(e: Expense) = account != null && e.account.equals(account, ignoreCase = true)
        fun samePlace(e: Expense) = sameText(e.place, merchant) || sameText(e.description, merchant)
        val saved = expenses
            .filter { e ->
                val d = runCatching { LocalDate.parse(e.date) }.getOrNull()
                isSpending(e) && cents(e.amount) == target && e.id !in claimed && e.id !in exclude && d != null && !d.isBefore(first) && !d.isAfter(day)
            }
            .sortedWith(
                compareByDescending<Expense> { sameAccount(it) }
                    .thenByDescending { samePlace(it) }
                    .thenByDescending { it.date }
                    .thenByDescending { it.createdAt }
            )
            .firstOrNull()

        // how well each fits: the account counts for more than the place
        fun fit(source: Boolean, place: Boolean) = (if (source) 2 else 0) + (if (place) 1 else 0)
        return when {
            waiting != null && (saved == null || fit(sameSource(waiting), sameText(waiting.merchant, merchant)) >= fit(sameAccount(saved), samePlace(saved))) ->
                Result.Waiting(waiting)
            saved != null -> Result.Saved(saved)
            else -> Result.None
        }
    }
}

/**
 * Two messages about one move from the main account (the hub) to another of your accounts: money sent from the main
 * account, and money arriving on another account (not Cash), with the same amount within [WINDOW_DAYS] days, in either
 * order. The other half may still be waiting in To review or may already be saved (as an expense from the main account,
 * or income on the other account). The nearest in time wins, and something still
 * waiting wins over something saved. Pure, so it is tested on the JVM.
 */
object TransferPairing {
    const val WINDOW_DAYS = 3L

    sealed interface Match {
        data class Waiting(val item: PendingSms, val from: String, val to: String) : Match
        data class Saved(val expense: Expense, val from: String, val to: String) : Match
        data object None : Match
    }

    /** [account] when it is one of yours other than the main account and Cash. */
    private fun spoke(account: String?) = Accounts.normalize(account)?.takeIf { it != Accounts.HUB && !Accounts.isCash(it) }

    /** Money sent out of the main account. */
    fun leavesHub(p: PendingSms) = p.kind == PendingSms.KIND_NORMAL && !p.incoming && p.sent && Accounts.normalize(p.account) == Accounts.HUB

    /** Money arriving on another of your accounts (not Cash). */
    fun reachesSpoke(p: PendingSms) = p.kind == PendingSms.KIND_NORMAL && p.incoming && spoke(p.account) != null

    fun find(item: PendingSms, pending: List<PendingSms>, expenses: List<Expense>, zone: ZoneId = ZoneId.systemDefault()): Match {
        if (item.needsAmount) return Match.None
        val outgoing = leavesHub(item)
        if (!outgoing && !reachesSpoke(item)) return Match.None
        val target = cents(item.amount)
        val window = WINDOW_DAYS * DAY_MS
        val claimed = pending.filter { it.status == PendingSms.PENDING }.mapNotNull { it.matchedExpenseId }.toSet()

        pending
            .filter {
                it.key != item.key && it.status == PendingSms.PENDING && !it.needsAmount && cents(it.amount) == target &&
                    Math.abs(it.receivedAt - item.receivedAt) <= window && (if (outgoing) reachesSpoke(it) else leavesHub(it))
            }
            .minByOrNull { Math.abs(it.receivedAt - item.receivedAt) }
            ?.let { other -> return Match.Waiting(other, Accounts.HUB, spoke(if (outgoing) other.account else item.account)!!) }

        val day = dayOf(item.receivedAt, zone)
        return expenses
            .filter { e ->
                val d = runCatching { LocalDate.parse(e.date) }.getOrNull()
                d != null && Math.abs(ChronoUnit.DAYS.between(d, day)) <= WINDOW_DAYS && cents(e.amount) == target && e.id !in claimed &&
                    if (outgoing) e.category.equals(Calc.INCOME, true) && spoke(e.account) != null
                    else isSpending(e) && Accounts.normalize(e.account) == Accounts.HUB
            }
            .minByOrNull { Math.abs(ChronoUnit.DAYS.between(LocalDate.parse(it.date), day)) }
            ?.let { e -> Match.Saved(e, Accounts.HUB, spoke(if (outgoing) e.account else item.account)!!) }
            ?: Match.None
    }
}
