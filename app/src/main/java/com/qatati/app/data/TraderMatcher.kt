package com.qatati.app.data

const val CATEGORY_WHOLESALE = "wholesale"
const val CATEGORY_RETAIL = "retail"
const val CATEGORY_DISMANTLE = "dismantle"

const val BRAND_TOYOTA = "toyota"
const val BRAND_HYUNDAI_KIA = "hyundai_kia"

val CATEGORY_LABELS: LinkedHashMap<String, String> = linkedMapOf(
    CATEGORY_WHOLESALE to "جملة",
    CATEGORY_RETAIL to "تجزئة",
    CATEGORY_DISMANTLE to "تشليح",
)

val BRAND_LABELS: LinkedHashMap<String, String> = linkedMapOf(
    BRAND_TOYOTA to "تويوتا / لكزس",
    BRAND_HYUNDAI_KIA to "هيونداي / كيا",
)

val SPECIALTY_LABELS: LinkedHashMap<String, String> = linkedMapOf(
    "engine" to "ميكانيك ومحركات",
    "electrical" to "كهرباء وحساسات",
    "body" to "بودي وهيكل",
    "suspension" to "تعليق ومقصات",
    "brakes" to "فرامل",
    "cooling" to "تبريد وتكييف",
    "filters" to "فلاتر وزيوت",
    "general" to "قطع عامة",
)

fun categoryLabel(category: String): String = CATEGORY_LABELS[category] ?: "تجزئة"

fun brandLabel(brand: String): String = BRAND_LABELS[brand] ?: brand

fun specialtyLabel(key: String): String = SPECIALTY_LABELS[key] ?: key

data class OrderNeeds(
    val brand: String?,
    val specialties: Set<String>,
    val hasDismantleCue: Boolean,
)

data class SupplierMatch(
    val supplier: Supplier,
    val score: Int,
    val reasons: List<String>,
)

/**
 * Classifies customers' requested parts and traders so the order screen can surface
 * the traders whose category, car brands and specialties fit the requested parts.
 */
object TraderMatcher {

    private fun words(vararg parts: String): List<String> =
        parts.map { normalizeArabic(it) }.filter { it.isNotBlank() }

    private val TOYOTA_KEYS = words(
        "تويوتا", "تايوتا", "لكزس", "لكزز", "لكسس", "كامري", "كمرري",
        // الدارجة اليمنية "كرولا" وأشكال كتابة كورولا الشائعة
        "كرولا", "كورولا", "كورلا", "كوريلا", "كروله", "كوروله",
        "لاند", "لاندكروزر", "لاند كروزر", "هايلكس", "هايلوكس", "هايلوكس",
        "برادو", "راف فور", "رافور", "rav4", "افالون", "اوريون", "يارس", "هايس",
        "فورتشنر", "اف جي", "fj", "كراون", "فيكتوريا", "شاص", "تاكوما", "سيكويا",
        "هايلاندر", "تندرا", "تويوتا", "toyota", "corolla", "camry", "hilux", "lexus",
    )

    private val HYUNDAI_KIA_KEYS = words(
        "هيونداي", "هونداي", "هينداي", "هونداى", "كيا", "اكسنت", "النترا", "الينترا",
        "سوناتا", "توسان", "توسون", "سانتافي", "سنتافي", "سنترافي", "سبورتاج", "سيراتو",
        "ريو", "كادينزا", "ازيرا", "كريتا", "فيرنا", "فلوستر", "سول", "ستاركس", "بورتر",
        "كوبرا", "جينسس", "جينيسس", "بينقو", "بيكانتو", "i10", "i20", "i30", "hyundai", "kia",
    )

    private val ENGINE_KEYS = words(
        "مكينه", "مكينة", "محرك", "بستم", "بستون", "صباب", "وجيه", "جير", "قير",
        "كلتش", "كلاتش", "سير", "تايمن", "كرسي مكينه", "راس مكينه", "طرمبه زيت",
        "حذاف", "عمود كرنك", "فحمات مكينه",
    )

    private val ELECTRICAL_KEYS = words(
        "حساس", "حساسات", "كهرب", "كهرباء", "لمبه", "كشاف", "شمعه", "بطاريه", "دينمو",
        "سلف", "كمبيوتر", "abs", "سلك", "ضفيره", "فيش", "ريلي", "موتور مروحه",
    )

