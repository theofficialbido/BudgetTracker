package app.budgetsync.sms

import android.content.Context
import androidx.room.withTransaction
import app.budgetsync.data.Accounts
import app.budgetsync.data.Alerts
import app.budgetsync.data.AppDatabase
import app.budgetsync.data.Calc
import app.budgetsync.data.Debts
import app.budgetsync.data.PendingSms
import app.budgetsync.data.Prefs
import app.budgetsync.data.TrainingLog
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.math.BigDecimal
import java.time.LocalDate

/**
 * What happens to a bank SMS or Telda notification once it has been read, the same for both:
 * - spending and incoming money wait in To review, carrying the account they are about;
 *   (a Telda transfer that names no amount waits with amount 0 and "Amount needed": the user types it in);
 * - the account is the one the message's card or account number is linked to in Settings, else the sender's account;
 * - a cash withdrawal from an account waits as a move from that account to Cash (when there is a Cash account);
 * - money sent from the main account and money arriving on another account with the same amount become one transfer
 *   card, or a card that offers to turn the half already saved into a transfer;
 * - a reversal takes back the matching item still waiting (and says so in a notification), or asks whether to delete the
 *   matching saved expense, or is only logged;
 * - a balance in a fresh bank or wallet message is compared with the app's ([BalanceCheck]): more raises the app's
 *   balance, less leaves a "missing expense" card in To review.
 * The same message seen twice (broadcast and inbox scan, or a notification reposted) is recognised and handled once.
 */
object MessageIntake {
    const val REVERSED = "REVERSED"
    const val MERGED = "MERGED"
    private const val DAY_MS = 24 * 3600 * 1000L

    /**
     * [sender] names the item (SMS sender, or "Telda"); [logSender] is what the training log keeps as the sender. [key] is the
     * new item's id. [senderAccount] is the sender's account, if known; a linked card or account number in the message wins over it.
     * [notificationStart] is how the keys of items from this same Android notification start: a transfer without an amount reads
     * the same every time, so only a repost of its own notification is the same message.
     */
    suspend fun take(
        context: Context, source: String, sender: String, logSender: String, key: String, text: String, at: Long, hash: Int,
        verdict: SmsParser.Verdict, senderAccount: String?, channel: String = "", notificationStart: String = "",
    ) {
        val parsed = verdict.parsed
        val account = parsed?.cardRef?.let { Prefs(context).accountForCard(it) } ?: Accounts.normalize(senderAccount)
        if (parsed == null) {
            TrainingLog.record(context, source, logSender, text, at, hash, verdict, null, channel)
            return
        }
        val dao = AppDatabase.get(context).pendingSmsDao()
        if (parsed.reversal) {
            reversal(context, source, sender, logSender, key, text, at, hash, verdict, account, channel)
            return
        }
        val cash = Accounts.cash
        val cashOut = parsed.cash && !parsed.incoming && account != null && cash != null && account != cash
        val item = PendingSms(
            key, sender, parsed.amount, parsed.merchant, at, bodyHash = hash, incoming = parsed.incoming, ipn = parsed.ipn,
            sent = parsed.sent, account = account,
            kind = if (cashOut) PendingSms.KIND_TRANSFER else PendingSms.KIND_NORMAL,
            toAccount = if (cashOut) cash else null, cardRef = parsed.cardRef,
        )
        val keyStart = if (item.needsAmount) notificationStart else ""
        val fresh = dao.insertIfNew(item, keyStart)
        val stored = if (fresh) item else dao.findSame(sender, hash, at, keyStart)
        TrainingLog.record(context, source, logSender, text, at, hash, verdict, stored, channel)
        if (fresh && !cashOut && !item.needsAmount) pairTransfer(context, item)
        if (fresh && parsed.balance != null) runCatching { checkBalance(context, account, parsed.balance, at) }
    }

    private val balanceLock = Mutex()

    /**
     * The message said what [rawAccount] holds now ([bank]). If that is more than the app expects, the account's opening
     * balance goes up by the difference (and a notification says so); if it is less, a "missing expense" card waits in To
     * review. Never for Cash, only for a recent message, and only once per message, newest first.
     */
    private suspend fun checkBalance(context: Context, rawAccount: String?, bank: Double, at: Long) {
        val account = Accounts.normalize(rawAccount)?.takeIf { !Accounts.isCash(it) } ?: return
        if (!BalanceCheck.fresh(at, System.currentTimeMillis())) return
        balanceLock.withLock {
            val prefs = Prefs(context)
            if (at <= prefs.balanceCheckedAt(account)) return
            prefs.setBalanceCheckedAt(account, at)
            val db = AppDatabase.get(context)
            val expenses = db.expenseDao().allNow()
            val now = Calc.balances(Calc.entries(expenses), db.accountDao().allNow(), LocalDate.now()).firstOrNull { it.name == account } ?: return
            val dao = db.pendingSmsDao()
            val waiting = dao.pendingNow()
            val expected = now.balance + BalanceCheck.waitingEffect(account, waiting, expenses)
            // one "missing expense" card per account, kept up to date
            val missing = waiting.filter { it.isMissing && Accounts.normalize(it.account) == account }.sortedByDescending { it.receivedAt }
            when (val r = BalanceCheck.compare(bank, expected)) {
                is BalanceCheck.Result.Raise -> {
                    // money the app thought was missing turned up after all: shrink those cards before raising the balance
                    var left = cents(r.by)
                    for (m in missing) {
                        if (left <= 0) break
                        val c = cents(m.amount)
                        if (c <= left) dao.setStatus(m.key, PendingSms.DISMISSED)
                        else dao.update(m.copy(amount = (c - left) / 100.0, bankBalance = bank))
                        left -= minOf(c, left)
                    }
                    if (left > 0) {
                        val by = left / 100.0
                        db.accountDao().setOpening(account, now.openingBalance + by, now.openingDay.toString())
                        Alerts.note(
                            context, "balance-$account".hashCode(), "$account balance raised",
                            "$account says ${amountText(bank)} EGP, so the app's balance went up by ${amountText(by)} EGP to match",
                        )
                    }
                }
                is BalanceCheck.Result.Missing -> if (!BalanceCheck.hasUnknownSpending(account, waiting)) {
                    val open = missing.firstOrNull()
                    if (open != null) {
                        dao.update(open.copy(amount = (cents(open.amount) + cents(r.amount)) / 100.0, bankBalance = bank, receivedAt = at))
                    } else {
                        val key = "${PendingSms.KIND_MISSING}|$account|$at"
                        dao.insertIfNew(
                            PendingSms(
                                key, account, r.amount, "", at, bodyHash = key.hashCode(), kind = PendingSms.KIND_MISSING,
                                account = account, bankBalance = bank,
                            )
                        )
                    }
                }
                BalanceCheck.Result.Same -> {}
            }
        }
    }

