package com.calmkb.ime.data

import android.content.Context
import com.calmkb.ime.R
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.math.min

/**
 * Offline English word suggestions and lightweight autocorrect engine.
 */
class OfflineDictionary(context: Context) {

    private val words: List<String>
    private val wordSet: HashSet<String>
    private val commonCorrections = mapOf(
        "teh" to "the",
        "recieve" to "receive",
        "seperate" to "separate",
        "definately" to "definitely",
        "occured" to "occurred",
        "untill" to "until",
        "wich" to "which",
        "becuase" to "because",
        "adn" to "and",
        "taht" to "that",
        "wiht" to "with",
        "thsi" to "this",
        "fo" to "of",
        "dont" to "don't",
        "cant" to "can't",
        "wont" to "won't",
        "didnt" to "didn't",
        "doesnt" to "doesn't",
        "isnt" to "isn't",
        "wasnt" to "wasn't",
        "arent" to "aren't",
        "im" to "I'm",
        "ive" to "I've",
        "ill" to "I'll",
        "youre" to "you're",
        "theyre" to "they're",
        "weve" to "we've",
        "thats" to "that's",
        "theres" to "there's"
    )

    init {
        val loaded = ArrayList<String>(4000)
        runCatching {
            context.resources.openRawResource(R.raw.words_en).use { input ->
                BufferedReader(InputStreamReader(input)).useLines { lines ->
                    lines.forEach { line ->
                        val word = line.trim().lowercase()
                        if (word.isNotEmpty()) loaded.add(word)
                    }
                }
            }
        }
        words = loaded
        wordSet = HashSet(loaded)
    }

    fun suggest(prefix: String, limit: Int = 3): List<String> {
        val clean = prefix.trim().lowercase()
        if (clean.isEmpty()) return listOf("I", "The", "Thanks").take(limit)

        val results = LinkedHashSet<String>()
        commonCorrections[clean]?.let { results.add(matchCase(it, prefix)) }

        for (word in words) {
            if (word.startsWith(clean)) {
                results.add(matchCase(word, prefix))
                if (results.size >= limit) return results.toList()
            }
        }

        if (clean.length >= 3 && !wordSet.contains(clean)) {
            autocorrect(prefix)?.let { results.add(it) }
        }

        return results.toList().take(limit)
    }

    fun autocorrect(word: String): String? {
        if (word.length < 2) return null
        val lower = word.lowercase()
        commonCorrections[lower]?.let { return matchCase(it, word) }
        if (wordSet.contains(lower)) return null

        var bestWord: String? = null
        var bestDistance = if (lower.length <= 4) 1 else 2

        for (candidate in words) {
            if (kotlin.math.abs(candidate.length - lower.length) > bestDistance) continue
            val dist = levenshtein(lower, candidate, bestDistance)
            if (dist <= bestDistance) {
                bestDistance = dist
                bestWord = candidate
                if (dist == 1) break
            }
        }
        return bestWord?.let { matchCase(it, word) }
    }

    private fun matchCase(target: String, source: String): String {
        if (source.isEmpty()) return target
        if (target.startsWith("I'")) return target
        return when {
            source.length > 1 && source.all { it.isUpperCase() } -> target.uppercase()
            source.first().isUpperCase() -> target.replaceFirstChar { it.uppercase() }
            else -> target
        }
    }

    private fun levenshtein(a: String, b: String, maxDist: Int): Int {
        val n = a.length
        val m = b.length
        var prev = IntArray(m + 1) { it }
        var curr = IntArray(m + 1)
        for (i in 1..n) {
            curr[0] = i
            var rowMin = curr[0]
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
                if (curr[j] < rowMin) rowMin = curr[j]
            }
            if (rowMin > maxDist) return maxDist + 1
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[m]
    }
}
