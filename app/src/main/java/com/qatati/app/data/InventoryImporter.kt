package com.qatati.app.data

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.qatati.app.util.parseInventoryCsv
import com.qatati.app.util.queryDisplayName
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.roundToLong

sealed class ImportOutcome {
    data class Success(
        val items: List<InventoryItem>,
        val skipped: Int,
        val message: String,
    ) : ImportOutcome()

    data class Failure(val message: String) : ImportOutcome()
}

/** Converts a Saudi Riyal price (trader sheets / PDF quotes) to Yemeni Rial. */
fun sarToYer(priceSar: Double, rate: Double): Long = (priceSar * rate).roundToLong()

/**
 * Imports an inventory file picked through the Android document picker.
 * - .xlsx: parsed natively (zip + XML), prices read from the "السعر" column and treated as SAR.
 * - .pdf: text extracted with PdfBox-Android; trader quote rows (… حبه 1 8.00 8.00) are parsed, prices SAR.
 * - .csv / .txt: treated as already priced in Yemeni Rial.
 */
fun importInventoryFromUri(
    context: Context,
    uri: Uri,
    startId: Int,
    sarRate: Double,
): ImportOutcome {
    val name = queryDisplayName(context, uri)
    val mime = context.contentResolver.getType(uri).orEmpty()
    val lower = name.lowercase(Locale.ROOT)
    val rate = if (sarRate > 0) sarRate else 140.2
    return try {
        when {
            lower.endsWith(".xlsx") -> {
                val parsed = context.contentResolver.openInputStream(uri)
                    ?.use { XlsxInventoryParser.parse(it, startId, rate) }
                    ?: return ImportOutcome.Failure("تعذر فتح الملف")
                if (parsed.items.isEmpty()) {
                    ImportOutcome.Failure("لم يتم العثور على أصناف صالحة في $name")
                } else {
                    val skippedNote = if (parsed.skipped > 0) " · تم تخطي ${parsed.skipped} صف بدون سعر أو بيانات" else ""
                    ImportOutcome.Success(
                        items = parsed.items,
                        skipped = parsed.skipped,
                        message = "تم استيراد ${parsed.items.size} قطعة من Excel ($name) · حُوّلت الأسعار من الريال السعودي بسعر $rate$skippedNote",
                    )
                }
            }

            lower.endsWith(".pdf") -> {
                PDFBoxResourceLoader.init(context.applicationContext)
                val parsed = context.contentResolver.openInputStream(uri)
                    ?.use { PdfInventoryParser.parse(it, startId, rate) }
                    ?: return ImportOutcome.Failure("تعذر فتح الملف")
                if (parsed.items.isEmpty()) {
                    ImportOutcome.Failure("لم يتم العثور على أصناف قابلة للقراءة في ملف PDF: $name")
                } else {
                    val skippedNote = if (parsed.skipped > 0) " · $parsed.skipped سطر لم يُقرأ" else ""
                    ImportOutcome.Success(
                        items = parsed.items,
                        skipped = parsed.skipped,
                        message = "تم استيراد ${parsed.items.size} قطعة من PDF ($name) · حُوّلت الأسعار من الريال السعودي بسعر $rate$skippedNote",
                    )
                }
            }

            lower.endsWith(".csv") || lower.endsWith(".txt") || mime.startsWith("text/") -> {
                val text = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()
                val parsed = parseInventoryCsv(text, startId)
                if (parsed.isEmpty()) {
                    ImportOutcome.Failure("لم يتم العثور على صفوف صالحة في $name")
                } else {
                    ImportOutcome.Success(
                        items = parsed,
                        skipped = 0,
                        message = "تم استيراد ${parsed.size} قطعة من $name (الأسعار بالريال اليمني)",
                    )
                }
            }

            lower.endsWith(".xls") -> ImportOutcome.Failure("صيغة xls القديمة غير مدعومة — احفظ الملف كـ xlsx ثم أعد الاستيراد")
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") ->
                ImportOutcome.Failure("استيراد الصور غير مدعوم بعد — استخدم Excel أو PDF أو CSV")

            else -> ImportOutcome.Failure("صيغة $name غير مدعومة — المدعوم: Excel (xlsx) و PDF و CSV/TXT")
        }
    } catch (e: Exception) {
        ImportOutcome.Failure("تعذر قراءة الملف: ${e.message ?: "خطأ غير معروف"}")
    }
}

