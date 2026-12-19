package com.example.domain.solver

import com.example.data.BoardCell
import com.example.data.BoardLayout
import com.example.data.BonusType
import com.example.data.Direction
import com.example.data.GameMode
import com.example.data.MoveResult
import com.example.data.PlacedTile
import com.example.data.ScoringEngine
import com.example.data.WordTrie

/**
 * Trie-based anchor move generator for 15x15 Scrabble and Words With Friends boards.
 * Generates valid horizontal and vertical moves, validates all cross-words against the Trie,
 * computes DL/TL/DW/TW/STAR multipliers + Bingo bonuses, and returns the top ranked moves.
 */
object BoardSolverEngine {
    private const val SIZE = BoardLayout.SIZE
    private const val CENTER = BoardLayout.CENTER
    private const val ALL_LETTERS_MASK = (1 shl 26) - 1

    fun findBestMoves(
        board: Array<Array<BoardCell>>,
        bonusGrid: Array<Array<BonusType>>,
        rawRack: String,
        trie: WordTrie,
        mode: GameMode,
        maxResults: Int = 40
    ): List<MoveResult> {
        val rackCounts = IntArray(26)
        var blanks = 0
        var totalRack = 0
        val normalizedRackBuilder = StringBuilder()
        for (ch in rawRack.uppercase()) {
            when {
                ch in 'A'..'Z' && totalRack < 10 -> {
                    rackCounts[ch - 'A']++
                    normalizedRackBuilder.append(ch)
                    totalRack++
                }
                (ch == '?' || ch == '*') && blanks < 3 -> {
                    blanks++
                    normalizedRackBuilder.append('?')
                    totalRack++
                }
            }
        }
        if (totalRack == 0) return emptyList()
        val normalizedRack = normalizedRackBuilder.toString()

        val boardHasTiles = board.any { row -> row.any { !it.isEmpty } }
        val results = mutableListOf<MoveResult>()
        val seenKeys = HashSet<String>()

        // Run both Across (normal orientation) and Down (transposed orientation)
        searchDirection(
            board = board,
            bonusGrid = bonusGrid,
            rackCounts = rackCounts.copyOf(),
            blanks = blanks,
            boardHasTiles = boardHasTiles,
            trie = trie,
            mode = mode,
            direction = Direction.ACROSS,
            out = results,
            seenKeys = seenKeys
        )

        val transposedBoard = transposeBoard(board)
        val transposedBonus = transposeBonus(bonusGrid)
        searchDirection(
            board = transposedBoard,
            bonusGrid = transposedBonus,
            rackCounts = rackCounts.copyOf(),
            blanks = blanks,
            boardHasTiles = boardHasTiles,
            trie = trie,
            mode = mode,
            direction = Direction.DOWN,
            out = results,
            seenKeys = seenKeys
        )

        // Enrich top candidates (keep top by score + top by equity) with rack leave & hooks
        val enriched = results.map { move ->
            val remaining = normalizedRack.toMutableList()
            for (tile in move.tilesUsed) {
                val target = if (tile.isBlank) '?' else tile.letter
                val idx = remaining.indexOf(target)
                if (idx >= 0) remaining.removeAt(idx)
            }
            val leaveStr = remaining.joinToString("")
            val leaveVal = com.example.data.TileBagTracker.evaluateRackLeave(leaveStr, mode)
            val equity = kotlin.math.round((move.score + leaveVal) * 10.0) / 10.0
            move.copy(
                rackLeave = leaveStr,
                leaveScore = leaveVal,
                equityScore = equity
            )
        }

        // Keep union of top by score, top by equity, and top by length (so every filter shines!)
        val topByScore = enriched.sortedWith(
            compareByDescending<MoveResult> { it.score }
                .thenByDescending { it.equityScore }
                .thenByDescending { it.word.length }
        ).take(maxResults)
        val topByEquity = enriched.sortedWith(
            compareByDescending<MoveResult> { it.equityScore }
                .thenByDescending { it.score }
        ).take(maxResults / 2)
        val topBingos = enriched.filter { it.isBingo }.sortedByDescending { it.score }.take(12)

        val combined = LinkedHashMap<String, MoveResult>()
        for (m in topByScore + topByEquity + topBingos) {
            val key = "${m.direction.name}:${m.row}:${m.col}:${m.word}"
            combined.putIfAbsent(key, m)
        }

        return combined.values
            .map { move -> move.copy(hooks = trie.findHooks(move.word)) }
            .sortedWith(
                compareByDescending<MoveResult> { it.score }
                    .thenByDescending { it.equityScore }
                    .thenBy { it.word }
            )
    }

