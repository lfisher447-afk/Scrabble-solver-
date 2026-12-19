package com.example.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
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
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.SequenceInputStream
import java.util.Collections
import java.util.zip.GZIPInputStream

data class OfflineDefinition(
    val definition: String?,
    val origin: String?
)

class DictionaryRepository(private val context: Context) {
    private val _stats = MutableStateFlow(DictionaryStats(isLoading = true))
    val stats: StateFlow<DictionaryStats> = _stats.asStateFlow()

    @Volatile
    private var twlTrie: WordTrie = WordTrie()

    @Volatile
    private var sowpodsTrie: WordTrie = WordTrie()

    @Volatile
    private var wwfTrie: WordTrie = WordTrie()

    @Volatile
    private var frequencyRanks: Map<String, Int> = emptyMap()

    private val offlineDbLock = Any()

    @Volatile
    private var offlineDb: SQLiteDatabase? = null

    private val metaPrefs = context.getSharedPreferences("dict_meta", Context.MODE_PRIVATE)

    suspend fun initialize() = withContext(Dispatchers.IO) {
        _stats.update { it.copy(isLoading = true, lastError = null) }
        try {
            val customTwlFile = File(context.filesDir, DictionarySlot.TWL.fileName)
            val customSowpodsFile = File(context.filesDir, DictionarySlot.SOWPODS.fileName)
            val customWwfFile = File(context.filesDir, DictionarySlot.WWF.fileName)

            val hasCustomTwl = customTwlFile.exists() && customTwlFile.length() > 0L
            val hasCustomSowpods = customSowpodsFile.exists() && customSowpodsFile.length() > 0L
            val hasCustomWwf = customWwfFile.exists() && customWwfFile.length() > 0L

            val embeddedTwl = EmbeddedWordList.twlWords
            val embeddedSowpods = EmbeddedWordList.sowpodsExtras
            val embeddedWwf = EmbeddedWordList.wwfExtras

            val newTwl = if (hasCustomTwl) {
                loadTrieFromFile(customTwlFile)
            } else {
                loadTrieFromAsset(TWL_ASSET, initialCapacity = 410_000)
                    ?: buildTrie(loadBaseAssetWords(), embeddedTwl)
            }

            val newSowpods = if (hasCustomSowpods) {
                loadTrieFromFile(customSowpodsFile)
            } else {
                loadTrieFromAsset(SOWPODS_ASSET, initialCapacity = 605_000)
                    ?: buildTrie(loadBaseAssetWords(), embeddedTwl, embeddedSowpods)
            }

            val newWwf = if (hasCustomWwf) {
                loadTrieFromFile(customWwfFile)
            } else {
                loadTrieFromAsset(TWL_ASSET, initialCapacity = 410_000)?.also { trie ->
                    embeddedWwf.forEach { trie.insert(it) }
                } ?: buildTrie(loadBaseAssetWords(), embeddedTwl, embeddedWwf)
            }

            val freq = loadFrequencyMap()

            twlTrie = newTwl
            sowpodsTrie = newSowpods
            wwfTrie = newWwf
            frequencyRanks = freq

            val existingDb = File(context.filesDir, OFFLINE_DB_FILE)
            val dbAlreadyExtracted = existingDb.exists() && existingDb.length() >= MIN_OFFLINE_DB_BYTES

            _stats.value = DictionaryStats(
                twlCount = newTwl.size,
                sowpodsCount = newSowpods.size,
                wwfCount = newWwf.size,
                definitionCount = KNOWN_DEFINITION_COUNT,
                etymologyCount = KNOWN_ETYMOLOGY_COUNT,
                frequencyCount = freq.size,
                offlineDbReady = dbAlreadyExtracted,
                customTwlLoaded = hasCustomTwl,
                customSowpodsLoaded = hasCustomSowpods,
                customWwfLoaded = hasCustomWwf,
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

    /** Pre-warms the bundled compressed SQLite lexicon (110K definitions + 112K etymologies). */
    suspend fun warmOfflineDefinitions() = withContext(Dispatchers.IO) {
        val db = getOrOpenOfflineDb()
        if (db != null) {
            val (defCount, etyCount) = queryDbCounts(db)
            _stats.update {
                it.copy(
                    offlineDbReady = true,
                    definitionCount = if (defCount > 0) defCount else it.definitionCount,
                    etymologyCount = if (etyCount > 0) etyCount else it.etymologyCount
                )
            }
        }
    }

    fun getTrie(mode: GameMode): WordTrie = when (mode) {
        GameMode.SCRABBLE_US -> twlTrie
        GameMode.SCRABBLE_UK -> sowpodsTrie
        GameMode.WWF -> wwfTrie
    }

    fun getHooks(rawWord: String, mode: GameMode): WordHooks {
        val clean = rawWord.uppercase().filter { it in 'A'..'Z' }
        return getTrie(mode).findHooks(clean)
    }

    fun getFrequencyRank(rawWord: String): Int? =
        frequencyRanks[rawWord.uppercase().filter { it in 'A'..'Z' }]

    fun checkWord(rawWord: String, mode: GameMode = GameMode.SCRABBLE_US): WordCheckResult {
        val clean = rawWord.uppercase().filter { it in 'A'..'Z' }
        val hooks = if (clean.length >= 2) getTrie(mode).findHooks(clean) else WordHooks()
        return WordCheckResult(
            word = clean,
            validInTwl = twlTrie.contains(clean),
            validInSowpods = sowpodsTrie.contains(clean),
            validInWwf = wwfTrie.contains(clean),
            scrabbleScore = ScoringEngine.scoreWord(clean, GameMode.SCRABBLE_US),
            wwfScore = ScoringEngine.scoreWord(clean, GameMode.WWF),
            letterCount = clean.length,
            hooks = hooks,
            frequencyRank = frequencyRanks[clean]
        )
    }

    /**
     * Looks up a word's definition and etymology from the bundled compressed SQLite lexicon
     * (`offline_dictionary_00..03.bin`). Falls back to inflected stem lookup (e.g. -S/-ED/-ING)
     * so Scrabble plays almost always display helpful context.
     */
    suspend fun lookupDefinition(rawWord: String): OfflineDefinition? = withContext(Dispatchers.IO) {
        val normalized = rawWord.trim().lowercase()
        if (normalized.length < 2 || !normalized.all { it in 'a'..'z' }) return@withContext null

        val db = getOrOpenOfflineDb() ?: return@withContext null
        try {
            val direct = querySingleWord(db, normalized)
            if (direct != null) return@withContext direct

            // Fallback stem candidates for plurals / past / progressive / comparative forms
            val candidates = buildStemCandidates(normalized)
            for ((stem, label) in candidates) {
                val found = querySingleWord(db, stem)
                if (found != null && found.definition != null) {
                    return@withContext OfflineDefinition(
                        definition = "[$label of ${stem.uppercase()}] ${found.definition}",
                        origin = found.origin
                    )
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun querySingleWord(db: SQLiteDatabase, word: String): OfflineDefinition? {
        var definition: String? = null
        var origin: String? = null

        db.rawQuery(
            "SELECT definition FROM offline_words WHERE word = ? LIMIT 1",
            arrayOf(word)
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                definition = cursor.getString(0)?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() }
            }
        }

        db.rawQuery(
            "SELECT etymology FROM etymologies WHERE word = ? LIMIT 1",
            arrayOf(word)
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                origin = cursor.getString(0)?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() }
            }
        }

        return if (definition == null && origin == null) null else OfflineDefinition(definition, origin)
    }

    private fun buildStemCandidates(word: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        if (word.length > 4 && word.endsWith("ies")) out.add(word.dropLast(3) + "y" to "plural/form")
        if (word.length > 4 && word.endsWith("es")) out.add(word.dropLast(2) to "plural/form")
        if (word.length > 3 && word.endsWith("s")) out.add(word.dropLast(1) to "plural/form")
        if (word.length > 5 && word.endsWith("ing")) {
            val base = word.dropLast(3)
            out.add(base to "present participle")
            out.add(base + "e" to "present participle")
            if (base.length >= 3 && base.last() == base[base.length - 2]) {
                out.add(base.dropLast(1) to "present participle")
            }
        }
        if (word.length > 4 && word.endsWith("ed")) {
            val base = word.dropLast(2)
            out.add(base to "past tense")
            out.add(base + "e" to "past tense")
            if (base.endsWith("i")) out.add(base.dropLast(1) + "y" to "past tense")
            if (base.length >= 3 && base.last() == base[base.length - 2]) {
                out.add(base.dropLast(1) to "past tense")
            }
        }
        if (word.length > 4 && word.endsWith("er")) {
            val base = word.dropLast(2)
            out.add(base to "form")
            out.add(base + "e" to "form")
        }
        return out.distinctBy { it.first }
    }

    private fun queryDbCounts(db: SQLiteDatabase): Pair<Int, Int> {
        return try {
            var defs = 0
            var etys = 0
            db.rawQuery("SELECT count(*) FROM offline_words", null).use { c ->
                if (c.moveToFirst()) defs = c.getInt(0)
            }
            db.rawQuery("SELECT count(*) FROM etymologies", null).use { c ->
                if (c.moveToFirst()) etys = c.getInt(0)
            }
            defs to etys
        } catch (_: Exception) {
            0 to 0
        }
    }

    private fun getOrOpenOfflineDb(): SQLiteDatabase? {
        offlineDb?.takeIf { it.isOpen }?.let { return it }
        synchronized(offlineDbLock) {
            offlineDb?.takeIf { it.isOpen }?.let { return it }
            return try {
                val dbFile = File(context.filesDir, OFFLINE_DB_FILE)
                if (!dbFile.exists() || dbFile.length() < MIN_OFFLINE_DB_BYTES) {
                    extractBundledOfflineDb(dbFile)
                }
                if (!dbFile.exists() || dbFile.length() < MIN_OFFLINE_DB_BYTES) {
                    return null
                }
                SQLiteDatabase.openDatabase(
                    dbFile.absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
                ).also { offlineDb = it }
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun extractBundledOfflineDb(targetFile: File) {
        val tempFile = File(context.filesDir, "$OFFLINE_DB_FILE.tmp")
        val partStreams = mutableListOf<InputStream>()
        try {
            for (partName in OFFLINE_DB_PARTS) {
                partStreams.add(context.assets.open(partName))
            }
            SequenceInputStream(Collections.enumeration(partStreams)).use { combined ->
                GZIPInputStream(combined, 64 * 1024).use { gzip ->
                    FileOutputStream(tempFile).use { out ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = gzip.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                        }
                        out.flush()
                    }
                }
            }
            if (targetFile.exists()) targetFile.delete()
            tempFile.renameTo(targetFile)
        } catch (_: Exception) {
            tempFile.delete()
            partStreams.forEach { runCatching { it.close() } }
        }
    }

    suspend fun importCustomDictionary(uri: Uri, slot: DictionarySlot): Result<Int> =
        withContext(Dispatchers.IO) {
            _stats.update { it.copy(isLoading = true, lastError = null) }
            try {
                val targetFile = File(context.filesDir, slot.fileName)
                val tempFile = File(context.filesDir, "${slot.fileName}.tmp")
                val inputStream = context.contentResolver.openInputStream(uri)
                    ?: return@withContext Result.failure(IllegalStateException("Unable to open selected file"))

                val newTrie = WordTrie(initialCapacity = 16_384)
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

    private fun loadFrequencyMap(): Map<String, Int> {
        return try {
            val map = HashMap<String, Int>(30_000)
            context.assets.open(FREQUENCY_ASSET).use { stream ->
                BufferedReader(InputStreamReader(stream), 32 * 1024).use { reader ->
                    var rank = 1
                    var line: String? = reader.readLine()
                    while (line != null) {
                        val w = line.trim().uppercase()
                        if (w.isNotEmpty() && w.all { it in 'A'..'Z' }) {
                            map.putIfAbsent(w, rank)
                            rank++
                        }
                        line = reader.readLine()
                    }
                }
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun loadTrieFromAsset(assetName: String, initialCapacity: Int): WordTrie? {
        return try {
            val trie = WordTrie(initialCapacity = initialCapacity)
            context.assets.open(assetName).use { stream ->
                BufferedReader(InputStreamReader(stream), 64 * 1024).use { reader ->
                    var line: String? = reader.readLine()
                    while (line != null) {
                        val trimmed = line.trim()
                        if (trimmed.length in 2..15) {
                            trie.insert(trimmed)
                        }
                        line = reader.readLine()
                    }
                }
            }
            if (trie.size > 0) trie else null
        } catch (_: Exception) {
            null
        }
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
        val trie = WordTrie(initialCapacity = 16_384)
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

    companion object {
        private const val TWL_ASSET = "twl_words.txt"
        private const val SOWPODS_ASSET = "sowpods_words.txt"
        private const val FREQUENCY_ASSET = "frequency.txt"
        private const val OFFLINE_DB_FILE = "offline_dictionary.db"
        private const val MIN_OFFLINE_DB_BYTES = 1024L * 1024L
        private const val KNOWN_DEFINITION_COUNT = 110_474
        private const val KNOWN_ETYMOLOGY_COUNT = 112_748
        private val OFFLINE_DB_PARTS = listOf(
            "offline_dictionary_00.bin",
            "offline_dictionary_01.bin",
            "offline_dictionary_02.bin",
            "offline_dictionary_03.bin"
        )
    }
}
