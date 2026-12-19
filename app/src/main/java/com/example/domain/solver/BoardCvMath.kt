package com.example.domain.solver

import com.example.data.BoardCell
import com.example.data.BoardLayout
import com.example.data.WordTrie
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class AmbiguousCellSuggestion(
    val row: Int,
    val col: Int,
    val currentLetter: Char?,
    val suggestedLetters: List<Char>,
    val contextWord: String
)

/**
 * Pure-Kotlin high-precision CV math mirroring our C++17 native engine:
 * - Bradley-Roth integral-image adaptive thresholding
 * - Sobel 3x3 directional gradient computation
 * - Exact 4-point DLT homography solver
 * - Valley-refining rack tile splitter
 * - NWL2023-aware single-letter crossword correction suggestions for ambiguous scanned cells
 */
object BoardCvMath {

    /**
     * Computes Sobel 3x3 directional edge maps (gy = horizontal lines, gx = vertical lines).
     */
    fun computeSobelEdgeMaps(luma: FloatArray, w: Int, h: Int): Pair<FloatArray, FloatArray> {
        val rowEdge = FloatArray(w * h)
        val colEdge = FloatArray(w * h)
        if (w < 3 || h < 3) return rowEdge to colEdge
        for (y in 1 until h - 1) {
            val rowM = (y - 1) * w
            val rowC = y * w
            val rowP = (y + 1) * w
            for (x in 1 until w - 1) {
                val tl = luma[rowM + x - 1]
                val tc = luma[rowM + x]
                val tr = luma[rowM + x + 1]
                val ml = luma[rowC + x - 1]
                val mr = luma[rowC + x + 1]
                val bl = luma[rowP + x - 1]
                val bc = luma[rowP + x]
                val br = luma[rowP + x + 1]
                rowEdge[rowC + x] = abs((bl + 2f * bc + br) - (tl + 2f * tc + tr))
                colEdge[rowC + x] = abs((tr + 2f * mr + br) - (tl + 2f * ml + bl))
            }
        }
        return rowEdge to colEdge
    }

    /**
     * Bradley-Roth integral-image adaptive thresholding over a grayscale buffer (0..255).
     * Returns BooleanArray where true = dark ink pixel, false = background.
     */
    fun adaptiveThresholdBradley(
        gray: FloatArray,
        w: Int,
        h: Int,
        sensitivity: Float = 0.19f,
        maxInkLuma: Float = 175f
    ): BooleanArray {
        val out = BooleanArray(w * h)
        if (w <= 0 || h <= 0 || gray.size < w * h) return out

        val iw = w + 1
        val integral = DoubleArray((w + 1) * (h + 1))
        for (y in 1..h) {
            var rowSum = 0.0
            val gOff = (y - 1) * w
            val iOff = y * iw
            val iPrev = (y - 1) * iw
            for (x in 1..w) {
                rowSum += gray[gOff + x - 1]
                integral[iOff + x] = integral[iPrev + x] + rowSum
            }
        }

        val halfWin = max(4, min(w, h) / 4)
        val mul = 1.0 - sensitivity.coerceIn(0.05f, 0.40f)
        for (y in 0 until h) {
            val y0 = max(0, y - halfWin)
            val y1 = min(h, y + halfWin + 1)
            for (x in 0 until w) {
                val x0 = max(0, x - halfWin)
                val x1 = min(w, x + halfWin + 1)
                val sum = integral[y1 * iw + x1] - integral[y0 * iw + x1] -
                    integral[y1 * iw + x0] + integral[y0 * iw + x0]
                val count = ((x1 - x0) * (y1 - y0)).coerceAtLeast(1)
                val mean = sum / count
                val px = gray[y * w + x]
                out[y * w + x] = px < mean * mul && px < maxInkLuma
            }
        }
        return out
    }

