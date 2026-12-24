package com.calmkb.ime.data

import android.content.Context
import com.calmkb.ime.R
import kotlin.math.abs
import kotlin.math.min

/**
 * Offline English spell checker backed by the SCOWL (en_US) word list.
 * Loads in the background; until it is ready every word is treated as correct.
 */
class SpellChecker(context: Context) {

    private class Entry(val word: String, val lower: String, val mask: Int)

    @Volatile private var known: HashMap<String, Entry>? = null
    @Volatile private var byLength: Map<Int, List<Entry>> = emptyMap()
    private val common = HashSet<String>()
    private val cache = object : LinkedHashMap<String, List<String>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?) = size > 100
    }

    init {
        val resources = context.applicationContext.resources
        Thread({
            runCatching {
                resources.openRawResource(R.raw.words_en).bufferedReader().useLines { lines ->
                    lines.forEach { common.add(it.trim().lowercase()) }
                }
                val map = HashMap<String, Entry>(220_000)
                resources.openRawResource(R.raw.dictionary_en).bufferedReader().useLines { lines ->
                    lines.forEach { word ->
                        val lower = word.lowercase()
                        // Prefer the all-lowercase spelling when a word is also a name
                        if (lower !in map || word == lower) map[lower] = Entry(word, lower, mask(lower))
                    }
                }
                byLength = map.values.groupBy { it.lower.length }
                known = map
            }
        }, "SpellCheckerLoad").start()
    }

    /** True unless this is a plain a-z word that the English dictionary does not contain. */
    fun isCorrect(word: String): Boolean {
        val map = known ?: return true
        if (word.length < 2 || !PLAIN_WORD.matches(word)) return true
        val lower = word.lowercase()
        return lower in map || (lower.endsWith("'s") && lower.dropLast(2) in map)
    }

    /** Up to [limit] likely intended words, best first. */
    fun suggestions(word: String, limit: Int = 6): List<String> {
        if (known == null || word.length < 2 || word.length > 24) return emptyList()
        cache[word]?.let { return it.take(limit) }
        val lower = word.lowercase()
        val wordMask = mask(lower)
        val found = ArrayList<Pair<String, Float>>()
        for (length in (lower.length - 2)..(lower.length + 2)) {
            for (entry in byLength[length].orEmpty()) {
                // Two edits can change at most four letters of the alphabet mask
                if (Integer.bitCount(entry.mask xor wordMask) > 4) continue
                var score = distance(lower, entry.lower)
                if (score > MAX_SCORE) continue
                if (entry.lower[0] != lower[0]) score += 0.5f
                if (entry.lower in common) score -= 0.3f
                if (entry.word != entry.lower && !word[0].isUpperCase()) score += 0.5f
                if (entry.lower.endsWith("'s")) score += 0.4f
                found.add(entry.word to score)
            }
        }
        val result = found.sortedWith(compareBy<Pair<String, Float>> { it.second }.thenBy { it.first.length })
            .take(MAX_CACHED)
            .map { matchCase(it.first, word) }
        cache[word] = result
        return result.take(limit)
    }

    private fun matchCase(target: String, source: String): String = when {
        source.all { it.isUpperCase() || it == '\'' } -> target.uppercase()
        source[0].isUpperCase() -> target.replaceFirstChar { it.uppercase() }
        else -> target
    }

    private fun mask(word: String): Int {
        var bits = 0
        for (c in word) if (c in 'a'..'z') bits = bits or (1 shl (c - 'a'))
        return bits
    }

    /** Edit distance where common slips (vowels, doubled letters, swaps, nearby keys) cost less. */
    private fun distance(a: String, b: String): Float {
        if (abs(a.length - b.length) > 2) return 9f
        var older = FloatArray(b.length + 1)
        var prev = FloatArray(b.length + 1)
        var curr = FloatArray(b.length + 1)
        for (j in 1..b.length) prev[j] = prev[j - 1] + indel(b, j - 1)
        for (i in 1..a.length) {
            curr[0] = prev[0] + indel(a, i - 1)
            var rowMin = curr[0]
            for (j in 1..b.length) {
                val x = a[i - 1]
                val y = b[j - 1]
                var best = prev[j - 1] + substitution(x, y)
                best = min(best, prev[j] + indel(a, i - 1))
                best = min(best, curr[j - 1] + indel(b, j - 1))
                if (i > 1 && j > 1 && x == b[j - 2] && a[i - 2] == y) best = min(best, older[j - 2] + 0.6f)
                curr[j] = best
                rowMin = min(rowMin, best)
            }
            if (rowMin > MAX_SCORE) return 9f
            val spare = older
            older = prev
            prev = curr
            curr = spare
        }
        return prev[b.length]
    }

    private fun indel(s: String, i: Int): Float =
        if ((i > 0 && s[i - 1] == s[i]) || (i + 1 < s.length && s[i + 1] == s[i])) 0.6f else 1f

    private fun substitution(x: Char, y: Char): Float = when {
        x == y -> 0f
        x in VOWELS && y in VOWELS -> 0.6f
        NEIGHBOURS[x]?.contains(y) == true -> 0.7f
        else -> 1f
    }

    private companion object {
        const val MAX_SCORE = 2.0f
        const val MAX_CACHED = 6
        const val VOWELS = "aeiou"
        val PLAIN_WORD = Regex("[A-Za-z']+")
        val NEIGHBOURS = mapOf(
            'q' to "wa", 'w' to "qes", 'e' to "wrd", 'r' to "etf", 't' to "ryg", 'y' to "tuh",
            'u' to "yij", 'i' to "uok", 'o' to "ipl", 'p' to "o", 'a' to "qsz", 's' to "awdx",
            'd' to "sefc", 'f' to "drgv", 'g' to "fthb", 'h' to "gyjn", 'j' to "hukm",
            'k' to "jil", 'l' to "ko", 'z' to "asx", 'x' to "zsc", 'c' to "xdv", 'v' to "cfb",
            'b' to "vgn", 'n' to "bhm", 'm' to "nj"
        )
    }
}
