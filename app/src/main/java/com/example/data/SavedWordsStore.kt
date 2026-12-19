package com.example.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SavedWordItem(
    val word: String,
    val partOfSpeech: String = "",
    val snippet: String = "",
    val savedAtMs: Long = System.currentTimeMillis()
)

/**
 * Lightweight local JSON persistence for bookmarked Scrabble vocabulary & recent lookups,
 * inspired by tools/src/main/kotlin/com/dictionary/Data/DictionaryBackup.kt.
 */
class SavedWordsStore(context: Context) {
    private val file = File(context.filesDir, "saved_words.json")
    private val _savedWords = MutableStateFlow<List<SavedWordItem>>(emptyList())
    val savedWords: StateFlow<List<SavedWordItem>> = _savedWords.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext
        runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val items = mutableListOf<SavedWordItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val word = obj.optString("word", "").uppercase().trim()
                if (word.isNotBlank()) {
                    items.add(
                        SavedWordItem(
                            word = word,
                            partOfSpeech = obj.optString("pos", ""),
                            snippet = obj.optString("snippet", ""),
                            savedAtMs = obj.optLong("savedAt", 0L)
                        )
                    )
                }
            }
            _savedWords.value = items.sortedByDescending { it.savedAtMs }
        }
    }

    suspend fun toggle(word: String, partOfSpeech: String = "", snippet: String = ""): Boolean =
        withContext(Dispatchers.IO) {
            val clean = word.uppercase().filter { it in 'A'..'Z' }
            if (clean.length < 2) return@withContext false
            val current = _savedWords.value.toMutableList()
            val idx = current.indexOfFirst { it.word == clean }
            val nowSaved = if (idx >= 0) {
                current.removeAt(idx)
                false
            } else {
                current.add(
                    0,
                    SavedWordItem(
                        word = clean,
                        partOfSpeech = partOfSpeech,
                        snippet = snippet.take(180),
                        savedAtMs = System.currentTimeMillis()
                    )
                )
                true
            }
            _savedWords.value = current
            persist(current)
            nowSaved
        }

    suspend fun remove(word: String) = withContext(Dispatchers.IO) {
        val clean = word.uppercase()
        val updated = _savedWords.value.filterNot { it.word == clean }
        _savedWords.value = updated
        persist(updated)
    }

    fun isSaved(word: String): Boolean {
        val clean = word.uppercase()
        return _savedWords.value.any { it.word == clean }
    }

    private fun persist(items: List<SavedWordItem>) {
        runCatching {
            val arr = JSONArray()
            for (item in items) {
                arr.put(
                    JSONObject().apply {
                        put("word", item.word)
                        put("pos", item.partOfSpeech)
                        put("snippet", item.snippet)
                        put("savedAt", item.savedAtMs)
                    }
                )
            }
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            if (file.exists()) file.delete()
            tmp.renameTo(file)
        }
    }
}