data class ParsedInventory(
    val items: List<InventoryItem>,
    val skipped: Int,
)

/** Native .xlsx reader: ZIP → sharedStrings.xml + first worksheet XML. */
object XlsxInventoryParser {

    fun parse(input: InputStream, startId: Int, sarRate: Double): ParsedInventory {
        var sharedBytes: ByteArray? = null
        var sheetBytes: ByteArray? = null
        var workbookBytes: ByteArray? = null
        var relsBytes: ByteArray? = null
        val fallbackSheets = LinkedHashMap<String, ByteArray>()

        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (!entry.isDirectory) {
                    when {
                        name == "xl/sharedStrings.xml" -> sharedBytes = zip.readBytes()
                        name == "xl/workbook.xml" -> workbookBytes = zip.readBytes()
                        name == "xl/_rels/workbook.xml.rels" -> relsBytes = zip.readBytes()
                        name.matches(Regex("xl/worksheets/sheet\\d+\\.xml")) -> fallbackSheets[name] = zip.readBytes()
                    }
                }
                zip.closeEntry()
            }
        }

        val sheetName = resolveFirstSheetPath(workbookBytes, relsBytes) ?: fallbackSheets.keys.firstOrNull()
        sheetBytes = sheetName?.let { fallbackSheets[it] } ?: fallbackSheets.values.maxByOrNull { it.size }
        if (sheetBytes == null) return ParsedInventory(emptyList(), 0)

        val shared = sharedBytes?.let { parseSharedStrings(it) } ?: emptyList()
        return parseSheet(sheetBytes, shared, startId, sarRate)
    }

    private fun resolveFirstSheetPath(workbookBytes: ByteArray?, relsBytes: ByteArray?): String? {
        if (workbookBytes == null || relsBytes == null) return null
        return try {
            var firstRid: String? = null
            val wb = Xml.newPullParser()
            wb.setInput(ByteArrayInputStream(workbookBytes), "UTF-8")
            var event = wb.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && wb.name == "sheet" && firstRid == null) {
                    for (i in 0 until wb.attributeCount) {
                        val attrName = wb.getAttributeName(i)
                        if (attrName == "id" || attrName.endsWith(":id")) {
                            firstRid = wb.getAttributeValue(i)
                            break
                        }
                    }
                }
                event = wb.next()
            }
            if (firstRid == null) return null
            var target: String? = null
            val rels = Xml.newPullParser()
            rels.setInput(ByteArrayInputStream(relsBytes), "UTF-8")
            event = rels.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && rels.name == "Relationship") {
                    var id: String? = null
                    var tgt: String? = null
                    for (i in 0 until rels.attributeCount) {
                        when (rels.getAttributeName(i)) {
                            "Id" -> id = rels.getAttributeValue(i)
                            "Target" -> tgt = rels.getAttributeValue(i)
                        }
                    }
                    if (id == firstRid) {
                        target = tgt
                        break
                    }
                }
                event = rels.next()
            }
            if (target == null) return null
            when {
                target.startsWith("/xl/") -> target.removePrefix("/")
                target.startsWith("xl/") -> target
                target.startsWith("/") -> target.removePrefix("/")
                else -> "xl/" + target.removePrefix("./")
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val out = ArrayList<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        val sb = StringBuilder()
        var inSi = false
        var phoneticDepth = 0
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "si" -> {
                        sb.setLength(0)
                        inSi = true
                        phoneticDepth = 0
                    }
                    "rPh" -> phoneticDepth++
                    "t" -> Unit
                }
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                    if (inSi && phoneticDepth == 0) sb.append(parser.text ?: "")
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "rPh" -> if (phoneticDepth > 0) phoneticDepth--
                    "si" -> {
                        out.add(sb.toString())
                        inSi = false
                    }
                }
            }
            event = parser.next()
        }
        return out
    }

    private fun parseSheet(
        bytes: ByteArray,
        shared: List<String>,
        startId: Int,
        sarRate: Double,
    ): ParsedInventory {
        val items = ArrayList<InventoryItem>()
        var skipped = 0
        var nextId = startId
        var headerParsed = false
        var codeCol = 1
        var brandCol = 2
        var descCol = 3
        var priceCol = 4

        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var cells = HashMap<Int, String>(8)
        var colIndex = 0
        var cellType = ""
        var inValue = false
        var inInlineText = false
        val valueBuf = StringBuilder()
        var totalRows = 0

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> {
                        cells = HashMap(8)
                    }
                    "c" -> {
                        val ref = parser.getAttributeValue(null, "r").orEmpty()
                        colIndex = columnIndex(ref)
                        cellType = parser.getAttributeValue(null, "t").orEmpty()
                        valueBuf.setLength(0)
                    }
                    "v" -> inValue = true
                    "t" -> if (cellType == "inlineStr") inInlineText = true
                }
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                    if (inValue || inInlineText) valueBuf.append(parser.text ?: "")
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "v" -> inValue = false
                    "t" -> inInlineText = false
                    "c" -> {
                        val raw = valueBuf.toString()
                        val value = if (cellType == "s") shared.getOrNull(raw.trim().toIntOrNull() ?: -1).orEmpty() else raw
                        cells[colIndex] = value
                        inValue = false
                        inInlineText = false
                    }
                    "row" -> {
                        if (cells.values.any { it.isNotBlank() }) {
                            totalRows++
                            if (!headerParsed) {
                                val header = cells.mapValues { it.value.trim() }
                                val price = header.entries.firstOrNull { e ->
                                    val t = e.value
                                    t == "السعر" || t.contains("سعر") || t.equals("price", true)
                                }?.key
                                if (price != null) {
                                    headerParsed = true
                                    priceCol = price
                                    codeCol = header.entries.firstOrNull { e ->
                                        val t = e.value
                                        t.contains("رقم") || t.contains("كود") || t.contains("OEM", true) || t.contains("Part", true)
                                    }?.key ?: 1
                                    brandCol = header.entries.firstOrNull { e ->
                                        val t = e.value
                                        t.contains("شركة") || t.contains("منشأ") || t.contains("ماركة") || t.equals("Brand", true)
                                    }?.key ?: 2
                                    descCol = header.entries.firstOrNull { e ->
                                        val t = e.value
                                        t.contains("وصف") || t.contains("بيان") || t.equals("Description", true)
                                    }?.key ?: 3
                                } else if (header.isNotEmpty()) {
                                    // No recognizable header: treat as data with default columns.
                                    headerParsed = true
                                    emitRow(cells, codeCol, brandCol, descCol, priceCol, sarRate, startId, items) { skipped++ }
                                    nextId = startId + items.size
                                }
                            } else {
                                emitRow(cells, codeCol, brandCol, descCol, priceCol, sarRate, startId, items) { skipped++ }
                                nextId = startId + items.size
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }
        // totalRows is intentionally unused beyond readability; skipped counts invalid rows.
        return ParsedInventory(items, skipped)
    }

    private fun emitRow(
        cells: Map<Int, String>,
        codeCol: Int,
        brandCol: Int,
        descCol: Int,
        priceCol: Int,
        sarRate: Double,
        startId: Int,
        out: MutableList<InventoryItem>,
        onSkip: () -> Unit,
    ) {
        val priceText = cells[priceCol]?.trim()?.replace(",", "").orEmpty()
        val priceSar = priceText.toDoubleOrNull()
        if (priceSar == null || priceSar <= 0.0) {
            onSkip()
            return
        }
        val description = cells[descCol]?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        if (description.isBlank()) {
            onSkip()
            return
        }
        val basePrice = sarToYer(priceSar, sarRate)
        if (basePrice <= 0) {
            onSkip()
            return
        }
        val code = cells[codeCol]?.trim().orEmpty().ifBlank { "—" }
        val brand = cells[brandCol]?.trim().orEmpty().ifBlank { "—" }
        out.add(
            InventoryItem(
                id = startId + out.size,
                code = code,
                brand = brand,
                description = description,
                basePrice = basePrice,
                qty = 1,
            )
        )
    }

    private fun columnIndex(ref: String): Int {
        var n = 0
        var any = false
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                n = n * 26 + (ch - 'A' + 1)
                any = true
            } else if (ch in 'a'..'z') {
                n = n * 26 + (ch - 'a' + 1)
                any = true
            } else {
                break
            }
        }
        return if (any) n - 1 else 0
    }
}

