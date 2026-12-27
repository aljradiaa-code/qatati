package com.qatati.app.data

import java.util.Locale
import kotlin.math.roundToLong

/**
 * Local (no-network) rules used to decide whether a WhatsApp notification is a parts
 * request, whether it includes the car type/model, and to parse simple merchant replies
 * when the AI provider is unavailable.
 */
object MessageClassifier {

    /** Part words that are specific enough to signal a parts request on their own. */
    private val SPECIFIC_PART_WORDS = listOf(
        "حساس", "حساسات", "مكينه", "مكين", "محرك", "جير", "قير", "فلتر", "فلاتر",
        "فحمات", "هوب", "هوبات", "مساعد", "مساعدات", "مقص", "مقصات", "رديتر", "ديتر",
        "ثلاجه", "باب", "ابواب", "رفرف", "كبوت", "صدام", "مرايه", "زجاج", "قزازه",
        "كشاف", "شمعه", "لمبه", "بطاريه", "دينمو", "سلف", "كمبروسر", "مكيف", "تكييف",
        "رمان", "رمانه", "عكس", "عكوس", "بواجي", "بوجي", "طرمبه", "سير", "كلتش",
        "كلاتش", "جنط", "جنوط", "كفر", "كفرات", "تيل", "فرامل", "خرطوم", "قربه",
        "ضفيره", "كمبيوتر", "صباب", "وجيه", "بستم", "بستون", "حذاف", "كرسي مكينه",
        "طقم", "دبة", "شكمان", "عادم", "اسطاب", "باك", "شبك", "تنده", "صندوق",
        "مروحه", "بلف", "سخان", "واير", "ريموت", "قفل", "مفتاح", "طبلون", "عداد",
    )

    /** Generic words that only signal an order when paired with a request cue. */
    private val GENERIC_PART_WORDS = listOf("قطعه", "قطع", "غيار", "غيارات", "اكسسوار")

    private val REQUEST_CUES = listOf(
        "ابغي", "ابغا", "ابي", "اريد", "مطلوب", "محتاج", "احتاج", "عندكم", "عندك",
        "متوفر", "متوفره", "بكم", "كم سعر", "سعر", "اسعار", "وفر", "طلب", "اطلب",
        "يبغى", "تبيع", "تبيعون", "ابحث", "دور", "عايز", "عاوز", "بغيت", "حق",
        "يوجد", "كاش", "ابحث", "شوف", "شوفوا", "احصل",
    )

    /** Car brands/models/years used to decide whether the vehicle is mentioned. */
    private val VEHICLE_WORDS = listOf(
        "تويوتا", "لكزس", "لكزز", "كامري", "كورولا", "كورلا", "هايلكس", "هايلوكس",
        "برادو", "راف فور", "رافور", "افالون", "يارس", "هايس", "فورتشنر", "اف جي",
        "كراون", "فيكتوريا", "لاند", "لاندكروزر", "هايلاندر", "سيكويا", "تندرا",
        "هيونداي", "هونداي", "كيا", "اكسنت", "النترا", "سوناتا", "توسان", "سانتافي",
        "سنتافي", "سنترافي", "سبورتاج", "سيراتو", "ريو", "كادينزا", "ازيرا", "كريتا",
        "فيرنا", "فلوستر", "سول", "ستاركس", "بورتر", "جينسس", "جينيسيس", "بينقو",
        "دينا", "بيكانتو", "سبورتاج", "نيسان", "صني", "التيما", "تيدا", "باترول",
        "مكسima", "صني", "شيفروليه", "اوبترا", "كروز", "سبارك", "افيو", "ماليبو",
        "فورد", "اكسبلورر", "تورس", "فوكس", "رينجر", "مازدا", "هوندا", "اكورد",
        "سيفيك", "جيلي", "امجراند", "كولوس", "كولراي", "داستر", "لوجان", "سانديرو",
        "سوزوكي", "سويفت", "فيتارا", "ميتسوبيشي", "لانسر", "باجيرو", "بيجو", "رينو",
        "بي ام", "مرسيدس", "اودي", "فولكس", "جولف", "سكودا", "سيراتو", "تيريوس",
        "بورش", "جيب", "رام", "دودج", "شارجر", "كريسلر", "لاند روفر", "رنج",
    )

    private val YEAR_REGEX = Regex("\\b(19[5-9]\\d|20[0-3]\\d)\\b")
    private val AMOUNT_REGEX = Regex("\\d[\\d,]{1,9}")