    private fun searchDirection(
        board: Array<Array<BoardCell>>,
        bonusGrid: Array<Array<BonusType>>,
        rackCounts: IntArray,
        blanks: Int,
        boardHasTiles: Boolean,
        trie: WordTrie,
        mode: GameMode,
        direction: Direction,
        out: MutableList<MoveResult>,
        seenKeys: HashSet<String>
    ) {
        val crossChecks = Array(SIZE) { r ->
            IntArray(SIZE) { c -> computeCrossCheckMask(board, r, c, trie) }
        }

        val anchors = Array(SIZE) { r ->
            BooleanArray(SIZE) { c ->
                if (!board[r][c].isEmpty) false
                else if (!boardHasTiles) r == CENTER && c == CENTER
                else hasAdjacentTile(board, r, c)
            }
        }

        for (row in 0 until SIZE) {
            if (anchors[row].none { it }) continue

            for (anchorCol in 0 until SIZE) {
                if (!anchors[row][anchorCol]) continue

                // If there is already a tile immediately to the left of the anchor,
                // walk left to consume that existing prefix directly.
                val hasLeftTile = anchorCol > 0 && !board[row][anchorCol - 1].isEmpty
                if (hasLeftTile) {
                    var startCol = anchorCol - 1
                    while (startCol > 0 && !board[row][startCol - 1].isEmpty) {
                        startCol--
                    }
                    val prefixSb = StringBuilder()
                    var node = trie.root
                    for (c in startCol until anchorCol) {
                        val ch = board[row][c].letter ?: break
                        prefixSb.append(ch)
                        node = trie.childAt(node, ch - 'A')
                        if (node == WordTrie.NONE) break
                    }
                    if (node != WordTrie.NONE) {
                        val usedTiles = mutableListOf<PlacedTile>()
                        extendRight(
                            row = row,
                            startCol = startCol,
                            col = anchorCol,
                            partialWord = prefixSb,
                            node = node,
                            rackCounts = rackCounts,
                            remainingBlanks = blanks,
                            usedTiles = usedTiles,
                            board = board,
                            bonusGrid = bonusGrid,
                            crossChecks = crossChecks,
                            trie = trie,
                            mode = mode,
                            direction = direction,
                            anchorCol = anchorCol,
                            out = out,
                            seenKeys = seenKeys
                        )
                    }
                } else {
                    // Count how many empty non-anchor squares sit to the left (maximum left-part length)
                    var leftLimit = 0
                    var c = anchorCol - 1
                    while (c >= 0 && board[row][c].isEmpty && !anchors[row][c]) {
                        leftLimit++
                        c--
                    }
                    val partialWord = StringBuilder()
                    val usedTiles = mutableListOf<PlacedTile>()
                    leftPart(
                        row = row,
                        anchorCol = anchorCol,
                        partialWord = partialWord,
                        node = trie.root,
                        limit = leftLimit,
                        rackCounts = rackCounts,
                        remainingBlanks = blanks,
                        usedTiles = usedTiles,
                        board = board,
                        bonusGrid = bonusGrid,
                        crossChecks = crossChecks,
                        trie = trie,
                        mode = mode,
                        direction = direction,
                        out = out,
                        seenKeys = seenKeys
                    )
                }
            }
        }
    }

