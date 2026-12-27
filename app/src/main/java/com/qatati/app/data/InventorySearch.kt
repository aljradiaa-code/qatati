package com.qatati.app.data

data class InventoryIndexEntry(
    val item: InventoryItem,
    val text: String,
    val words: List<String>,
    val code: String,
)

/**
 * Smart local inventory search: normalizes Arabic spelling, expands common part-name
 * synonyms and tolerates small typos, then ranks by relevance. Used directly for instant
 * results in the UI and to pre-select candidates for the AI re-ranking step.
 */
object InventorySearch {

    private val STOP_WORDS = setOf(
        "في", "من", "على", "عن", "الى", "الي", "حق", "حقه", "حقت", "قطع", "قطعه", "غيار",
        "سياره", "ابغي", "ابغى", "عايز", "عاوز", "مطلوب", "اريد", "عندكم", "عندك", "لو",
        "سمحت", "او", "و", "the", "for", "and", "part", "parts",
    )

    private val SYNONYMS: Map<String, List<String>> = mapOf(
        "شكمان" to listOf("عادم", "exhaust"),
        "عادم" to listOf("شكمان"),
        "مكيف" to listOf("تكييف", "كمبروسر"),
        "تكييف" to listOf("مكيف"),
        "ثلاجه" to listOf("رديتر", "تبريد"),
        "رديتر" to listOf("ثلاجه", "تبريد", "ديتر"),
        "ديتر" to listOf("رديتر", "ثلاجه"),
        "مكينه" to listOf("محرك", "engine"),
        "محرك" to listOf("مكينه"),
        "بستم" to listOf("بستون"),
        "بستون" to listOf("بستم"),
        "عكس" to listOf("عكوس"),
        "عكوس" to listOf("عكس"),
        "فحمات" to listOf("فرامل", "تيل"),
        "هوبات" to listOf("فرامل", "هوب"),
        "لمبه" to listOf("كشاف", "شمعه"),
        "كشاف" to listOf("لمبه", "شمعه"),
        "شمعه" to listOf("كشاف", "لمبه"),
        "مويه" to listOf("ماء"),
        "مرايه" to listOf("مرايا"),
        "مرايا" to listOf("مرايه"),
        "بواجي" to listOf("بوجي"),
        "جنوط" to listOf("جنط"),
        "جنط" to listOf("جنوط"),
    )

    private val QUERY_SPLIT = Regex("[\\s,،;؛/]+")

    fun buildIndex(inventory: List<InventoryItem>): List<InventoryIndexEntry> {
        return inventory.map { item ->
            val text = normalizeArabic("${item.description} ${item.brand} ${item.code}")
            InventoryIndexEntry(
                item = item,
                text = text,
                words = text.split(' ').filter { it.isNotBlank() },
                code = normalizeArabic(item.code),
            )
        }
    }

    private fun queryTerms(rawQuery: String): List<List<String>> {
        val tokens = normalizeArabic(rawQuery)
            .split(QUERY_SPLIT)
            .filter { it.length >= 2 && it !in STOP_WORDS }
        return tokens.map { token ->
            val alts = LinkedHashSet<String>()
            alts.add(token)
            SYNONYMS[token]?.forEach { alts.add(normalizeArabic(it)) }
            if (token.startsWith("ال") && token.length > 3) {
                val bare = token.drop(2)
                alts.add(bare)
                SYNONYMS[bare]?.forEach { alts.add(normalizeArabic(it)) }
            }
            alts.toList()
        }
    }

    private fun termScore(term: List<String>, entry: InventoryIndexEntry): Int {
        var best = 0
        for (alt in term) {
            if (alt.length >= 2 && entry.code.contains(alt)) best = maxOf(best, 7)
            if (entry.text.contains(alt)) {
                val wordStart = entry.words.any { it.startsWith(alt) }
                best = maxOf(
                    best,
                    when {
                        wordStart -> 4
                        alt.length >= 4 -> 3
                        else -> 2
                    },
                )
            } else if (alt.length >= 4) {
                val threshold = if (alt.length >= 7) 2 else 1
                for (w in entry.words) {
                    if (kotlin.math.abs(w.length - alt.length) > threshold) continue
                    if (levenshteinAtMost(alt, w, threshold)) {
                        best = maxOf(best, 1)
                        break
                    }
                }
            }
        }
        return best
    }

    private fun levenshteinAtMost(a: String, b: String, max: Int): Boolean {
        val n = b.length
        var prev = IntArray(n + 1) { it }
        var cur = IntArray(n + 1)
        for (i in 1..a.length) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (cur[j] < rowMin) rowMin = cur[j]
            }
            if (rowMin > max) return false
            val tmp = prev
            prev = cur
            cur = tmp
        }
        return prev[n] <= max
    }

    private data class Scored(val entry: InventoryIndexEntry, val score: Int)

    /** Returns every matching item ordered from most to least relevant. */
    fun search(index: List<InventoryIndexEntry>, query: String): List<InventoryItem> {
        val terms = queryTerms(query)
        if (terms.isEmpty()) return index.map { it.item }
        val scored = ArrayList<Scored>()
        for (entry in index) {
            var total = 0
            var matched = 0
            for (term in terms) {
                val s = termScore(term, entry)
                if (s > 0) {
                    total += s
                    matched++
                }
            }
            if (matched == 0) continue
            // With several words require at least half of them (or a strong code/phrase match),
            // so a lone coincidental word doesn't flood the results.
            if (terms.size >= 2 && matched < (terms.size + 1) / 2 && total < 7) continue
            val coverage = matched * 100 / terms.size
            scored.add(Scored(entry, total * 100 + coverage))
        }
        scored.sortWith(
            compareByDescending<Scored> { it.score }
                .thenBy { it.entry.item.description.length }
                .thenBy { it.entry.item.id }
        )
        return scored.map { it.entry.item }
    }

    /** Top candidates sent to the AI model for smart re-ranking (keeps prompts small & fast). */
    fun candidates(index: List<InventoryIndexEntry>, query: String, limit: Int = 36): List<InventoryItem> =
        search(index, query).take(limit)
}
