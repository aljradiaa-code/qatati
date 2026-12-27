package com.qatati.app.data

import android.content.Context
import com.qatati.app.automation.SendCoordinator
import com.qatati.app.util.findContactPhoneByName
import com.qatati.app.util.normalizePhone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ProcessSummary(
    val processed: Int = 0,
    val ordersCreated: Int = 0,
    val traderInquiries: Int = 0,
    val offersAdded: Int = 0,
    val autoReplies: Int = 0,
    val skipped: Int = 0,
    val notes: List<String> = emptyList(),
) {
    fun arabicSummary(): String {
        if (processed == 0 && notes.isEmpty()) return "لا توجد رسائل واتساب جديدة"
        val parts = ArrayList<String>()
        parts.add("تمت معالجة $processed رسالة")
        if (ordersCreated > 0) parts.add("طلبات جديدة: $ordersCreated")
        if (traderInquiries > 0) parts.add("استفسارات تلقائية للتجار: $traderInquiries")
        if (offersAdded > 0) parts.add("عروض مستخرجة: $offersAdded")
        if (autoReplies > 0) parts.add("ردود تلقائية للعملاء: $autoReplies")
        if (skipped > 0) parts.add("تم تجاهل: $skipped")
        return parts.joinToString(" · ")
    }
}

/**
 * End-to-end automatic pipeline for incoming WhatsApp notifications:
 *
 * 1. A merchant reply is routed to the active order → parsed into offers → parts priced →
 *    reply prepared (customer send stays manual).
 * 2. A customer parts request is parsed → checked against inventory → missing parts go to
 *    the best matching specialised merchants using each merchant's own template → messages
 *    are queued for automatic sending via WhatsApp.
 * 3. A parts request without car type/model gets an immediate automatic question asking for
 *    the car type and year of manufacture.
 * 4. Non-part messages are ignored.
 *
 * The whole inbox is processed under one lock so the notification service and the app's
 * refresh button can never process the same message twice.
 */
object AutomationEngine {

    private val lock = Any()

    /** Processes the whole local WhatsApp inbox once and returns a summary for the UI. */
    suspend fun processInbox(context: Context): ProcessSummary = withContext(Dispatchers.IO) {
        synchronized(lock) {
            try {
                processInboxLocked(context.applicationContext)
            } catch (e: Exception) {
                ProcessSummary(notes = listOf(e.message ?: "خطأ غير معروف"))
            }
        }
    }

