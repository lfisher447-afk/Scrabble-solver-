package com.example.domain.solver

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin geometry, color classification, and segmentation math for screenshot scanning.
 * Extracted from OcrBoardScanner so it can be thoroughly unit-tested on the JVM without Android APIs.
 */
data class NormalizedPoint(val x: Float, val y: Float) {
    fun clamped(): NormalizedPoint = NormalizedPoint(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
}

data class NormalizedQuad(
    val topLeft: NormalizedPoint,
    val topRight: NormalizedPoint,
    val bottomRight: NormalizedPoint,
    val bottomLeft: NormalizedPoint
) {
    fun asFloatArray(width: Int, height: Int): FloatArray = floatArrayOf(
        topLeft.x * width, topLeft.y * height,
        topRight.x * width, topRight.y * height,
        bottomRight.x * width, bottomRight.y * height,
        bottomLeft.x * width, bottomLeft.y * height
    )

    companion object {
        fun fromRect(left: Int, top: Int, right: Int, bottom: Int, width: Int, height: Int): NormalizedQuad {
            val w = max(1, width).toFloat()
            val h = max(1, height).toFloat()
            val l = (left / w).coerceIn(0f, 1f)
            val t = (top / h).coerceIn(0f, 1f)
            val r = (right / w).coerceIn(l + 0.05f, 1f)
            val b = (bottom / h).coerceIn(t + 0.05f, 1f)
            return NormalizedQuad(
                topLeft = NormalizedPoint(l, t),
                topRight = NormalizedPoint(r, t),
                bottomRight = NormalizedPoint(r, b),
                bottomLeft = NormalizedPoint(l, b)
            )
        }
    }
}

data class IntSpan(val start: Int, val end: Int) {
    val length: Int get() = (end - start).coerceAtLeast(0)
    val center: Float get() = (start + end) * 0.5f
}

data class GridDetectionCandidate(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val confidence: Int
)

enum class PixelClass {
    TILE_FACE,      // Cream / ivory / warm tan / wood played tile
    GLYPH_INK,      // Dark printed letter stroke
    FLOATING_BADGE, // High-sat cyan/blue/purple score pill (e.g. Scrabble GO "10" badge)
    BONUS_SQUARE,   // Red/orange TW, pink DW, blue/teal TL/DL
    EMPTY_BOARD     // Neutral dark/muted slate/green/teal/tan-grey empty square
}

object BoardScanGeometry {
    const val BOARD_SIZE = 15
    const val MAX_RACK_TILES = 7

    fun rgbLuma(r: Int, g: Int, b: Int): Float = r * 0.299f + g * 0.587f + b * 0.114f

    fun rgbSaturation(r: Int, g: Int, b: Int): Float {
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        return if (maxC <= 0) 0f else (maxC - minC).toFloat() / maxC
    }

    /**
     * Classifies a single RGB pixel into a Scrabble board element category.
     * Tuned for Scrabble GO, Scrabble Classic, and Words With Friends palettes.
     */
    fun classifyPixel(r: Int, g: Int, b: Int): PixelClass {
        val luma = rgbLuma(r, g, b)
        val sat = rgbSaturation(r, g, b)

        // 1. Floating blue/cyan/violet score pills (e.g., Scrabble GO bright blue "10" badge)
        if (b > 135 && b - r > 45 && sat > 0.42f && luma > 75f) {
            return PixelClass.FLOATING_BADGE
        }

        // 2. Cream / ivory / warm tan / light wood tile face
        val isWarmCream = luma >= 158f && r >= g - 10 && r >= b + 12 && sat in 0.04f..0.46f
        val isLightIvory = luma >= 198f && sat <= 0.22f && abs(r - b) <= 45
        val isAmberWood = r >= 178 && g in 130..215 && b in 65..165 && (r - b) >= 35 && sat in 0.20f..0.60f
        if (isWarmCream || isLightIvory || isAmberWood) {
            return PixelClass.TILE_FACE
        }

        // 3. Dark glyph ink (black, charcoal, deep espresso)
        if (luma <= 105f && sat <= 0.45f) {
            return PixelClass.GLYPH_INK
        }

        // 4. Saturated bonus squares (TW red/orange, DW pink, TL/DL blue/green)
        if (sat >= 0.30f && luma in 45f..215f) {
            return PixelClass.BONUS_SQUARE
        }

        return PixelClass.EMPTY_BOARD
    }

