package com.bido.budgetsync.notify

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.bido.budgetsync.data.AppDatabase
import com.bido.budgetsync.data.PendingSms
import com.bido.budgetsync.data.Prefs
import com.bido.budgetsync.data.TrainingLog
import com.bido.budgetsync.sms.SmsParser

/**
 * Turns Telda's notifications into items in To review, with the same rules as bank SMS. Only notifications posted by the
 * Telda app are read; the text never leaves the phone and is not stored, only a hash of it.
 */
object TeldaNotifications {
    const val SENDER = "Telda"

    /** Telda's package name contains "telda"; matching on that keeps working if they ship a renamed build. */
    fun isTelda(packageName: String) = packageName.contains("telda", ignoreCase = true)

    /** Title and text of a notification, preferring the expanded text when there is one. */
    fun text(extras: Bundle): String {
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString().orEmpty()
        return listOf(title, body).map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
    }

    /**
     * [notificationKey] is Android's id for the notification; with the post time it makes a repost of the same notification
     * (for example when the listener reconnects) land on the same row instead of adding a second one.
     */
    suspend fun consider(context: Context, text: String, notificationKey: String, postedAt: Long, packageName: String, channel: String) {
        val prefs = Prefs(context)
        if (!prefs.teldaEnabled) return
        val verdict = SmsParser.analyze(text, includeIncoming = prefs.smsIncome, fromMoneyApp = true)
        val hash = text.trim().hashCode()
        val pending = verdict.parsed?.let { parsed ->
            val item = PendingSms(
                "$SENDER|$notificationKey|$postedAt|$hash", SENDER, parsed.amount, parsed.merchant, postedAt, bodyHash = hash,
                incoming = parsed.incoming, ipn = parsed.ipn,
            )
            val dao = AppDatabase.get(context).pendingSmsDao()
            if (dao.insertIfNew(item)) item else dao.findSame(SENDER, hash, postedAt)
        }
        TrainingLog.record(context, TrainingLog.TELDA, packageName, text, postedAt, hash, verdict, pending, channel)
    }

    /** Whether the user has given this app Notification access in Android's settings. */
    fun hasAccess(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    private fun component(context: Context) = ComponentName(context, AppNotificationListener::class.java)

    /** Opens Android's Notification access page, on this app's own switch where the phone supports it. */
    fun openAccessSettings(context: Context) {
        val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component(context).flattenToString())
        val list = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        val opened = Build.VERSION.SDK_INT >= 30 && runCatching { context.startActivity(detail.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (!opened) runCatching { context.startActivity(list.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Asks Android to reconnect the listener, which then reads the Telda notifications still in the shade. */
    fun rebind(context: Context) {
        if (hasAccess(context)) runCatching { android.service.notification.NotificationListenerService.requestRebind(component(context)) }
    }
}
