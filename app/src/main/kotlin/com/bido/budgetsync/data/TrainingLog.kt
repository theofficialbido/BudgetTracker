package com.bido.budgetsync.data

import android.content.Context
import com.bido.budgetsync.sms.SmsParser

/**
 * The training log: every bank SMS (from the ticked senders) and Telda notification the app reads, with what the parser
 * made of it, and later what was saved for it in To review. It stays in the app's private database (never backed up) until
 * exported from Settings, and is used to refine the rules.
 */
object TrainingLog {
    const val SMS = "SMS"
    const val TELDA = "TELDA"

    /** About a few months of messages; older ones are dropped first. */
    const val KEEP = 5000

    private val digit = Regex("""[0-9٠-٩۰-۹]""")

    /** One-time codes are useless for training and must never sit in a file, so their digits are replaced with #. */
    fun safeText(text: String): String = if (SmsParser.isOtp(text)) digit.replace(text, "#") else text

    suspend fun record(
        context: Context, source: String, sender: String, text: String, receivedAt: Long, bodyHash: Int,
        verdict: SmsParser.Verdict, pending: PendingSms?, channel: String = "",
    ) {
        if (!Prefs(context).trainingLog) return
        val db = AppDatabase.get(context)
        val p = verdict.parsed
        val reviewed = pending?.status?.takeIf { it != PendingSms.PENDING } ?: ""
        val row = LoggedMessage(
            source = source, sender = sender, receivedAt = receivedAt, bodyHash = bodyHash, text = safeText(text),
            channel = channel, reason = verdict.reason.name, amount = p?.amount, merchant = p?.merchant ?: "",
            incoming = p?.incoming ?: false, ipn = p?.ipn ?: false, pendingKey = pending?.key ?: "", outcome = reviewed,
        )
        val dao = db.messageLogDao()
        if (dao.insertIfNew(row)) {
            dao.trim(KEEP)
        } else if (pending != null && !pending.isReversal) {
            // seen before without becoming an item (e.g. "not money" under an older parser): keep the log in step
            dao.relink(
                source, sender, bodyHash, receivedAt, row.reason, row.amount, row.merchant, row.incoming, row.ipn, pending.key, reviewed,
            )
        }
    }

    /** What was saved (or that it was dismissed) for an item in To review. */
    suspend fun outcome(context: Context, pendingKey: String, outcome: String, amount: Double?, description: String, category: String) {
        AppDatabase.get(context).messageLogDao().setOutcome(pendingKey, outcome, amount, description, category)
    }
}
