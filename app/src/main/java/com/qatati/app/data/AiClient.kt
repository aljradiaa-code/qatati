package com.qatati.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale
import kotlin.math.roundToLong

/**
 * OpenAI-compatible AI client tuned for slow / rate-limited free models:
 * - concise prompts + capped max_tokens (a reasoning model finishes much faster),
 * - automatic retry with backoff on 429/5xx/network hiccups and on truncated JSON,
 * - a small in-memory LRU cache so repeated views/re-generations are instant,
 * - every result validated; callers fall back to local deterministic logic when it fails.
 */
object AiClient {

    private const val FORBIDDEN_REPLY_WORDS = "توصيل|ضمان|شحن|تامين|تأمين|ر\\.س|ريال سعودي|دولار|\\$"
    private val forbiddenReplyRegex = Regex(FORBIDDEN_REPLY_WORDS)

    private val cache = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 16
    }

    /** Tests an OpenAI-compatible provider by calling GET {baseUrl}/models. */
    fun testConnection(baseUrl: String, apiKey: String): String {
        return try {
            val cleanBase = baseUrl.trim().trimEnd('/')
            if (cleanBase.isBlank()) return "أدخل Base URL أولاً"
            val conn = (URL("$cleanBase/models").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                if (apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use(BufferedReader::readText).orEmpty()
            conn.disconnect()
            if (code in 200..299) {
                "الاتصال ناجح ✓"
            } else {
                val detail = body.take(120).replace("\n", " ")
                "فشل الاتصال (HTTP $code) ${detail.orEmpty()}".trim()
            }
        } catch (e: Exception) {
            "فشل الاتصال: ${e.message ?: "تحقق من الشبكة أو العنوان"}"
        }
    }

    // ---------- Low-level chat with retries / truncation recovery / cache ----------

    private fun apiErrorDetail(body: String, code: Int): String {
        val msg = runCatching {
            val o = JSONObject(body)
            o.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: o.optString("message").takeIf { it.isNotBlank() }
        }.getOrNull()
        return when {
            code == 429 || (msg != null && (msg.contains("capacity", true) || msg.contains("overloaded", true))) ->
                "المزود مزدحم مؤقتاً (HTTP $code) — أعد المحاولة"
            msg != null -> "HTTP $code: ${msg.take(120)}"
            else -> "HTTP $code: ${body.take(100)}"
        }
    }

    fun rawChat(
        baseUrl: String,
        apiKey: String,
        model: String,
        system: String,
        user: String,
        maxTokens: Int = 600,
        jsonMode: Boolean = true,
        temperature: Double = 0.1,
    ): Result<String> {
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank()) return Result.failure(Exception("أدخل Base URL في الإعدادات"))
        if (apiKey.isBlank()) return Result.failure(Exception("أضف مفتاح API من الإعدادات"))
        if (model.isBlank()) return Result.failure(Exception("أدخل اسم الموديل في الإعدادات"))

        val cacheKey = "$cleanBase|${model.trim()}|$jsonMode|$maxTokens|$temperature|$system|$user"
        synchronized(cache) { cache[cacheKey]?.let { return Result.success(it) } }

        var currentMax = maxTokens.coerceIn(120, 2000)
        var truncationRetried = false
        var attempt = 0
        var lastError = "تعذر الاتصال بالمزود"

        while (attempt < 3) {
            attempt++
            val payload = JSONObject()
                .put("model", model.trim())
                .put("temperature", temperature)
                .put("max_tokens", currentMax)
                .put(
                    "messages",
                    JSONArray()
                        .put(JSONObject().put("role", "system").put("content", system))
                        .put(JSONObject().put("role", "user").put("content", user))
                )
            if (jsonMode) payload.put("response_format", JSONObject().put("type", "json_object"))
            try {
                val conn = (URL("$cleanBase/chat/completions").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 12_000
                    readTimeout = 40_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
                }
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.use(BufferedReader::readText).orEmpty()
                conn.disconnect()

                if (code !in 200..299) {
                    lastError = apiErrorDetail(body, code)
                    val retryable = code == 429 || code in 500..599
                    if (retryable && attempt < 3) {
                        Thread.sleep(if (code == 429) 500L * attempt else 900L)
                        continue
                    }
                    return Result.failure(Exception(lastError))
                }

                val root = JSONObject(body)
                val choice = root.optJSONArray("choices")?.optJSONObject(0)
                val content = choice?.optJSONObject("message")?.optString("content").orEmpty().trim()
                val finish = choice?.optString("finish_reason")

                if (finish == "length" && !truncationRetried && currentMax < 1800) {
                    // Reasoning models sometimes spend the budget thinking; retry once with more room.
                    truncationRetried = true
                    currentMax = (currentMax * 2).coerceAtMost(2000)
                    attempt--
                    continue
                }
                if (content.isBlank()) {
                    lastError = "لم يرجع المزود أي نص (قد تكون الاستجابة مقتطعة)"
                    if (attempt < 3) continue
                    return Result.failure(Exception(lastError))
                }
                synchronized(cache) { cache[cacheKey] = content }
                return Result.success(content)
            } catch (e: Exception) {
                lastError = when (e) {
                    is SocketTimeoutException -> "انتهت مهلة انتظار المزود"
                    is UnknownHostException -> "تعذر الاتصال بالإنترنت"
                    else -> e.message ?: "خطأ في الاتصال"
                }
                if (attempt < 3) {
                    Thread.sleep(400L * attempt)
                    continue
                }
                return Result.failure(Exception(lastError))
            }
        }
        return Result.failure(Exception(lastError))
    }

    // ---------- JSON helpers ----------

    private fun stripFences(content: String): String {
        var text = content.trim()
        if (text.startsWith("```")) {
            text = text.removePrefix("```json").removePrefix("```JSON").removePrefix("```").trim()
            if (text.endsWith("```")) text = text.removeSuffix("```").trim()
        }
        return text
    }

    private fun extractJsonObject(content: String): String {
        val text = stripFences(content)
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) throw IllegalStateException("رد الموديل ليس JSON صالحاً")
        return text.substring(start, end + 1)
    }

    private fun extractTopLevelArray(content: String): JSONArray? {
        val text = stripFences(content)
        if (!text.startsWith("[")) return null
        val end = text.lastIndexOf(']')
        if (end <= 0) return null
        return runCatching { JSONArray(text.substring(0, end + 1)) }.getOrNull()
    }

    private fun firstNonBlank(o: JSONObject, vararg keys: String): String {
        for (k in keys) {
            if (!o.has(k) || o.isNull(k)) continue
            val v = o.optString(k, "").trim()
            if (v.isNotBlank()) return v
        }
        return ""
    }

    /** Reads a field that may be a string, number, JSON object (make/model/year) or array. */
    private fun valueAsText(o: JSONObject, vararg keys: String): String {
        for (k in keys) {
            if (!o.has(k) || o.isNull(k)) continue
            val text = when (val v = o.opt(k)) {
                is JSONObject -> listOf("make", "model", "year", "name", "type")
                    .mapNotNull { key -> v.optString(key).takeIf { s -> s.isNotBlank() } }
                    .joinToString(" ").trim()
                is JSONArray -> (0 until v.length())
                    .mapNotNull { i -> v.opt(i)?.toString()?.takeIf { it.isNotBlank() } }
                    .joinToString(" ").trim()
                else -> v?.toString()?.trim().orEmpty()
            }
            if (text.isNotBlank()) return text
        }
        return ""
    }

    private fun parseAmount(raw: String): Long? {
        var cleaned = raw.trim().replace(",", "").replace("٬", "")
        cleaned = cleaned.filter { it.isDigit() || it == '.' }
        if (cleaned.isBlank()) return null
        if (cleaned.count { it == '.' } > 1) return cleaned.substringBefore('.').toLongOrNull()
        return cleaned.toDoubleOrNull()?.roundToLong()
    }

    // ---------- 1) Customer message → order ----------

    /**
     * Asks the configured model to extract a car-parts order (customer, vehicle, engine, parts)
     * from a free-text customer message. Returns parsed fields or a failure with a readable reason.
     */
    fun parseOrder(
        baseUrl: String,
        apiKey: String,
        model: String,
        message: String,
    ): Result<ParsedOrder> {
        val system =
            "استخرج طلب قطع الغيار من رسالة العميل. أعد JSON فقط بهذه المفاتيح:\n" +
                "{\"customerName\":\"اسم العميل أو \\\"\\\"\",\"vehicle\":\"نوع السيارة والموديل أو \\\"\\\"\"," +
                "\"engine\":\"المحرك أو \\\"\\\"\",\"parts\":[\"اسم كل قطعة مطلوبة كما وردت\"]}\n" +
                "لا تخترع قطعاً غير مذكورة ولا تضف أسعاراً. كل قطعة عنصر مستقل في parts."
        return rawChat(
            baseUrl, apiKey, model, system, message.take(2000),
            maxTokens = 420, jsonMode = true, temperature = 0.1,
        ).mapCatching { content ->
            val o = JSONObject(extractJsonObject(content))
            val parts = mutableListOf<String>()
            val arr = o.optJSONArray("parts")
                ?: o.optJSONArray("requested_parts")
                ?: o.optJSONArray("items")
                ?: o.optJSONArray("partNames")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.opt(i)
                    val name = when (item) {
                        is JSONObject -> firstNonBlank(item, "name", "desc", "description", "part", "item")
                        is String -> item
                        else -> item?.toString().orEmpty()
                    }.trim().trim('•', '-', '*', ' ', '"')
                    if (name.isNotBlank() && parts.none { it.equals(name, ignoreCase = true) }) {
                        parts.add(name.take(160))
                    }
                }
            }
            if (parts.isEmpty()) throw IllegalStateException("لم يتم استخراج قطع من الرسالة")
            ParsedOrder(
                customerName = firstNonBlank(o, "customerName", "customer_name", "name")
                    .takeIf { it.isNotBlank() }?.take(80),
                vehicle = valueAsText(o, "vehicle", "car", "vehicle_model").take(100),
                engine = valueAsText(o, "engine").take(80),
                parts = parts.take(40),
            )
        }
    }

    // ---------- 2) AI-phrased customer reply (validated against the strict pricing rules) ----------

    /**
     * Generates the customer reply text with the AI, then validates it strictly:
     * every part must be on its own line next to its exact YER price, the total must be
     * present, and delivery/warranty words or other currencies are rejected.
     * Throws with a readable reason when the model output violates the rules, so the
     * caller can fall back to the deterministic template.
     */
    fun generateReply(
        baseUrl: String,
        apiKey: String,
        model: String,
        customerName: String,
        vehicle: String,
        parts: List<Pair<String, String>>,
        totalText: String,
    ): Result<String> {
        if (parts.isEmpty()) return Result.failure(Exception("لا توجد أسعار للرد عليها"))
        val system = """
            أنت تكتب رد واتساب قصيراً بالعربية لعميل محل قطع غيار سيارات في اليمن.
            القواعد الإلزامية:
            1) اذكر كل قطعة في سطر مستقل مع سعرها بجانبها بنفس اسم القطعة ونص السعر المعطيين.
            2) العملة الوحيدة هي الريال اليمني واكتب بعد كل سعر "ر.ي".
            3) اذكر الإجمالي في سطر أخير بنفس القيمة المعطاة وبعبارة "الإجمالي".
            4) ممنوع تماماً ذكر التوصيل أو الشحن أو الضمان أو أي عملة أخرى.
            5) لا تغيّر الأسعار أو أسماء القطع ولا تخترع قطعاً. ابدأ بترحيب قصير باسم العميل.
            أعد نص الرد فقط دون أي شرح أو markdown.
        """.trimIndent()
        val payload = JSONObject()
            .put("customerName", customerName.ifBlank { "العميل" })
            .put("vehicle", vehicle)
            .put(
                "parts",
                JSONArray().apply {
                    parts.forEach { (name, price) ->
                        put(JSONObject().put("name", name).put("price", price))
                    }
                }
            )
            .put("total", totalText)
        return rawChat(
            baseUrl, apiKey, model, system, payload.toString(),
            maxTokens = 520, jsonMode = false, temperature = 0.2,
        ).mapCatching { content -> validateReply(content, parts, totalText) }
    }

    fun validateReply(reply: String, parts: List<Pair<String, String>>, totalText: String): String {
        val text = stripFences(reply).trim()
        if (text.length < 12) throw IllegalStateException("رد الذكاء الاصطناعي قصير جداً")
        if (text.length > 2500) throw IllegalStateException("رد الذكاء الاصطناعي طويل جداً")
        val normalized = normalizeArabic(text)
        if (forbiddenReplyRegex.containsMatchIn(normalized)) {
            throw IllegalStateException("الرد خالف قواعد العملة أو ذكر التوصيل/الضمان")
        }
        val lines = text.lines().map { normalizeArabic(it) }.filter { it.isNotBlank() }
        fun digits(s: String) = s.filter { it.isDigit() }
        for ((name, price) in parts) {
            val normName = normalizeArabic(name)
            val keyWords = normName.split(' ').filter { it.length >= 4 }
            val priceDigits = digits(price)
            if (priceDigits.isBlank()) continue
            val ok = lines.any { line ->
                val nameOk = line.contains(normName) || (keyWords.isNotEmpty() && keyWords.all { line.contains(it) })
                nameOk && digits(line).contains(priceDigits) &&
                    (line.contains("ر.ي") || line.contains("ريال"))
            }
            if (!ok) throw IllegalStateException("لم يلتزم الرد بسطر مستقل لكل قطعة مع سعرها")
        }
        val totalDigits = digits(totalText)
        val totalOk = lines.any { line ->
            (line.contains("الاجمالي") || line.contains("المجموع")) && digits(line).contains(totalDigits)
        }
        if (!totalOk) throw IllegalStateException("لم يذكر الرد الإجمالي الصحيح")
        if (!normalized.contains("ر.ي")) throw IllegalStateException("الرد لا يذكر الريال اليمني")
        return text
    }

    // ---------- 3) Trader offer messages → structured offers ----------

    fun parseOffers(
        baseUrl: String,
        apiKey: String,
        model: String,
        messageText: String,
        sarToYerRate: Double = 140.2,
    ): Result<List<ParsedOffer>> {
        if (messageText.isBlank()) return Result.failure(Exception("الصق رسالة/رسائل التجار أولاً"))
        val rateText = String.format(Locale.US, "%.2f", if (sarToYerRate > 0) sarToYerRate else 140.2)
        val system = """
            أنت تستخرج عروض أسعار التجار من رسائل واتساب لمحل قطع غيار سيارات في اليمن.
            أعد JSON فقط بهذا الشكل:
            {"offers":[{"traderName":"اسم التاجر","traderPhone":"","price":0,"condition":"جديد/تشليح/أصلي/تجاري","city":"","note":""}]}
            القواعد:
            - price رقم صحيح بالريال اليمني كما ذكره التاجر.
            - إذا ذكر التاجر أسعاراً لعدة قطع، أعد عنصراً مستقلاً لكل قطعة مع اسم القطعة في note وسعرها في price.
            - إذا ذكر سعراً إجمالياً واحداً فقط دون تفصيل، أعد عنصراً واحداً بسعر الإجمالي واترك note فارغاً.
            - إذا ذكر التاجر السعر بالريال السعودي فحوّله إلى الريال اليمني بضربه في $rateText.
            - traderName مطلوب لكل عرض؛ إن لم يظهر الاسم استخدم "تاجر واتساب".
            - لا تخترع عروضاً أو أسعاراً غير موجودة. إن لم توجد أسعار أعد {"offers":[]}.
        """.trimIndent()
        return rawChat(
            baseUrl, apiKey, model, system, messageText.take(4000),
            maxTokens = 700, jsonMode = true, temperature = 0.1,
        ).mapCatching { content ->
            val arr = extractTopLevelArray(content) ?: run {
                val o = JSONObject(extractJsonObject(content))
                o.optJSONArray("offers") ?: o.optJSONArray("data") ?: JSONArray()
            }
            val offers = ArrayList<ParsedOffer>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val name = valueAsText(item, "traderName", "trader_name", "name", "trader")
                    .trim().ifBlank { "تاجر واتساب" }.take(80)
                val price = parseAmount(valueAsText(item, "price", "basePrice", "amount", "total"))
                if (price == null || price <= 0) continue
                val phone = valueAsText(item, "traderPhone", "phone", "trader_phone")
                    .filter { it.isDigit() || it == '+' }
                offers.add(
                    ParsedOffer(
                        traderName = name,
                        traderPhone = phone,
                        basePrice = price,
                        condition = valueAsText(item, "condition", "status").trim().ifBlank { "—" }.take(30),
                        city = valueAsText(item, "city", "location").trim().ifBlank { "—" }.take(40),
                        note = valueAsText(item, "note", "part", "partName", "item").trim().take(120),
                    )
                )
                if (offers.size >= 20) break
            }
            if (offers.isEmpty()) throw IllegalStateException("لم يتم العثور على عروض بأسعار في النص")
            offers
        }
    }

    // ---------- 4) AI offer analysis ----------

    fun analyzeOffers(
        baseUrl: String,
        apiKey: String,
        model: String,
        order: Order,
        offers: List<Offer>,
    ): Result<String> {
        if (offers.isEmpty()) return Result.failure(Exception("لا توجد عروض لتحليلها"))
        val system = """
            أنت محلل عروض تجار قطع الغيار لمحل في اليمن. العملة هي الريال اليمني، والأسعار المعطاة أسعار تجار قبل إضافة ربح المحل 15%.
            أعد JSON فقط بهذا الشكل:
            {"bestTrader":"اسم التاجر صاحب أفضل عرض","bestPrice":0,"summary":"تحليل موجز من جملتين إلى ثلاث","recommendation":"توصية عملية قصيرة"}
            - قارن العروض حسب أقل سعر وأفضل قيمة، واذكر الفرق بين الأفضل والأعلى إن وُجد.
            - لا تذكر التوصيل أو الشحن أو الضمان أو أي عملة غير الريال اليمني.
        """.trimIndent()
        val payload = JSONObject().apply {
            put(
                "request",
                JSONObject()
                    .put("vehicle", order.vehicle)
                    .put("parts", JSONArray(order.parts.map { it.name }))
            )
            put(
                "offers",
                JSONArray().apply {
                    offers.forEach { o ->
                        put(
                            JSONObject()
                                .put("traderName", o.traderName)
                                .put("price", o.basePrice)
                                .put("condition", o.condition)
                                .put("city", o.city)
                        )
                    }
                }
            )
        }
        return rawChat(
            baseUrl, apiKey, model, system, payload.toString(),
            maxTokens = 460, jsonMode = true, temperature = 0.2,
        ).mapCatching { content ->
            val o = JSONObject(extractJsonObject(content))
            val summary = valueAsText(o, "summary", "analysis").trim()
            val recommendation = valueAsText(o, "recommendation", "advice").trim()
            if (summary.length < 10) throw IllegalStateException("تحليل العروض غير مكتمل")
            if (forbiddenReplyRegex.containsMatchIn(normalizeArabic("$summary $recommendation"))) {
                throw IllegalStateException("التحليل خالف قواعد العملة")
            }
            // The best offer header is computed locally so the price is always exact.
            val best = offers.minByOrNull { it.basePrice }!!
            buildString {
                append("أفضل عرض: ${best.traderName} — ${formatYer(customerPrice(best.basePrice))} للعميل ")
                append("(سعر التاجر ${formatNumber(best.basePrice)} ر.ي)")
                append("\n")
                append(summary)
                if (recommendation.isNotBlank()) {
                    append("\nالتوصية: ")
                    append(recommendation)
                }
            }.take(1200)
        }
    }

    // ---------- 5) Smart inventory re-ranking ----------

    fun smartSearchInventory(
        baseUrl: String,
        apiKey: String,
        model: String,
        query: String,
        candidates: List<InventoryItem>,
    ): Result<Pair<List<Int>, String>> {
        if (query.isBlank()) return Result.failure(Exception("اكتب وصف القطعة أولاً"))
        if (candidates.isEmpty()) return Result.failure(Exception("لا توجد نتائج قريبة ليرتبها الذكاء الاصطناعي"))
        val system = """
            أنت محرك بحث ذكي في مخزون قطع غيار سيارات. أمامك طلب العميل وقائمة مرشحة من المخزون بصيغة: المعرف | رقم القطعة | الشركة | الوصف.
            اختر القطع الأكثر مطابقة للطلب (حتى 8) ولو اختلفت الصياغة أو الإملاء أو الترتيب، وأعد JSON فقط:
            {"ids":[1,2],"note":"سبب الاختيار بجملة عربية قصيرة"}
            استخدم المعرفات الرقمية الموجودة في القائمة فقط، ولا تخترع أصنافاً.
        """.trimIndent()
        val listText = candidates.joinToString("\n") {
            "${it.id} | ${it.code} | ${it.brand} | ${it.description.replace("\n", " ").take(110)}"
        }
        val user = "طلب العميل: ${query.take(220)}\nالمرشحون:\n$listText"
        return rawChat(
            baseUrl, apiKey, model, system, user,
            maxTokens = 280, jsonMode = true, temperature = 0.1,
        ).mapCatching { content ->
            val o = JSONObject(extractJsonObject(content))
            val arr = o.optJSONArray("ids") ?: o.optJSONArray("matches") ?: JSONArray()
            val validIds = candidates.map { it.id }.toSet()
            val ids = ArrayList<Int>()
            for (i in 0 until arr.length()) {
                val id = when (val v = arr.opt(i)) {
                    is Number -> v.toInt()
                    is String -> v.trim().toIntOrNull()
                    is JSONObject -> v.optInt("id", -1).takeIf { it > 0 }
                    else -> null
                }
                if (id != null && id in validIds && id !in ids) ids.add(id)
                if (ids.size >= 8) break
            }
            if (ids.isEmpty()) throw IllegalStateException("لم يختر الذكاء الاصطناعي نتائج مطابقة")
            val note = valueAsText(o, "note", "reason").trim().take(160)
                .ifBlank { "تم اختيار وترتيب النتائج الأقرب لطلبك." }
            ids to note
        }
    }
}
