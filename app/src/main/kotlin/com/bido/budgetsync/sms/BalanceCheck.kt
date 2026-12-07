package com.bido.budgetsync.sms

import com.bido.budgetsync.data.Accounts
import com.bido.budgetsync.data.Calc
import com.bido.budgetsync.data.Expense
import com.bido.budgetsync.data.PendingSms
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Compares the balance a QNB, HSBC or Telda message reports with what the app expects that account to hold.
 *
 * What the app expects is its balance plus everything still waiting in To review for that account: the message that carried
 * the balance is itself still waiting, and the bank's figure already includes it. A waiting card that looks like an entry you
 * already typed in yourself (same account, amount and direction, dated within a day, made by hand, quick add or Jarvis) is not
 * counted twice.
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

    /** The accounts whose messages report a balance. Cash has no bank. */
    val ACCOUNTS = setOf(Accounts.QNB, Accounts.HSBC, Accounts.TELDA)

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
        fun on(a: String?) = Accounts.normalize(a) == account
        val byId = expenses.associateBy { it.id }
        val used = HashSet<String>()
        var sum = 0.0
        pending.filter { it.status == PendingSms.PENDING }.sortedBy { it.receivedAt }.forEach { p ->
            when {
                // "Delete expense" gives the reversed money back to the account the expense was paid from
                p.isReversal -> p.matchedExpenseId?.let { byId[it] }?.let { e -> if (on(e.account) && isSpending(e)) sum += p.amount }
                p.isTransfer -> {
                    if (on(p.account)) sum -= p.amount
                    if (on(p.toAccount)) sum += p.amount
                }
                p.isMissing -> if (on(p.account)) sum -= p.amount
                on(p.account) -> {
                    val twin = typedInTwin(p, account, expenses, used, zone)
                    if (twin != null) used += twin.id else sum += if (p.incoming) p.amount else -p.amount
                }
            }
        }
        return sum
    }

    /** An entry typed in by hand that is this waiting message already: same account, amount and direction, within a day. */
    private fun typedInTwin(p: PendingSms, account: String, expenses: List<Expense>, used: Set<String>, zone: ZoneId): Expense? {
        val day = Instant.ofEpochMilli(p.receivedAt).atZone(zone).toLocalDate()
        return expenses.firstOrNull { e ->
            val d = runCatching { LocalDate.parse(e.date) }.getOrNull()
            e.id !in used && e.id != p.matchedExpenseId && e.source in TYPED_IN && Accounts.normalize(e.account) == account &&
                cents(e.amount) == cents(p.amount) && d != null && Math.abs(ChronoUnit.DAYS.between(d, day)) <= 1 &&
                if (p.incoming) e.category.equals(Calc.INCOME, true) else isSpending(e)
        }
    }

    private fun isSpending(e: Expense) = !e.category.equals(Calc.INCOME, true) && !e.category.equals(Calc.TRANSFER, true)
}
