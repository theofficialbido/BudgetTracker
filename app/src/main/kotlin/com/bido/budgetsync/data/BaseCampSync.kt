package com.bido.budgetsync.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Sends BaseCamp a copy of the budget (sync contract v2) so Claude can read it on the laptop. One way only: the phone
 * stays the only source of truth and nothing comes back except a receipt. A copy goes out about 10 seconds after any change
 * (more changes in that time wait for the last one), when the app opens, and every hour. It never blocks the app; a
 * failure only shows in Settings' status line and the next try fixes it.
 */
object BaseCampSync {
    /** One job at a time; a new change replaces the waiting one, so a burst of edits sends one copy. */
    private const val WORK_SOON = "basecamp-sync"
    private const val WORK_HOURLY = "basecamp-sync-hourly"
    const val DEBOUNCE_SECONDS = 10L

    private fun network() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** After a change to entries, categories, plans, month-end decisions or accounts. */
    fun changed(context: Context) = queue(context, DEBOUNCE_SECONDS)

    /** Now, for example when the app opens. */
    fun soon(context: Context) = queue(context, 0)

    private fun queue(context: Context, delaySeconds: Long) {
        val prefs = Prefs(context)
        if (!prefs.syncEnabled || prefs.token.isBlank()) return
        val req = OneTimeWorkRequestBuilder<BaseCampSyncWorker>()
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setConstraints(network())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_SOON, ExistingWorkPolicy.REPLACE, req)
    }

    /** The hourly copy, started when the app opens and after an update. */
    fun ensurePeriodic(context: Context) {
        val req = PeriodicWorkRequestBuilder<BaseCampSyncWorker>(1, TimeUnit.HOURS).setConstraints(network()).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_HOURLY, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    /** Builds the snapshot from what is stored and posts it. Returns true when BaseCamp stored it. */
    suspend fun send(context: Context): Boolean = withContext(Dispatchers.IO) {
        val prefs = Prefs(context)
        if (!prefs.syncEnabled || prefs.token.isBlank()) return@withContext false
        val now = System.currentTimeMillis()
        val ok = runCatching {
            val client = BaseCampLink.connectedClient(context) ?: error("BaseCamp not reachable")
            val db = AppDatabase.get(context)
            val (code, name) = Updater.installedVersion(context)
            val snapshot = BudgetSnapshot.build(
                db.expenseDao().allNow(), db.customCategoryDao().allNow(), db.planDao().allNow(), db.monthClosingDao().allNow(),
                db.accountDao().allNow(), prefs.monthBounds, LocalDate.now(), now, name, code,
            )
            client.sendBudget(snapshot.toString())
        }.isSuccess
        if (ok) prefs.lastSyncOkMs = now
        prefs.lastSyncTryMs = now
        ok
    }

    /** "Last sent: today 14:32", "Not sent yet" or "Couldn't reach BaseCamp (last tried 14:32)". */
    fun statusLine(lastOkMs: Long, lastTryMs: Long, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String {
        fun time(ms: Long): String {
            val at = Instant.ofEpochMilli(ms).atZone(zone)
            val clock = at.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH))
            return when (at.toLocalDate()) {
                today -> "today $clock"
                today.minusDays(1) -> "yesterday $clock"
                else -> at.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)) + " $clock"
            }
        }
        return when {
            lastTryMs > lastOkMs -> "Couldn't reach BaseCamp (last tried ${time(lastTryMs).removePrefix("today ")})"
            lastOkMs > 0 -> "Last sent: ${time(lastOkMs)}"
            else -> "Not sent yet"
        }
    }
}

class BaseCampSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { BaseCampSync.send(applicationContext) }
        return Result.success()   // silent: the hourly job and the next change try again
    }
}
