package app.budgetsync.sms

import app.budgetsync.data.Calc
import app.budgetsync.data.Entry
import app.budgetsync.data.Expense
import app.budgetsync.data.PendingSms
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Compares the balance a bank or wallet message reports with what the app expects that account to hold.
 *
 * What the app expects is its balance plus everything still waiting in To review for that account: the message that carried
 * the balance is itself still waiting, and the bank's figure already includes it. A waiting card that looks like an entry you
 * already typed in yourself (same account, amount and direction, dated within a day, made by hand, quick add or Jarvis) is not
 * counted twice. That includes money lent or paid back, transfers, and a bill split with friends, whose rows count together.
 *
 * - The bank says more ([Result.Raise]): the app's balance is raised to match.
 * - The bank says less ([Result.Missing]): an expense was probably never entered, and To review says so.
 *
 * Pure, so it is tested on the JVM.
 */
object BalanceCheck {
    /** Gaps under this (bank rounding, a small fee) are left alone. */
    const val TOLERANCE = 1.0

    /** Only a message this recent is compared: an old one (an inbox look-back) says nothing about the balance now. */
    const val FRESH_MS = 30 * 60 * 1000L

    /** The rows of one split bill are saved together, so they are never further apart than this. */
    private const val SPLIT_GAP_MS = 2_000L

    private val TYPED_IN = setOf(Expense.SOURCE_MANUAL, Expense.SOURCE_QUICK_ADD, Expense.SOURCE_ASSISTANT)

    sealed interface Result {
        /** The bank holds [by] more than the app expected. */
        data class Raise(val by: Double) : Result
        /** The bank holds [amount] less than the app expected. */
        data class Missing(val amount: Double) : Result
        data object Same : Result
    }

    fun fresh(at: Long, now: Long): Boolean = now - at in -PendingSms.SAME_MESSAGE_WINDOW_MS..FRESH_MS

    fun compare(bank: Double, expected: Double): Result {
        val gap = cents(bank) - cents(expected)
        return when {
            gap > cents(TOLERANCE) -> Result.Raise(gap / 100.0)
            gap < -cents(TOLERANCE) -> Result.Missing(-gap / 100.0)
            else -> Result.Same
        }
    }

    /** How much the items still waiting in To review will move [account] once they are saved as they stand. */
    fun waitingEffect(
        account: String, pending: List<PendingSms>, expenses: List<Expense>, zone: ZoneId = ZoneId.systemDefault(),
    ): Double {
        fun on(a: String?) = a?.trim().equals(account.trim(), ignoreCase = true)
        val byId = expenses.associateBy { it.id }
        val typed = typedIn(account, expenses)
        val used = HashSet<List<String>>()
        var sum = 0.0
        // [moved] is what the card does to the account; nothing more if an entry typed in by hand did it already
        fun count(p: PendingSms, moved: Double) {
            if (cents(moved) == 0L) return
            val day = Instant.ofEpochMilli(p.receivedAt).atZone(zone).toLocalDate()
            val twin = typed.firstOrNull { t ->
                t.ids !in used && p.matchedExpenseId !in t.ids && t.moved == cents(moved) && Math.abs(ChronoUnit.DAYS.between(t.day, day)) <= 1
            }
            if (twin != null) used += twin.ids else sum += moved
        }
        pending.filter { it.status == PendingSms.PENDING }.sortedBy { it.receivedAt }.forEach { p ->
            when {
                // "Delete expense" gives the reversed money back to the account the expense was paid from
                p.isReversal -> p.matchedExpenseId?.let { byId[it] }?.let { e -> if (on(e.account) && isSpending(e)) sum += p.amount }
                p.isTransfer -> count(p, (if (on(p.toAccount)) p.amount else 0.0) - (if (on(p.account)) p.amount else 0.0))
                p.isMissing -> if (on(p.account)) sum -= p.amount
                // no amount yet: it moves nothing until the user types one in
                p.needsAmount -> {}
                on(p.account) -> count(p, if (p.incoming) p.amount else -p.amount)
            }
        }
        return sum
    }

    /**
     * Whether money of an unknown amount has left [account]: a Telda card still waiting for its amount. A gap may be exactly
     * that, so it is not reported as missing until the amount is typed in (or the card dismissed) and the next balance arrives.
     */
    fun hasUnknownSpending(account: String, pending: List<PendingSms>): Boolean = pending.any {
        it.status == PendingSms.PENDING && it.needsAmount && it.account?.trim().equals(account.trim(), ignoreCase = true)
    }

    /** One payment typed in by hand: its entries, its day and how much it moved the account, in piastres. */
    private data class Typed(val ids: List<String>, val day: LocalDate, val moved: Long)

    /**
     * What was typed in by hand on [account], one item per payment. A bill you paid and split is several entries (your share,
     * and a transfer to each friend) but the bank sees one payment, so entries saved together with a friend's share are added up.
     */
    private fun typedIn(account: String, expenses: List<Expense>): List<Typed> {
        val rows = Calc.entries(expenses.filter { it.source in TYPED_IN })
            .filter { it.date != null && cents(Calc.effectOn(it, account)) != 0L }.sortedBy { it.createdAt }
        fun typed(list: List<Entry>) = Typed(list.map { it.key }, list.first().date!!, list.sumOf { cents(Calc.effectOn(it, account)) })
        val out = ArrayList<Typed>()
        val (paid, rest) = rows.partition { it.source == Expense.SOURCE_MANUAL && Calc.effectOn(it, account) < 0 }
        rest.forEach { out += typed(listOf(it)) }
        paid.groupBy { it.date }.values.forEach { day ->
            var i = 0
            while (i < day.size) {
                var end = i + 1
                while (end < day.size && day[end].createdAt - day[i].createdAt <= SPLIT_GAP_MS) end++
                val together = day.subList(i, end)
                if (together.any { it.isTransfer && it.toAccount == null }) out += typed(together) else together.forEach { out += typed(listOf(it)) }
                i = end
            }
        }
        return out
    }

    private fun isSpending(e: Expense) = !e.category.equals(Calc.INCOME, true) && !e.category.equals(Calc.TRANSFER, true)
}
