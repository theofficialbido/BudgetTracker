package app.budgetsync.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import app.budgetsync.data.Accounts
import app.budgetsync.data.Prefs
import app.budgetsync.data.TrainingLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object SmsInboxScanner {
    /** Raised when the parser learns a new kind of message, so the last week of the inbox is read again once. 2: "IPN transfer sent" messages. */
    const val PARSER_VERSION = 2

    private val inbox = Uri.parse("content://sms/inbox")

    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    fun sameSender(a: String, b: String) = a.trim().equals(b.trim(), ignoreCase = true)

    /**
     * Turn one message into a pending item if it comes from a chosen sender and looks like spending, or incoming money when
     * that is on, or handle it as a reversal. The item carries the account linked to its card number or chosen for the sender.
     */
    suspend fun consider(context: Context, sender: String, body: String, receivedAt: Long) {
        val prefs = Prefs(context)
        if (prefs.senders.none { sameSender(it, sender) }) return
        val verdict = SmsParser.analyze(body, includeIncoming = prefs.smsIncome)
        Accounts.refresh(context)   // the sender's and card's accounts are checked against the current list
        // The broadcast and the inbox record the same message with slightly different times, so the time is not part of
        // the identity: same sender and same text within a few minutes is one message, however many times it is seen.
        val hash = body.trim().hashCode()
        MessageIntake.take(
            context, TrainingLog.SMS, sender, sender, "$sender|$receivedAt|$hash", body, receivedAt, hash, verdict, prefs.accountFor(sender),
        )
    }

    /**
     * Reads inbox messages newer than the last scan from the chosen senders. The first scan, and the first one after income
     * detection is switched on, looks back a week; messages already waiting or dismissed are recognised and not added again.
     * [wholeWeek] looks back a week whatever was read before (the weekly check-in, to catch anything missed).
     */
    suspend fun scan(context: Context, wholeWeek: Boolean = false) = withContext(Dispatchers.IO) {
        val prefs = Prefs(context)
        if (!prefs.smsEnabled || prefs.senders.isEmpty() || !hasPermission(context)) return@withContext
        val weekAgo = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
        val backfill = (prefs.smsIncome && !prefs.incomeBackfilled) || prefs.parserBackfillVersion < PARSER_VERSION
        val since = when {
            prefs.lastScanMs == 0L -> weekAgo
            backfill || wholeWeek -> minOf(weekAgo, prefs.lastScanMs)
            else -> prefs.lastScanMs
        }
        val now = System.currentTimeMillis()
        context.contentResolver.query(
            inbox, arrayOf("address", "body", "date"), "date > ?", arrayOf(since.toString()), "date ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                val address = c.getString(0) ?: continue
                consider(context, address, c.getString(1) ?: "", c.getLong(2))
            }
        }
        prefs.lastScanMs = now
        if (backfill) {
            if (prefs.smsIncome) prefs.incomeBackfilled = true
            prefs.parserBackfillVersion = PARSER_VERSION
        }
    }

    /** Sender names found in the inbox, most active first, for the Settings picker. */
    suspend fun listSenders(context: Context): List<String> = withContext(Dispatchers.IO) {
        if (!hasPermission(context)) return@withContext emptyList()
        val counts = LinkedHashMap<String, Int>()
        context.contentResolver.query(inbox, arrayOf("address"), null, null, "date DESC LIMIT 1000")?.use { c ->
            while (c.moveToNext()) c.getString(0)?.let { counts.merge(it, 1, Int::plus) }
        }
        counts.entries.sortedByDescending { it.value }.map { it.key }
    }
}