    private val BODY_KEYS = words(
        "باب", "ابواب", "رفرف", "كبوت", "صدام", "مرايه", "زجاج", "قزازه", "يد باب",
        "جلد باب", "دعاميه", "شبك", "سقف", "تنده", "حوض", "صندوق", "بودي", "كشاف", "شمعه",
    )

    private val SUSPENSION_KEYS = words(
        "مساعد", "مقص", "مقصات", "ذراع", "اذراع", "ركبه", "عكوس", "عكس", "رمان", "رمانه",
        "بيرنج", "ميزان", "ياي", "يايات", "سبرنق", "عمود توازن",
    )

    private val BRAKES_KEYS = words(
        "فحمات", "هوبات", "هوب", "فرامل", "طنابير", "طنبوره", "تيل",
    )

    private val COOLING_KEYS = words(
        "ثلاجه", "رديتر", "ديتر", "مروحه", "خرطوم", "تكييف", "مكيف", "كمبروسر",
        "بلف حراره", "قربه", "خزان ماء", "ماء رديتر",
    )

    private val FILTERS_KEYS = words(
        "فلتر", "فلاتر", "زيت", "صفايه", "بواجي", "بوجي",
    )

    private val SPECIALTY_KEYS: Map<String, List<String>> = linkedMapOf(
        "engine" to ENGINE_KEYS,
        "electrical" to ELECTRICAL_KEYS,
        "body" to BODY_KEYS,
        "suspension" to SUSPENSION_KEYS,
        "brakes" to BRAKES_KEYS,
        "cooling" to COOLING_KEYS,
        "filters" to FILTERS_KEYS,
    )

    private fun containsAny(normalizedText: String, keys: List<String>): Boolean =
        keys.any { normalizedText.contains(it) }

    fun detectBrands(text: String): Set<String> {
        val t = normalizeArabic(text)
        val out = LinkedHashSet<String>()
        if (containsAny(t, TOYOTA_KEYS)) out.add(BRAND_TOYOTA)
        if (containsAny(t, HYUNDAI_KIA_KEYS)) out.add(BRAND_HYUNDAI_KIA)
        return out
    }

    /** Detects part specialties from a list of part names; empty set means nothing recognized. */
    fun detectSpecialties(parts: List<String>, includeGeneralIfEmpty: Boolean = false): Set<String> {
        val out = LinkedHashSet<String>()
        parts.forEach { part ->
            val t = normalizeArabic(part)
            if (t.isBlank()) return@forEach
            SPECIALTY_KEYS.forEach { (key, keys) ->
                if (containsAny(t, keys)) out.add(key)
            }
        }
        if (out.isEmpty() && includeGeneralIfEmpty) out.add("general")
        return out
    }

    fun analyzeOrderNeeds(order: Order): OrderNeeds {
        val allText = order.vehicle + " " + order.parts.joinToString(" ") { it.name }
        val vehicleBrands = detectBrands(order.vehicle)
        val brands = if (vehicleBrands.isNotEmpty()) vehicleBrands else detectBrands(allText)
        val brand = when {
            brands.size == 1 -> brands.first()
            else -> null
        }
        val specs = detectSpecialties(order.parts.map { it.name }).ifEmpty { setOf("general") }
        val dismantleCue = "body" in specs || normalizeArabic(allText).contains("تشليح")
        return OrderNeeds(brand = brand, specialties = specs, hasDismantleCue = dismantleCue)
    }