    /**
     * Refines a wide merged span of touching rack tiles by snapping cut positions to local
     * density valleys (tile gaps / drop-shadow seams).
     */
    fun splitSpanAtValleys(
        colTileRatio: FloatArray,
        start: Int,
        end: Int,
        tileCount: Int
    ): List<IntSpan> {
        if (tileCount <= 1 || end <= start + 3) return listOf(IntSpan(start, end))
        val cuts = ArrayList<Int>(tileCount + 1)
        cuts.add(start)
        val pieceW = (end - start).toFloat() / tileCount
        val searchRad = max(2, (pieceW * 0.18f).roundToInt())
        for (k in 1 until tileCount) {
            val approx = (start + k * pieceW).roundToInt()
            val lo = (approx - searchRad).coerceIn(start + 3, end - 3)
            val hi = (approx + searchRad).coerceIn(lo, end - 3)
            var bestCut = approx.coerceIn(lo, hi)
            var minVal = Float.MAX_VALUE
            for (x in lo..hi) {
                val v = colTileRatio.getOrElse(x) { 1f }
                if (v < minVal) {
                    minVal = v
                    bestCut = x
                }
            }
            cuts.add(bestCut)
        }
        cuts.add(end)
        val result = ArrayList<IntSpan>(tileCount)
        for (i in 0 until cuts.lastIndex) {
            if (cuts[i + 1] > cuts[i] + 3) result.add(IntSpan(cuts[i], cuts[i + 1]))
        }
        return result
    }

    /**
     * Solves exact 4-point DLT perspective homography mapping (dstPts -> srcPts).
     * Returns 9-element row-major matrix, or null if degenerate.
     */
    fun solveHomography(dstPts: FloatArray, srcPts: FloatArray): DoubleArray? {
        if (dstPts.size < 8 || srcPts.size < 8) return null
        val a = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val x = dstPts[i * 2].toDouble()
            val y = dstPts[i * 2 + 1].toDouble()
            val u = srcPts[i * 2].toDouble()
            val v = srcPts[i * 2 + 1].toDouble()

            a[2 * i][0] = x
            a[2 * i][1] = y
            a[2 * i][2] = 1.0
            a[2 * i][6] = -u * x
            a[2 * i][7] = -u * y
            a[2 * i][8] = u

            a[2 * i + 1][3] = x
            a[2 * i + 1][4] = y
            a[2 * i + 1][5] = 1.0
            a[2 * i + 1][6] = -v * x
            a[2 * i + 1][7] = -v * y
            a[2 * i + 1][8] = v
        }

