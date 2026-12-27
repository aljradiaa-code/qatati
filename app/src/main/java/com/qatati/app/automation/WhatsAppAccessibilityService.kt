package com.qatati.app.automation

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.qatati.app.util.whatsAppIntent

/**
 * Accessibility service that completes the automatic WhatsApp send:
 * [SendCoordinator] opens the WhatsApp chat with the message pre-filled (wa.me),
 * and this service clicks the "send" button of WhatsApp once the prepared text is
 * visible in the message input.
 */
class WhatsAppAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: WhatsAppAccessibilityService? = null
            private set

        val WHATSAPP_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    /** Opens WhatsApp with the prepared message (accessibility services may start activities). */
    fun launchWhatsApp(phone: String, text: String): Boolean = try {
        startActivity(whatsAppIntent(phone, text))
        true
    } catch (_: Exception) {
        false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg !in WHATSAPP_PACKAGES) return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return
        val active = SendCoordinator.currentActive() ?: return
        val root = rootInActiveWindow ?: return

        val sendIds = listOf("$pkg:id/send", "com.whatsapp:id/send", "com.whatsapp.w4b:id/send")
        val sendButton = sendIds.asSequence()
            .flatMap { id -> root.findAccessibilityNodeInfosByViewId(id).orEmpty().asSequence() }
            .firstOrNull { it.isVisibleToUser && it.isEnabled }
            ?: return

        // Only click once the prepared message text is actually sitting in the input field.
        val entryIds = listOf("$pkg:id/entry", "com.whatsapp:id/entry", "com.whatsapp.w4b:id/entry")
        val entryText = entryIds.asSequence()
            .flatMap { id -> root.findAccessibilityNodeInfosByViewId(id).orEmpty().asSequence() }
            .mapNotNull { it.text?.toString() }
            .firstOrNull { it.isNotBlank() }
        if (entryText != null) {
            val cleanEntry = entryText.replace(Regex("\\s+"), " ").trim()
            val cleanProbe = active.text.replace(Regex("\\s+"), " ").trim().take(14)
            if (cleanProbe.isNotEmpty() && !cleanEntry.contains(cleanProbe)) return
        }

        val clicked = sendButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        if (clicked) SendCoordinator.onSendClicked(this, pkg)
    }

    override fun onInterrupt() = Unit
}
