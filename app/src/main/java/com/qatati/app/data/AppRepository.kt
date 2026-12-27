package com.qatati.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class AppRepository(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("qatati_store", Context.MODE_PRIVATE)
    private val inventoryFile = File(context.applicationContext.filesDir, "inventory.tsv")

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
                baseUrl = o.optString("baseUrl", "https://api.numes.ai/api/v1"),
                model = o.optString("model", "deepseek/deepseek-v4.1-flash:free"),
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
                sarToYerRate = o.optDouble("sarToYerRate", 140.2).let { if (it > 0) it else 140.2 },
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
            .put("sarToYerRate", settings.sarToYerRate)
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
            // An empty array means the user deleted all orders — do not re-seed.
            result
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
            .put("aiReply", order.aiReply ?: JSONObject.NULL)
            .put("aiReplyRaise", order.aiReplyRaise)
            .put("aiOfferAnalysis", order.aiOfferAnalysis ?: JSONObject.NULL)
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
            aiReply = if (o.has("aiReply") && !o.isNull("aiReply")) {
                o.optString("aiReply").takeIf { it.isNotBlank() }
            } else {
                null
            },
            aiReplyRaise = o.optInt("aiReplyRaise", 0),
            aiOfferAnalysis = if (o.has("aiOfferAnalysis") && !o.isNull("aiOfferAnalysis")) {
                o.optString("aiOfferAnalysis").takeIf { it.isNotBlank() }
            } else {
                null
            },
        )
    }

    // ---------- Inventory (stored in a tab-separated file so thousands of rows stay fast) ----------

    fun loadInventory(): List<InventoryItem> {
        if (inventoryFile.exists()) {
            try {
                val items = ArrayList<InventoryItem>()
                inventoryFile.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        if (line.isBlank()) return@forEach
                        val p = line.split('\t')
                        if (p.size < 6) return@forEach
                        val basePrice = p[4].toLongOrNull() ?: return@forEach
                        items.add(
                            InventoryItem(
                                id = p[0].toIntOrNull() ?: (items.size + 1),
                                code = p[1],
                                brand = p[2],
                                description = p[3].replace("\\n", "\n"),
                                basePrice = basePrice,
                                qty = p[5].toIntOrNull() ?: 1,
                            )
                        )
                    }
                }
                if (items.isNotEmpty()) return items
            } catch (_: Exception) {
                // fall through to seed
            }
        }
        // Migration from the old SharedPreferences inventory (or fresh install → seed).
        val raw = prefs.getString("inventory", null)
        val result = if (raw == null) {
            seedInventory()
        } else {
            try {
                val arr = JSONArray(raw)
                val migrated = ArrayList<InventoryItem>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    migrated.add(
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
                if (migrated.isEmpty()) seedInventory() else migrated
            } catch (_: Exception) {
                seedInventory()
            }
        }
        saveInventory(result)
        return result
    }

    fun saveInventory(items: List<InventoryItem>) {
        try {
            val tmp = File(inventoryFile.parentFile, "inventory.tsv.tmp")
            tmp.bufferedWriter(Charsets.UTF_8).use { w ->
                items.forEach { item ->
                    w.write(item.id.toString())
                    w.write("\t")
                    w.write(item.code.replace("\t", " ").replace("\n", " "))
                    w.write("\t")
                    w.write(item.brand.replace("\t", " ").replace("\n", " "))
                    w.write("\t")
                    w.write(item.description.replace("\t", " ").replace("\r", " ").replace("\n", "\\n"))
                    w.write("\t")
                    w.write(item.basePrice.toString())
                    w.write("\t")
                    w.write(item.qty.toString())
                    w.write("\n")
                }
            }
            if (inventoryFile.exists()) inventoryFile.delete()
            tmp.renameTo(inventoryFile)
            prefs.edit().remove("inventory").apply()
        } catch (_: Exception) {
            // Never crash the UI because of a failed disk write
        }
    }

    // ---------- Suppliers ----------

    private fun readStringList(arr: JSONArray?): List<String> {
        val out = mutableListOf<String>()
        if (arr != null) {
            for (j in 0 until arr.length()) {
                val v = arr.optString(j).trim()
                if (v.isNotBlank()) out.add(v)
            }
        }
        return out
    }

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
                val tags = readStringList(o.optJSONArray("tags"))
                val name = o.optString("name")
                val phone = o.optString("phone")
                val legacyType = o.optString("type", "new")
                // Old records (v1.1 and earlier) had only type/tags: derive the new
                // category/brands/specialties so the trader matching works after update.
                val hasNewFields = o.has("category")
                val seedDefaults = if (hasNewFields) null else TraderMatcher.seedDefaultsForPhone(phone)
                val category = when {
                    hasNewFields && o.optString("category").isNotBlank() -> o.optString("category")
                    seedDefaults != null -> seedDefaults.category
                    else -> TraderMatcher.legacyCategory(legacyType, tags, name)
                }
                val inferredText = name + " " + tags.joinToString(" ")
                val brands = when {
                    hasNewFields -> readStringList(o.optJSONArray("brands"))
                    seedDefaults != null -> seedDefaults.brands
                    else -> TraderMatcher.autoBrands(inferredText)
                }
                val specialties = when {
                    hasNewFields -> readStringList(o.optJSONArray("specialties"))
                    seedDefaults != null -> seedDefaults.specialties
                    else -> TraderMatcher.autoSpecialties(inferredText)
                }
                result.add(
                    Supplier(
                        id = o.optInt("id"),
                        name = name,
                        phone = phone,
                        type = legacyType,
                        tags = tags,
                        city = o.optString("city"),
                        rating = o.optString("rating", "—"),
                        response = o.optString("response", "—"),
                        category = category,
                        brands = brands,
                        specialties = specialties,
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
                    .put("category", s.category)
                    .put("brands", JSONArray(s.brands))
                    .put("specialties", JSONArray(s.specialties))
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