    /**
     * Computes true warm-tile face likeness (0..1) inside a cell crop while ignoring floating
     * blue/cyan score pills and outer grid margins.
     */
    fun isTileFaceColor(r: Int, g: Int, b: Int): Boolean {
        return classifyPixel(r, g, b) == PixelClass.TILE_FACE
    }

    /**
     * Computes a strong score for how much a vertical edge projection profile exhibits
     * 16 evenly spaced grid lines (15 equal cells). Higher = stronger 15x15 grid match.
     */
    fun scoreGridPeriodicity(edgeProfile: FloatArray, start: Int, end: Int): Float {
        val span = end - start
        if (span < BOARD_SIZE * 6 || start < 0 || end >= edgeProfile.size) return 0f

        var maxVal = 0f
        var sumVal = 0f
        for (i in start..end) {
            val v = edgeProfile[i]
            if (v > maxVal) maxVal = v
            sumVal += v
        }
        val meanVal = sumVal / max(1, span + 1)
        if (meanVal <= 0.001f || maxVal <= 0.001f) return 0f

        val cellStep = span.toFloat() / BOARD_SIZE
        var onLineSum = 0f
        var onLineCount = 0
        var offLineSum = 0f
        var offLineCount = 0

        // Sample peaks near each of the 16 expected grid lines (k = 0..15)
        for (k in 0..BOARD_SIZE) {
            val linePos = start + (k * cellStep).roundToInt()
            var localPeak = 0f
            val tol = max(1, (cellStep * 0.10f).roundToInt())
            for (d in -tol..tol) {
                val idx = (linePos + d).coerceIn(start, end)
                if (edgeProfile[idx] > localPeak) localPeak = edgeProfile[idx]
            }
            onLineSum += localPeak
            onLineCount++
        }

        // Sample midpoints between grid lines (should be smoother interior cells)
        for (k in 0 until BOARD_SIZE) {
            val midPos = start + ((k + 0.5f) * cellStep).roundToInt()
            var localMean = 0f
            var cnt = 0
            val tol = max(1, (cellStep * 0.12f).roundToInt())
            for (d in -tol..tol) {
                val idx = (midPos + d).coerceIn(start, end)
                localMean += edgeProfile[idx]
                cnt++
            }
            offLineSum += localMean / max(1, cnt)
            offLineCount++
        }

        val onMean = onLineSum / max(1, onLineCount)
        val offMean = offLineSum / max(1, offLineCount)
        // Strong periodicity means grid-line edges significantly exceed cell-interior edges
        val contrastRatio = (onMean - offMean * 0.72f) / max(1f, meanVal)
        return contrastRatio.coerceAtLeast(0f)
    }

    /**
     * Given a 1D boolean/float profile of rack tile density across X, segments up to [MAX_RACK_TILES]
     * individual tile spans, splitting wide merged blobs evenly by estimated single-tile width.
     */
    fun segmentRackSpans(
        colTileRatio: FloatArray,
        minX: Int,
        maxX: Int,
        threshold: Float = 0.34f
    ): List<IntSpan> {
        val safeMin = minX.coerceIn(0, colTileRatio.lastIndex)
        val safeMax = maxX.coerceIn(safeMin, colTileRatio.lastIndex)
        val rawSpans = mutableListOf<IntSpan>()

        var inSpan = false
        var start = safeMin
        val minGapPx = max(2, ((safeMax - safeMin) * 0.008f).roundToInt())
        var gapCount = 0

        for (x in safeMin..safeMax) {
            val active = colTileRatio[x] >= threshold
            if (active) {
                if (!inSpan) {
                    inSpan = true
                    start = x
                }
                gapCount = 0
            } else if (inSpan) {
                gapCount++
                if (gapCount >= minGapPx) {
                    val end = x - gapCount
                    if (end > start) rawSpans.add(IntSpan(start, end))
                    inSpan = false
                    gapCount = 0
                }
            }
        }
        if (inSpan) {
            val end = safeMax - gapCount
            if (end > start) rawSpans.add(IntSpan(start, end))
        }

        // Discard tiny noise slivers (< 3.5% of search width)
        val totalSearchW = max(1, safeMax - safeMin)
        val minTileW = max(6, (totalSearchW * 0.045f).roundToInt())
        val filtered = rawSpans.filter { it.length >= minTileW }
        if (filtered.isEmpty()) return emptyList()

        // Estimate single tile width from median of narrow spans, or expected 7-tile rack width
        val expectedSingleW = (totalSearchW * 0.88f) / MAX_RACK_TILES
        val singleCandidates = filtered.map { it.length }.filter { it in (expectedSingleW * 0.65f).toInt()..(expectedSingleW * 1.38f).toInt() }.sorted()
        val estTileW = if (singleCandidates.isNotEmpty()) {
            singleCandidates[singleCandidates.size / 2].toFloat()
        } else {
            expectedSingleW
        }

        // Split any merged spans (e.g., 2, 3, or 7 touching tiles with shadows) into individual slots
        val splitSpans = mutableListOf<IntSpan>()
        for (span in filtered) {
            val count = (span.length / estTileW).roundToInt().coerceIn(1, MAX_RACK_TILES)
            if (count == 1) {
                splitSpans.add(span)
            } else {
                val pieceW = span.length.toFloat() / count
                for (i in 0 until count) {
                    val s = (span.start + i * pieceW).roundToInt()
                    val e = (span.start + (i + 1) * pieceW).roundToInt()
                    if (e > s + 3) splitSpans.add(IntSpan(s, e))
                }
            }
        }

        return splitSpans
            .sortedBy { it.start }
            .take(MAX_RACK_TILES)
    }

