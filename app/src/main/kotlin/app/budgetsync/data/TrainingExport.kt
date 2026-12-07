package app.budgetsync.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Packs the message log (called the training log in code) and what it needs to make sense of it into one zip (a small folder once unzipped):
 * messages.jsonl, entries.csv, categories.json, settings.json and a README. The BaseCamp address and pairing code are
 * never included. The zip is made in the app's cache and handed to Android's share sheet; nothing is written anywhere
 * other apps can read until you choose where it goes.
 */
object TrainingExport {
    private const val DIR = "exports"

    suspend fun build(context: Context): File = withContext(Dispatchers.IO) {
        val db = AppDatabase.get(context)
        val prefs = Prefs(context)
        val dir = File(context.cacheDir, DIR).apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }   // only the latest export is kept
        val file = File(dir, "budgetsync-training-${LocalDate.now()}.zip")
        val zone = ZoneId.systemDefault()
        fun time(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toOffsetDateTime().toString()

        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            fun put(name: String, text: String) {
                zip.putNextEntry(ZipEntry("budgetsync-training/$name"))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            put("messages.jsonl", db.messageLogDao().all().joinToString("\n") { m ->
                JSONObject()
                    .put("source", m.source).put("sender", m.sender).put("receivedAt", time(m.receivedAt))
                    .put("channel", m.channel).put("text", m.text).put("reason", m.reason)
                    .put("amount", m.amount ?: JSONObject.NULL).put("merchant", m.merchant)
                    .put("incoming", m.incoming).put("ipn", m.ipn)
                    .put("outcome", m.outcome.ifEmpty { if (m.pendingKey.isNotEmpty()) "WAITING" else "" })
                    .put("finalAmount", m.finalAmount ?: JSONObject.NULL)
                    .put("finalDescription", m.finalDescription).put("finalCategory", m.finalCategory)
                    .toString()
            })

            put("entries.csv", buildString {
                appendLine("date,category,description,amount,createdAt,account,toAccount,place,source")
                db.expenseDao().allNow().sortedBy { it.createdAt }.forEach { e ->
                    appendLine(
                        listOf(
                            e.date, e.category, e.description, e.amount.toString(), time(e.createdAt),
                            e.account.orEmpty(), e.toAccount.orEmpty(), e.place, e.source,
                        ).joinToString(",") { csv(it) }
                    )
                }
            })

            val categories = JSONArray()
            db.customCategoryDao().allNow().forEach { c ->
                categories.put(JSONObject().put("name", c.name).put("planned", c.planned).put("emoji", c.emoji).put("replaces", c.replaces))
            }
            val plans = JSONObject().apply { db.planDao().allNow().forEach { put(it.name, it.planned) } }
            put("categories.json", JSONObject().put("custom", categories).put("plans", plans).toString(2))

            val (build, version) = Updater.installedVersion(context)
            put("settings.json", JSONObject()
                .put("appVersion", version).put("build", build)
                .put("exportedAt", time(System.currentTimeMillis()))
                .put("smsEnabled", prefs.smsEnabled).put("smsSenders", JSONArray(prefs.senders.sorted()))
                .put("incomingMoney", prefs.smsIncome).put("teldaEnabled", prefs.teldaEnabled)
                .put("smsSenderAccounts", JSONObject(prefs.senders.associateWith { prefs.accountFor(it) ?: "" }))
                .toString(2))

            put("README.txt", README)
        }
        file
    }

    /** Opens the share sheet for [file] (Save to Files, Drive, Quick Share...). */
    fun share(context: Context, file: File) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("application/zip")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Export message log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun csv(v: String) = if (v.any { it == ',' || it == '"' || it == '\n' }) "\"" + v.replace("\"", "\"\"") + "\"" else v

    private val README = """
        BudgetSync message log
        ======================

        messages.jsonl  One bank SMS (from the ticked senders) or Telda notification per line, oldest first.
          source         SMS or TELDA
          sender         SMS sender name, or the notifying app's package
          receivedAt     when it arrived (phone time)
          channel        notification channel (Telda only)
          text           the message as received; one-time codes have their digits replaced with #
          reason         what the parser decided: SPENDING, INCOMING, REVERSAL (an earlier transaction taken back),
                         REVERSAL_NO_MATCH (a reversal with nothing of the same amount to take back), or why it was ignored
                         (OTP, FAILED, INCOMING_OFF, NO_ACCOUNT, OFFER, CARD_PAYMENT, NO_AMOUNT, NOT_MONEY)
          amount, merchant, incoming, ipn   what the parser read (merchant is the payer for incoming money)
          outcome        CONFIRMED or DISMISSED in To review, WAITING if not reviewed yet, empty if it never became an item;
                         REVERSED when a reversal took it back (on both messages), MERGED when it was the other half of a
                         transfer between your own accounts (a transfer that is saved is CONFIRMED with finalCategory Transfer)
          finalAmount, finalDescription, finalCategory   what was actually saved when confirmed

        entries.csv     Every entry in the app (manual and confirmed), to spot transactions the parser missed. account is
                        where it was paid from or arrived, toAccount where a transfer arrived, place the merchant or payer,
                        source how it was made (MANUAL, SMS, TELDA, QUICK_ADD, ASSISTANT, LEGACY).
        categories.json Categories added or changed in the app, and plans.
        settings.json   App version and the detection settings. The BaseCamp address and pairing code are not included.
    """.trimIndent()
}
