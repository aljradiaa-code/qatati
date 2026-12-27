package com.qatati.app.data

import java.util.Locale
import kotlin.math.roundToLong

const val PROFIT_PERCENT = 15

/** Default WhatsApp message sent automatically to a trader about an order. */
const val DEFAULT_TRADER_TEMPLATE =
    "السلام عليكم {اسم_التاجر}،\nأبغى أسعار القطع التالية:\n{القطع}\nالسيارة: {السيارة} · المحرك: {المحرك}"

/** Automatic question sent to a customer when their parts request has no car type / model. */
const val MISSING_VEHICLE_REPLY =
    "أهلاً {الاسم}، من فضلك وضّح نوع السيارة وسنة الصنع حتى نتمكن من توفير القطع المطلوبة لك."

data class PartLine(
    val name: String,
    val basePrice: Long? = null,
)

data class Offer(
    val traderName: String,
    val traderPhone: String,
    val basePrice: Long,
    val condition: String,
    val city: String,
    val rating: String,
    val response: String,
    /** Name of the specific part this price is for (empty when it is a total/whole-order offer). */
    val partName: String = "",
)

data class Order(
    val id: Int,
    val customerName: String,
    val customerPhone: String,
    val timeLabel: String,
    val vehicle: String,
    val engine: String,
    val message: String,
    val parts: List<PartLine>,
    val offers: List<Offer> = emptyList(),
    val status: String = "searching",
    val confidence: Int = 92,
    val traderCount: Int = 0,
    /** Customer reply phrased by the AI (already validated) and the extra raise % it was priced with. */
    val aiReply: String? = null,
    val aiReplyRaise: Int = 0,
    /** AI analysis text for the trader offers (null → show local summary / generate). */
    val aiOfferAnalysis: String? = null,
)

data class InventoryItem(
    val id: Int,
    val code: String,
    val brand: String,
    val description: String,
    val basePrice: Long,
    val qty: Int,
)

data class Supplier(
    val id: Int,
    val name: String,
    val phone: String,
    val type: String,
    val tags: List<String>,
    val city: String,
    val rating: String,
    val response: String,
    /** wholesale / retail / dismantle */
    val category: String = CATEGORY_RETAIL,
    /** toyota and/or hyundai_kia */
    val brands: List<String> = emptyList(),
    /** engine / electrical / body / suspension / brakes / cooling / filters / general */
    val specialties: List<String> = emptyList(),
    /** WhatsApp template sent automatically to this trader; supports {اسم_التاجر} {القطع} {السيارة} {المحرك} {الطلب}. */
    val template: String = DEFAULT_TRADER_TEMPLATE,
)

data class AppSettings(
    val baseUrl: String = "https://api.numes.ai/api/v1",
    val model: String = "deepseek/deepseek-v4.1-flash:free",
    val apiKey: String = "",
    val perContactMinutes: Int = 5,
    val globalPerMinute: Int = 10,
    val dailyLimit: Int = 200,
    val maxTraders: Int = 10,
    val randomDelay: Boolean = true,
    val approveTraders: Boolean = false,
    val approveCustomer: Boolean = true,
    /** When false the automatic sender is allowed 24/7 (workStart/workEnd are ignored). */
    val workHoursEnabled: Boolean = false,
    val workStart: String = "08:00",
    val workEnd: String = "21:00",
    val emergencyStopped: Boolean = false,
    /** Yemeni Rial per 1 Saudi Riyal — used when importing trader Excel / PDF price sheets. */
    val sarToYerRate: Double = 140.2,
)

/** One trader offer extracted from a free-text WhatsApp message by the AI. */
data class ParsedOffer(
    val traderName: String,
    val traderPhone: String = "",
    val basePrice: Long,
    val condition: String = "—",
    val city: String = "—",
    val note: String = "",
)

/** Order fields extracted from a customer's free-text message by the AI model. */
data class ParsedOrder(
    val customerName: String? = null,
    val vehicle: String = "",
    val engine: String = "",
    val parts: List<String> = emptyList(),
)

data class IncomingMessage(
    val title: String,
    val body: String,
    val timestamp: Long,
)

/** One entry in the automatic capture log shown on the home screen. */
data class CaptureEvent(
    /** ok / warn / ignored */
    val type: String,
    val title: String,
    val detail: String,
    val timestamp: Long,
) {
    companion object {
        const val TYPE_OK = "ok"
        const val TYPE_WARN = "warn"
        const val TYPE_IGNORED = "ignored"
    }
}

