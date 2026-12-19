package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

class DictionaryRepository(private val context: Context) {
    private val _stats = MutableStateFlow(DictionaryStats(isLoading = true))
    val stats: StateFlow<DictionaryStats> = _stats.asStateFlow()

    @Volatile
    private var twlTrie: WordTrie = WordTrie()

    @Volatile
    private var sowpodsTrie: WordTrie = WordTrie()

    @Volatile
    private var wwfTrie: WordTrie = WordTrie()

    private val metaPrefs = context.getSharedPreferences("dict_meta", Context.MODE_PRIVATE)

    suspend fun initialize() = withContext(Dispatchers.IO) {
        _stats.update { it.copy(isLoading = true, lastError = null) }
        try {
            val baseWords = loadBaseAssetWords()
            val embeddedTwl = EmbeddedWordList.twlWords
            val embeddedSowpods = EmbeddedWordList.sowpodsExtras
            val embeddedWwf = EmbeddedWordList.wwfExtras

            val customTwlFile = File(context.filesDir, DictionarySlot.TWL.fileName)
            val customSowpodsFile = File(context.filesDir, DictionarySlot.SOWPODS.fileName)
            val customWwfFile = File(context.filesDir, DictionarySlot.WWF.fileName)

            val newTwl = if (customTwlFile.exists() && customTwlFile.length() > 0L) {
                loadTrieFromFile(customTwlFile)
            } else {
                buildTrie(baseWords, embeddedTwl)
            }

            val newSowpods = if (customSowpodsFile.exists() && customSowpodsFile.length() > 0L) {
                loadTrieFromFile(customSowpodsFile)
            } else {
                buildTrie(baseWords, embeddedTwl, embeddedSowpods)
            }

            val newWwf = if (customWwfFile.exists() && customWwfFile.length() > 0L) {
                loadTrieFromFile(customWwfFile)
            } else {
                buildTrie(baseWords, embeddedTwl, embeddedWwf)
            }

            twlTrie = newTwl
            sowpodsTrie = newSowpods
            wwfTrie = newWwf

            _stats.value = DictionaryStats(
                twlCount = newTwl.size,
                sowpodsCount = newSowpods.size,
                wwfCount = newWwf.size,
                customTwlLoaded = customTwlFile.exists() && customTwlFile.length() > 0L,
                customSowpodsLoaded = customSowpodsFile.exists() && customSowpodsFile.length() > 0L,
                customWwfLoaded = customWwfFile.exists() && customWwfFile.length() > 0L,
                customTwlName = metaPrefs.getString("name_${DictionarySlot.TWL.name}", null),
                customSowpodsName = metaPrefs.getString("name_${DictionarySlot.SOWPODS.name}", null),
                customWwfName = metaPrefs.getString("name_${DictionarySlot.WWF.name}", null),
                isLoading = false,
                lastError = null
            )
        } catch (e: Exception) {
            val fallbackTwl = buildTrie(EmbeddedWordList.twlWords)
            val fallbackSowpods = buildTrie(EmbeddedWordList.twlWords, EmbeddedWordList.sowpodsExtras)
            val fallbackWwf = buildTrie(EmbeddedWordList.twlWords, EmbeddedWordList.wwfExtras)
            twlTrie = fallbackTwl
            sowpodsTrie = fallbackSowpods
            wwfTrie = fallbackWwf
            _stats.value = DictionaryStats(
                twlCount = fallbackTwl.size,
                sowpodsCount = fallbackSowpods.size,
                wwfCount = fallbackWwf.size,
                isLoading = false,
                lastError = e.localizedMessage ?: "Failed to load dictionary"
            )
        }
    }

    fun getTrie(mode: GameMode): WordTrie = when (mode) {
        GameMode.SCRABBLE_US -> twlTrie
        GameMode.SCRABBLE_UK -> sowpodsTrie
        GameMode.WWF -> wwfTrie
    }

    fun checkWord(rawWord: String): WordCheckResult {
        val clean = rawWord.uppercase().filter { it in 'A'..'Z' }
        return WordCheckResult(
            word = clean,
            validInTwl = twlTrie.contains(clean),
            validInSowpods = sowpodsTrie.contains(clean),
            validInWwf = wwfTrie.contains(clean),
            scrabbleScore = ScoringEngine.scoreWord(clean, GameMode.SCRABBLE_US),
            wwfScore = ScoringEngine.scoreWord(clean, GameMode.WWF),
            letterCount = clean.length
        )
    }

