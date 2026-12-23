package app.budgetsync.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * What has been checked so far in a weekly check-in. [balances] holds, for each account, what the user said it really holds
 * (in cents): the account counts as checked only while the app's balance is still that figure, so a later change unticks it.
 */
data class CheckInProgress(
    val messagesOk: Boolean = false,
    val cashOk: Boolean = false,
    val balances: Map<String, Long> = emptyMap(),
) {
    fun balanceOk(b: AccountBalance): Boolean = balances[b.name] == CheckIn.cents(b.balance)

    /** New messages can arrive after ticking, so the messages are only done while none wait in To review. */
    fun messagesDone(waiting: Int): Boolean = messagesOk && waiting == 0

    /** How many of the steps are done. Without a Cash account there is no cash step. */
    fun done(waiting: Int, hasCash: Boolean, accounts: List<AccountBalance>): Int =
        listOf(messagesDone(waiting), hasCash && cashOk, accounts.isNotEmpty() && accounts.all { balanceOk(it) }).count { it }
}

/**
 * The weekly check-in: the last seven days of bank messages and cash spending, and every account's balance, looked over in
 * one place. Pure, so it is tested on the JVM.
 */
object CheckIn {
    const val DAYS = 7L
    private const val DAY_MS = 24 * 3600 * 1000L

    fun cents(v: Double): Long = Math.round(v * 100)

    /** The seven days ending [today]. */
    fun week(today: LocalDate): ClosedRange<LocalDate> = today.minusDays(DAYS - 1)..today

    /** True when no check-in was made in the last seven days. */
    fun due(last: LocalDate?, today: LocalDate): Boolean = last == null || !last.plusDays(DAYS).isAfter(today)

    private fun newestFirst(entries: List<Entry>) =
        entries.sortedWith(compareByDescending<Entry> { it.date ?: LocalDate.MIN }.thenByDescending { it.createdAt })

    /** The week's entries that came from a bank SMS or a Telda notification, newest first. */
    fun fromMessages(entries: List<Entry>, week: ClosedRange<LocalDate>): List<Entry> = newestFirst(
        entries.filter { it.date != null && it.date in week && (it.source == Expense.SOURCE_SMS || it.source == Expense.SOURCE_TELDA) },
    )

    /** The week's spending paid from [cash], newest first. */
    fun cashSpending(entries: List<Entry>, cash: String, week: ClosedRange<LocalDate>): List<Entry> = newestFirst(
        entries.filter { it.date != null && it.date in week && it.isSpending && it.account.equals(cash, ignoreCase = true) },
    )

    /**
     * The week's messages the user dismissed, newest first, in case one was a real payment. Items the app put away itself are
     * left out, since putting them back would count money twice: reversals, missing-expense cards, the other half of a
     * transfer, and a payment the bank reversed.
     */
    fun dismissed(items: List<PendingSms>, week: ClosedRange<LocalDate>, zone: ZoneId = ZoneId.systemDefault()): List<PendingSms> =
        items.filter { p ->
            p.status == PendingSms.DISMISSED && !p.isReversal && !p.isMissing &&
                Instant.ofEpochMilli(p.receivedAt).atZone(zone).toLocalDate() in week &&
                items.none { q -> q.key != p.key && cents(q.amount) == cents(p.amount) && q.explains(p) }
        }.sortedByDescending { it.receivedAt }

    private fun PendingSms.explains(p: PendingSms): Boolean = when {
        isTransfer -> abs(receivedAt - p.receivedAt) <= app.budgetsync.sms.TransferPairing.WINDOW_DAYS * DAY_MS
        isReversal -> receivedAt - p.receivedAt in 0..app.budgetsync.sms.ReversalMatch.WINDOW_DAYS * DAY_MS
        else -> false
    }
}