    /** Fire-and-forget entry used by the notification listener (background thread). */
    fun processInboxAsync(context: Context) {
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                processInbox(app)
            } catch (_: Exception) {
                // never crash the listener
            }
            SendCoordinator.dispatchPending(app)
        }
    }

    private fun processInboxLocked(context: Context): ProcessSummary {
        val repo = AppRepository(context)
        val inbox = repo.readInbox()
        if (inbox.isEmpty()) return ProcessSummary()
        repo.clearInbox()

        val settings = repo.loadSettings()
        val canUseAi = settings.apiKey.isNotBlank() && settings.model.isNotBlank() &&
            !settings.emergencyStopped
        val suppliers = repo.loadSuppliers()
        val inventory = repo.loadInventory()
        val invIndex = InventorySearch.buildIndex(inventory)
        val orders = repo.loadOrders().toMutableList()
        val notes = ArrayList<String>()

        var ordersCreated = 0
        var traderInquiries = 0
        var offersAdded = 0
        var autoReplies = 0
        var skipped = 0
        var ordersChanged = false
        var nextId = (orders.maxOfOrNull { it.id } ?: 1041) + 1

        inbox.forEach { message ->
            val title = message.title.trim()
            val body = message.body.trim()
            if (body.isBlank()) return@forEach

            // 1) Reply from a known merchant → extract offers and update the active order.
            val supplier = findSupplier(suppliers, title)
            if (supplier != null) {
                if (!MessageClassifier.containsPriceAmount(body)) return@forEach
                // Route the merchant reply to the exact order this trader was asked about
                // (recorded when the inquiry was queued); fall back to the active order only
                // when no link exists (e.g. manually started inquiry).
                val linkedOrderId = repo.findOrderIdForTraderReply(supplier.phone, supplier.name)
                var targetIndex = if (linkedOrderId != null) {
                    orders.indexOfFirst {
                        it.id == linkedOrderId &&
                            it.status != "ignored" && it.status != "sent" && it.status != "waiting_vehicle"
                    }
                } else {
                    -1
                }
                if (targetIndex < 0) {
                    targetIndex = orders.indexOfFirst { it.status == "searching" || it.status == "new" }
                        .let { idx ->
                            if (idx >= 0) idx else orders.indexOfFirst {
                                it.status != "ignored" && it.status != "sent" && it.status != "waiting_vehicle"
                            }
                        }
                }
                if (targetIndex < 0) {
                    skipped++
                    return@forEach
                }
                val target = orders[targetIndex]
                val parsed = if (canUseAi) {
                    runCatching {
                        AiClient.parseOffers(
                            baseUrl = settings.baseUrl,
                            apiKey = settings.apiKey,
                            model = settings.model,
                            messageText = body,
                            sarToYerRate = settings.sarToYerRate,
                        ).getOrThrow()
                    }.getOrNull()
                } else {
                    null
                }
                val parsedOffers = parsed?.takeIf { it.isNotEmpty() } ?: run {
                    if (canUseAi) {
                        notes.add("تعذر تحليل رد ${supplier.name} بالذكاء — تم استخدام الاستخراج المحلي")
                    }
                    MessageClassifier.localOffers(
                        body,
                        supplier.name,
                        supplier.phone,
                        settings.sarToYerRate,
                        target.parts.map { it.name },
                    )
                }
                if (parsedOffers.isEmpty()) return@forEach

                val newOffers = parsedOffers.map { p ->
                    Offer(
                        traderName = p.traderName.ifBlank { supplier.name },
                        traderPhone = p.traderPhone.ifBlank { supplier.phone },
                        basePrice = p.basePrice,
                        condition = p.condition.ifBlank { "—" },
                        city = if (p.city.isNotBlank() && p.city != "—") p.city else supplier.city,
                        rating = supplier.rating,
                        response = supplier.response,
                        partName = p.note,
                    )
                }
                val merged = (target.offers + newOffers).distinctBy {
                    normalizeArabic(it.traderName) + "|" + it.basePrice + "|" + normalizeArabic(it.partName)
                }.sortedBy { it.basePrice }
                val added = merged.size - target.offers.size
                val pricedParts = applyOffersToParts(target.parts, merged)
                val ready = merged.isNotEmpty()
                val updated = target.copy(
                    offers = merged,
                    parts = pricedParts,
                    status = if (ready) "ready" else target.status,
                    traderCount = maxOf(target.traderCount, merged.size),
                    aiOfferAnalysis = null,
                )
                orders[targetIndex] = updated
                ordersChanged = true
                offersAdded += added
                repo.addCaptureEvent(
                    CaptureEvent.TYPE_OK,
                    "رد تاجر · ${supplier.name}",
                    "تم استخراج $added عرض وتجهيز الرد للعميل للطلب #${target.id} — الإرسال للعميل بانتظار تأكيدك.",
                )
                return@forEach
            }

            // 2) Customer message: only parts requests are captured.
            if (!settings.emergencyStopped && !MessageClassifier.isPartsRequest(body)) {
                skipped++
                return@forEach
            }
            if (settings.emergencyStopped) return@forEach

            val customerName = title.ifBlank { "عميل واتساب" }
            val customerPhone = resolveCustomerPhone(context, title)
            val aiParsed = if (canUseAi) {
                runCatching {
                    AiClient.parseOrder(
                        baseUrl = settings.baseUrl,
                        apiKey = settings.apiKey,
                        model = settings.model,
                        message = body,
                    ).getOrThrow()
                }.getOrNull()
            } else {
                null
            }
            val fallbackRaw = body.take(160)
            val rawPartNames = aiParsed?.parts?.takeIf { it.isNotEmpty() } ?: fallbackParts(fallbackRaw)
            val vehicle = extractVehicle(aiParsed, body)
            val engine = aiParsed?.engine?.takeIf { it.isNotBlank() } ?: "—"
            val parts = rawPartNames.map { PartLine(it) }

            val orderId = nextId++
            if (vehicle.isBlank()) {
                // Missing car type/model → reply automatically asking for type & year.
                val order = Order(
                    id = orderId,
                    customerName = customerName,
                    customerPhone = customerPhone,
                    timeLabel = "الآن",
                    vehicle = "غير محدد",
                    engine = engine,
                    message = body,
                    parts = parts,
                    offers = emptyList(),
                    status = "waiting_vehicle",
                    confidence = if (aiParsed != null) 90 else 70,
                    traderCount = 0,
                )
                val replyText = MessageClassifier.missingVehicleReply(customerName)
                val queued = repo.addPendingSend(
                    phone = customerPhone,
                    text = replyText,
                    kind = "customer_vehicle_question",
                    orderId = orderId,
                    recipientName = customerName,
                )
                orders.add(0, order)
                ordersChanged = true
                ordersCreated++
                if (queued != null) autoReplies++
                val detail = if (customerPhone.isBlank()) {
                    "طلب قطع بدون نوع السيارة — تعذر إرسال السؤال تلقائياً لأن رقم «$customerName» غير موجود في جهات الاتصال."
                } else {
                    "طلب قطع بدون نوع السيارة — تم تجهيز رد تلقائي: «ما نوع السيارة وسنة الصنع؟»"
                }
                repo.addCaptureEvent(CaptureEvent.TYPE_WARN, "طلب بدون نوع السيارة · $customerName", detail)
                if (customerPhone.isBlank()) notes.add(detail)
                return@forEach
            }

            // 3) Inventory check for every requested part.
            val checkedParts = parts.map { part ->
                val hit = InventorySearch.search(invIndex, part.name).firstOrNull()
                if (hit != null) part.copy(basePrice = hit.basePrice) else part
            }
            val missingParts = checkedParts.filter { it.basePrice == null }
            var order = Order(
                id = orderId,
                customerName = customerName,
                customerPhone = customerPhone,
                timeLabel = "الآن",
                vehicle = vehicle,
                engine = engine,
                message = body,
                parts = checkedParts,
                offers = emptyList(),
                status = if (missingParts.isEmpty()) "ready" else "searching",
                confidence = if (aiParsed != null) 96 else 70,
                traderCount = 0,
            )
            orders.add(0, order)
            ordersChanged = true
            ordersCreated++

            if (missingParts.isEmpty()) {
                repo.addCaptureEvent(
                    CaptureEvent.TYPE_OK,
                    "طلب جديد · $customerName",
                    "الطلب #$orderId: كل القطع (${checkedParts.size}) متوفرة في المخزون — تم تجهيز الرد تلقائياً للعميل.",
                )
                return@forEach
            }

            // 4) Choose matching specialised merchants for the missing parts and queue inquiries.
            val matchOrder = order.copy(parts = missingParts)
            val candidates = suppliers.filter { it.phone.isNotBlank() }
            val matches = TraderMatcher.matchSuppliers(
                order = matchOrder,
                suppliers = candidates,
                limit = settings.maxTraders.coerceAtLeast(1),
            )
            if (matches.isEmpty()) {
                repo.addCaptureEvent(
                    CaptureEvent.TYPE_WARN,
                    "طلب جديد · $customerName",
                    "الطلب #$orderId: ${missingParts.size} قطعة غير متوفرة في المخزون ولا يوجد تاجر مصنّف مطابق — صنّف التجار من تبويب «التجار».",
                )
                notes.add("لا يوجد تاجر متخصص مطابق للطلب #$orderId")
                return@forEach
            }

            var sent = 0
            var missingPhone = 0
            matches.forEach { match ->
                val s = match.supplier
                val msg = renderTraderTemplate(s.template, s.name, matchOrder)
                val queued = repo.addPendingSend(
                    phone = s.phone,
                    text = msg,
                    kind = "trader_inquiry",
                    orderId = orderId,
                    recipientName = s.name,
                )
                // Remember which order this trader was asked about even if the message was
                // already in the queue (duplicate prevention returns null).
                repo.recordTraderInquiry(s.phone, orderId, s.name)
                if (queued != null) {
                    sent++
                    traderInquiries++
                } else if (s.phone.isBlank()) {
                    missingPhone++
                }
            }
            order = order.copy(traderCount = sent)
            orders[orders.indexOfFirst { it.id == orderId }] = order
            val detail = buildString {
                append("الطلب #$orderId: ${checkedParts.size - missingParts.size} من ${checkedParts.size} متوفرة بالمخزون")
                if (missingParts.isNotEmpty()) {
                    append(" · ${missingParts.joinToString("، ") { it.name }.take(90)} غير متوفرة")
                }
                append(" → تم تجهيز ${sent} استفسار تلقائي للتجار المتخصصين")
                if (missingPhone > 0) append(" (تعذر تجهيز $missingPhone لغياب رقم الهاتف)")
            }
            repo.addCaptureEvent(
                CaptureEvent.TYPE_OK,
                "طلب جديد · $customerName",
                detail,
            )
        }

        if (ordersChanged) repo.saveOrders(orders)
        return ProcessSummary(
            processed = inbox.size,
            ordersCreated = ordersCreated,
            traderInquiries = traderInquiries,
            offersAdded = offersAdded,
            autoReplies = autoReplies,
            skipped = skipped,
            notes = notes,
        )
    }

    private fun findSupplier(suppliers: List<Supplier>, title: String): Supplier? {
        val normTitle = normalizeArabic(title)
        val digitsTitle = normalizePhone(title)
        if (normTitle.isBlank() && digitsTitle.isBlank()) return null
        return suppliers.firstOrNull { s ->
            val normName = normalizeArabic(s.name)
            val phone = normalizePhone(s.phone)
            (digitsTitle.length >= 7 && phone.isNotBlank() && phone == digitsTitle) ||
                (normName.length >= 3 && normTitle.length >= 3 &&
                    (normName == normTitle || normName.contains(normTitle) || normTitle.contains(normName)))
        }
    }

    private fun resolveCustomerPhone(context: Context, title: String): String {
        val digits = normalizePhone(title)
        if (digits.length >= 9 && title.count { it.isDigit() } >= 9) return digits
        return findContactPhoneByName(context, title)
    }

    private fun extractVehicle(parsed: ParsedOrder?, body: String): String {
        val fromAi = parsed?.vehicle?.trim().orEmpty()
        val local = MessageClassifier.localVehicle(body)
        val aiBad = fromAi.isBlank() ||
            normalizeArabic(fromAi) in setOf("غير محدد", "غير معروف", "غير مذكور", "لا يوجد")
        val aiHasVehicle = !aiBad && MessageClassifier.hasVehicleInfo(fromAi)
        if (!aiHasVehicle) return local.take(100)

        // The AI found a vehicle; make sure we never lose the locally detected brand/model.
        // Example: AI returns "كرولا" (unknown spelling) while the body also has "2005" → keep year;
        // or AI returns an odd phrase while the body clearly names a known car brand → prefer local.
        val aiBrands = TraderMatcher.detectBrands(fromAi)
        val bodyBrands = TraderMatcher.detectBrands(body)
        val localBrands = TraderMatcher.detectBrands(local)
        if (aiBrands.isEmpty() && (bodyBrands.isNotEmpty() || localBrands.isNotEmpty())) {
            return local.ifBlank { fromAi }.take(100)
        }
        val output = StringBuilder(fromAi)
        val normOut = normalizeArabic(fromAi)
        if (!YEAR_REGEX_LOCAL.containsMatchIn(normOut)) {
            val year = YEAR_REGEX_LOCAL.find(normalizeArabic(body))?.value
            if (year != null) output.append(' ').append(year)
        }
        return output.toString().trim().take(100)
    }

    private val YEAR_REGEX_LOCAL = Regex("\\b(19[5-9]\\d|20[0-3]\\d)\\b")

    /** Local fallback splitter used when AI is not configured or a request fails. */
    private fun fallbackParts(body: String): List<String> =
        body.split(Regex("[،,؛;\\n]+|\\s+و(?=\\S)"))
            .map { it.trim().trim('.', '!', '؟', '?') }
            .filter { it.length > 1 }
            .take(12)
            .ifEmpty { listOf(body.take(120)) }
}
