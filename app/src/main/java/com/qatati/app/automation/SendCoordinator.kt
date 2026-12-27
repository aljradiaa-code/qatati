package com.qatati.app.automation

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.qatati.app.data.AppRepository
import com.qatati.app.data.AppSettings
import com.qatati.app.data.CaptureEvent
import com.qatati.app.data.PendingSend
import com.qatati.app.data.TraderMatcher
import com.qatati.app.util.normalizePhone
import com.qatati.app.util.whatsAppPackageIntents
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
        respectWorkHours: Boolean = true,
    ): ThrottleResult {
        if (settings.emergencyStopped) return ThrottleResult(false, "الإرسال متوقف مؤقتاً")
        // Work-hour restriction is opt-in: when disabled (default) automatic sending is 24/7.
        if (respectWorkHours && settings.workHoursEnabled &&
            !withinWorkHours(settings.workStart, settings.workEnd, now)
        ) {
            return ThrottleResult(false, "خارج أوقات العمل (${settings.workStart} – ${settings.workEnd})")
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

    /** How long we wait for WhatsApp to show the prepared message and the send button. */
    private const val ACTIVE_TIMEOUT_MS = 60_000L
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
        mainHandler.post { dispatchNext(app, respectWorkHours = true, onResult = null) }
    }

    /**
     * Removes queued trader inquiries that no longer fit the order (e.g. a Hyundai trader
     * queued for a Toyota Corolla order before the matching fix, or a deleted trader/order).
     * Returns the remaining valid queue.
     */
    private fun sanitizePending(context: Context, repo: AppRepository): List<PendingSend> {
        val pending = repo.pendingSends()
        if (pending.isEmpty()) return pending
        val suppliers = repo.loadSuppliers()
        val orders = repo.loadOrders()
        val valid = ArrayList<PendingSend>()
        var dropped = 0
        pending.forEach { item ->
            if (item.kind != "trader_inquiry") {
                valid.add(item)
                return@forEach
            }
            val phoneDigits = normalizePhone(item.phone)
            val supplier = suppliers.firstOrNull {
                normalizePhone(it.phone) == phoneDigits && phoneDigits.isNotBlank()
            }
            val order = orders.firstOrNull { it.id == item.orderId }
            val matches = if (order != null && supplier != null) {
                TraderMatcher.matchSuppliers(order, listOf(supplier), limit = 1).isNotEmpty()
            } else {
                false
            }
            if (matches) {
                valid.add(item)
            } else {
                dropped++
                repo.removePendingSend(item.id)
                repo.addCaptureEvent(
                    CaptureEvent.TYPE_WARN,
                    "إلغاء استفسار غير مطابق",
                    "الرسالة إلى ${item.recipientName} للطلب #${item.orderId} لم تعد تطابق سيارة/تخصص الطلب أو أن التاجر/الطلب محذوف — تم حذفها من قائمة الانتظار.",
                )
            }
        }
        if (dropped > 0 && valid.isEmpty()) {
            repo.addCaptureEvent(
                CaptureEvent.TYPE_WARN,
                "قائمة الإرسال فارغة",
                "تم حذف الاستفسارات غير المطابقة. أعد إرسال الطلب أو استخدم زر تحديث الرسائل الجديدة.",
            )
        }
        return valid
    }

    @Synchronized
    private fun dispatchNext(
        context: Context,
        respectWorkHours: Boolean,
        onResult: ((String) -> Unit)?,
    ) {
        if (active != null) {
            // Still waiting for accessibility to click send; abandon if the window timed out
            // (the message stays in the queue and will be retried on the next trigger).
            if (System.currentTimeMillis() - activeStartedAt <= ACTIVE_TIMEOUT_MS) {
                onResult?.invoke("هناك رسالة قيد الإرسال الآن إلى ${active?.recipientName}…")
                return
            }
            active = null
        }
        val repo = AppRepository(context)
        val settings = repo.loadSettings()
        if (settings.emergencyStopped) {
            onResult?.invoke("الإرسال متوقف مؤقتاً — أوقف «الإيقاف الطارئ» من الإعدادات أولاً")
            return
        }
        val pending = sanitizePending(context, repo)
        if (pending.isEmpty()) {
            onResult?.invoke("لا توجد رسائل معلقة للإرسال")
            return
        }
        val item = pending.first()
        val now = System.currentTimeMillis()
        val throttle = SendThrottle.check(
            settings,
            repo.recentSends(),
            item.phone,
            now,
            respectWorkHours = respectWorkHours,
        )
        if (!throttle.allowed) {
            if (lastBlockedReason != throttle.reason) {
                lastBlockedReason = throttle.reason
                repo.addCaptureEvent(
                    CaptureEvent.TYPE_WARN,
                    "انتظار الإرسال التلقائي",
                    "${throttle.reason} — تبقى ${pending.size} رسالة في قائمة الانتظار",
                )
            }
            onResult?.invoke("لم يتم الإرسال: ${throttle.reason}")
            return
        }
        lastBlockedReason = null
        active = item
        activeStartedAt = now
        scheduleTimeout(context, item.id, item.recipientName)
        val launched = launchWhatsApp(context, item.phone, item.text)
        if (!launched) {
            active = null
            mainHandler.removeCallbacksAndMessages(null)
            repo.addCaptureEvent(
                CaptureEvent.TYPE_WARN,
                "تعذر فتح واتساب تلقائياً",
                "الرسالة إلى ${item.recipientName} ما زالت في قائمة الانتظار — افتح التطبيق وأعد المحاولة.",
            )
            onResult?.invoke("تعذر فتح واتساب تلقائياً — الرسالة بقيت في الانتظار")
        } else {
            onResult?.invoke("جاري فتح واتساب وإرسال الرسالة إلى ${item.recipientName}…")
        }
    }

    private fun launchWhatsApp(context: Context, phone: String, text: String): Boolean {
        // Prefer the accessibility service: it is bound by the system and allowed to start
        // activities from the background, unlike a plain background application context.
        WhatsAppAccessibilityService.instance?.launchWhatsApp(phone, text)?.let { if (it) return true }
        for (intent in whatsAppPackageIntents(phone, text)) {
            try {
                context.startActivity(intent)
                return true
            } catch (_: Exception) {
                // try the next WhatsApp package / uri
            }
        }
        return false
    }

    private fun scheduleTimeout(context: Context, pendingId: Int, recipientName: String) {
        mainHandler.postDelayed({
            onSendTimeout(context.applicationContext, pendingId, recipientName)
        }, ACTIVE_TIMEOUT_MS + 500L)
    }

    @Synchronized
    private fun onSendTimeout(context: Context, pendingId: Int, recipientName: String) {
        val item = active ?: return
        if (item.id != pendingId) return
        if (System.currentTimeMillis() - activeStartedAt <= ACTIVE_TIMEOUT_MS) return
        active = null
        AppRepository(context).addCaptureEvent(
            CaptureEvent.TYPE_WARN,
            "انتهت مهلة الإرسال التلقائي",
            "لم يظهر حقل الرسالة/زر الإرسال في واتساب للرسالة إلى $recipientName خلال 60 ثانية — بقيت في الانتظار. تأكد من تفعيل خدمة إمكانية الوصول ثم أعد المحاولة.",
        )
    }

    /** Called by the accessibility service right after it clicks WhatsApp's send button. */
    @Synchronized
    fun onSendClicked(context: Context, pkg: String) {
        val item = active ?: return
        val now = System.currentTimeMillis()
        active = null
        mainHandler.removeCallbacksAndMessages(null)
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
        mainHandler.postDelayed({
            dispatchNext(app, respectWorkHours = true, onResult = null)
        }, 1800L + Random.nextLong(0, 1800))
    }

    /** Releases the active slot (e.g. WhatsApp was closed before clicking send). */
    @Synchronized
    fun releaseActive() {
        active = null
        mainHandler.removeCallbacksAndMessages(null)
    }

    /**
     * Used by manual UI triggers ("إرسال الرسائل المعلقة الآن") to send right away from the
     * foreground. Overrides the optional work-hour window, but still respects the emergency
     * stop and the WhatsApp rate limits. [onResult] receives a user-facing Arabic message.
     */
    fun forceDispatch(context: Context, onResult: (String) -> Unit = {}) {
        val app = context.applicationContext
        mainHandler.post {
            dispatchNext(app, respectWorkHours = false, onResult = onResult)
        }
    }
}