    private fun leftPart(
        row: Int,
        anchorCol: Int,
        partialWord: StringBuilder,
        node: Int,
        limit: Int,
        rackCounts: IntArray,
        remainingBlanks: Int,
        usedTiles: MutableList<PlacedTile>,
        board: Array<Array<BoardCell>>,
        bonusGrid: Array<Array<BonusType>>,
        crossChecks: Array<IntArray>,
        trie: WordTrie,
        mode: GameMode,
        direction: Direction,
        out: MutableList<MoveResult>,
        seenKeys: HashSet<String>
    ) {
        val startCol = anchorCol - partialWord.length
        extendRight(
            row = row,
            startCol = startCol,
            col = anchorCol,
            partialWord = partialWord,
            node = node,
            rackCounts = rackCounts,
            remainingBlanks = remainingBlanks,
            usedTiles = usedTiles,
            board = board,
            bonusGrid = bonusGrid,
            crossChecks = crossChecks,
            trie = trie,
            mode = mode,
            direction = direction,
            anchorCol = anchorCol,
            out = out,
            seenKeys = seenKeys
        )

        if (limit <= 0) return
        val nextCol = anchorCol - partialWord.length - 1
        if (nextCol < 0) return

        var child = trie.firstChildOf(node)
        while (child != WordTrie.NONE) {
            val i = trie.labelIndexOf(child)
            if ((crossChecks[row][nextCol] and (1 shl i)) != 0) {
                val ch = 'A' + i
                if (rackCounts[i] > 0) {
                    rackCounts[i]--
                    partialWord.append(ch)
                    usedTiles.add(PlacedTile(row, nextCol, ch, isBlank = false))
                    leftPart(
                        row, anchorCol, partialWord, child, limit - 1,
                        rackCounts, remainingBlanks, usedTiles,
                        board, bonusGrid, crossChecks, trie, mode, direction, out, seenKeys
                    )
                    usedTiles.removeAt(usedTiles.lastIndex)
                    partialWord.setLength(partialWord.length - 1)
                    rackCounts[i]++
                } else if (remainingBlanks > 0) {
                    partialWord.append(ch)
                    usedTiles.add(PlacedTile(row, nextCol, ch, isBlank = true))
                    leftPart(
                        row, anchorCol, partialWord, child, limit - 1,
                        rackCounts, remainingBlanks - 1, usedTiles,
                        board, bonusGrid, crossChecks, trie, mode, direction, out, seenKeys
                    )
                    usedTiles.removeAt(usedTiles.lastIndex)
                    partialWord.setLength(partialWord.length - 1)
                }
            }
            child = trie.nextSiblingOf(child)
        }
    }

