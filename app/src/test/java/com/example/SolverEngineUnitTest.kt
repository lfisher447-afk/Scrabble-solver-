package com.example

import com.example.data.BoardCell
import com.example.data.BoardLayout
import com.example.data.EmbeddedWordList
import com.example.data.GameMode
import com.example.data.LetterStatus
import com.example.data.ScoringEngine
import com.example.data.UnscrambleFilter
import com.example.data.WordTrie
import com.example.domain.solver.BoardSolverEngine
import com.example.domain.solver.QueensSolver
import com.example.domain.solver.SpellingBeeSolver
import com.example.domain.solver.UnscramblerEngine
import com.example.domain.solver.WordleSlot
import com.example.domain.solver.WordleSolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SolverEngineUnitTest {
    private fun buildSampleTrie(): WordTrie {
        val trie = WordTrie()
        EmbeddedWordList.twlWords.forEach { trie.insert(it) }
        return trie
    }

    @Test
    fun scoringEngine_scrabbleVsWwf() {
        // QUIZ: Q(10)+U(1)+I(1)+Z(10) = 22 Scrabble; WWF: Q(10)+U(2)+I(1)+Z(10) = 23
        assertEquals(22, ScoringEngine.scoreWord("QUIZ", GameMode.SCRABBLE_US))
        assertEquals(23, ScoringEngine.scoreWord("QUIZ", GameMode.WWF))
        // Bingo bonuses
        assertEquals(50, GameMode.SCRABBLE_US.bingoBonus)
        assertEquals(35, GameMode.WWF.bingoBonus)
        // Wildcard contributes 0
        assertEquals(12, ScoringEngine.scoreWord("QUIZ", GameMode.SCRABBLE_US, wildcardIndices = setOf(0)))
    }

    @Test
    fun unscrambler_supportsWildcardsAndFilters() {
        val trie = buildSampleTrie()
        val matches = UnscramblerEngine.unscramble(
            rawRack = "QU?Z",
            trie = trie,
            mode = GameMode.SCRABBLE_US,
            filter = UnscrambleFilter(startsWith = "Q", exactLength = 4)
        )
        assertTrue(matches.any { it.word == "QUIZ" })
        val quiz = matches.first { it.word == "QUIZ" }
        assertEquals(setOf(2), quiz.wildcardIndices)
    }

    @Test
    fun boardSolver_generatesOpeningAndAnchoredMoves() {
        val trie = buildSampleTrie()
        val emptyBoard = BoardLayout.emptyTileGrid()
        val bonus = BoardLayout.getStandardBoard(GameMode.SCRABBLE_US)
        val opening = BoardSolverEngine.findBestMoves(emptyBoard, bonus, "QUIZATE", trie, GameMode.SCRABBLE_US)
        assertTrue("Expected valid opening moves", opening.isNotEmpty())
        assertTrue("Opening top move must be positive score", opening.first().score > 0)

        // Place BOARD on row 7 cols 5..9
        val populated = BoardLayout.emptyTileGrid()
        "BOARD".forEachIndexed { i, ch -> populated[7][5 + i] = BoardCell(ch) }
        val anchored = BoardSolverEngine.findBestMoves(populated, bonus, "SERTIA?", trie, GameMode.SCRABBLE_US)
        assertTrue("Expected valid anchored moves", anchored.isNotEmpty())
        assertTrue("Moves must reuse existing board tiles", anchored.all { it.tilesUsed.isNotEmpty() })
    }

    @Test
    fun wordleSolver_filtersGreenYellowGray() {
        val trie = buildSampleTrie()
        val slots = listOf(
            WordleSlot('Q', LetterStatus.GREEN),
            WordleSlot('U', LetterStatus.GREEN),
            WordleSlot('A', LetterStatus.YELLOW),
            WordleSlot(null, LetterStatus.GRAY),
            WordleSlot(null, LetterStatus.GRAY)
        )
        val matches = WordleSolver.solve(slots, excludedLetters = "ZX", yellowLetters = "", trie = trie)
        assertTrue(matches.all { it.startsWith("QU") && it[2] != 'A' && 'A' in it && 'Z' !in it && 'X' !in it })
    }

    @Test
    fun spellingBee_requiresCenterAndDetectsPangram() {
        val trie = buildSampleTrie()
        val results = SpellingBeeSolver.solve(centerLetter = 'A', outerLetters = "RTLEPS", trie = trie)
        assertTrue(results.isNotEmpty())
        assertTrue(results.all { 'A' in it.word && it.word.length >= 4 })
    }

    @Test
    fun queensSolver_findsValidNonTouchingSolution() {
        val regions = QueensSolver.defaultRegions(5)
        val solution = QueensSolver.solve(regions)
        assertNotNull(solution)
        val p = solution!!.placements
        assertEquals(5, p.toSet().size) // unique columns
        val usedRegions = mutableSetOf<Int>()
        for (r in 0 until 5) {
            assertTrue(usedRegions.add(regions[r][p[r]])) // unique regions
            if (r > 0) assertTrue(abs(p[r] - p[r - 1]) > 1) // no diagonal touch
        }
    }

    @Test
    fun multiDictionary_distinguishesTwlSowpodsWwf() {
        val twl = buildSampleTrie()
        val sowpods = buildSampleTrie().apply { EmbeddedWordList.sowpodsExtras.forEach { insert(it) } }
        val wwf = buildSampleTrie().apply { EmbeddedWordList.wwfExtras.forEach { insert(it) } }

        assertFalse(twl.contains("COLOUR"))
        assertTrue(sowpods.contains("COLOUR"))
        assertTrue(wwf.contains("EMOJI"))
        assertTrue(twl.contains("QUARTZ"))
    }

    @Test
    fun updateChecker_comparesSemverTags() {
        assertTrue(com.example.data.UpdateChecker.isNewerVersion("v1.0.3", "1.0.2"))
        assertTrue(com.example.data.UpdateChecker.isNewerVersion("v1.1.0", "1.0.2"))
        assertTrue(com.example.data.UpdateChecker.isNewerVersion("2.0.0", "1.0.2"))
        assertTrue(com.example.data.UpdateChecker.isNewerVersion("v2.0.1", "2.0.0"))
        assertFalse(com.example.data.UpdateChecker.isNewerVersion("v2.0.0", "2.0.0"))
        assertFalse(com.example.data.UpdateChecker.isNewerVersion("v1.0.2", "2.0.0"))
        assertFalse(com.example.data.UpdateChecker.isNewerVersion("v1.0.1", "1.0.2"))
    }

    @Test
    fun wordTrie_findsFrontAndBackHooks() {
        val trie = WordTrie()
        listOf("AT", "CAT", "BAT", "ATE", "SATE", "CATS").forEach { trie.insert(it) }
        val atHooks = trie.findHooks("AT")
        assertTrue(atHooks.frontHooks.containsAll(listOf('B', 'C')))
        assertTrue(atHooks.backHooks.contains('E'))

        val catHooks = trie.findHooks("CAT")
        assertTrue(catHooks.backHooks.contains('S'))
    }

    @Test
    fun tileBagTracker_countsUnseenAndEvaluatesLeave() {
        val board = BoardLayout.emptyTileGrid()
        board[7][7] = BoardCell('Q', isBlank = false)
        board[7][8] = BoardCell('I', isBlank = false)
        val scrabbleSnap = com.example.data.TileBagTracker.computeSnapshot(board, "A?Z", GameMode.SCRABBLE_US)
        assertEquals(100, scrabbleSnap.totalInGame)
        assertEquals(2, scrabbleSnap.totalOnBoard)
        assertEquals(3, scrabbleSnap.totalInRack)
        assertEquals(95, scrabbleSnap.totalUnseen)
        assertEquals(1, scrabbleSnap.blanksUnseen)
        assertTrue(scrabbleSnap.entries.first { it.symbol == 'Q' }.isDepleted)
        assertTrue(scrabbleSnap.entries.first { it.symbol == 'Z' }.isDepleted)

        val wwfSnap = com.example.data.TileBagTracker.computeSnapshot(board, "", GameMode.WWF)
        assertEquals(104, wwfSnap.totalInGame)
        assertEquals(102, wwfSnap.totalUnseen)

        val strongLeave = com.example.data.TileBagTracker.evaluateRackLeave("ERS?", GameMode.SCRABBLE_US)
        val awkwardLeave = com.example.data.TileBagTracker.evaluateRackLeave("QUVV", GameMode.SCRABBLE_US)
        assertTrue("Expected ERS? leave ($strongLeave) > QUVV leave ($awkwardLeave)", strongLeave > awkwardLeave)
    }

    @Test
    fun boardSolver_computesBreakdownAndEquity() {
        val trie = buildSampleTrie()
        val board = BoardLayout.emptyTileGrid()
        "BOARD".forEachIndexed { i, ch -> board[7][5 + i] = BoardCell(ch) }
        val bonus = BoardLayout.getStandardBoard(GameMode.SCRABBLE_US)
        val moves = BoardSolverEngine.findBestMoves(board, bonus, "SERTIA?", trie, GameMode.SCRABBLE_US)
        assertTrue(moves.isNotEmpty())
        val top = moves.first()
        val crossSum = top.crossWordScores.sumOf { it.second }
        assertEquals(top.score, top.mainWordScore + crossSum + top.bingoBonusApplied)
        assertEquals(top.score + top.leaveScore, top.equityScore, 0.2)
    }

    @Test
    fun websterParser_parsesPosDefinitionsExamplesSynonymsAndFiltersStubs() {
        val raw = """
            (p. pr.) of Run

            (n.) 1. A swift journey on foot; as, a morning run in the park. 2. A continuous series. Syn. -- sprint, dash, race.
        """.trimIndent()
        val entry = com.example.data.WebsterParser.parse("run", raw, origin = "Old English rinnan", stemNote = null)
        assertEquals("run", entry.word)
        assertEquals("Old English rinnan", entry.origin)
        assertEquals(1, entry.meanings.size)
        val noun = entry.meanings.first()
        assertEquals("noun", noun.partOfSpeech)
        assertEquals(2, noun.definitions.size)
        assertEquals("A swift journey on foot", noun.definitions[0].definition)
        assertEquals("a morning run in the park.", noun.definitions[0].example)
        assertTrue(noun.synonyms.containsAll(listOf("sprint", "dash", "race")))
    }

    @Test
    fun websterParser_buildsEnglishStemCandidatesAndLevenshtein() {
        val runningStems = com.example.data.WebsterParser.buildEnglishCandidates("running").map { it.first }
        assertTrue(runningStems.contains("run"))
        val storiesStems = com.example.data.WebsterParser.buildEnglishCandidates("stories").map { it.first }
        assertTrue(storiesStems.contains("story"))
        assertEquals(0, com.example.data.WebsterParser.levenshteinDistance("quartz", "quartz"))
        assertEquals(1, com.example.data.WebsterParser.levenshteinDistance("quarz", "quartz"))
        assertEquals(2, com.example.data.WebsterParser.levenshteinDistance("recieve", "receive"))
    }

    @Test
    fun builtInDictionary_findsCuratedRichEntries() {
        assertTrue(com.example.data.BuiltInDictionary.entries.size >= 50)
        val acumen = com.example.data.BuiltInDictionary.find("ACUMEN")
        assertNotNull(acumen)
        assertTrue(acumen!!.phonetic.isNotBlank())
        assertTrue(acumen.origin.isNotBlank())
        assertTrue(acumen.meanings.first().definitions.first().synonyms.isNotEmpty())
        assertTrue(acumen.meanings.first().definitions.first().antonyms.isNotEmpty())
    }

    @Test
    fun boardScanGeometry_classifiesTilesBonusAndFloatingBadges() {
        // Warm cream played tile
        assertEquals(
            com.example.domain.solver.PixelClass.TILE_FACE,
            com.example.domain.solver.BoardScanGeometry.classifyPixel(238, 224, 192)
        )
        // Bright blue floating score badge pill (like Scrabble GO "10")
        assertEquals(
            com.example.domain.solver.PixelClass.FLOATING_BADGE,
            com.example.domain.solver.BoardScanGeometry.classifyPixel(30, 140, 235)
        )
        // Red TW bonus square
        assertEquals(
            com.example.domain.solver.PixelClass.BONUS_SQUARE,
            com.example.domain.solver.BoardScanGeometry.classifyPixel(208, 66, 62)
        )
        // Dark letter ink
        assertEquals(
            com.example.domain.solver.PixelClass.GLYPH_INK,
            com.example.domain.solver.BoardScanGeometry.classifyPixel(28, 24, 22)
        )
    }

    @Test
    fun boardScanGeometry_scores15x15GridPeriodicityHigherThanNoise() {
        val len = 300
        val start = 30
        val end = 255 // span = 225 (15 px per cell)
        val gridProfile = FloatArray(len) { 4f }
        for (k in 0..15) {
            val pos = start + k * 15
            gridProfile[pos] = 90f
        }
        val flatProfile = FloatArray(len) { 20f }

        val gridScore = com.example.domain.solver.BoardScanGeometry.scoreGridPeriodicity(gridProfile, start, end)
        val flatScore = com.example.domain.solver.BoardScanGeometry.scoreGridPeriodicity(flatProfile, start, end)
        assertTrue("Expected periodic grid score ($gridScore) > flat score ($flatScore)", gridScore > flatScore * 2.5f)
    }

    @Test
    fun boardScanGeometry_segmentsSevenRackTilesIncludingMergedSpans() {
        // Test case 1: 7 cleanly separated tiles (e.g. N A H Y O I E)
        val sepProfile = FloatArray(700) { 0f }
        for (i in 0 until 7) {
            val s = 35 + i * 92
            for (x in s until (s + 80)) sepProfile[x] = 0.9f
        }
        val sepSpans = com.example.domain.solver.BoardScanGeometry.segmentRackSpans(sepProfile, 10, 690)
        assertEquals(7, sepSpans.size)

        // Test case 2: 7 touching tiles merged into one wide blob — must split into 7 slots, NOT 1!
        val mergedProfile = FloatArray(700) { 0f }
        for (x in 40 until 656) mergedProfile[x] = 0.85f
        val mergedSpans = com.example.domain.solver.BoardScanGeometry.segmentRackSpans(mergedProfile, 10, 690)
        assertEquals(7, mergedSpans.size)
    }

    @Test
    fun boardScanGeometry_innerCropsExcludeBottomRightSubscript() {
        val cellCrop = com.example.domain.solver.BoardScanGeometry.computeCellInnerCrop(60)
        assertTrue("Right crop (${cellCrop[2]}) must exclude right subscript zone", cellCrop[2] <= 50)
        assertTrue("Bottom crop (${cellCrop[3]}) must exclude bottom edge", cellCrop[3] <= 51)
        val rackCrop = com.example.domain.solver.BoardScanGeometry.computeRackGlyphCrop(100, 120)
        assertTrue("Rack right crop (${rackCrop[2]}) must exclude point subscript", rackCrop[2] <= 80)
        assertTrue("Rack bottom crop (${rackCrop[3]}) must exclude bottom bevel/subscript", rackCrop[3] <= 98)
    }

    @Test
    fun nswlDefinitionParser_parsesOfficialPosCrossRefsAndInflections() {
        val entry = com.example.data.NswlDefinitionParser.parse(
            "FIZZ",
            "to make a hissing sound [v FIZZED, FIZZES, FIZZING] : FIZZER [n]"
        )
        assertEquals("fizz", entry.word)
        assertEquals("NWL2023 Official", entry.source)
        assertEquals("verb", entry.meanings.first().partOfSpeech)
        assertEquals("To make a hissing sound", entry.meanings.first().definitions.first().definition)
        assertTrue(entry.meanings.first().definitions.first().example!!.contains("FIZZED"))
        assertTrue(entry.meanings.first().definitions.first().example!!.contains("FIZZER"))

        val crossRef = com.example.data.NswlDefinitionParser.parse("AM", "<be=v> [v]")
        assertEquals("Form of BE (verb)", crossRef.stemNote)

        val braceRef = com.example.data.NswlDefinitionParser.parseShortDefinition("an {advertisement=n} [n ADS]")
        assertEquals("An advertisement", braceRef)
    }

    @Test
    fun boardCvMath_sobelBradleyHomographyAndValleysWorkAccurately() {
        // 1. Sobel detects sharp vertical edge in colEdge
        val w = 10
        val h = 10
        val luma = FloatArray(w * h) { idx -> if (idx % w < 5) 20f else 220f }
        val (rowEdge, colEdge) = com.example.domain.solver.BoardCvMath.computeSobelEdgeMaps(luma, w, h)
        assertTrue(colEdge[5 * w + 4] > 500f)
        assertEquals(0f, rowEdge[5 * w + 4], 0.01f)

        // 2. Bradley-Roth separates dark stroke against uneven bright gradient
        val gw = 24
        val gh = 24
        val grad = FloatArray(gw * gh) { idx ->
            val x = idx % gw
            val y = idx / gw
            if (x in 10..13 && y in 6..18) 35f else 170f + x * 3f
        }
        val mask = com.example.domain.solver.BoardCvMath.adaptiveThresholdBradley(grad, gw, gh)
        assertTrue(mask[12 * gw + 11])
        assertFalse(mask[2 * gw + 2])

        // 3. Valley splitter snaps cut to low-density seam between touching tiles
        val profile = FloatArray(200) { 0.9f }
        for (x in 96..102) profile[x] = 0.25f // seam near x=99
        val spans = com.example.domain.solver.BoardCvMath.splitSpanAtValleys(profile, 0, 199, 2)
        assertEquals(2, spans.size)
        assertTrue("Expected cut inside valley [96..102], got ${spans[0].end}", spans[0].end in 96..102)

        // 4. DLT homography maps identity square accurately
        val dst = floatArrayOf(0f, 0f, 100f, 0f, 100f, 100f, 0f, 100f)
        val src = floatArrayOf(10f, 20f, 110f, 20f, 110f, 120f, 10f, 120f)
        val H = com.example.domain.solver.BoardCvMath.solveHomography(dst, src)
        assertNotNull(H)
        assertEquals(10.0, H!![2], 0.01)
        assertEquals(20.0, H[5], 0.01)
    }

    @Test
    fun boardCvMath_suggestsValidCrosswordFixesForAmbiguousCells() {
        val trie = WordTrie().apply {
            insert("CAT")
            insert("BAT")
            insert("CART")
            insert("DOT")
        }
        val board = BoardLayout.emptyTileGrid()
        board[7][7] = BoardCell('C')
        board[7][8] = BoardCell('O') // misread A as O
        board[7][9] = BoardCell('T')
        val fixes = com.example.domain.solver.BoardCvMath.suggestCrosswordFixes(
            board = board,
            ambiguousCells = setOf(7 to 8),
            trie = trie
        )
        val sug = fixes[7 to 8]
        assertNotNull(sug)
        assertTrue(sug!!.suggestedLetters.contains('A'))
        assertEquals("C_T", sug.contextWord)
    }
}