/** Links a sent/queued trader inquiry to the order it belongs to, so merchant replies route correctly. */
data class TraderInquiryLink(
    val phone: String,
    val supplierName: String,
    val orderId: Int,
    val timestamp: Long,
)

/** A WhatsApp message waiting to be sent automatically (trader inquiry or customer auto-reply). */
data class PendingSend(
    val id: Int,
    val phone: String,
    val text: String,
    /** trader_inquiry / customer_vehicle_question */
    val kind: String,
    val orderId: Int,
    val recipientName: String,
    val createdAt: Long,
)

/** Customer-facing price: adds the fixed 15% profit, then an optional extra raise chosen at send time. */
fun customerPrice(basePrice: Long, extraRaisePercent: Int = 0): Long {
    val withProfit = basePrice.toDouble() * (100 + PROFIT_PERCENT) / 100.0
    val raised = withProfit * (100 + extraRaisePercent.coerceAtLeast(0)) / 100.0
    return raised.roundToLong()
}

fun formatNumber(amount: Long): String = String.format(Locale.US, "%,d", amount)

/** All customer-facing amounts are in Yemeni Rial. */
fun formatYer(amount: Long): String = "${formatNumber(amount)} ر.ي"

fun initialsOf(name: String): String {
    val words = name.trim().split(" ").filter { it.isNotBlank() }
    if (words.isEmpty()) return "؟"
    return words.take(2).joinToString("") { it.first().toString() }
}

fun supplierTypeLabel(type: String): String = when (type) {
    "used" -> "تشليح"
    "dismantle" -> "مشلح"
    else -> "جديد"
}

fun statusLabel(status: String): String = when (status) {
    "new" -> "جديد"
    "waiting_vehicle" -> "بانتظار نوع السيارة"
    "searching" -> "جاري البحث"
    "ready" -> "جاهز للرد"
    "sent" -> "تم الإرسال"
    "ignored" -> "متجاهل"
    else -> "جاري البحث"
}

fun statusProgress(status: String): Float = when (status) {
    "new" -> 0.18f
    "waiting_vehicle" -> 0.3f
    "searching" -> 0.62f
    "ignored" -> 0f
    else -> 1f
}

fun Order.bestOffer(): Offer? = offers.minByOrNull { it.basePrice }

fun Order.bestOfferSalePrice(): Long? = bestOffer()?.let { customerPrice(it.basePrice) }

/**
 * Builds the customer reply: one line per part with its price next to it, all in Yemeni Rial.
 * The 15% profit is already included; [extraRaisePercent] is the optional raise chosen when sending.
 * No delivery fees and no warranty wording are ever added.
 */
fun buildReplyText(order: Order, extraRaisePercent: Int = 0): String {
    val priced = order.parts.filter { it.basePrice != null }
    if (priced.isEmpty()) {
        // Merchant replied with one total price for the whole order (could not be split per part).
        val best = order.offers.minByOrNull { it.basePrice }
        if (best != null) {
            val total = customerPrice(best.basePrice, extraRaisePercent)
            val lines = mutableListOf<String>()
            lines.add("أهلاً ${order.customerName}، توفرت لدينا القطع التالية:")
            order.parts.forEach { part -> lines.add("• ${part.name}") }
            lines.add("")
            lines.add("الإجمالي: ${formatYer(total)}")
            lines.add("الأسعار بالريال اليمني.")
            return lines.joinToString("\n")
        }
        return "أهلاً ${order.customerName}، جاري توفير القطع المطلوبة وسنوافيك بالأسعار قريباً."
    }
    val lines = mutableListOf<String>()
    lines.add("أهلاً ${order.customerName}، توفرت لدينا القطع التالية:")
    var total = 0L
    priced.forEach { part ->
        val price = customerPrice(part.basePrice!!, extraRaisePercent)
        total += price
        lines.add("• ${part.name} — ${formatYer(price)}")
    }
    lines.add("")
    lines.add("الإجمالي: ${formatYer(total)}")
    lines.add("الأسعار بالريال اليمني.")
    return lines.joinToString("\n")
}

