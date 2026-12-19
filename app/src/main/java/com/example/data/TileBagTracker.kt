package com.example.data

import kotlin.math.abs

/**
 * Tracks remaining unseen tiles across the 15x15 board and 7-tile rack for
 * Scrabble / Scrabble GO (100 tiles) and Words With Friends (104 tiles),
 * and provides tournament-calibrated rack leave heuristics for Smart Equity ranking.
 */
object TileBagTracker {
    private val scrabbleCounts = intArrayOf(
        // A  B  C  D   E  F  G  H  I  J  K  L  M  N  O  P  Q  R  S  T  U  V  W  X  Y  Z
        9, 2, 2, 4, 12, 2, 3, 2, 9, 1, 1, 4, 2, 6, 8, 2, 1, 6, 4, 6, 4, 2, 2, 1, 2, 1
    )
    private const val SCRABBLE_BLANKS = 2

    private val wwfCounts = intArrayOf(
        // A  B  C  D   E  F  G  H  I  J  K  L  M  N  O  P  Q  R  S  T  U  V  W  X  Y  Z
        9, 2, 2, 5, 13, 2, 3, 4, 8, 1, 1, 4, 2, 5, 8, 2, 1, 6, 5, 7, 4, 2, 2, 1, 2, 1
    )
    private const val WWF_BLANKS = 2

    private val vowels = setOf('A', 'E', 'I', 'O', 'U')
    private val highValueLetters = setOf('Q', 'Z', 'X', 'J')

    // Tournament-inspired single-tile leave values (in points)
    private val singleLeaveValues = doubleArrayOf(
        // A     B     C     D     E     F     G     H     I     J     K     L     M
        1.0, -3.5, -0.5,  0.0,  0.5, -2.0, -2.0,  0.5, -0.5, -3.0, -1.5, -0.5, -1.0,
        // N     O     P     Q     R     S     T     U     V     W     X     Y     Z
        0.5, -1.5, -1.5, -6.5,  1.5,  7.5,  0.0, -3.0, -5.5, -4.0,  3.5, -2.0,  5.0
    )
    private const val BLANK_LEAVE_VALUE = 24.0

    fun totalFor(symbol: Char, mode: GameMode): Int {
        if (symbol == '?' || symbol == '*') {
            return if (mode == GameMode.WWF) WWF_BLANKS else SCRABBLE_BLANKS
        }
        val idx = symbol.uppercaseChar() - 'A'
        if (idx !in 0..25) return 0
        return if (mode == GameMode.WWF) wwfCounts[idx] else scrabbleCounts[idx]
    }

    fun computeSnapshot(
        board: Array<Array<BoardCell>>,
        rack: String,
        mode: GameMode
    ): TileBagSnapshot {
        val boardCounts = IntArray(26)
        var boardBlanks = 0
        for (row in board) {
            for (cell in row) {
                val ch = cell.letter ?: continue
                if (cell.isBlank) {
                    boardBlanks++
                } else {
                    val idx = ch.uppercaseChar() - 'A'
                    if (idx in 0..25) boardCounts[idx]++
                }
            }
        }

        val rackCounts = IntArray(26)
        var rackBlanks = 0
        for (ch in rack.uppercase()) {
            when {
                ch == '?' || ch == '*' -> rackBlanks++
                ch in 'A'..'Z' -> rackCounts[ch - 'A']++
            }
        }

        val entries = mutableListOf<TileBagEntry>()
        var totalInGame = 0
        var totalUnseen = 0
        var totalOnBoard = 0
        var totalInRack = 0
        var vowelsUnseen = 0
        var consonantsUnseen = 0
        val highValueUnseen = mutableListOf<TileBagEntry>()
        val overdrawn = mutableListOf<Char>()

        for (i in 0 until 26) {
            val ch = 'A' + i
            val total = totalFor(ch, mode)
            val onB = boardCounts[i]
            val inR = rackCounts[i]
            val rem = total - onB - inR
            val entry = TileBagEntry(
                symbol = ch,
                total = total,
                remaining = rem,
                onBoard = onB,
                inRack = inR,
                pointValue = ScoringEngine.tileValue(ch, mode)
            )
            entries.add(entry)
            totalInGame += total
            totalOnBoard += onB
            totalInRack += inR
            if (rem > 0) {
                totalUnseen += rem
                if (ch in vowels) vowelsUnseen += rem else consonantsUnseen += rem
                if (ch in highValueLetters) highValueUnseen.add(entry)
            } else if (rem < 0) {
                overdrawn.add(ch)
            }
        }

        val blankTotal = totalFor('?', mode)
        val blankRem = blankTotal - boardBlanks - rackBlanks
        val blankEntry = TileBagEntry(
            symbol = '?',
            total = blankTotal,
            remaining = blankRem,
            onBoard = boardBlanks,
            inRack = rackBlanks,
            pointValue = 0
        )
        entries.add(blankEntry)
        totalInGame += blankTotal
        totalOnBoard += boardBlanks
        totalInRack += rackBlanks
        if (blankRem > 0) totalUnseen += blankRem else if (blankRem < 0) overdrawn.add('?')

        return TileBagSnapshot(
            entries = entries,
            totalInGame = totalInGame,
            totalUnseen = totalUnseen,
            totalOnBoard = totalOnBoard,
            totalInRack = totalInRack,
            vowelsUnseen = vowelsUnseen,
            consonantsUnseen = consonantsUnseen,
            blanksUnseen = blankRem.coerceAtLeast(0),
            highValueUnseen = highValueUnseen,
            overdrawnSymbols = overdrawn
        )
    }