        for (col in 0 until 8) {
            var pivot = col
            var maxAbs = abs(a[col][col])
            for (row in col + 1 until 8) {
                val v = abs(a[row][col])
                if (v > maxAbs) {
                    maxAbs = v
                    pivot = row
                }
            }
            if (maxAbs < 1e-12) return null
            if (pivot != col) {
                val tmp = a[col]
                a[col] = a[pivot]
                a[pivot] = tmp
            }
            val inv = 1.0 / a[col][col]
            for (j in col until 9) a[col][j] *= inv
            for (row in 0 until 8) {
                if (row == col) continue
                val factor = a[row][col]
                for (j in col until 9) a[row][j] -= factor * a[col][j]
            }
        }
        return DoubleArray(9) { i -> if (i < 8) a[i][8] else 1.0 }
    }

    /**
     * NWL2023-aware crossword sanity checker: for any ambiguous cell that sits inside a 2..15 tile
     * run horizontally or vertically, finds replacement letters A..Z that turn ALL intersecting
     * tile runs into valid dictionary words! Prioritizes visually confusable OCR pairs.
     */
    fun suggestCrosswordFixes(
        board: Array<Array<BoardCell>>,
        ambiguousCells: Set<Pair<Int, Int>>,
        trie: WordTrie
    ): Map<Pair<Int, Int>, AmbiguousCellSuggestion> {
        if (ambiguousCells.isEmpty() || trie.size == 0) return emptyMap()
        val results = mutableMapOf<Pair<Int, Int>, AmbiguousCellSuggestion>()

        for ((r, c) in ambiguousCells) {
            if (r !in 0 until BoardLayout.SIZE || c !in 0 until BoardLayout.SIZE) continue
            val current = board[r][c].letter?.uppercaseChar()

            // Gather horizontal run around (r, c)
            var hStart = c
            while (hStart > 0 && !board[r][hStart - 1].isEmpty) hStart--
            var hEnd = c
            while (hEnd < BoardLayout.SIZE - 1 && !board[r][hEnd + 1].isEmpty) hEnd++
            val hasHRun = hEnd > hStart

            // Gather vertical run around (r, c)
            var vStart = r
            while (vStart > 0 && !board[vStart - 1][c].isEmpty) vStart--
            var vEnd = r
            while (vEnd < BoardLayout.SIZE - 1 && !board[vEnd + 1][c].isEmpty) vEnd++
            val hasVRun = vEnd > vStart

            if (!hasHRun && !hasVRun) continue

            // Skip runs that still have other unreadable '?' tiles
            val hComplete = !hasHRun || (hStart..hEnd).all { cc -> cc == c || (board[r][cc].letter in 'A'..'Z') }
            val vComplete = !hasVRun || (vStart..vEnd).all { rr -> rr == r || (board[rr][c].letter in 'A'..'Z') }
            if (!hComplete && !vComplete) continue

            val confusables = current?.let { ocrConfusables[it] }.orEmpty()
            val candidates = mutableListOf<Pair<Char, Int>>()

            for (ch in 'A'..'Z') {
                val hValid = if (hasHRun && hComplete) {
                    val word = buildString {
                        for (cc in hStart..hEnd) {
                            append(if (cc == c) ch else board[r][cc].letter ?: '?')
                        }
                    }
                    trie.contains(word)
                } else true

                val vValid = if (hasVRun && vComplete) {
                    val word = buildString {
                        for (rr in vStart..vEnd) {
                            append(if (rr == r) ch else board[rr][c].letter ?: '?')
                        }
                    }
                    trie.contains(word)
                } else true

                if (hValid && vValid) {
                    val priority = when {
                        ch == current -> 3
                        ch in confusables -> 2
                        else -> 1
                    }
                    candidates.add(ch to priority)
                }
            }

            if (candidates.isNotEmpty()) {
                val ordered = candidates
                    .sortedWith(compareByDescending<Pair<Char, Int>> { it.second }.thenBy { it.first })
                    .map { it.first }
                    .take(5)
                val contextPattern = if (hasHRun) {
                    buildString {
                        for (cc in hStart..hEnd) append(if (cc == c) '_' else board[r][cc].letter ?: '?')
                    }
                } else {
                    buildString {
                        for (rr in vStart..vEnd) append(if (rr == r) '_' else board[rr][c].letter ?: '?')
                    }
                }
                results[r to c] = AmbiguousCellSuggestion(
                    row = r,
                    col = c,
                    currentLetter = current,
                    suggestedLetters = ordered,
                    contextWord = contextPattern
                )
            }
        }
        return results
    }

    private val ocrConfusables: Map<Char, Set<Char>> = mapOf(
        'O' to setOf('Q', 'D', 'C', 'G'),
        'Q' to setOf('O', 'G', 'D'),
        'D' to setOf('O', 'B', 'P'),
        'B' to setOf('R', 'P', 'E', 'D'),
        'P' to setOf('R', 'B', 'F', 'D'),
        'R' to setOf('B', 'P', 'K'),
        'I' to setOf('L', 'T', 'J', 'H'),
        'L' to setOf('I', 'T', 'E', 'J'),
        'E' to setOf('F', 'B', 'L', 'C'),
        'F' to setOf('E', 'P', 'T'),
        'M' to setOf('N', 'W', 'H'),
        'N' to setOf('M', 'H', 'W'),
        'U' to setOf('V', 'Y', 'O'),
        'V' to setOf('U', 'Y', 'W'),
        'W' to setOf('M', 'V', 'N'),
        'S' to setOf('G', 'C', 'Z'),
        'C' to setOf('G', 'O', 'E'),
        'G' to setOf('C', 'O', 'Q', 'S'),
        'H' to setOf('N', 'M', 'K'),
        'K' to setOf('X', 'R', 'H'),
        'Z' to setOf('S', 'N')
    )
}
