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
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.SequenceInputStream
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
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

    private val nswlDefsLock = Any()

    @Volatile
    private var nswlDefinitions: Map<String, String>? = null

    private val onlineCache = ConcurrentHashMap<String, WordEntry>()
    private val onlineCacheFile by lazy { File(context.filesDir, ONLINE_CACHE_FILE) }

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
                loadTrieFromAsset(NSWL2023_ASSET, initialCapacity = 460_000)
                    ?: loadTrieFromAsset(TWL_ASSET, initialCapacity = 410_000)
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
                loadTrieFromAsset(NSWL2023_ASSET, initialCapacity = 460_000)?.also { trie ->
                    embeddedWwf.forEach { trie.insert(it) }
                } ?: loadTrieFromAsset(TWL_ASSET, initialCapacity = 410_000)?.also { trie ->
                    embeddedWwf.forEach { trie.insert(it) }
                } ?: buildTrie(loadBaseAssetWords(), embeddedTwl, embeddedWwf)
            }

            val freq = loadFrequencyMap()
            loadOnlineCache()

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
                definitionCount = KNOWN_NSWL_DEF_COUNT,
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

    /** Pre-warms the bundled NWL2023 definitions and compressed SQLite etymologies. */
    suspend fun warmOfflineDefinitions() = withContext(Dispatchers.IO) {
        val nswlCount = ensureNswlDefinitionsLoaded().size
        val db = getOrOpenOfflineDb()
        if (db != null) {
            val (defCount, etyCount) = queryDbCounts(db)
            _stats.update {
                it.copy(
                    offlineDbReady = true,
                    definitionCount = maxOf(nswlCount, if (defCount > 0) defCount else it.definitionCount),
                    etymologyCount = if (etyCount > 0) etyCount else it.etymologyCount
                )
            }
        } else if (nswlCount > 0) {
            _stats.update {
                it.copy(definitionCount = nswlCount)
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
     * Resolves a rich structured [WordEntry] in priority order:
     * 1. Curated [BuiltInDictionary] (instant, phonetics + examples + synonyms/antonyms)
     * 2. Cached Free Dictionary API responses
     * 3. Bundled SQLite Webster lexicon parsed with [WebsterParser] (with full English stemming)
     * 4. Optional live Free Dictionary API fallback for modern words (cached to disk on hit)
     */
    suspend fun lookupRichEntry(
        rawWord: String,
        allowOnlineFallback: Boolean = true
    ): WordEntry? = withContext(Dispatchers.IO) {
        val normalized = rawWord.trim().lowercase(Locale.ROOT)
        if (normalized.length < 2 || !normalized.all { it in 'a'..'z' }) return@withContext null

        // 1. Official NWL2023 / NSWL2023 definition (instant, authoritative Scrabble GO meaning + inflections)
        val nswlRaw = ensureNswlDefinitionsLoaded()[normalized.uppercase(Locale.ROOT)]
        val nswlEntry = nswlRaw?.let { NswlDefinitionParser.parse(normalized, it) }

        // 2. Curated built-in rich entries (phonetics + examples + synonyms/antonyms)
        BuiltInDictionary.find(normalized)?.let { curated ->
            val mergedOrigin = curated.origin.ifBlank { nswlEntry?.origin.orEmpty() }
            return@withContext curated.copy(
                origin = mergedOrigin,
                source = if (nswlEntry != null) "NWL2023 + Curated" else "Curated"
            )
        }

        // 3. Cached online entries
        onlineCache[normalized]?.let { cached ->
            return@withContext cached
        }

        // 4. Return official NWL2023 entry immediately (enriched with Webster etymology when available)
        if (nswlEntry != null) {
            val ety = getOrOpenOfflineDb()?.let { db ->
                runCatching { queryEtymology(db, normalized) }.getOrNull()
            }.orEmpty()
            return@withContext if (ety.isNotBlank()) nswlEntry.copy(origin = ety) else nswlEntry
        }

        // 5. Offline SQLite Webster lexicon with English stemming
        val db = getOrOpenOfflineDb()
        var directOrigin = ""
        if (db != null) {
            try {
                directOrigin = queryEtymology(db, normalized).orEmpty()
                val candidates = WebsterParser.buildEnglishCandidates(normalized)
                for ((candidate, stemLabel) in candidates) {
                    val rawDef = queryRawDefinition(db, candidate)
                    if (!rawDef.isNullOrBlank()) {
                        val origin = if (candidate == normalized) {
                            directOrigin
                        } else {
                            queryEtymology(db, candidate).orEmpty().ifBlank { directOrigin }
                        }
                        val stemNote = stemLabel?.let { "$it of ${candidate.uppercase(Locale.ROOT)}" }
                        return@withContext WebsterParser.parse(
                            word = normalized,
                            raw = rawDef,
                            origin = origin,
                            stemNote = stemNote
                        )
                    }
                }
            } catch (_: Exception) {
                // Fall through to online fallback if available
            }
        }

        // 4. Optional live Free Dictionary API fallback
        if (allowOnlineFallback) {
            val onlineResult = OnlineDictionaryService.fetchWordOnline(normalized).getOrNull()
            if (onlineResult != null) {
                val enriched = if (onlineResult.origin.isBlank() && directOrigin.isNotBlank()) {
                    onlineResult.copy(origin = directOrigin)
                } else {
                    onlineResult
                }
                onlineCache[normalized] = enriched
                saveOnlineCache()
                return@withContext enriched
            }
        }

        // 5. Etymology-only fallback if available
        if (directOrigin.isNotBlank()) {
            return@withContext WordEntry(
                word = normalized,
                origin = directOrigin,
                meanings = emptyList(),
                source = "Webster Offline"
            )
        }

        null
    }

    /**
     * Looks up a word's definition and etymology from offline sources (curated + bundled SQLite).
     */
    suspend fun lookupDefinition(rawWord: String): OfflineDefinition? {
        val entry = lookupRichEntry(rawWord, allowOnlineFallback = false) ?: return null
        val defText = entry.primaryDefinitionText
        val originText = entry.origin.takeIf { it.isNotBlank() }
        return if (defText == null && originText == null) null else OfflineDefinition(defText, originText)
    }

    /**
     * Generates fuzzy "Did you mean?" spelling suggestions using phonetic prefix expansion,
     * repeated-character collapsing, parameterized SQLite LIKE queries, and Levenshtein distance.
     */
    suspend fun getDidYouMeanSuggestions(rawWord: String): List<String> = withContext(Dispatchers.IO) {
        val normalized = rawWord.trim().lowercase(Locale.ROOT).filter { it in 'a'..'z' }
        if (normalized.length < 2) return@withContext emptyList()

        val prefixes = LinkedHashSet<String>()
        if (normalized.length >= 2) prefixes.add(normalized.take(2))
        if (normalized.length >= 3) prefixes.add(normalized.take(3))

        // Collapsed repeated characters (e.g., "accomodate" -> "acomodate")
        val collapsed = normalized.replace(Regex("(.)\\1+"), "$1")
        if (collapsed != normalized && collapsed.length >= 2) {
            prefixes.add(collapsed.take(2))
            if (collapsed.length >= 3) prefixes.add(collapsed.take(3))
        }

        // Phonetic prefix substitutions
        val phoneticMap = mapOf(
            "ph" to "f",
            "f" to "ph",
            "wh" to "w",
            "w" to "wh",
            "sc" to "sk",
            "sk" to "sc",
            "c" to "k",
            "k" to "c",
            "s" to "c",
            "j" to "g",
            "g" to "j",
            "x" to "z",
            "z" to "s"
        )
        for ((from, to) in phoneticMap) {
            if (normalized.startsWith(from)) {
                val swapped = to + normalized.removePrefix(from)
                if (swapped.length >= 2) prefixes.add(swapped.take(minOf(3, swapped.length)))
            }
        }

        val candidates = LinkedHashSet<String>()
        // Include curated dictionary matches
        BuiltInDictionary.search(normalized.take(minOf(3, normalized.length))).forEach {
            candidates.add(it.lowercase(Locale.ROOT))
        }

        val minLen = maxOf(2, normalized.length - 2)
        val maxLen = normalized.length + 2
        val db = getOrOpenOfflineDb()
        if (db != null) {
            for (prefix in prefixes.take(6)) {
                val pattern = "$prefix%"
                val args = arrayOf(pattern, minLen.toString(), maxLen.toString())
                runCatching {
                    db.rawQuery(
                        "SELECT word FROM offline_words WHERE word LIKE ? AND length(word) BETWEEN ? AND ? LIMIT 40",
                        args
                    ).use { cursor ->
                        while (cursor.moveToNext()) {
                            cursor.getString(0)?.lowercase(Locale.ROOT)?.let { candidates.add(it) }
                        }
                    }
                }
                runCatching {
                    db.rawQuery(
                        "SELECT word FROM scrabble_words WHERE word LIKE ? AND length(word) BETWEEN ? AND ? LIMIT 40",
                        args
                    ).use { cursor ->
                        while (cursor.moveToNext()) {
                            cursor.getString(0)?.lowercase(Locale.ROOT)?.let { candidates.add(it) }
                        }
                    }
                }
            }
        }

        candidates
            .asSequence()
            .filter { it != normalized && it.all { ch -> ch in 'a'..'z' } }
            .map { cand ->
                val dist = WebsterParser.levenshteinDistance(normalized, cand)
                val upper = cand.uppercase(Locale.ROOT)
                val inScrabble = twlTrie.contains(upper) || sowpodsTrie.contains(upper)
                Triple(upper, dist, inScrabble)
            }
            .filter { (_, dist, _) -> dist in 1..3 }
            .sortedWith(
                compareBy<Triple<String, Int, Boolean>> { it.second }
                    .thenByDescending { it.third }
                    .thenBy { kotlin.math.abs(it.first.length - normalized.length) }
                    .thenBy { frequencyRanks[it.first] ?: Int.MAX_VALUE }
                    .thenBy { it.first }
            )
            .map { it.first }
            .distinct()
            .take(8)
            .toList()
    }

    private fun queryRawDefinition(db: SQLiteDatabase, word: String): String? {
        return db.rawQuery(
            "SELECT definition FROM offline_words WHERE word = ? LIMIT 1",
            arrayOf(word)
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getString(0)?.trim()?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
        }
    }

    private fun queryEtymology(db: SQLiteDatabase, word: String): String? {
        return db.rawQuery(
            "SELECT etymology FROM etymologies WHERE word = ? LIMIT 1",
            arrayOf(word)
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getString(0)?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
        }
    }

    private fun loadOnlineCache() {
        if (!onlineCacheFile.exists()) return
        runCatching {
            val root = JSONObject(onlineCacheFile.readText(Charsets.UTF_8))
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = root.optJSONObject(key) ?: continue
                val meaningsJson = obj.optJSONArray("meanings") ?: continue
                val meanings = mutableListOf<WordMeaning>()
                for (i in 0 until meaningsJson.length()) {
                    val mObj = meaningsJson.optJSONObject(i) ?: continue
                    val defsJson = mObj.optJSONArray("definitions") ?: continue
                    val defs = mutableListOf<WordDefinition>()
                    for (j in 0 until defsJson.length()) {
                        val dObj = defsJson.optJSONObject(j) ?: continue
                        val defText = dObj.optString("definition", "")
                        if (defText.isBlank()) continue
                        defs.add(
                            WordDefinition(
                                definition = defText,
                                example = dObj.optString("example", "").takeIf { it.isNotBlank() },
                                synonyms = jsonArrayToList(dObj.optJSONArray("synonyms")),
                                antonyms = jsonArrayToList(dObj.optJSONArray("antonyms"))
                            )
                        )
                    }
                    if (defs.isNotEmpty()) {
                        meanings.add(
                            WordMeaning(
                                partOfSpeech = mObj.optString("partOfSpeech", "definition"),
                                definitions = defs,
                                synonyms = jsonArrayToList(mObj.optJSONArray("synonyms")),
                                antonyms = jsonArrayToList(mObj.optJSONArray("antonyms"))
                            )
                        )
                    }
                }
                onlineCache[key] = WordEntry(
                    word = obj.optString("word", key),
                    phonetic = obj.optString("phonetic", ""),
                    origin = obj.optString("origin", ""),
                    meanings = meanings,
                    source = obj.optString("source", "Free Dictionary API"),
                    stemNote = obj.optString("stemNote", "").takeIf { it.isNotBlank() }
                )
            }
        }
    }

    private fun saveOnlineCache() {
        runCatching {
            val entries = onlineCache.entries.take(MAX_ONLINE_CACHE_ENTRIES)
            val root = JSONObject()
            for ((key, entry) in entries) {
                val meaningsArr = JSONArray()
                for (m in entry.meanings) {
                    val defsArr = JSONArray()
                    for (d in m.definitions) {
                        defsArr.put(
                            JSONObject().apply {
                                put("definition", d.definition)
                                d.example?.let { put("example", it) }
                                if (d.synonyms.isNotEmpty()) put("synonyms", JSONArray(d.synonyms))
                                if (d.antonyms.isNotEmpty()) put("antonyms", JSONArray(d.antonyms))
                            }
                        )
                    }
                    meaningsArr.put(
                        JSONObject().apply {
                            put("partOfSpeech", m.partOfSpeech)
                            put("definitions", defsArr)
                            if (m.synonyms.isNotEmpty()) put("synonyms", JSONArray(m.synonyms))
                            if (m.antonyms.isNotEmpty()) put("antonyms", JSONArray(m.antonyms))
                        }
                    )
                }
                root.put(
                    key,
                    JSONObject().apply {
                        put("word", entry.word)
                        put("phonetic", entry.phonetic)
                        put("origin", entry.origin)
                        put("source", entry.source)
                        entry.stemNote?.let { put("stemNote", it) }
                        put("meanings", meaningsArr)
                    }
                )
            }
            val tmp = File(onlineCacheFile.parentFile, "${onlineCacheFile.name}.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (onlineCacheFile.exists()) onlineCacheFile.delete()
            tmp.renameTo(onlineCacheFile)
        }
    }

    private fun jsonArrayToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotBlank()) out.add(s)
        }
        return out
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

    private fun ensureNswlDefinitionsLoaded(): Map<String, String> {
        nswlDefinitions?.let { return it }
        synchronized(nswlDefsLock) {
            nswlDefinitions?.let { return it }
            return try {
                val map = HashMap<String, String>(205_000)
                context.assets.open(NSWL2023_DEFS_ASSET).use { stream ->
                    GZIPInputStream(stream, 64 * 1024).use { gz ->
                        BufferedReader(InputStreamReader(gz, Charsets.UTF_8), 64 * 1024).use { reader ->
                            var line: String? = reader.readLine()
                            while (line != null) {
                                val tab = line.indexOf('\t')
                                if (tab > 0) {
                                    map[line.substring(0, tab)] = line.substring(tab + 1)
                                }
                                line = reader.readLine()
                            }
                        }
                    }
                }
                map.also { nswlDefinitions = it }
            } catch (_: Exception) {
                emptyMap<String, String>().also { nswlDefinitions = it }
            }
        }
    }

    companion object {
        private const val NSWL2023_ASSET = "nswl2023_words.txt"
        private const val NSWL2023_DEFS_ASSET = "nswl2023_defs.txt.gz"
        private const val TWL_ASSET = "twl_words.txt"
        private const val SOWPODS_ASSET = "sowpods_words.txt"
        private const val FREQUENCY_ASSET = "frequency.txt"
        private const val OFFLINE_DB_FILE = "offline_dictionary.db"
        private const val ONLINE_CACHE_FILE = "online_dict_cache.json"
        private const val MAX_ONLINE_CACHE_ENTRIES = 200
        private const val MIN_OFFLINE_DB_BYTES = 1024L * 1024L
        private const val KNOWN_NSWL_DEF_COUNT = 195_747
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
