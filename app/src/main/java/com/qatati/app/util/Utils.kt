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
import com.qatati.app.data.normalizeArabic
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

/** Builds the WhatsApp wa.me intent that opens a chat with the message pre-filled. */
fun whatsAppIntent(phone: String, text: String): Intent {
    val encoded = URLEncoder.encode(text, "UTF-8")
    val digits = normalizePhone(phone)
    val uri = if (digits.isNotBlank()) {
        Uri.parse("https://wa.me/$digits?text=$encoded")
    } else {
        Uri.parse("https://wa.me/?text=$encoded")
    }
    return Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/**
 * Intents that open WhatsApp directly (com.whatsapp first, then WhatsApp Business) with the
 * message pre-filled, followed by the generic wa.me intent as a last resort. Targeting the
 * package explicitly avoids the browser/chooser opening when wa.me has no default handler.
 */
fun whatsAppPackageIntents(phone: String, text: String): List<Intent> {
    val encoded = URLEncoder.encode(text, "UTF-8")
    val digits = normalizePhone(phone)
    val target = if (digits.isNotBlank()) digits else ""
    val uris = listOf(
        "https://wa.me/$target?text=$encoded",
        "whatsapp://send?phone=$target&text=$encoded",
    )
    val out = ArrayList<Intent>()
    for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
        for (uri in uris) {
            out.add(
                Intent(Intent.ACTION_VIEW, Uri.parse(uri))
                    .setPackage(pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
    out.add(whatsAppIntent(phone, text))
    return out
}

/**
 * Finds a phone number in the device contacts that matches the WhatsApp chat title
 * (used to auto-reply to a customer and to auto-send trader inquiries).
 * Returns "" when the contact is not found or contacts permission is missing.
 */
fun findContactPhoneByName(context: Context, title: String): String {
    val rawTitle = title.trim()
    if (rawTitle.isBlank()) return ""
    val digitsTitle = normalizePhone(rawTitle)
    if (digitsTitle.length >= 9 && rawTitle.count { it.isDigit() } >= 9) return digitsTitle
    val target = normalizeArabic(rawTitle)
    if (target.isBlank()) return ""
    val projection = arrayOf(
        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
        ContactsContract.CommonDataKinds.Phone.NUMBER,
    )
    var partialMatch = ""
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
                if (number.length < 7 || name.isBlank()) continue
                val normName = normalizeArabic(name)
                if (normName == target) return number
                if (partialMatch.isBlank() && target.length >= 4 &&
                    (normName.contains(target) || target.contains(normName))
                ) {
                    partialMatch = number
                }
            }
        }
    } catch (_: SecurityException) {
        return ""
    } catch (_: Exception) {
        return ""
    }
    return partialMatch
}

/** True when the user enabled Qatati's accessibility service for automatic WhatsApp sending. */
fun isAccessibilityServiceEnabled(context: Context, serviceClass: Class<*>): Boolean {
    val expected = "${context.packageName}/${serviceClass.name}"
    val flat = try {
        Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        )
    } catch (_: Exception) {
        null
    } ?: return false
    return flat.split(':').any { entry ->
        entry.equals(expected, ignoreCase = true) ||
            entry.equals("${context.packageName}/${serviceClass.simpleName}", ignoreCase = true)
    }
}

fun openAccessibilitySettings(context: Context) {
    try {
        context.startActivity(
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {
        openAppSettings(context)
    }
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
