package app.budgetsync.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** The once-a-day background look for a newer version. Needs a network, and fails silently. */
class UpdateCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { Updater.autoCheck(applicationContext) }
        return Result.success()
    }
}

object UpdateScheduler {
    private const val NAME = "update-check"

    /** Schedules the daily check, or cancels it when "Check for updates automatically" is off. */
    fun ensure(context: Context) {
        val wm = WorkManager.getInstance(context)
        if (!Prefs(context).updateAuto) {
            wm.cancelUniqueWork(NAME)
            return
        }
        val req = PeriodicWorkRequestBuilder<UpdateCheckWorker>(24, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
    }
}
