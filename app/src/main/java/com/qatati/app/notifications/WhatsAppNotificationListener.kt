package com.qatati.app.notifications

import android.app.Notification
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.qatati.app.data.AppRepository
import com.qatati.app.data.AutomationEngine
import com.qatati.app.data.CaptureEvent
import com.qatati.app.data.normalizeArabic

/**
 * Captures incoming WhatsApp notifications while the user has enabled notification access.
 *
 * Rules:
 * - Individual chats only: group summaries and group conversations are ignored (logged to
 *   the capture log as ignored).
 * - Only real parts requests are captured (the [AutomationEngine] classifies each message,
 *   ignores non-order chatter, and handles merchant replies separately).
 * - Processing starts automatically right away in the background (no manual refresh needed).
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

        val now = System.currentTimeMillis()
        val repo = AppRepository(applicationContext)

        // 1) Group chats are ignored completely — capture is limited to individual chats.
        if (isGroupChatNotification(notification, extras, title, body)) {
            val groupKey = "group|$title|$body"
            val lastGroup = recentKeys[groupKey] ?: 0L
            if (now - lastGroup < 30_000L) return
            recentKeys[groupKey] = now
            if (recentKeys.size > 120) recentKeys.clear()
            try {
                repo.addCaptureEvent(
                    CaptureEvent.TYPE_IGNORED,
                    "مجموعة «${title.ifBlank { "واتساب" }}»",
                    "تم تجاهلها — الالتقاط مقصور على المحادثات الفردية فقط.",
                )
            } catch (_: Exception) {
                // never crash the listener
            }
            return
        }

        // 2) Dedupe repeated notification updates for the same chat message.
        val key = "$title|$body"
        val last = recentKeys[key] ?: 0L
        if (now - last < 8_000L) return
        recentKeys[key] = now
        if (recentKeys.size > 120) recentKeys.clear()

        try {
            repo.addInboxMessage(title, body)
        } catch (_: Exception) {
            return
        }

        // 3) Run the automatic pipeline in the background immediately.
        //    (classification, AI parsing, inventory check, trader selection, auto-send queue)
        AutomationEngine.processInboxAsync(applicationContext)
    }

    /** Detects WhatsApp group conversations across Android versions using notification extras. */
    private fun isGroupChatNotification(
        notification: Notification,
        extras: Bundle,
        title: String,
        body: String,
    ): Boolean {
        // Explicit group flag set by WhatsApp on group conversation notifications.
        if (extras.getBoolean("android.isGroupConversation", false)) return true
        // Newer WhatsApp versions expose the group flag in the extras bundle.
        for (key in extras.keySet()) {
            val lower = key.lowercase()
            if (lower.contains("group") && extras.get(key) == true) return true
        }
        // A conversation title different from the notification title usually means
        // the notification belongs to a group with a sender name prefix.
        val conversationTitle = extras
            .getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
            ?.toString()?.trim().orEmpty()
        if (conversationTitle.isNotBlank() && title.isNotBlank() &&
            normalizeArabic(conversationTitle) != normalizeArabic(title)
        ) return true
        // WhatsApp group titles often include the participant count: "العائلة (5)".
        val groupCount = Regex("^.+\\(\\d+\\)$").matches(title.trim())
        if (groupCount && Regex("^[^:\\n]{2,30}:\\s+\\S").containsMatchIn(body)) return true
        return false
    }
}
