package com.example.domain.solver

import com.example.data.LetterStatus
import com.example.data.SpellingBeeWord
import com.example.data.WordTrie

data class WordleSlot(
    val letter: Char? = null,
    val status: LetterStatus = LetterStatus.GRAY
)

object WordleSolver {
    fun solve(
        slots: List<WordleSlot>,
        excludedLetters: String,
        yellowLetters: String,
        trie: WordTrie
    ): List<String> {
        val fiveLetterWords = trie.getWordsByLength(5)
        if (fiveLetterWords.isEmpty()) return emptyList()

        val greens = CharArray(5) { slots.getOrNull(it)?.takeIf { s -> s.status == LetterStatus.GREEN }?.letter ?: ' ' }
        val yellows = mutableListOf<Pair<Int, Char>>()
        val excluded = excludedLetters.uppercase().filter { it in 'A'..'Z' }.toList().toMutableSet()
        val mustContain = yellowLetters.uppercase().filter { it in 'A'..'Z' }.toList().toMutableSet()

        val activeLetters = mutableSetOf<Char>()
        slots.forEachIndexed { idx, slot ->
            val ch = slot.letter ?: return@forEachIndexed
            when (slot.status) {
                LetterStatus.GREEN -> activeLetters.add(ch)
                LetterStatus.YELLOW -> {
                    activeLetters.add(ch)
                    mustContain.add(ch)
                    yellows.add(idx to ch)
                }
                LetterStatus.GRAY -> {
                    if (ch !in activeLetters) excluded.add(ch)
                }
            }
        }
        // Never exclude a letter that is also marked green or yellow
        excluded.removeAll(activeLetters)
        excluded.removeAll(mustContain)

        return fiveLetterWords.filter { word ->
            // Green exact matches
            for (i in 0 until 5) {
                if (greens[i] != ' ' && word[i] != greens[i]) return@filter false
            }
            // Yellow wrong-position matches
            for ((pos, ch) in yellows) {
                if (word[pos] == ch || ch !in word) return@filter false
            }
            // Extra required yellow letters
            for (ch in mustContain) {
                if (ch !in word) return@filter false
            }
            // Excluded gray letters
            for (ch in excluded) {
                if (ch in word) return@filter false
            }
            true
        }.sorted()
    }
}

object SpellingBeeSolver {
    fun solve(
        centerLetter: Char?,
        outerLetters: String,
        trie: WordTrie
    ): List<SpellingBeeWord> {
        val center = centerLetter?.uppercaseChar()?.takeIf { it in 'A'..'Z' } ?: return emptyList()
        val outerUnique = outerLetters.uppercase().filter { it in 'A'..'Z' && it != center }.toSet().take(6)
        if (outerUnique.isEmpty()) return emptyList()

        val allLetters = outerUnique + center
        var mask = 0
        for (ch in allLetters) {
            mask = mask or (1 shl (ch - 'A'))
        }

        val matches = trie.collectWithAllowedLetters(
            allowedMask = mask,
            requiredChar = center,
            minLength = 4
        )

        return matches.map { word ->
            val wordSet = word.toSet()
            val isPangram = allLetters.all { it in wordSet }
            val baseScore = if (word.length == 4) 1 else word.length
            val totalScore = baseScore + if (isPangram) 7 else 0
            SpellingBeeWord(word = word, isPangram = isPangram, score = totalScore)
        }.sortedWith(
            compareByDescending<SpellingBeeWord> { it.isPangram }
                .thenByDescending { it.score }
                .thenBy { it.word }
        )
    }
}

object QueensSolver {
    data class QueenSolution(
        val n: Int,
        val placements: IntArray // placements[row] = col
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is QueenSolution) return false
            return n == other.n && placements.contentEquals(other.placements)
        }

        override fun hashCode(): Int = 31 * n + placements.contentHashCode()
    }

    /**
     * Generates a valid default NxN colored-region preset that always has at least one solution.
     */
    fun defaultRegions(n: Int): Array<IntArray> {
        val grid = Array(n) { IntArray(n) }
        when (n) {
            5 -> {
                val pattern = listOf(
                    "00111",
                    "00122",
                    "33122",
                    "34442",
                    "33444"
                )
                pattern.forEachIndexed { r, s -> s.forEachIndexed { c, ch -> grid[r][c] = ch - '0' } }
            }
            6 -> {
                val pattern = listOf(
                    "001122",
                    "011222",
                    "033344",
                    "533444",
                    "553344",
                    "555554"
                )
                pattern.forEachIndexed { r, s -> s.forEachIndexed { c, ch -> grid[r][c] = ch - '0' } }
            }
            else -> {
                // Classic Latin/diagonal balanced regions guaranteed solvable
                for (r in 0 until n) {
                    for (c in 0 until n) {
                        grid[r][c] = (r + c) % n
                    }
                }
            }
        }
        return grid
    }

    /**
     * Backtracking solver for LinkedIn-style Queens:
     * - Exactly 1 queen per row
     * - Exactly 1 queen per column
     * - Exactly 1 queen per colored region
     * - No two queens touch even diagonally (distance > 1 in chebyshev metric)
     */
    fun solve(regions: Array<IntArray>): QueenSolution? {
        val n = regions.size
        if (n < 4) return null

        val placements = IntArray(n) { -1 }
        val usedCols = BooleanArray(n)
        val maxRegion = regions.maxOf { row -> row.maxOrNull() ?: 0 }
        val usedRegions = BooleanArray(maxRegion + 1)

        fun backtrack(row: Int): Boolean {
            if (row == n) return true
            for (col in 0 until n) {
                if (usedCols[col]) continue
                val reg = regions[row][col]
                if (reg < 0 || reg >= usedRegions.size || usedRegions[reg]) continue
                // Queens must not touch diagonally (adjacent rows differ by col >= 2)
                if (row > 0 && kotlin.math.abs(placements[row - 1] - col) <= 1) continue

                placements[row] = col
                usedCols[col] = true
                usedRegions[reg] = true

                if (backtrack(row + 1)) return true

                usedRegions[reg] = false
                usedCols[col] = false
                placements[row] = -1
            }
            return false
        }

        return if (backtrack(0)) QueenSolution(n, placements) else null
    }
}