    /** Normalized text includes at least one specific part keyword. */
    private fun hasPartKeyword(normalized: String): Boolean {
        if (SPECIFIC_PART_WORDS.any { normalized.contains(it) }) return true
        return GENERIC_PART_WORDS.any { normalized.contains(it) }
    }

    /** True when the message looks like a customer asking for car parts. */
    fun isPartsRequest(text: String): Boolean {
        val t = normalizeArabic(text)
        if (t.length < 3) return false
        val hasCue = REQUEST_CUES.any { t.contains(it) }
        val isQuestion = text.contains('?') || text.contains('؟')
        val specific = SPECIFIC_PART_WORDS.any { t.contains(it) }
        if (specific) {
            // A bare part word is only an order when paired with a request cue, a question,
            // or a short vehicle-specific line such as "حساس كامري 2015" (not normal chatter).
            if (hasCue || isQuestion) return true
            val words = t.split(' ').count { it.isNotBlank() }
            return words <= 6 && hasVehicleInfo(text)
        }
        val generic = GENERIC_PART_WORDS.any { t.contains(it) }
        return generic && (hasCue || isQuestion)
    }

    /** True when the text mentions a car brand/model or a model year. */
    fun hasVehicleInfo(text: String): Boolean {
        val t = normalizeArabic(text)
        if (t.isBlank()) return false
        if (YEAR_REGEX.containsMatchIn(t)) return true
        if (VEHICLE_WORDS.any { t.contains(it) }) return true
        return TraderMatcher.detectBrands(text).isNotEmpty()
    }

    /** Best-effort local extraction of the vehicle phrase when the AI is unavailable. */
    fun localVehicle(text: String): String {
        val t = normalizeArabic(text)
        val found = ArrayList<String>()
        val year = YEAR_REGEX.find(t)?.value
        VEHICLE_WORDS.firstOrNull { t.contains(it) }?.let { found.add(it) }
        if (year != null) found.add(year)
        if (found.isEmpty()) {
            val brand = TraderMatcher.detectBrands(text).firstOrNull()
            if (brand != null) found.add(brandLabel(brand))
        }
        return found.joinToString(" ").trim()
    }

    /** True when a merchant message contains a price/number (used to route replies to offers). */
    fun containsPriceAmount(text: String): Boolean {
        val t = normalizeArabic(text)
        return AMOUNT_REGEX.findAll(t).any { m ->
            val digits = m.value.filter { it.isDigit() }
            digits.length >= 2 && (digits.toLongOrNull() ?: 0L) >= 10L
        }
    }

    /**
     * Local fallback parser for a merchant's WhatsApp reply: picks the first reasonable
     * amount as the offer price and converts Saudi Riyal mentions using the saved rate.
     */
    fun localOffers(
        text: String,
        traderName: String,
        traderPhone: String,
        sarToYerRate: Double,
    ): List<ParsedOffer> {
        val t = normalizeArabic(text)
        val numbers = AMOUNT_REGEX.findAll(t)
            .map { it.value.filter { c -> c.isDigit() }.toLongOrNull() }
            .filterNotNull()
            .filter { it in 100L..99_999_999L }
            .toList()
        if (numbers.isEmpty()) return emptyList()
        var price = numbers.first()
        val isSar = t.contains("سعودي") || t.contains("ر.س") || t.contains("rs") || t.contains("sar")
        if (isSar) {
            val rate = if (sarToYerRate > 0) sarToYerRate else 140.2
            price = (price * rate).roundToLong()
        }
        val condition = when {
            t.contains("تشليح") || t.contains("مستعمل") -> "تشليح"
            t.contains("اصلي") || t.contains("وكاله") -> "أصلي"
            t.contains("تجاري") || t.contains("كوري") || t.contains("صيني") -> "تجاري"
            else -> "—"
        }
        return listOf(
            ParsedOffer(
                traderName = traderName,
                traderPhone = traderPhone,
                basePrice = price,
                condition = condition,
                city = "—",
                note = "",
            )
        )
    }

    /** Customer-facing auto-reply text when the car type/model is missing. */
    fun missingVehicleReply(customerName: String): String {
        val name = customerName.trim().ifBlank { "العميل" }
        return MISSING_VEHICLE_REPLY.replace("{الاسم}", name)
    }

    /** Formatting helper kept here to avoid extra imports in callers. */
    fun formatTime(timestamp: Long): String =
        java.text.SimpleDateFormat("HH:mm", Locale.US).format(java.util.Date(timestamp))
}