    /**
     * Ranks traders for an order: must cover the car brand (when known), have a listed
     * specialty matching the requested parts (or be a general-parts supplier), with a
     * small bonus for wholesale and for dismantlers when body/dismantle parts are requested.
     */
    fun matchSuppliers(order: Order, suppliers: List<Supplier>, limit: Int = 50): List<SupplierMatch> {
        val needs = analyzeOrderNeeds(order)
        val out = ArrayList<SupplierMatch>()
        for (supplier in suppliers) {
            if (supplier.specialties.isEmpty()) continue
            if (needs.brand != null) {
                // Strict brand filtering: a Toyota order must never be offered to a Hyundai/Kia-only trader.
                // Brand-neutral suppliers (brands empty) remain eligible as general parts traders.
                if (supplier.brands.isNotEmpty() && needs.brand !in supplier.brands) continue
            } else {
                // Unknown/unsupported car brand: only brand-neutral (general) suppliers are safe;
                // branded traders of unrelated brands must not appear as suitable matches.
                if (supplier.brands.isNotEmpty()) continue
            }
            val supplierSpecs = supplier.specialties.toSet()
            val overlap = needs.specialties.filter { it != "general" && it in supplierSpecs }
            val hasGeneral = "general" in supplierSpecs
            if (overlap.isEmpty() && !hasGeneral) continue

            var score = 0
            val reasons = ArrayList<String>()
            if (needs.brand != null && needs.brand in supplier.brands) {
                score += 45
                reasons.add("سيارة مطابقة: ${brandLabel(needs.brand)}")
            } else if (needs.brand != null && supplier.brands.isEmpty()) {
                score += 15
                reasons.add("تاجر عام (بدون تخصيص علامة)")
            }
            if (overlap.isNotEmpty()) {
                score += 24 * overlap.size
                reasons.add("تخصص: " + overlap.joinToString("، ") { specialtyLabel(it) })
            }
            if (hasGeneral) {
                score += 10
                if (overlap.isEmpty()) reasons.add("قطع عامة")
            }
            if (supplier.category == CATEGORY_DISMANTLE && needs.hasDismantleCue) score += 18
            score += when (supplier.category) {
                CATEGORY_WHOLESALE -> 9
                CATEGORY_RETAIL -> 7
                CATEGORY_DISMANTLE -> 4
                else -> 0
            }
            if (supplier.phone.isNotBlank()) score += 3
            out.add(SupplierMatch(supplier = supplier, score = score, reasons = reasons))
        }
        return out.sortedWith(
            compareByDescending<SupplierMatch> { it.score }.thenBy { it.supplier.name }
        ).take(limit)
    }

    // ---------- Auto classification for phone-book imports / legacy migration ----------

    fun autoCategory(name: String): String {
        val t = normalizeArabic(name)
        if (t.contains("تشليح") || t.contains("تشاليح") || t.contains("مشلح")) return CATEGORY_DISMANTLE
        if (t.contains("جمله") || t.contains("لتجاره") || t.contains("تجاره") ||
            t.contains("موزع") || t.contains("وكيل") || t.contains("استيراد")
        ) return CATEGORY_WHOLESALE
        return CATEGORY_RETAIL
    }

    fun autoBrands(name: String): List<String> = detectBrands(name).toList()

    fun autoSpecialties(name: String): List<String> = detectSpecialties(listOf(name)).toList()

    fun legacyCategory(legacyType: String, tags: List<String>, name: String): String {
        val tagText = normalizeArabic(tags.joinToString(" "))
        if (legacyType == "used" || legacyType == "dismantle" ||
            tagText.contains("تشليح") || tagText.contains("مشلح")
        ) return CATEGORY_DISMANTLE
        return autoCategory(name)
    }

    /** Category/brands/specialties previously shipped with the 5 demo suppliers. */
    data class SeedDefaults(
        val category: String,
        val brands: List<String>,
        val specialties: List<String>,
    )

    private val SEED_BY_PHONE: Map<String, SeedDefaults> = mapOf(
        "967771111111" to SeedDefaults(
            CATEGORY_RETAIL,
            listOf(BRAND_HYUNDAI_KIA),
            listOf("electrical", "engine", "general"),
        ),
        "967772222222" to SeedDefaults(
            CATEGORY_DISMANTLE,
            listOf(BRAND_TOYOTA, BRAND_HYUNDAI_KIA),
            listOf("body", "engine", "electrical"),
        ),
        "967773333333" to SeedDefaults(
            CATEGORY_WHOLESALE,
            listOf(BRAND_HYUNDAI_KIA),
            listOf("general", "electrical", "engine"),
        ),
        "967774444444" to SeedDefaults(
            CATEGORY_DISMANTLE,
            listOf(BRAND_TOYOTA),
            listOf("body", "engine", "suspension"),
        ),
        "967775555555" to SeedDefaults(
            CATEGORY_WHOLESALE,
            listOf(BRAND_HYUNDAI_KIA, BRAND_TOYOTA),
            listOf("general", "engine", "brakes", "filters"),
        ),
    )

    fun seedDefaultsForPhone(phone: String): SeedDefaults? = SEED_BY_PHONE[phone]
}
