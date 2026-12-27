package com.qatati.app.automation

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.qatati.app.data.AppRepository
import com.qatati.app.data.AppSettings
import com.qatati.app.data.CaptureEvent
import com.qatati.app.data.PendingSend
import com.qatati.app.util.normalizePhone
import com.qatati.app.util.whatsAppIntent
import java.util.Calendar
import kotlin.random.Random

data class ThrottleResult(val allowed: Boolean, val reason: String)

/** Applies the user's WhatsApp protection limits before every automatic send. */
object SendThrottle {

    fun check(
        settings: AppSettings,
        history: List<Pair<String, Long>>,
        phone: String,
        now: Long,
    ): ThrottleResult {
        if (settings.emergencyStopped) return ThrottleResult(false, "الإرسال متوقف مؤقتاً")
        if (!withinWorkHours(settings.workStart, settings.workEnd, now)) {
            return ThrottleResult(false, "خارج أوقات العمل")
        }
        val dayCount = history.count { sameDay(it.second, now) }
        if (dayCount >= settings.dailyLimit) return ThrottleResult(false, "تم بلوغ الحد اليومي")
        val lastMinute = history.count { now - it.second in 0 until 60_000L }
        if (lastMinute >= settings.globalPerMinute) {
            return ThrottleResult(false, "تم بلوغ الحد العام في الدقيقة")
        }
        val target = normalizePhone(phone)
        val lastForContact = history
            .filter { normalizePhone(it.first) == target && it.second <= now }
            .maxOfOrNull { it.second }
        if (lastForContact != null && now - lastForContact < settings.perContactMinutes * 60_000L) {
            return ThrottleResult(false, "لم تمر المدة المحددة لنفس جهة الاتصال")
        }
        return ThrottleResult(true, "")
    }

    private fun sameDay(ts: Long, now: Long): Boolean {
        val a = Calendar.getInstance().apply { timeInMillis = ts }
        val b = Calendar.getInstance().apply { timeInMillis = now }
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    }

    private fun parseMinutes(text: String): Int? {
        val parts = text.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    private fun withinWorkHours(start: String, end: String, now: Long): Boolean {
        val s = parseMinutes(start) ?: return true
        val e = parseMinutes(end) ?: return true
        if (s == e) return true
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val current = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return if (s < e) current in s until e else current >= s || current < e
    }
}

/**
 * Sequential dispatcher for pending automatic WhatsApp sends.
 * Opens the chat with the pre-filled message; [WhatsAppAccessibilityService] clicks send
 * and reports back via [onSendClicked], then the next queued message is dispatched.
 */
object SendCoordinator {

    private const val ACTIVE_TIMEOUT_MS = 25_000L
    private val mainHandler = Handler(Looper.getMainLooper())

    private var active: PendingSend? = null
    private var activeStartedAt: Long = 0L
    private var lastBlockedReason: String? = null

    /** The message currently open in WhatsApp waiting for the accessibility click. */
    @Synchronized
    fun currentActive(): PendingSend? {
        val current = active ?: return null
        if (System.currentTimeMillis() - activeStartedAt > ACTIVE_TIMEOUT_MS) {
            active = null
            return null
        }
        return current
    }

    /** Kicks the queue on the main thread (WhatsApp activity is started from there). */
    fun dispatchPending(context: Context) {
        val app = context.applicationContext
        mainHandler.post { dispatchNext(app) }
    }

    @Synchronized
    private fun dispatchNext(context: Context) {
        if (active != null) {
            // Still waiting for accessibility to click send; abandon if the window timed out
            // (the message stays in the queue and will be retried on the next trigger).
            if (System.currentTimeMillis() - activeStartedAt <= ACTIVE_TIMEOUT_MS) return
            active = null
        }
        val repo = AppRepository(context)
        val settings = repo.loadSettings()
        if (settings.emergencyStopped) return
        val pending = repo.pendingSends()
        if (pending.isEmpty()) return
        val item = pending.first()
        val now = System.currentTimeMillis()
        val throttle = SendThrottle.check(settings, repo.recentSends(), item.phone, now)
        if (!throttle.allowed) {
            if (lastBlockedReason != throttle.reason) {
                lastBlockedReason = throttle.reason
                repo.addCaptureEvent(
                    CaptureEvent.TYPE_WARN,
                    "انتظار الإرسال التلقائي",
                    "${throttle.reason} — تبقى ${pending.size} رسالة في قائمة الانتظار",
                )
            }
            return
        }
        lastBlockedReason = null
        active = item
        activeStartedAt = now
        val launched = WhatsAppAccessibilityService.instance?.launchWhatsApp(item.phone, item.text)
            ?: runCatching {
                context.startActivity(whatsAppIntent(item.phone, item.text))
                true
            }.getOrDefault(false)
        if (!launched) {
            active = null
            repo.addCaptureEvent(
                CaptureEvent.TYPE_WARN,
                "تعذر فتح واتساب تلقائياً",
                "الرسالة إلى ${item.recipientName} ما زالت في قائمة الانتظار — افتح التطبيق وأعد المحاولة.",
            )
        }
    }

    /** Called by the accessibility service right after it clicks WhatsApp's send button. */
    @Synchronized
    fun onSendClicked(context: Context, pkg: String) {
        val item = active ?: return
        val now = System.currentTimeMillis()
        active = null
        val app = context.applicationContext
        val repo = AppRepository(app)
        repo.removePendingSend(item.id)
        repo.recordSend(item.phone, now)
        val label = when (item.kind) {
            "trader_inquiry" -> "استفسار تاجر · ${item.recipientName}"
            "customer_vehicle_question" -> "رد تلقائي للعميل · ${item.recipientName}"
            else -> "رسالة تلقائية · ${item.recipientName}"
        }
        repo.addCaptureEvent(CaptureEvent.TYPE_OK, "إرسال تلقائي ✓", "$label — الطلب #${item.orderId}")
        mainHandler.postDelayed({ dispatchNext(app) }, 1800L + Random.nextLong(0, 1800))
    }

    /** Releases the active slot (e.g. WhatsApp was closed before clicking send). */
    @Synchronized
    fun releaseActive() {
        active = null
    }

    /** Used by manual UI triggers to send any queued message right away from the foreground. */
    @Synchronized
    fun forceDispatch(context: Context) {
        active = null
        dispatchPending(context)
    }
}