/**
 * Reads trader PDF quotes (as exported by the parts shop system) into inventory items.
 * Handles rows in the form: 12 52119-07910 GOLD تانكي ماء راف فور حبه 1 149.00 149.00
 */
object PdfInventoryParser {

    private val rowRegex = Regex("""^(\d{1,3})\s+(\S+)\s+(.+?)\s+حبه\s+(\d{1,4})\s+([\d,]+(?:\.\d+)?)\s+([\d,]+(?:\.\d+)?)\s*$""")

    private val knownBrands = listOf("تجاري", "تيواني", "تايواني", "وكالة", "وكاله", "كوري", "موصل", "امريكي", "ياباني", "الماني")

    fun parse(input: InputStream, startId: Int, sarRate: Double): ParsedInventory {
        val text = PDDocument.load(input).use { doc ->
            val stripper = PDFTextStripper()
            stripper.sortByPosition = true
            stripper.getText(doc)
        }
        return parseText(text, startId, sarRate)
    }

    fun parseText(text: String, startId: Int, sarRate: Double): ParsedInventory {
        val items = ArrayList<InventoryItem>()
        var skipped = 0
        text.lines().forEach { rawLine ->
            val line = rawLine.trim()
            if (!line.contains("حبه")) return@forEach
            val m = rowRegex.matchEntire(line)
            if (m == null) {
                skipped++
                return@forEach
            }
            val code = m.groupValues[2].trim().ifBlank { "—" }
            val body = m.groupValues[3].trim()
            val qty = m.groupValues[4].toIntOrNull()?.coerceAtLeast(1) ?: 1
            val unitPriceSar = m.groupValues[5].replace(",", "").toDoubleOrNull()
            if (unitPriceSar == null || unitPriceSar <= 0) {
                skipped++
                return@forEach
            }
            val basePrice = sarToYer(unitPriceSar, sarRate)
            if (basePrice <= 0) {
                skipped++
                return@forEach
            }
            val (brand, description) = splitBrandAndDescription(body)
            if (description.isBlank()) {
                skipped++
                return@forEach
            }
            items.add(
                InventoryItem(
                    id = startId + items.size,
                    code = code,
                    brand = brand,
                    description = description,
                    basePrice = basePrice,
                    qty = qty,
                )
            )
        }
        return ParsedInventory(items, skipped)
    }