    suspend fun importCustomDictionary(uri: Uri, slot: DictionarySlot): Result<Int> =
        withContext(Dispatchers.IO) {
            _stats.update { it.copy(isLoading = true, lastError = null) }
            try {
                val targetFile = File(context.filesDir, slot.fileName)
                val tempFile = File(context.filesDir, "${slot.fileName}.tmp")
                val inputStream = context.contentResolver.openInputStream(uri)
                    ?: return@withContext Result.failure(IllegalStateException("Unable to open selected file"))

                val newTrie = WordTrie()
                var validLines = 0
                inputStream.use { stream ->
                    BufferedReader(InputStreamReader(stream)).use { reader ->
                        tempFile.bufferedWriter().use { writer ->
                            var line: String? = reader.readLine()
                            while (line != null) {
                                val token = line.trim().substringBefore(' ').substringBefore('\t').uppercase()
                                if (token.length in 2..15 && token.all { it in 'A'..'Z' }) {
                                    if (newTrie.insert(token)) {
                                        writer.write(token)
                                        writer.newLine()
                                        validLines++
                                    }
                                }
                                line = reader.readLine()
                            }
                        }
                    }
                }

                if (validLines == 0) {
                    tempFile.delete()
                    _stats.update { it.copy(isLoading = false, lastError = "No valid words found in file") }
                    return@withContext Result.failure(IllegalArgumentException("No valid alphabetic words found in file"))
                }

                if (targetFile.exists()) targetFile.delete()
                tempFile.renameTo(targetFile)

                val displayName = queryDisplayName(uri) ?: slot.fileName
                metaPrefs.edit().putString("name_${slot.name}", displayName).apply()

                when (slot) {
                    DictionarySlot.TWL -> twlTrie = newTrie
                    DictionarySlot.SOWPODS -> sowpodsTrie = newTrie
                    DictionarySlot.WWF -> wwfTrie = newTrie
                }

                _stats.update {
                    it.copy(
                        twlCount = twlTrie.size,
                        sowpodsCount = sowpodsTrie.size,
                        wwfCount = wwfTrie.size,
                        customTwlLoaded = if (slot == DictionarySlot.TWL) true else it.customTwlLoaded,
                        customSowpodsLoaded = if (slot == DictionarySlot.SOWPODS) true else it.customSowpodsLoaded,
                        customWwfLoaded = if (slot == DictionarySlot.WWF) true else it.customWwfLoaded,
                        customTwlName = if (slot == DictionarySlot.TWL) displayName else it.customTwlName,
                        customSowpodsName = if (slot == DictionarySlot.SOWPODS) displayName else it.customSowpodsName,
                        customWwfName = if (slot == DictionarySlot.WWF) displayName else it.customWwfName,
                        isLoading = false,
                        lastError = null
                    )
                }
                Result.success(validLines)
            } catch (e: Exception) {
                _stats.update {
                    it.copy(isLoading = false, lastError = e.localizedMessage ?: "Import failed")
                }
                Result.failure(e)
            }
        }

    suspend fun resetDictionary(slot: DictionarySlot) = withContext(Dispatchers.IO) {
        val file = File(context.filesDir, slot.fileName)
        if (file.exists()) file.delete()
        metaPrefs.edit().remove("name_${slot.name}").apply()
        initialize()
    }

    private fun loadBaseAssetWords(): List<String> {
        return try {
            context.assets.open("words.txt").use { stream ->
                BufferedReader(InputStreamReader(stream)).use { reader ->
                    val list = mutableListOf<String>()
                    reader.forEachLine { raw ->
                        val w = raw.trim().uppercase()
                        if (w.length in 2..15 && w.all { it in 'A'..'Z' }) {
                            list.add(w)
                        }
                    }
                    list
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun loadTrieFromFile(file: File): WordTrie {
        val trie = WordTrie()
        file.bufferedReader().use { reader ->
            reader.forEachLine { line ->
                val word = line.trim()
                if (word.isNotEmpty()) trie.insert(word)
            }
        }
        return trie
    }

    private fun buildTrie(vararg lists: List<String>): WordTrie {
        val trie = WordTrie()
        for (list in lists) {
            for (word in list) {
                trie.insert(word)
            }
        }
        return trie
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Exception) {
            null
        }
    }
}
