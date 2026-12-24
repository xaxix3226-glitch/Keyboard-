package com.calmkb.ime.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ClipboardEntry(
    val id: String,
    val text: String,
    val pinned: Boolean,
    val timestamp: Long
)

/**
 * Persists the last 20 copied texts locally on device with pin and delete support.
 */
class ClipboardHistoryStore(context: Context, name: String = PREFS_NAME) {

    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    fun load(): List<ClipboardEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val text = obj.optString("text")
                    if (text.isNotEmpty()) {
                        add(
                            ClipboardEntry(
                                id = obj.optString("id", UUID.randomUUID().toString()),
                                text = text,
                                pinned = obj.optBoolean("pinned", false),
                                timestamp = obj.optLong("timestamp", 0L)
                            )
                        )
                    }
                }
            }.sortedWith(compareByDescending<ClipboardEntry> { it.pinned }.thenByDescending { it.timestamp })
        }.getOrDefault(emptyList())
    }

    fun add(text: String) {
        val trimmed = text
        if (trimmed.isBlank()) return

        val existing = load().toMutableList()
        val match = existing.firstOrNull { it.text == trimmed }
        if (match != null) {
            existing.remove(match)
            existing.add(0, match.copy(timestamp = System.currentTimeMillis()))
        } else {
            existing.add(
                0,
                ClipboardEntry(
                    id = UUID.randomUUID().toString(),
                    text = trimmed,
                    pinned = false,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
        save(trimToLimit(existing))
    }

    fun togglePin(id: String) {
        val updated = load().map { entry ->
            if (entry.id == id) entry.copy(pinned = !entry.pinned) else entry
        }
        save(updated)
    }

    fun delete(id: String) {
        val updated = load().filterNot { it.id == id }
        save(updated)
    }

    private fun trimToLimit(items: List<ClipboardEntry>): List<ClipboardEntry> {
        val pinned = items.filter { it.pinned }.sortedByDescending { it.timestamp }
        val unpinned = items.filterNot { it.pinned }.sortedByDescending { it.timestamp }
        val remainingSlots = (MAX_ITEMS - pinned.size).coerceAtLeast(0)
        return pinned.take(MAX_ITEMS) + unpinned.take(remainingSlots)
    }

    private fun save(items: List<ClipboardEntry>) {
        val sorted = items.sortedWith(
            compareByDescending<ClipboardEntry> { it.pinned }.thenByDescending { it.timestamp }
        )
        val array = JSONArray()
        for (entry in sorted) {
            val obj = JSONObject().apply {
                put("id", entry.id)
                put("text", entry.text)
                put("pinned", entry.pinned)
                put("timestamp", entry.timestamp)
            }
            array.put(obj)
        }
        prefs.edit().putString(KEY_ENTRIES, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "calmkeys_clipboard_history"
        private const val KEY_ENTRIES = "entries"
        const val MAX_ITEMS = 20
        const val VOICE_HISTORY = "calmkeys_voice_history"
        const val DICTATION_CLIP_LABEL = "calmkeys_dictation_transcript"
    }
}