    private fun extendRight(
        row: Int,
        startCol: Int,
        col: Int,
        partialWord: StringBuilder,
        node: Int,
        rackCounts: IntArray,
        remainingBlanks: Int,
        usedTiles: MutableList<PlacedTile>,
        board: Array<Array<BoardCell>>,
        bonusGrid: Array<Array<BonusType>>,
        crossChecks: Array<IntArray>,
        trie: WordTrie,
        mode: GameMode,
        direction: Direction,
        anchorCol: Int,
        out: MutableList<MoveResult>,
        seenKeys: HashSet<String>
    ) {
        if (col >= SIZE || board[row][col].isEmpty) {
            // Valid word ends here if we've passed the anchor and placed at least one tile
            if (trie.isWordAt(node) && col > anchorCol && usedTiles.isNotEmpty() && partialWord.length >= 2) {
                // Ensure there is no existing tile immediately following
                val hasRightContinuation = col < SIZE && !board[row][col].isEmpty
                if (!hasRightContinuation) {
                    recordMove(
                        row = row,
                        startCol = startCol,
                        word = partialWord.toString(),
                        usedTilesLocal = usedTiles,
                        board = board,
                        bonusGrid = bonusGrid,
                        mode = mode,
                        direction = direction,
                        out = out,
                        seenKeys = seenKeys
                    )
                }
            }

            if (col >= SIZE) return

            var child = trie.firstChildOf(node)
            while (child != WordTrie.NONE) {
                val i = trie.labelIndexOf(child)
                if ((crossChecks[row][col] and (1 shl i)) != 0) {
                    val ch = 'A' + i
                    if (rackCounts[i] > 0) {
                        rackCounts[i]--
                        partialWord.append(ch)
                        usedTiles.add(PlacedTile(row, col, ch, isBlank = false))
                        extendRight(
                            row, startCol, col + 1, partialWord, child,
                            rackCounts, remainingBlanks, usedTiles,
                            board, bonusGrid, crossChecks, trie, mode, direction, anchorCol, out, seenKeys
                        )
                        usedTiles.removeAt(usedTiles.lastIndex)
                        partialWord.setLength(partialWord.length - 1)
                        rackCounts[i]++
                    } else if (remainingBlanks > 0) {
                        partialWord.append(ch)
                        usedTiles.add(PlacedTile(row, col, ch, isBlank = true))
                        extendRight(
                            row, startCol, col + 1, partialWord, child,
                            rackCounts, remainingBlanks - 1, usedTiles,
                            board, bonusGrid, crossChecks, trie, mode, direction, anchorCol, out, seenKeys
                        )
                        usedTiles.removeAt(usedTiles.lastIndex)
                        partialWord.setLength(partialWord.length - 1)
                    }
                }
                child = trie.nextSiblingOf(child)
            }
        } else {
            val existing = board[row][col].letter ?: return
            val child = trie.childAt(node, existing - 'A')
            if (child == WordTrie.NONE) return
            partialWord.append(existing)
            extendRight(
                row, startCol, col + 1, partialWord, child,
                rackCounts, remainingBlanks, usedTiles,
                board, bonusGrid, crossChecks, trie, mode, direction, anchorCol, out, seenKeys
            )
            partialWord.setLength(partialWord.length - 1)
        }
    }

    private fun recordMove(
        row: Int,
        startCol: Int,
        word: String,
        usedTilesLocal: List<PlacedTile>,
        board: Array<Array<BoardCell>>,
        bonusGrid: Array<Array<BonusType>>,
        mode: GameMode,
        direction: Direction,
        out: MutableList<MoveResult>,
        seenKeys: HashSet<String>
    ) {
        val actualRow = if (direction == Direction.ACROSS) row else startCol
        val actualCol = if (direction == Direction.ACROSS) startCol else row
        val key = "${direction.name}:$actualRow:$actualCol:$word"
        if (!seenKeys.add(key)) return

        val placedMap = usedTilesLocal.associateBy { it.col }
        val mainTiles = mutableListOf<Pair<Char, Boolean>>()
        val mainBonuses = mutableListOf<BonusType>()
        val mainIsNew = mutableListOf<Boolean>()

        for (offset in word.indices) {
            val c = startCol + offset
            val placed = placedMap[c]
            if (placed != null) {
                mainTiles.add(placed.letter to placed.isBlank)
                mainBonuses.add(bonusGrid[row][c])
                mainIsNew.add(true)
            } else {
                val cell = board[row][c]
                mainTiles.add((cell.letter ?: word[offset]) to cell.isBlank)
                mainBonuses.add(BonusType.NONE)
                mainIsNew.add(false)
            }
        }

        val mainWordScore = ScoringEngine.scoreBoardWord(mainTiles, mainBonuses, mainIsNew, mode)
        var totalScore = mainWordScore
        val crossWords = mutableListOf<String>()
        val crossWordScores = mutableListOf<Pair<String, Int>>()
        val bonusHits = linkedSetOf<String>()

        for (i in mainBonuses.indices) {
            if (mainIsNew[i] && mainBonuses[i] != BonusType.NONE) {
                val b = mainBonuses[i]
                bonusHits.add(if (b == BonusType.STAR) "DW★" else b.label)
            }
        }

        for (tile in usedTilesLocal) {
            val cross = scoreCrossWord(board, bonusGrid, tile, mode)
            if (cross != null) {
                crossWords.add(cross.first)
                crossWordScores.add(cross)
                totalScore += cross.second
            }
        }

        val isBingo = usedTilesLocal.size >= 7
        val bingoApplied = if (isBingo) mode.bingoBonus else 0
        if (isBingo) {
            totalScore += bingoApplied
        }

        val mappedTiles = usedTilesLocal.map { t ->
            if (direction == Direction.ACROSS) t
            else PlacedTile(row = t.col, col = t.row, letter = t.letter, isBlank = t.isBlank)
        }

        out.add(
            MoveResult(
                word = word,
                row = actualRow,
                col = actualCol,
                direction = direction,
                score = totalScore,
                tilesUsed = mappedTiles,
                crossWords = crossWords,
                isBingo = isBingo,
                mainWordScore = mainWordScore,
                crossWordScores = crossWordScores,
                bonusHits = bonusHits.toList(),
                bingoBonusApplied = bingoApplied
            )
        )
    }

