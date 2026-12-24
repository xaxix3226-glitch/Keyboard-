package com.calmkb.ime.data

import android.content.Context
import org.json.JSONObject

/**
 * On-device typing learner storing word frequencies and bigram word pairs locally
 * in private SharedPreferences. Never learns inside password fields.
 */
class UserWordLearner(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val wordCounts = LinkedHashMap<String, Int>()
    private val bigramCounts = LinkedHashMap<String, LinkedHashMap<String, Int>>()

    init {
        load()
    }

    fun learnWord(rawWord: String, isPasswordField: Boolean) {
        if (isPasswordField) return
        val word = normalize(rawWord) ?: return
        wordCounts[word] = (wordCounts[word] ?: 0) + 1
        trimWordsIfNeeded()
        save()
    }

    fun learnPair(rawPrev: String, rawNext: String, isPasswordField: Boolean) {
        if (isPasswordField) return
        val prev = normalize(rawPrev) ?: return
        val next = normalize(rawNext) ?: return

        wordCounts[next] = (wordCounts[next] ?: 0) + 1
        val followMap = bigramCounts.getOrPut(prev) { LinkedHashMap() }
        followMap[next] = (followMap[next] ?: 0) + 1

        if (followMap.size > MAX_FOLLOWERS_PER_WORD) {
            val lowest = followMap.minByOrNull { it.value }?.key
            if (lowest != null) followMap.remove(lowest)
        }
        trimWordsIfNeeded()
        trimBigramsIfNeeded()
        save()
    }

    fun suggestCompletions(prefix: String, limit: Int = 3): List<String> {
        val clean = prefix.trim().lowercase()
        if (clean.isEmpty()) return emptyList()
        return wordCounts.entries
            .asSequence()
            .filter { it.key.startsWith(clean) && it.key != clean }
            .sortedByDescending { it.value }
            .take(limit)
            .map { matchCase(it.key, prefix) }
            .toList()
    }

    fun suggestNextWords(prevWord: String, limit: Int = 3): List<String> {
        val cleanPrev = prevWord.trim().lowercase()
        val results = LinkedHashSet<String>()

        if (cleanPrev.isNotEmpty()) {
            bigramCounts[cleanPrev]?.entries
                ?.sortedByDescending { it.value }
                ?.forEach {
                    results.add(it.key)
                    if (results.size >= limit) return results.toList()
                }
        }

        wordCounts.entries
            .sortedByDescending { it.value }
            .forEach {
                results.add(it.key)
                if (results.size >= limit) return results.toList()
            }

        return results.toList()
    }

    /** Only words that have actually followed [prevWord]. */
    fun learnedAfter(prevWord: String, limit: Int): List<String> =
        bigramCounts[prevWord.lowercase()]?.entries?.sortedByDescending { it.value }?.take(limit)?.map { it.key }.orEmpty()

    fun clear() {
        wordCounts.clear()
        bigramCounts.clear()
        prefs.edit().remove(KEY_WORDS).remove(KEY_BIGRAMS).apply()
    }

    fun learnedCount(): Int = wordCounts.size

    private fun normalize(raw: String): String? {
        val cleaned = raw.trim().lowercase().replace(Regex("[^a-z']"), "")
        return if (cleaned.length >= 1 && cleaned.length <= 32) cleaned else null
    }

    private fun matchCase(target: String, source: String): String {
        if (source.isEmpty()) return target
        return when {
            source.length > 1 && source.all { it.isUpperCase() } -> target.uppercase()
            source.first().isUpperCase() -> target.replaceFirstChar { it.uppercase() }
            else -> target
        }
    }

    private fun trimWordsIfNeeded() {
        while (wordCounts.size > MAX_WORDS) {
            val lowest = wordCounts.minByOrNull { it.value }?.key ?: break
            wordCounts.remove(lowest)
        }
    }

    private fun trimBigramsIfNeeded() {
        while (bigramCounts.size > MAX_BIGRAM_KEYS) {
            val firstKey = bigramCounts.keys.firstOrNull() ?: break
            bigramCounts.remove(firstKey)
        }
    }

    private fun load() {
        wordCounts.clear()
        bigramCounts.clear()

        prefs.getString(KEY_WORDS, null)?.let { raw ->
            runCatching {
                val obj = JSONObject(raw)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    wordCounts[k] = obj.optInt(k, 1)
                }
            }
        }

        prefs.getString(KEY_BIGRAMS, null)?.let { raw ->
            runCatching {
                val obj = JSONObject(raw)
                val prevKeys = obj.keys()
                while (prevKeys.hasNext()) {
                    val prev = prevKeys.next()
                    val inner = obj.optJSONObject(prev) ?: continue
                    val map = LinkedHashMap<String, Int>()
                    val nextKeys = inner.keys()
                    while (nextKeys.hasNext()) {
                        val next = nextKeys.next()
                        map[next] = inner.optInt(next, 1)
                    }
                    if (map.isNotEmpty()) bigramCounts[prev] = map
                }
            }
        }
    }

    private fun save() {
        val wordsObj = JSONObject()
        for ((w, c) in wordCounts) {
            wordsObj.put(w, c)
        }
        val bigramsObj = JSONObject()
        for ((prev, map) in bigramCounts) {
            val inner = JSONObject()
            for ((next, c) in map) {
                inner.put(next, c)
            }
            bigramsObj.put(prev, inner)
        }
        prefs.edit()
            .putString(KEY_WORDS, wordsObj.toString())
            .putString(KEY_BIGRAMS, bigramsObj.toString())
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "calmkeys_learned_words"
        private const val KEY_WORDS = "word_counts"
        private const val KEY_BIGRAMS = "bigram_counts"
        private const val MAX_WORDS = 1500
        private const val MAX_BIGRAM_KEYS = 600
        private const val MAX_FOLLOWERS_PER_WORD = 12
    }
}