    private fun splitBrandAndDescription(body: String): Pair<String, String> {
        val tokens = body.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return "—" to ""
        val first = tokens[0]
        val firstIsNumeric = first.any { it.isDigit() } && first.none { it.isLetter() }
        if (firstIsNumeric) {
            // Cases like "2008 R تجاري مرايه يمين..." where model digits precede the origin/brand.
            val idx = tokens.indexOfFirst { it in knownBrands }
            if (idx in 0..3) {
                return tokens.take(idx + 1).joinToString(" ") to tokens.drop(idx + 1).joinToString(" ")
            }
            return first to tokens.drop(1).joinToString(" ")
        }
        if (first in knownBrands) {
            return first to tokens.drop(1).joinToString(" ")
        }
        // Brand written in Latin: take one or two Latin tokens (e.g. GOLD, Y.C.C تيواني, YES AUTO).
        if (first.any { it.isLetter() && it.code < 128 }) {
            var take = 1
            if (tokens.size > 1) {
                val second = tokens[1]
                val secondKey = second.trim('(', ')')
                if (secondKey in knownBrands) {
                    take = 2
                } else if (second.all { it.isLetter() || it == '.' || it == '-' || it == '&' } && second.any { it.code < 128 }) {
                    take = 2
                }
            }
            take = take.coerceAtMost(tokens.size)
            return tokens.take(take).joinToString(" ") to tokens.drop(take).joinToString(" ")
        }
        return first to tokens.drop(1).joinToString(" ")
    }
}