    /**
     * Trims small outlier spans if total count exceeds [MAX_RACK_TILES] or checks if a span
     * represents an actual board tile width.
     */
    fun computeCellInnerCrop(cellSize: Int): IntArray {
        // Returns [left, top, right, bottom] inside a single cell of size cellSize x cellSize.
        // Cuts out outer borders, grid lines, drop shadows, AND the bottom-right point subscript!
        val left = (cellSize * 0.12f).roundToInt()
        val top = (cellSize * 0.10f).roundToInt()
        val right = (cellSize * 0.80f).roundToInt().coerceAtLeast(left + 8)
        val bottom = (cellSize * 0.82f).roundToInt().coerceAtLeast(top + 8)
        return intArrayOf(left, top, right, bottom)
    }

    /**
     * Computes inner glyph crop bounds for a rack tile rectangle of size (tileW x tileH).
     * Excludes outer bevel/shadow and the bottom-right point-value subscript digit.
     */
    fun computeRackGlyphCrop(tileW: Int, tileH: Int): IntArray {
        val left = (tileW * 0.14f).roundToInt()
        val top = (tileH * 0.10f).roundToInt()
        val right = (tileW * 0.78f).roundToInt().coerceAtLeast(left + 8)
        val bottom = (tileH * 0.80f).roundToInt().coerceAtLeast(top + 8)
        return intArrayOf(left, top, right, bottom)
    }

    /**
     * Evaluates a clean cell's tile-occupancy confidence (0..100) from quadrant pixel statistics.
     */
    fun scoreCellTileConfidence(
        tileFaceFraction: Float,
        quadrantsWithTile: Int,
        bonusFraction: Float,
        emptyFraction: Float,
        badgeFraction: Float
    ): Int {
        // Exclude pure bonus squares or empty squares immediately
        if (bonusFraction > 0.35f && tileFaceFraction < 0.45f) return 0
        if (emptyFraction > 0.55f && tileFaceFraction < 0.35f) return 0

        var score = 0f
        score += (tileFaceFraction * 105f).coerceIn(0f, 65f)
        score += (quadrantsWithTile / 4f) * 35f
        // Slight penalty only if overwhelmingly covered by a floating badge or bonus
        if (bonusFraction > 0.25f) score -= 22f
        if (badgeFraction > 0.35f) score -= 18f
        return score.roundToInt().coerceIn(0, 100)
    }

    /**
     * Smooths a 1D float array with a simple box filter of radius [radius].
     */
    fun smooth1D(values: FloatArray, radius: Int): FloatArray {
        if (radius <= 0 || values.isEmpty()) return values
        val out = FloatArray(values.size)
        for (i in values.indices) {
            val s = max(0, i - radius)
            val e = min(values.lastIndex, i + radius)
            var sum = 0f
            for (j in s..e) sum += values[j]
            out[i] = sum / (e - s + 1)
        }
        return out
    }
}
