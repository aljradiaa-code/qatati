package com.qatati.app.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.qatati.app.data.AppRepository

/**
 * Captures incoming WhatsApp notifications automatically while the user has enabled
 * notification access for Qatati. New messages are stored in the local inbox and shown
 * as new orders to review inside the app.
 */
class WhatsAppNotificationListener : NotificationListenerService() {

    private val recentKeys = mutableMapOf<String, Long>()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return
        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val body = if (big.isNotBlank()) big else text
        if (body.isBlank()) return

        val key = "$title|$body"
        val now = System.currentTimeMillis()
        val last = recentKeys[key] ?: 0L
        if (now - last < 8_000L) return
        recentKeys[key] = now
        if (recentKeys.size > 100) recentKeys.clear()

        try {
            AppRepository(applicationContext).addInboxMessage(title, body)
        } catch (_: Exception) {
            // Never crash the notification service
        }
    }
}
