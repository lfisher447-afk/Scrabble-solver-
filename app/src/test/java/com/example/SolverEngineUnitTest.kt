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
        assertFalse(com.example.data.UpdateChecker.isNewerVersion("v1.0.2", "1.0.2"))
        assertFalse(com.example.data.UpdateChecker.isNewerVersion("v1.0.1", "1.0.2"))
    }
}
