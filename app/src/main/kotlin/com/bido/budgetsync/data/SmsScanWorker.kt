package com.bido.budgetsync.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.WorkManager
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkerParameters
import com.bido.budgetsync.sms.SmsInboxScanner
import java.util.concurrent.TimeUnit

/** Picks up new bank messages from the SMS inbox in the background. */
class SmsScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { SmsInboxScanner.scan(applicationContext) }
        return Result.success()
    }
}

object SmsScanScheduler {
    fun ensurePeriodic(context: Context) {
        val wm = WorkManager.getInstance(context)
        // the periodic job used to be the laptop sync
        wm.cancelUniqueWork("sync-periodic")
        wm.cancelUniqueWork("sync-now")
        val req = PeriodicWorkRequestBuilder<SmsScanWorker>(15, TimeUnit.MINUTES).build()
        wm.enqueueUniquePeriodicWork("sms-scan", ExistingPeriodicWorkPolicy.UPDATE, req)
    }
}
