package com.qatati.app.automation

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.qatati.app.data.normalizeArabic
import com.qatati.app.util.whatsAppPackageIntents

/**
 * Accessibility service that completes the automatic WhatsApp send:
 * [SendCoordinator] opens the WhatsApp chat with the message pre-filled,
 * and this service clicks the "send" button once the prepared text is
 * actually visible in the message input.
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

    /**
     * Opens WhatsApp directly with the prepared message. Targeting the WhatsApp package
     * explicitly keeps the https://wa.me link from being handed to the browser/chooser,
     * and accessibility services are allowed to start activities from the background.
     */
    fun launchWhatsApp(phone: String, text: String): Boolean {
        for (intent in whatsAppPackageIntents(phone, text)) {
            try {
                startActivity(intent)
                return true
            } catch (_: Exception) {
                // try the next package / uri
            }
        }
        return false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg !in WHATSAPP_PACKAGES) return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            type != AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
        ) return
        val active = SendCoordinator.currentActive() ?: return
        val root = rootInActiveWindow ?: return

        // 1) The message input must exist and actually contain the prepared text.
        val entryNode = findEntryNode(root, pkg) ?: return
        val entryText = entryNode.text?.toString().orEmpty()
        val cleanEntry = collapseSpaces(entryText)
        if (cleanEntry.isBlank()) return
        val cleanProbe = collapseSpaces(active.text).take(18)
        if (cleanProbe.isNotEmpty() && !cleanEntry.contains(cleanProbe)) return

        // 2) Then click WhatsApp's enabled, visible send button.
        val sendButton = findSendButton(root, pkg) ?: return
        val clicked = sendButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        if (clicked) SendCoordinator.onSendClicked(this, pkg)
    }

    private fun findEntryNode(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        val entryIds = listOf("$pkg:id/entry", "com.whatsapp:id/entry", "com.whatsapp.w4b:id/entry")
        entryIds.asSequence()
            .flatMap { id -> root.findAccessibilityNodeInfosByViewId(id).orEmpty().asSequence() }
            .firstOrNull { it.isVisibleToUser && it.isEditable }
            ?.let { return it }
        // Fallback for WhatsApp versions that rename the entry id: any visible EditText.
        return findNodes(root) { node ->
            node.isVisibleToUser && node.isEditable &&
                node.className?.toString() == "android.widget.EditText"
        }.firstOrNull()
    }

    private fun findSendButton(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        val sendIds = listOf("$pkg:id/send", "com.whatsapp:id/send", "com.whatsapp.w4b:id/send")
        sendIds.asSequence()
            .flatMap { id -> root.findAccessibilityNodeInfosByViewId(id).orEmpty().asSequence() }
            .firstOrNull { it.isVisibleToUser && it.isEnabled }
            ?.let { return it }
        // Fallback: a visible clickable node whose description is exactly send/إرسال.
        return findNodes(root) { node ->
            if (!node.isVisibleToUser || !node.isEnabled) return@findNodes false
            val desc = normalizeArabic(node.contentDescription?.toString().orEmpty())
            desc == "send" || desc == "ارسال"
        }.firstOrNull { it.isClickable } ?: findNodes(root) { node ->
            node.isVisibleToUser && node.isEnabled && node.isClickable &&
                normalizeArabic(node.contentDescription?.toString().orEmpty()) in setOf("send", "ارسال")
        }.firstOrNull()
    }

    private fun findNodes(
        root: AccessibilityNodeInfo,
        limit: Int = 80,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 600 && out.size < limit) {
            val node = queue.removeFirst()
            visited++
            if (predicate(node)) out.add(node)
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return out
    }

    private fun collapseSpaces(text: String): String =
        text.replace(Regex("\\s+"), " ").trim()

    override fun onInterrupt() = Unit
}
