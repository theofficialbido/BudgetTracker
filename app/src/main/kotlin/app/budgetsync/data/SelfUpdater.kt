package app.budgetsync.data

import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.io.File

/**
 * Installs a new build of this app downloaded from GitHub or BaseCamp (Settings, Updates). The APK has the same
 * package name, signing key and a higher versionCode, so Android installs it over this app and keeps all its data.
 *
 * On Android 12+ an app may update itself without asking once it is its own installer of record, which it becomes
 * after the first update done this way. Until then (or on older Android) Android asks: the dialog opens straight away
 * when the app is on screen, otherwise an "Update ready" notification opens it.
 */
object SelfUpdater {
    private const val CHANNEL = "app-update"
    private const val NOTIFY_ID = 7301
    private const val AVAILABLE_ID = 7302
    internal const val ACTION_STATUS = "app.budgetsync.SELF_UPDATE_STATUS"

    @Suppress("DEPRECATION")
    fun installed(context: Context): Pair<Long, String> {
        val p = context.packageManager.getPackageInfo(context.packageName, 0)
        return (if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()) to (p.versionName ?: "")
    }

    /** Hands [apk] to Android's package installer. The outcome arrives in [SelfUpdateReceiver]. */
    internal fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("app.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(context, SelfUpdateReceiver::class.java).setAction(ACTION_STATUS)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
        }
    }

    /** Android wants a tap: show its dialog now if the app is on screen, and leave a notification either way. */
    internal fun askUser(context: Context, confirm: Intent) {
        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (inForeground()) runCatching { context.startActivity(confirm) }
        notify(
            context, "BudgetSync update ready", "Tap to install the new version.",
            PendingIntent.getActivity(context, 0, confirm, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
        )
    }

    internal fun failed(context: Context, message: String?) {
        notify(context, "BudgetSync update failed", message ?: "The new version could not be installed.", null)
    }

    /** "A new version is available" (same channel as the install notices); tapping it opens the app. */
    internal fun announce(context: Context, title: String, text: String, tap: PendingIntent) = notify(context, title, text, tap, AVAILABLE_ID)

    internal fun clearNotification(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFY_ID)

    private fun inForeground(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    private fun notify(context: Context, title: String, text: String, tap: PendingIntent?, id: Int = NOTIFY_ID) {
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_HIGH))
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (_: SecurityException) {
            // Notifications are off; the dialog still opens if the app is on screen.
        }
    }
}

/** The installer's verdict. (The alarms are set again after an update by [BootReceiver].) */
class SelfUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            SelfUpdater.ACTION_STATUS -> when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
                    confirm?.let { SelfUpdater.askUser(context, it) }
                }
                PackageInstaller.STATUS_SUCCESS -> Unit
                PackageInstaller.STATUS_FAILURE_ABORTED -> Unit // the user said not now; asked again later
                else -> SelfUpdater.failed(context, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
            }
        }
    }
}
