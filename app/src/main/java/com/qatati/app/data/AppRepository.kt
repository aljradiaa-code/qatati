package com.qatati.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class AppRepository(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("qatati_store", Context.MODE_PRIVATE)

    private companion object {
        const val SEED_VERSION = 2
    }

    private fun seedIsStale(): Boolean = prefs.getInt("seedVersion", 1) < SEED_VERSION

    private fun markSeedCurrent() {
        prefs.edit().putInt("seedVersion", SEED_VERSION).apply()
    }

    // ---------- Settings ----------

    fun loadSettings(): AppSettings {
        val raw = prefs.getString("settings", null) ?: return AppSettings()
        return try {
            val o = JSONObject(raw)
            AppSettings(
                baseUrl = o.optString("baseUrl", "https://api.openai.com/v1"),
                model = o.optString("model", "gpt-4.1-mini"),
                apiKey = o.optString("apiKey", ""),
                perContactMinutes = o.optInt("perContactMinutes", 5),
                globalPerMinute = o.optInt("globalPerMinute", 10),
                dailyLimit = o.optInt("dailyLimit", 200),
                maxTraders = o.optInt("maxTraders", 10),
                randomDelay = o.optBoolean("randomDelay", true),
                approveTraders = o.optBoolean("approveTraders", false),
                approveCustomer = o.optBoolean("approveCustomer", true),
                workStart = o.optString("workStart", "08:00"),
                workEnd = o.optString("workEnd", "21:00"),
                emergencyStopped = o.optBoolean("emergencyStopped", false),
            )
        } catch (_: Exception) {
            AppSettings()
        }
    }

    fun saveSettings(settings: AppSettings) {
        val o = JSONObject()
            .put("baseUrl", settings.baseUrl)
            .put("model", settings.model)
            .put("apiKey", settings.apiKey)
            .put("perContactMinutes", settings.perContactMinutes)
            .put("globalPerMinute", settings.globalPerMinute)
            .put("dailyLimit", settings.dailyLimit)
            .put("maxTraders", settings.maxTraders)
            .put("randomDelay", settings.randomDelay)
            .put("approveTraders", settings.approveTraders)
            .put("approveCustomer", settings.approveCustomer)
            .put("workStart", settings.workStart)
            .put("workEnd", settings.workEnd)
            .put("emergencyStopped", settings.emergencyStopped)
        prefs.edit().putString("settings", o.toString()).apply()
    }

    // ---------- Orders ----------

    fun loadOrders(): List<Order> {
        val raw = prefs.getString("orders", null)
        if (raw == null || seedIsStale()) {
            val seeded = seedOrders()
            saveOrders(seeded)
            markSeedCurrent()
            return seeded
        }
        return try {
            val arr = JSONArray(raw)
            val result = mutableListOf<Order>()
            for (i in 0 until arr.length()) result.add(parseOrder(arr.getJSONObject(i)))
            if (result.isEmpty()) seedOrders() else result
        } catch (_: Exception) {
            seedOrders()
        }
    }

    fun saveOrders(orders: List<Order>) {
        val arr = JSONArray()
        orders.forEach { arr.put(orderToJson(it)) }
        prefs.edit().putString("orders", arr.toString()).apply()
    }

    private fun orderToJson(order: Order): JSONObject {
        val parts = JSONArray()
        order.parts.forEach { part ->
            val p = JSONObject().put("name", part.name)
            if (part.basePrice != null) p.put("basePrice", part.basePrice) else p.put("basePrice", JSONObject.NULL)
            parts.put(p)
        }
        val offers = JSONArray()
        order.offers.forEach { offer ->
            offers.put(
                JSONObject()
                    .put("traderName", offer.traderName)
                    .put("traderPhone", offer.traderPhone)
                    .put("basePrice", offer.basePrice)
                    .put("condition", offer.condition)
                    .put("city", offer.city)
                    .put("rating", offer.rating)
                    .put("response", offer.response)
            )
        }
        return JSONObject()
            .put("id", order.id)
            .put("customerName", order.customerName)
            .put("customerPhone", order.customerPhone)
            .put("timeLabel", order.timeLabel)
            .put("vehicle", order.vehicle)
            .put("engine", order.engine)
            .put("message", order.message)
            .put("parts", parts)
            .put("offers", offers)
            .put("status", order.status)
            .put("confidence", order.confidence)
            .put("traderCount", order.traderCount)
    }

    private fun parseOrder(o: JSONObject): Order {
        val parts = mutableListOf<PartLine>()
        val partsArr = o.optJSONArray("parts") ?: JSONArray()
        for (i in 0 until partsArr.length()) {
            val p = partsArr.optJSONObject(i) ?: continue
            val price = if (p.has("basePrice") && !p.isNull("basePrice")) p.optLong("basePrice") else null
            parts.add(PartLine(p.optString("name"), price))
        }
        val offers = mutableListOf<Offer>()
        val offersArr = o.optJSONArray("offers") ?: JSONArray()
        for (i in 0 until offersArr.length()) {
            val f = offersArr.optJSONObject(i) ?: continue
            offers.add(
                Offer(
                    traderName = f.optString("traderName"),
                    traderPhone = f.optString("traderPhone"),
                    basePrice = f.optLong("basePrice"),
                    condition = f.optString("condition"),
                    city = f.optString("city"),
                    rating = f.optString("rating"),
                    response = f.optString("response"),
                )
            )
        }
        return Order(
            id = o.optInt("id"),
            customerName = o.optString("customerName"),
            customerPhone = o.optString("customerPhone"),
            timeLabel = o.optString("timeLabel"),
            vehicle = o.optString("vehicle"),
            engine = o.optString("engine"),
            message = o.optString("message"),
            parts = parts,
            offers = offers,
            status = o.optString("status", "searching"),
            confidence = o.optInt("confidence", 92),
            traderCount = o.optInt("traderCount", 0),
        )
    }

    // ---------- Inventory ----------

    fun loadInventory(): List<InventoryItem> {
        val raw = prefs.getString("inventory", null)
        if (raw == null || seedIsStale()) {
            val seeded = seedInventory()
            saveInventory(seeded)
            return seeded
        }
        return try {
            val arr = JSONArray(raw)
            val result = mutableListOf<InventoryItem>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                result.add(
                    InventoryItem(
                        id = o.optInt("id"),
                        code = o.optString("code"),
                        brand = o.optString("brand"),
                        description = o.optString("description"),
                        basePrice = o.optLong("basePrice"),
                        qty = o.optInt("qty", 1),
                    )
                )
            }
            if (result.isEmpty()) seedInventory() else result
        } catch (_: Exception) {
            seedInventory()
        }
    }

    fun saveInventory(items: List<InventoryItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("code", item.code)
                    .put("brand", item.brand)
                    .put("description", item.description)
                    .put("basePrice", item.basePrice)
                    .put("qty", item.qty)
            )
        }
        prefs.edit().putString("inventory", arr.toString()).apply()
    }

    // ---------- Suppliers ----------

    fun loadSuppliers(): List<Supplier> {
        val raw = prefs.getString("suppliers", null)
        if (raw == null) {
            val seeded = seedSuppliers()
            saveSuppliers(seeded)
            return seeded
        }
        return try {
            val arr = JSONArray(raw)
            val result = mutableListOf<Supplier>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val tags = mutableListOf<String>()
                val tagsArr = o.optJSONArray("tags") ?: JSONArray()
                for (j in 0 until tagsArr.length()) tags.add(tagsArr.optString(j))
                result.add(
                    Supplier(
                        id = o.optInt("id"),
                        name = o.optString("name"),
                        phone = o.optString("phone"),
                        type = o.optString("type", "new"),
                        tags = tags,
                        city = o.optString("city"),
                        rating = o.optString("rating", "—"),
                        response = o.optString("response", "—"),
                    )
                )
            }
            if (result.isEmpty()) seedSuppliers() else result
        } catch (_: Exception) {
            seedSuppliers()
        }
    }

    fun saveSuppliers(suppliers: List<Supplier>) {
        val arr = JSONArray()
        suppliers.forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("phone", s.phone)
                    .put("type", s.type)
                    .put("tags", JSONArray(s.tags))
                    .put("city", s.city)
                    .put("rating", s.rating)
                    .put("response", s.response)
            )
        }
        prefs.edit().putString("suppliers", arr.toString()).apply()
    }

    // ---------- WhatsApp inbox captured by NotificationListenerService ----------

    fun addInboxMessage(title: String, body: String) {
        val arr = try {
            JSONArray(prefs.getString("inbox", "[]"))
        } catch (_: Exception) {
            JSONArray()
        }
        arr.put(
            JSONObject()
                .put("title", title)
                .put("body", body)
                .put("ts", System.currentTimeMillis())
        )
        prefs.edit().putString("inbox", arr.toString()).apply()
    }

    fun readInbox(): List<IncomingMessage> {
        val raw = prefs.getString("inbox", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<IncomingMessage>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    IncomingMessage(
                        title = o.optString("title"),
                        body = o.optString("body"),
                        timestamp = o.optLong("ts"),
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun clearInbox() {
        prefs.edit().putString("inbox", "[]").apply()
    }
}
