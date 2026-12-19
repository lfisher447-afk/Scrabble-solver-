package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder

/**
 * Ported from tools/src/main/kotlin/com/dictionary/Data/DictionaryService.kt using Android's
 * built-in org.json parser (no extra Gradle dependencies required).
 * Enriches lookups with modern words, phonetics, examples, synonyms & antonyms when offline
 * Webster entries are missing.
 */
object OnlineDictionaryService {

    suspend fun fetchWordOnline(word: String): Result<WordEntry> = withContext(Dispatchers.IO) {
        val entry = withTimeoutOrNull(3000L) {
            runCatching {
                var connection: HttpURLConnection? = null
                try {
                    val encoded = URLEncoder.encode(word.trim().lowercase(), "UTF-8")
                    val url = URI("https://api.dictionaryapi.dev/api/v2/entries/en/$encoded").toURL()
                    connection = (url.openConnection() as HttpURLConnection).apply {
                        connectTimeout = 2000
                        readTimeout = 2500
                        requestMethod = "GET"
                        setRequestProperty("Accept", "application/json")
                        setRequestProperty("User-Agent", "TileFinder-Android")
                    }
                    if (connection.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null

                    val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val array = JSONArray(body)
                    if (array.length() == 0) return@runCatching null
                    val first = array.getJSONObject(0)

                    var phonetic = first.optString("phonetic", "").trim()
                    if (phonetic.isBlank()) {
                        val phonetics = first.optJSONArray("phonetics")
                        if (phonetics != null) {
                            for (i in 0 until phonetics.length()) {
                                val text = phonetics.optJSONObject(i)?.optString("text", "")?.trim().orEmpty()
                                if (text.isNotBlank()) {
                                    phonetic = text
                                    break
                                }
                            }
                        }
                    }

                    val meaningsJson = first.optJSONArray("meanings") ?: return@runCatching null
                    val meanings = mutableListOf<WordMeaning>()
                    for (i in 0 until meaningsJson.length()) {
                        val m = meaningsJson.optJSONObject(i) ?: continue
                        val pos = m.optString("partOfSpeech", "definition")
                        val defsJson = m.optJSONArray("definitions")
                        val defs = mutableListOf<WordDefinition>()
                        if (defsJson != null) {
                            for (j in 0 until minOf(defsJson.length(), 4)) {
                                val d = defsJson.optJSONObject(j) ?: continue
                                val defText = d.optString("definition", "").trim()
                                if (defText.isBlank()) continue
                                val example = d.optString("example", "").trim().takeIf { it.isNotBlank() }
                                defs.add(
                                    WordDefinition(
                                        definition = defText,
                                        example = example,
                                        synonyms = jsonStringList(d.optJSONArray("synonyms"), 5),
                                        antonyms = jsonStringList(d.optJSONArray("antonyms"), 5)
                                    )
                                )
                            }
                        }
                        if (defs.isNotEmpty()) {
                            meanings.add(
                                WordMeaning(
                                    partOfSpeech = pos,
                                    definitions = defs,
                                    synonyms = jsonStringList(m.optJSONArray("synonyms"), 6),
                                    antonyms = jsonStringList(m.optJSONArray("antonyms"), 6)
                                )
                            )
                        }
                    }

                    if (meanings.isEmpty()) return@runCatching null

                    WordEntry(
                        word = first.optString("word", word).ifBlank { word },
                        phonetic = phonetic,
                        origin = first.optString("origin", "").trim(),
                        meanings = meanings,
                        source = "Free Dictionary API"
                    )
                } finally {
                    connection?.disconnect()
                }
            }.getOrNull()
        }

        if (entry != null) Result.success(entry)
        else Result.failure(NoSuchElementException("Word not found online"))
    }

    private fun jsonStringList(arr: JSONArray?, limit: Int): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until minOf(arr.length(), limit)) {
            val s = arr.optString(i, "").trim()
            if (s.isNotBlank()) out.add(s)
        }
        return out
    }
}
