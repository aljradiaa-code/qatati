package com.qatati.app.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import android.widget.Toast
import com.qatati.app.data.InventoryItem
import java.net.URLEncoder
import kotlin.math.roundToLong

fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("رد قطعتي", text))
}

fun openWhatsApp(context: Context, phone: String, text: String) {
    val encoded = URLEncoder.encode(text, "UTF-8")
    val digits = normalizePhone(phone)
    val uri = if (digits.isNotBlank()) {
        Uri.parse("https://wa.me/$digits?text=$encoded")
    } else {
        Uri.parse("https://wa.me/?text=$encoded")
    }
    val viewIntent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(viewIntent)
    } catch (_: Exception) {
        try {
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(share, "إرسال الرد عبر واتساب").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            copyToClipboard(context, text)
            Toast.makeText(context, "تم نسخ الرد إلى الحافظة", Toast.LENGTH_SHORT).show()
        }
    }
}

fun normalizePhone(raw: String): String {
    var s = raw.trim().filter { it.isDigit() || it == '+' }
    if (s.startsWith("+")) s = s.drop(1)
    if (s.startsWith("00")) s = s.drop(2)
    return s.filter { it.isDigit() }
}

fun readPhoneContacts(context: Context): List<Pair<String, String>> {
    val found = LinkedHashMap<String, String>()
    val projection = arrayOf(
        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
        ContactsContract.CommonDataKinds.Phone.NUMBER,
    )
    try {
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            null,
            null,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC",
        )?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext()) {
                val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else ""
                val rawNumber = if (numIdx >= 0) cursor.getString(numIdx)?.trim().orEmpty() else ""
                val number = normalizePhone(rawNumber)
                if (number.length >= 7) {
                    found.putIfAbsent(number, name.ifBlank { number })
                }
            }
        }
    } catch (_: SecurityException) {
        // Permission not granted yet
    } catch (_: Exception) {
        // Ignore malformed contact rows
    }
    return found.entries.map { it.value to it.key }
}

private fun splitCsvLine(line: String): List<String> {
    val out = mutableListOf<String>()
    val current = StringBuilder()
    var inQuotes = false
    for (ch in line) {
        when {
            ch == '"' -> inQuotes = !inQuotes
            ch == ',' && !inQuotes -> {
                out.add(current.toString())
                current.clear()
            }
            else -> current.append(ch)
        }
    }
    out.add(current.toString())
    return out
}

/**
 * Parses a CSV/TXT inventory file. Accepts rows shaped like the Google Sheet:
 * serial, part number, brand/origin, description, price
 * or simpler: part number, brand, description, price
 * The last numeric column is treated as the base price (15% profit is added in the app).
 */
fun parseInventoryCsv(text: String, startId: Int): List<InventoryItem> {
    val result = mutableListOf<InventoryItem>()
    var nextId = startId
    text.lines().forEach { rawLine ->
        val line = rawLine.trim().trimStart('\uFEFF')
        if (line.isBlank()) return@forEach
        val cols = splitCsvLine(line).map { it.trim() }
        if (cols.size < 2) return@forEach
        val numericPattern = Regex("^[0-9][0-9,]*(\\.[0-9]+)?$")
        val priceIndex = cols.indexOfLast { numericPattern.matches(it) }
        if (priceIndex < 0) return@forEach
        val price = cols[priceIndex].replace(",", "").toDoubleOrNull()?.roundToLong() ?: return@forEach
        if (price <= 0) return@forEach
        val before = cols.take(priceIndex)
        val code: String
        val brand: String
        val description: String
        when {
            before.size >= 4 -> {
                // serial, code, brand, description
                code = before[1]
                brand = before[2]
                description = before[3]
            }
            before.size == 3 -> {
                code = before[0]
                brand = before[1]
                description = before[2]
            }
            before.size == 2 -> {
                code = before[0]
                brand = "—"
                description = before[1]
            }
            else -> {
                code = "—"
                brand = "—"
                description = before.firstOrNull().orEmpty()
            }
        }
        if (description.isBlank()) return@forEach
        result.add(
            InventoryItem(
                id = nextId++,
                code = code.ifBlank { "—" },
                brand = brand.ifBlank { "—" },
                description = description,
                basePrice = price,
                qty = 1,
            )
        )
    }
    return result
}

fun isNotificationListenerEnabled(context: Context): Boolean {
    val flat = Settings.Secure.getString(
        context.contentResolver,
        "enabled_notification_listeners",
    ) ?: return false
    return flat.split(":").any { it.contains(context.packageName) }
}

fun openNotificationListenerSettings(context: Context) {
    try {
        context.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {
        try {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(context, "افتح الإعدادات > الإشعارات > الوصول إلى الإشعارات", Toast.LENGTH_LONG).show()
        }
    }
}

fun openAppSettings(context: Context) {
    try {
        context.startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {
        Toast.makeText(context, "افتح إعدادات التطبيق من النظام", Toast.LENGTH_SHORT).show()
    }
}

fun areAppNotificationsEnabled(context: Context): Boolean {
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
    return nm?.areNotificationsEnabled() ?: true
}

fun openAppNotificationSettings(context: Context) {
    try {
        val intent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        }
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        openAppSettings(context)
    }
}

fun queryDisplayName(context: Context, uri: Uri): String {
    return try {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: "ملف"
    } catch (_: Exception) {
        "ملف"
    }
}
