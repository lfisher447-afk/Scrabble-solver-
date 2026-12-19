package com.example.domain.solver

import com.example.data.BoardCell
import com.example.data.BoardLayout
import com.example.data.BonusType
import com.example.data.Direction
import com.example.data.GameMode
import com.example.data.MoveResult
import com.example.data.PlacedTile
import com.example.data.ScoringEngine
import com.example.data.TrieNode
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
        maxResults: Int = 15
    ): List<MoveResult> {
        val rackCounts = IntArray(26)
        var blanks = 0
        var totalRack = 0
        for (ch in rawRack.uppercase()) {
            when {
                ch in 'A'..'Z' && totalRack < 10 -> {
                    rackCounts[ch - 'A']++
                    totalRack++
                }
                (ch == '?' || ch == '*') && blanks < 3 -> {
                    blanks++
                    totalRack++
                }
            }
        }
        if (totalRack == 0) return emptyList()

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

        return results
            .sortedWith(
                compareByDescending<MoveResult> { it.score }
                    .thenByDescending { it.word.length }
                    .thenBy { it.word }
            )
            .take(maxResults)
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
                    var node: TrieNode? = trie.root
                    for (c in startCol until anchorCol) {
                        val ch = board[row][c].letter ?: break
                        prefixSb.append(ch)
                        node = node?.children?.get(ch - 'A') ?: break
                    }
                    if (node != null) {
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
        node: TrieNode,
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

        for (i in 0 until 26) {
            val child = node.children[i] ?: continue
            if ((crossChecks[row][nextCol] and (1 shl i)) == 0) continue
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
    }

    private fun extendRight(
        row: Int,
        startCol: Int,
        col: Int,
        partialWord: StringBuilder,
        node: TrieNode,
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
            if (node.isWord && col > anchorCol && usedTiles.isNotEmpty() && partialWord.length >= 2) {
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

            for (i in 0 until 26) {
                val child = node.children[i] ?: continue
                if ((crossChecks[row][col] and (1 shl i)) == 0) continue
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
        } else {
            val existing = board[row][col].letter ?: return
            val child = node.children[existing - 'A'] ?: return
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

        var totalScore = ScoringEngine.scoreBoardWord(mainTiles, mainBonuses, mainIsNew, mode)
        val crossWords = mutableListOf<String>()

        for (tile in usedTilesLocal) {
            val cross = scoreCrossWord(board, bonusGrid, tile, mode)
            if (cross != null) {
                crossWords.add(cross.first)
                totalScore += cross.second
            }
        }

        val isBingo = usedTilesLocal.size >= 7
        if (isBingo) {
            totalScore += mode.bingoBonus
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
                isBingo = isBingo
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
