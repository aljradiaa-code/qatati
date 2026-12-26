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
