package com.qatati.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL

object AiClient {

    /** Tests an OpenAI-compatible provider by calling GET {baseUrl}/models. */
    fun testConnection(baseUrl: String, apiKey: String): String {
        return try {
            val cleanBase = baseUrl.trim().trimEnd('/')
            if (cleanBase.isBlank()) return "أدخل Base URL أولاً"
            val conn = (URL("$cleanBase/models").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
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
        if (apiKey.isBlank()) return Result.failure(Exception("أضف مفتاح API من الإعدادات"))
        if (model.isBlank()) return Result.failure(Exception("أدخل اسم الموديل في الإعدادات"))
        val system = """
            أنت محلل طلبات قطع غيار سيارات في اليمن. استخرج من رسالة العميل بيانات الطلب وأعد JSON فقط دون أي نص إضافي.
            المفاتيح المطلوبة:
            - "customerName": اسم العميل إن ذُكر وإلا سلسلة فارغة.
            - "vehicle": نوع السيارة والموديل إن ذُكرا (مثال: "سانتافي 2001") وإلا سلسلة فارغة.
            - "engine": سعة أو نوع المحرك إن ذُكر وإلا سلسلة فارغة.
            - "parts": مصفوفة نصوص بأسماء قطع الغيار المطلوبة كما كتبها العميل، كل قطعة عنصر مستقل.
            لا تخترع قطعاً غير مذكورة، ولا تضف أسعاراً.
        """.trimIndent()
        return chat(baseUrl, apiKey, model, system, message).mapCatching { content ->
            val json = extractJsonObject(content)
            val o = JSONObject(json)
            val parts = mutableListOf<String>()
            val arr = o.optJSONArray("parts")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.opt(i)
                    val name = when (item) {
                        is JSONObject -> item.optString("name").ifBlank { item.optString("desc") }
                        is String -> item
                        else -> item?.toString().orEmpty()
                    }.trim()
                    if (name.isNotBlank()) parts.add(name.take(160))
                }
            }
            if (parts.isEmpty()) throw IllegalStateException("لم يتم استخراج قطع من الرسالة")
            ParsedOrder(
                customerName = o.optString("customerName").trim().takeIf { it.isNotBlank() },
                vehicle = o.optString("vehicle").trim().take(80),
                engine = o.optString("engine").trim().take(80),
                parts = parts.take(40),
            )
        }
    }

    private fun extractJsonObject(content: String): String {
        var text = content.trim()
        if (text.startsWith("```")) {
            text = text.removePrefix("```json").removePrefix("```").trim()
            if (text.endsWith("```")) text = text.removeSuffix("```").trim()
        }
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) throw IllegalStateException("رد الموديل ليس JSON صالحاً")
        return text.substring(start, end + 1)
    }

    /**
     * Sends a chat completion to an OpenAI-compatible provider.
     * Returns the assistant text on success.
     */
    fun chat(baseUrl: String, apiKey: String, model: String, system: String, user: String): Result<String> {
        return try {
            val cleanBase = baseUrl.trim().trimEnd('/')
            val conn = (URL("$cleanBase/chat/completions").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 45_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                if (apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            }
            val payload = JSONObject()
                .put("model", model.trim())
                .put("temperature", 0.2)
                .put(
                    "messages",
                    JSONArray()
                        .put(JSONObject().put("role", "system").put("content", system))
                        .put(JSONObject().put("role", "user").put("content", user))
                )
                .put("response_format", JSONObject().put("type", "json_object"))
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use(BufferedReader::readText).orEmpty()
            conn.disconnect()
            if (code !in 200..299) {
                Result.failure(Exception("HTTP $code: ${body.take(160)}"))
            } else {
                val choices = JSONObject(body).optJSONArray("choices")
                val content = choices?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
                if (content.isNullOrBlank()) Result.failure(Exception("لم يرجع المزود أي نص"))
                else Result.success(content)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
