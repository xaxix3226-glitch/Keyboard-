package com.calmkb.ime.data

import android.content.Context
import com.calmkb.ime.R
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Offline English word suggestions and lightweight autocorrect engine.
 */
class OfflineDictionary(context: Context) {

    private val words: List<String>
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
        "didnt" to "didn't",
        "doesnt" to "doesn't",
        "isnt" to "isn't",
        "wasnt" to "wasn't",
        "arent" to "aren't",
        "im" to "I'm",
        "ive" to "I've",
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

        return results.toList().take(limit)
    }

    /** Only fixes known typos: the word list is too small to guess at anything else safely. */
    fun autocorrect(word: String): String? =
        commonCorrections[word.lowercase()]?.let { matchCase(it, word) }

    private fun matchCase(target: String, source: String): String {
        if (source.isEmpty()) return target
        if (target.startsWith("I'")) return target
        return when {
            source.length > 1 && source.all { it.isUpperCase() } -> target.uppercase()
            source.first().isUpperCase() -> target.replaceFirstChar { it.uppercase() }
            else -> target
        }
    }
}
