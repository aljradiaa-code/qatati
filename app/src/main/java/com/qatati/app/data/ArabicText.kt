package com.qatati.app.data

private val TASHKEEL = Regex("[\\u064B-\\u0652\\u0670\\u0640]")
private val SPACES = Regex("\\s+")

/**
 * Normalizes Arabic/Latin text for search and keyword matching:
 * unifies hamza/alef/teh-marbuta/yaa forms, removes diacritics, converts Arabic-Indic
 * digits to ASCII, lowercases Latin and collapses whitespace. (No stemming.)
 */
fun normalizeArabic(input: String): String {
    val sb = StringBuilder(input.length)
    for (ch in input) {
        val mapped = when (ch) {
            in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
            in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
            'أ', 'إ', 'آ', 'ٱ' -> 'ا'
            'ى' -> 'ي'
            'ؤ' -> 'و'
            'ئ' -> 'ي'
            'ة' -> 'ه'
            'ـ' -> ' '
            else -> ch
        }
        sb.append(mapped)
    }
    return SPACES.replace(TASHKEEL.replace(sb.toString(), ""), " ").lowercase().trim()
}

fun normalizeArabicWords(input: String): List<String> =
    normalizeArabic(input).split(' ').filter { it.isNotBlank() }