/** Local (no-network) offer summary shown instantly; AI can replace it with deeper analysis. */
fun localOfferAnalysis(offers: List<Offer>): String {
    if (offers.isEmpty()) return "لم تصل عروض بعد."
    val best = offers.minByOrNull { it.basePrice }!!
    val highest = offers.maxByOrNull { it.basePrice }!!
    val lines = mutableListOf<String>()
    lines.add(
        "أفضل عرض: ${best.traderName} — ${formatYer(customerPrice(best.basePrice))} للعميل " +
            "(سعر التاجر ${formatNumber(best.basePrice)} ر.ي)"
    )
    if (offers.size > 1) {
        val diff = highest.basePrice - best.basePrice
        val diffText = if (diff > 0) {
            " · الفرق عن أعلى عرض: ${formatYer(customerPrice(diff))} للعميل"
        } else {
            " · كل العروض بنفس السعر"
        }
        lines.add("عدد العروض: ${offers.size}$diffText")
    } else {
        lines.add("عدد العروض: 1")
    }
    return lines.joinToString("\n")
}

/** WhatsApp inquiry text sent to a trader asking for prices of the order's parts. */
fun orderInquiryText(order: Order): String {
    val parts = order.parts.joinToString("\n") { "• ${it.name}" }
    val engine = if (order.engine.isNotBlank() && order.engine != "—") " · المحرك: ${order.engine}" else ""
    return "السلام عليكم، أبغى أسعار القطع التالية:\n$parts\nالسيارة: ${order.vehicle}$engine"
}

/**
 * Renders a trader's saved WhatsApp template for an order. Placeholders:
 * {اسم_التاجر} {التاجر} {القطع} {السيارة} {المحرك} {الطلب}.
 * If the custom template omits the parts or the car, they are appended automatically
 * so the trader always receives the complete request.
 */
fun renderTraderTemplate(template: String, supplierName: String, order: Order): String {
    val raw = template.ifBlank { DEFAULT_TRADER_TEMPLATE }
    val parts = order.parts.joinToString("\n") { "• ${it.name}" }
    val vehicle = order.vehicle.ifBlank { "غير محدد" }
    val engine = order.engine.takeIf { it.isNotBlank() && it != "—" } ?: "غير محدد"
    val hasParts = raw.contains("{القطع}") || raw.contains("{الطلب}")
    val hasVehicle = raw.contains("{السيارة}") || raw.contains("{الطلب}")
    var out = raw
        .replace("{اسم_التاجر}", supplierName)
        .replace("{التاجر}", supplierName)
        .replace("{القطع}", parts)
        .replace("{السيارة}", vehicle)
        .replace("{المحرك}", engine)
        .replace("{الطلب}", orderInquiryText(order))
    if (!hasParts && parts.isNotBlank()) out = out.trimEnd() + "\n" + parts
    if (!hasVehicle) {
        val engineText = if (engine != "غير محدد") " · المحرك: $engine" else ""
        out = out.trimEnd() + "\nالسيارة: $vehicle$engineText"
    }
    return out.trim()
}

/**
 * Maps the priced offers onto the order's parts (when a merchant quoted specific parts).
 * A single-part order or an offer without a part name maps to the only part; multi-part
 * orders rely on the part name / note returned by the AI extraction.
 */
fun applyOffersToParts(parts: List<PartLine>, offers: List<Offer>): List<PartLine> {
    val updated = parts.toMutableList()
    offers.forEach { offer ->
        if (offer.basePrice <= 0) return@forEach
        val noteNorm = normalizeArabic(offer.partName)
        if (noteNorm.isBlank()) {
            if (updated.size == 1) {
                val p = updated[0]
                if (p.basePrice == null || offer.basePrice < p.basePrice!!) {
                    updated[0] = p.copy(basePrice = offer.basePrice)
                }
            }
            return@forEach
        }
        var idx = updated.indexOfFirst { part ->
            val pn = normalizeArabic(part.name)
            pn.isNotBlank() && (pn == noteNorm || pn.contains(noteNorm) || noteNorm.contains(pn))
        }
        if (idx < 0) {
            idx = updated.indexOfFirst { part ->
                val pn = normalizeArabic(part.name)
                pn.split(' ').any { it.length >= 3 && noteNorm.contains(it) }
            }
        }
        if (idx >= 0) {
            val p = updated[idx]
            if (p.basePrice == null || offer.basePrice < p.basePrice!!) {
                updated[idx] = p.copy(basePrice = offer.basePrice)
            }
        }
    }
    return updated
}
