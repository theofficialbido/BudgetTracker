package com.bido.budgetsync.notify

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.bido.budgetsync.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Receives notifications once the user allows Notification access. Everything except Telda's is ignored straight away,
 * and Telda's are only read while "Read Telda notifications" is on in Settings.
 */
class AppNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        // pick up Telda notifications that arrived while the listener was not connected and are still showing
        runCatching { activeNotifications }.getOrNull()?.forEach { handle(it) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = handle(sbn)

    private fun handle(sbn: StatusBarNotification) {
        if (!TeldaNotifications.isTelda(sbn.packageName)) return
        if (!Prefs(this).teldaEnabled) return
        val n = sbn.notification ?: return
        // a group summary repeats (or just counts) the notifications under it
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val text = TeldaNotifications.text(n.extras ?: return)
        if (text.isEmpty()) return
        scope.launch { runCatching { TeldaNotifications.consider(applicationContext, text, sbn.key, sbn.postTime, sbn.packageName, n.channelId.orEmpty()) } }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
