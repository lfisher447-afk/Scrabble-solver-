package com.example.data

object ScoringEngine {
    private val scrabblePoints = intArrayOf(
        1, 3, 3, 2, 1, 4, 2, 4, 1, 8, 5, 1, 3,
        1, 1, 3, 10, 1, 1, 1, 1, 4, 4, 8, 4, 10
    )

    private val wwfPoints = intArrayOf(
        1, 4, 4, 2, 1, 4, 3, 3, 1, 10, 5, 2, 4,
        2, 1, 4, 10, 1, 1, 1, 2, 5, 4, 8, 3, 10
    )

    fun tileValue(letter: Char, mode: GameMode, isBlank: Boolean = false): Int {
        if (isBlank) return 0
        val idx = letter.uppercaseChar() - 'A'
        if (idx !in 0..25) return 0
        return when (mode) {
            GameMode.WWF -> wwfPoints[idx]
            GameMode.SCRABBLE_US, GameMode.SCRABBLE_UK -> scrabblePoints[idx]
        }
    }

    fun scoreWord(
        word: String,
        mode: GameMode,
        wildcardIndices: Set<Int> = emptySet(),
        includeBingoIfSeven: Boolean = false
    ): Int {
        var total = 0
        for (i in word.indices) {
            if (i in wildcardIndices) continue
            total += tileValue(word[i], mode)
        }
        if (includeBingoIfSeven && word.length >= 7) {
            total += mode.bingoBonus
        }
        return total
    }

    fun scoreBoardWord(
        tiles: List<Pair<Char, Boolean>>,
        bonuses: List<BonusType>,
        newTileFlags: List<Boolean>,
        mode: GameMode
    ): Int {
        var wordSum = 0
        var wordMultiplier = 1
        for (i in tiles.indices) {
            val (ch, isBlank) = tiles[i]
            val base = tileValue(ch, mode, isBlank)
            val bonus = if (newTileFlags[i]) bonuses[i] else BonusType.NONE
            val letterMult = when (bonus) {
                BonusType.DL -> 2
                BonusType.TL -> 3
                else -> 1
            }
            when (bonus) {
                BonusType.DW, BonusType.STAR -> wordMultiplier *= 2
                BonusType.TW -> wordMultiplier *= 3
                else -> Unit
            }
            wordSum += base * letterMult
        }
        return wordSum * wordMultiplier
    }
}