    /** Money from the main account that turns up on another of your accounts is one transfer, not spending plus income. */
    private suspend fun pairTransfer(context: Context, arrived: PendingSms) {
        val db = AppDatabase.get(context)
        val dao = db.pendingSmsDao()
        val window = TransferPairing.WINDOW_DAYS * DAY_MS
        // One transaction, so two halves arriving together cannot each put the other away.
        val merged = db.withTransaction {
            val nearby = dao.since(arrived.receivedAt - window).filter { it.receivedAt <= arrived.receivedAt + window }
            // the other half may have taken this one in already
            val item = nearby.firstOrNull { it.key == arrived.key && it.status == PendingSms.PENDING } ?: return@withTransaction null
            when (val m = TransferPairing.find(item, nearby, db.expenseDao().allNow())) {
                is TransferPairing.Match.Waiting -> {
                    // one card for the whole move: this one becomes the transfer, the other half is put away
                    val place = item.merchant.ifBlank { m.item.merchant }
                    dao.update(
                        item.copy(kind = PendingSms.KIND_TRANSFER, incoming = false, account = m.from, toAccount = m.to, merchant = place)
                    )
                    dao.setStatus(m.item.key, PendingSms.DISMISSED)
                    m.item.key
                }
                is TransferPairing.Match.Saved -> {
                    dao.update(item.copy(matchedExpenseId = m.expense.id, toAccount = m.to))
                    null
                }
                TransferPairing.Match.None -> null
            }
        }
        merged?.let { runCatching { TrainingLog.outcome(context, it, MERGED, null, "", "") } }
    }

    private suspend fun reversal(
        context: Context, source: String, sender: String, logSender: String, key: String, text: String, at: Long, hash: Int,
        verdict: SmsParser.Verdict, account: String?, channel: String,
    ) {
        val db = AppDatabase.get(context)
        val dao = db.pendingSmsDao()
        val parsed = verdict.parsed!!
        // Stored straight away (dismissed, so it never shows) so a second sighting of the message does nothing.
        val marker = PendingSms(
            key, sender, parsed.amount, parsed.merchant, at, status = PendingSms.DISMISSED, bodyHash = hash,
            kind = PendingSms.KIND_REVERSAL, account = account, cardRef = parsed.cardRef,
        )
        if (!dao.insertIfNew(marker)) {
            TrainingLog.record(context, source, logSender, text, at, hash, verdict, dao.findSame(sender, hash, at), channel)
            return
        }
        val recent = dao.since(at - ReversalMatch.WINDOW_DAYS * DAY_MS)
        val paidByFriends = db.debtDao().allNow().filter { it.kind == Debts.MY_SHARE }.mapNotNull { it.entryId }.toSet()
        when (val m = ReversalMatch.find(parsed.amount, sender, account, parsed.merchant, at, recent, db.expenseDao().allNow(), exclude = paidByFriends)) {
            is ReversalMatch.Result.Waiting -> {
                dao.setStatus(m.item.key, PendingSms.DISMISSED)
                TrainingLog.record(context, source, logSender, text, at, hash, verdict, marker, channel)
                runCatching {
                    TrainingLog.outcome(context, marker.key, REVERSED, parsed.amount, "", "")
                    TrainingLog.outcome(context, m.item.key, REVERSED, null, "", "")
                }
                val place = m.item.merchant.ifBlank { parsed.merchant }
                Alerts.note(
                    context, ("rev-" + m.item.key).hashCode(), "Transaction reversed",
                    "Reversed: ${amountText(parsed.amount)} EGP${if (place.isBlank()) "" else " at $place"} was removed from To review",
                )
            }
            is ReversalMatch.Result.Saved -> {
                val card = marker.copy(status = PendingSms.PENDING, matchedExpenseId = m.expense.id)
                dao.update(card)
                TrainingLog.record(context, source, logSender, text, at, hash, verdict, card, channel)
            }
            ReversalMatch.Result.None -> {
                val noMatch = verdict.copy(reason = SmsParser.Reason.REVERSAL_NO_MATCH)
                TrainingLog.record(context, source, logSender, text, at, hash, noMatch, null, channel)
            }
        }
    }

    private fun amountText(v: Double) = BigDecimal.valueOf(v).stripTrailingZeros().toPlainString()
}