    /**
     * Evaluates the strategic quality of the tiles left behind on the rack after making a move.
     * Higher positive values mean better bingo potential and smoother next-turn flexibility.
     */
    fun evaluateRackLeave(leave: String, mode: GameMode = GameMode.SCRABBLE_US): Double {
        if (leave.isEmpty()) return 0.0
        var score = 0.0
        val counts = IntArray(26)
        var vowelCount = 0
        var consonantCount = 0
        var blankCount = 0

        for (raw in leave.uppercase()) {
            when {
                raw == '?' || raw == '*' -> {
                    blankCount++
                    score += if (mode == GameMode.WWF) 19.0 else BLANK_LEAVE_VALUE
                }
                raw in 'A'..'Z' -> {
                    val idx = raw - 'A'
                    counts[idx]++
                    score += singleLeaveValues[idx]
                    if (raw in vowels) vowelCount++ else consonantCount++
                }
            }
        }

        // Duplicate tile penalties (keeping two of the same tile is awkward except S/E)
        for (i in 0 until 26) {
            val c = counts[i]
            if (c >= 2) {
                val ch = 'A' + i
                score += when (ch) {
                    'S' -> -2.0 * (c - 1)
                    'E' -> -1.5 * (c - 1)
                    'A', 'R', 'N', 'T', 'I', 'L' -> -2.5 * (c - 1)
                    'O', 'U', 'D' -> -3.5 * (c - 1)
                    else -> -5.0 * (c - 1)
                }
            }
        }

        // Vowel/consonant balance bonus or penalty (ideal is roughly 40-50% vowels)
        val nonBlank = vowelCount + consonantCount
        if (nonBlank >= 2) {
            val diff = abs(vowelCount - consonantCount)
            score -= when {
                diff == 0 -> -1.5
                diff == 1 -> -0.5
                diff == 2 -> 1.5
                diff == 3 -> 4.0
                else -> 6.5
            }
            if (vowelCount == 0 && blankCount == 0) score -= 3.5
            if (consonantCount == 0 && blankCount == 0) score -= 4.0
        }

        // Classic Scrabble synergies
        if (counts['Q' - 'A'] > 0 && counts['U' - 'A'] > 0) score += 8.0
        if (counts['I' - 'A'] > 0 && counts['N' - 'A'] > 0 && counts['G' - 'A'] > 0) score += 4.0
        if (counts['E' - 'A'] > 0 && counts['R' - 'A'] > 0) score += 2.0
        if (counts['R' - 'A'] > 0 && counts['S' - 'A'] > 0) score += 2.0
        if (counts['E' - 'A'] > 0 && counts['S' - 'A'] > 0) score += 1.5
        if (counts['T' - 'A'] > 0 && counts['I' - 'A'] > 0 && counts['O' - 'A'] > 0 && counts['N' - 'A'] > 0) {
            score += 3.5
        }
        if (counts['S' - 'A'] > 0 && counts['T' - 'A'] > 0) score += 1.5
        if (counts['A' - 'A'] > 0 && counts['E' - 'A'] > 0 && counts['R' - 'A'] > 0) score += 2.0

        return kotlin.math.round(score * 10.0) / 10.0
    }
}
