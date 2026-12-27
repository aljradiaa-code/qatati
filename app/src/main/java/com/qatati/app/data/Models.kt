package com.qatati.app.data

import java.util.Locale
import kotlin.math.roundToLong

const val PROFIT_PERCENT = 15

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
    val workStart: String = "08:00",
    val workEnd: String = "21:00",
    val emergencyStopped: Boolean = false,
    /** Yemeni Rial per 1 Saudi Riyal — used when importing trader Excel / PDF price sheets. */
    val sarToYerRate: Double = 140.2,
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
    "searching" -> "جاري البحث"
    "ready" -> "جاهز للرد"
    "sent" -> "تم الإرسال"
    else -> "جاري البحث"
}

fun statusProgress(status: String): Float = when (status) {
    "new" -> 0.18f
    "searching" -> 0.62f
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