    private fun scoreCrossWord(
        board: Array<Array<BoardCell>>,
        bonusGrid: Array<Array<BonusType>>,
        tile: PlacedTile,
        mode: GameMode
    ): Pair<String, Int>? {
        val col = tile.col
        var top = tile.row
        while (top > 0 && !board[top - 1][col].isEmpty) top--
        var bottom = tile.row
        while (bottom < SIZE - 1 && !board[bottom + 1][col].isEmpty) bottom++
        if (top == bottom) return null

        val sb = StringBuilder()
        val tiles = mutableListOf<Pair<Char, Boolean>>()
        val bonuses = mutableListOf<BonusType>()
        val isNew = mutableListOf<Boolean>()

        for (r in top..bottom) {
            if (r == tile.row) {
                sb.append(tile.letter)
                tiles.add(tile.letter to tile.isBlank)
                bonuses.add(bonusGrid[r][col])
                isNew.add(true)
            } else {
                val cell = board[r][col]
                val ch = cell.letter ?: continue
                sb.append(ch)
                tiles.add(ch to cell.isBlank)
                bonuses.add(BonusType.NONE)
                isNew.add(false)
            }
        }
        return sb.toString() to ScoringEngine.scoreBoardWord(tiles, bonuses, isNew, mode)
    }

    private fun computeCrossCheckMask(
        board: Array<Array<BoardCell>>,
        row: Int,
        col: Int,
        trie: WordTrie
    ): Int {
        if (!board[row][col].isEmpty) return 0
        var top = row
        while (top > 0 && !board[top - 1][col].isEmpty) top--
        var bottom = row
        while (bottom < SIZE - 1 && !board[bottom + 1][col].isEmpty) bottom++
        if (top == bottom) return ALL_LETTERS_MASK

        val prefix = StringBuilder()
        for (r in top until row) prefix.append(board[r][col].letter)
        val suffix = StringBuilder()
        for (r in (row + 1)..bottom) suffix.append(board[r][col].letter)

        var mask = 0
        for (i in 0 until 26) {
            val candidate = "$prefix${'A' + i}$suffix"
            if (trie.contains(candidate)) {
                mask = mask or (1 shl i)
            }
        }
        return mask
    }

    private fun hasAdjacentTile(board: Array<Array<BoardCell>>, r: Int, c: Int): Boolean {
        if (r > 0 && !board[r - 1][c].isEmpty) return true
        if (r < SIZE - 1 && !board[r + 1][c].isEmpty) return true
        if (c > 0 && !board[r][c - 1].isEmpty) return true
        if (c < SIZE - 1 && !board[r][c + 1].isEmpty) return true
        return false
    }

    private fun transposeBoard(board: Array<Array<BoardCell>>): Array<Array<BoardCell>> =
        Array(SIZE) { r -> Array(SIZE) { c -> board[c][r] } }

    private fun transposeBonus(bonus: Array<Array<BonusType>>): Array<Array<BonusType>> =
        Array(SIZE) { r -> Array(SIZE) { c -> bonus[c][r] } }
}
