package com.calmkb.ime.data

import android.content.Context

/**
 * The user's own words and phrases (slang, short forms, other languages).
 * Anything saved here is never autocorrected or marked as a spelling mistake.
 */
class MyWords(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("calmkeys_my_words", Context.MODE_PRIVATE)

    /** Saved entries, one word or phrase per line. */
    fun text(): String = prefs.getString(KEY, "").orEmpty()

    fun save(text: String) {
        val cleaned = text.split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        prefs.edit().putString(KEY, cleaned.joinToString("\n")).apply()
    }

    fun add(word: String) = save(text() + "\n" + word)

    fun contains(word: String): Boolean {
        val target = word.lowercase()
        return WORD.findAll(text()).any { it.value.lowercase() == target }
    }

    private companion object {
        const val KEY = "entries"
        val WORD = Regex("[\\p{L}\\p{M}']+")
    }
}
