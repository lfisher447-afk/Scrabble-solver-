package com.example.domain.solver

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import com.example.data.BoardCell
import com.example.data.BoardLayout
import com.example.data.GameMode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class RackTileDebug(
    val slotIndex: Int,
    val cropBitmap: Bitmap,
    val letter: Char?,
    val isBlank: Boolean,
    val confidence: Int,
    val isAmbiguous: Boolean
)

data class BoardCellDebug(
    val row: Int,
    val col: Int,
    val cropBitmap: Bitmap,
    val letter: Char?,
    val isBlank: Boolean,
    val occupancyConfidence: Int,
    val isAmbiguous: Boolean
) {
    val coordinateLabel: String get() = "${'A' + row}${col + 1}"
}

data class ScanDebugData(
    val sourceBitmap: Bitmap,
    val boardQuad: NormalizedQuad,
    val rackBounds: Rect?,
    val rackTiles: List<RackTileDebug>,
    val boardCells: List<BoardCellDebug>,
    val alignmentConfidence: Int,
    val rackConfidence: Int,
    val overallConfidence: Int,
    val debugLogSummary: String = "",
    val warpedBoardPreview: Bitmap? = null,
    val engineLabel: String = NativeBoardScanner.engineLabel,
    val engineVersion: String = NativeBoardScanner.engineVersion,
    val stageTimingsMs: Map<String, Long> = emptyMap(),
    val suggestedBoardFixes: Map<Pair<Int, Int>, AmbiguousCellSuggestion> = emptyMap()
)

data class OcrScanResult(
    val board: Array<Array<BoardCell>>,
    val detectedRack: String,
    val blankTilesFound: Int,
    val tilesDetected: Int,
    val statusMessage: String,
    val detectedMode: GameMode? = null,
    val confidencePercent: Int = 0,
    val ambiguousCells: Set<Pair<Int, Int>> = emptySet(),
    val debugData: ScanDebugData? = null
)

data class RackScanResult(
    val rack: String,
    val letterCount: Int,
    val blankCount: Int,
    val confidenceNote: String,
    val rackTiles: List<RackTileDebug> = emptyList(),
    val rackConfidence: Int = 0
)

private data class OccupiedCellWork(
    val row: Int,
    val col: Int,
    val rawCellCrop: Bitmap,
    val glyphCrop: Bitmap,
    val binarizedGlyph: Bitmap,
    val inkRatio: Float,
    val occupancyConfidence: Int,
    val isLikelyBlank: Boolean
)

private data class RackSliceWork(
    val slotIndex: Int,
    val colorThumb: Bitmap,
    val glyphCrop: Bitmap,
    val binarizedGlyph: Bitmap,
    val inkRatio: Float,
    val isLikelyBlank: Boolean
)

private data class GlyphOcrHit(
    val letter: Char?,
    val confidence: Int,
    val isAmbiguous: Boolean
)

/**
 * Precision screenshot scanner for Scrabble / Scrabble GO / Words With Friends.
 *
 * Key architecture fixes:
 * 1. Detects actual 15x15 grid bounds using dual-axis 16-line periodicity + board color signature,
 *    ignoring top ads, score headers, chest banners, power-up rows, and bottom rack/submit bars.
 * 2. Warps the detected quad (or user-adjusted 4-corner quad) via Matrix.setPolyToPoly onto a clean
 *    900x900 square so every cell maps to exact (row, col) coordinates with zero drift.
 * 3. Separates cream/tan played tiles from empty/bonus squares & floating blue score pills before OCR.
 * 4. Crops each tile to its upper-center glyph zone (stripping bottom-right point subscripts) and
 *    runs contact-sheet ML Kit OCR + per-cell retry passes, returning exact slot->letter mapping.
 * 5. Slices the bottom rack into up to 7 individual tile bitmaps and OCRs each tile cleanly.
 */
object OcrBoardScanner {
    private const val TAG = "OcrBoardScanner"
    private const val SIZE = BoardLayout.SIZE
    private const val WARP_SIZE = 900
    private const val CELL_PX = WARP_SIZE / SIZE // 60px per cell
    private const val MAX_RACK_TILES = BoardScanGeometry.MAX_RACK_TILES

    private const val SHEET_COLS = 5
    private const val SLOT_SIZE = 152
    private const val SLOT_GAP = 48
    private const val GLYPH_DRAW_SIZE = 88

    suspend fun scanBoardScreenshot(
        context: Context,
        uri: Uri,
        manualQuad: NormalizedQuad? = null,
        debugLogger: ((String) -> Unit)? = null
    ): Result<OcrScanResult> = withContext(Dispatchers.IO) {
        try {
            val (bitmap, exifNote) = decodeScaledBitmapWithExif(context, uri, maxDimension = 1280)
                ?: return@withContext Result.failure(IllegalArgumentException("Could not decode image"))
            runFullBoardScan(bitmap, manualQuad, exifNote, debugLogger)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun rescanWithManualQuad(
        sourceBitmap: Bitmap,
        manualQuad: NormalizedQuad,
        debugLogger: ((String) -> Unit)? = null
    ): Result<OcrScanResult> = withContext(Dispatchers.IO) {
        try {
            runFullBoardScan(sourceBitmap, manualQuad, "manual_rescan", debugLogger)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun runFullBoardScan(
        bitmap: Bitmap,
        manualQuad: NormalizedQuad?,
        exifNote: String,
        debugLogger: ((String) -> Unit)?
    ): Result<OcrScanResult> {
        val logBuf = StringBuilder()
        fun logLine(line: String) {
            Log.d(TAG, line)
            debugLogger?.invoke(line)
            if (logBuf.isNotEmpty()) logBuf.append('\n')
            logBuf.append(line)
        }

        val stageTimings = linkedMapOf<String, Long>()
        val tDetectStart = System.currentTimeMillis()
        val nativeCandidate = if (manualQuad == null) NativeBoardScanner.detectBoardRect(bitmap) else null
        val detectedCandidate = if (manualQuad == null) {
            nativeCandidate ?: detectBoardCandidate(bitmap)
        } else {
            null
        }
        val activeEngine = if (nativeCandidate != null) "C++17 Native CV" else "Kotlin CV v2.0"
        stageTimings["Grid Detect"] = System.currentTimeMillis() - tDetectStart

        val quad = manualQuad ?: NormalizedQuad.fromRect(
            left = detectedCandidate!!.left,
            top = detectedCandidate.top,
            right = detectedCandidate.right,
            bottom = detectedCandidate.bottom,
            width = bitmap.width,
            height = bitmap.height
        )
        val alignmentConf = if (manualQuad != null) 96 else detectedCandidate!!.confidence

        val boardRectPx = Rect(
            (min(quad.topLeft.x, quad.bottomLeft.x) * bitmap.width).roundToInt(),
            (min(quad.topLeft.y, quad.topRight.y) * bitmap.height).roundToInt(),
            (max(quad.topRight.x, quad.bottomRight.x) * bitmap.width).roundToInt(),
            (max(quad.bottomLeft.y, quad.bottomRight.y) * bitmap.height).roundToInt()
        )
        logLine("Engine=$activeEngine (${NativeBoardScanner.engineVersion})")
        logLine("Image=${bitmap.width}x${bitmap.height} exif=$exifNote mode=${if (manualQuad != null) "MANUAL_QUAD" else "AUTO_GRID"}")
        logLine("BoardRect=[${boardRectPx.left},${boardRectPx.top},${boardRectPx.right},${boardRectPx.bottom}] align=${alignmentConf}% (${stageTimings["Grid Detect"]}ms)")

        val tWarpStart = System.currentTimeMillis()
        val warpedBoard = warpQuadToSquare(bitmap, quad, WARP_SIZE)
        stageTimings["Perspective Warp"] = System.currentTimeMillis() - tWarpStart
        val detectedMode = detectGameModeFromWarpedBoard(warpedBoard)

        // Step 1: Classify occupancy across all 225 cells with inner padding & badge masking
        val tOccStart = System.currentTimeMillis()
        val grid = BoardLayout.emptyTileGrid()
        val occupied = mutableListOf<OccupiedCellWork>()
        val nativeCells = NativeBoardScanner.analyzeCells(warpedBoard)
        val cellOccLookup = nativeCells?.associateBy { it.row to it.col }
        for (r in 0 until SIZE) {
            for (c in 0 until SIZE) {
                val cellX = c * CELL_PX
                val cellY = r * CELL_PX
                val nativeCell = cellOccLookup?.get(r to c)
                val occ = if (nativeCell != null) {
                    OccupancyResult(nativeCell.isOccupied, nativeCell.occupancyConfidence)
                } else {
                    analyzeCellOccupancy(warpedBoard, cellX, cellY, CELL_PX)
                }
                if (occ.isOccupied) {
                    val rawCellCrop = Bitmap.createBitmap(warpedBoard, cellX, cellY, CELL_PX, CELL_PX)
                    val inner = BoardScanGeometry.computeCellInnerCrop(CELL_PX)
                    val glyphCrop = Bitmap.createBitmap(
                        rawCellCrop,
                        inner[0],
                        inner[1],
                        (inner[2] - inner[0]).coerceAtLeast(8),
                        (inner[3] - inner[1]).coerceAtLeast(8)
                    )
                    val binarized = binarizeGlyph(glyphCrop, strictThreshold = false)
                    val inkRatio = measureInkRatio(binarized)
                    val isLikelyBlank = (nativeCell?.isLikelyBlank == true) ||
                        (inkRatio < 0.030f && occ.confidence >= 60)
                    occupied.add(
                        OccupiedCellWork(
                            row = r,
                            col = c,
                            rawCellCrop = rawCellCrop,
                            glyphCrop = glyphCrop,
                            binarizedGlyph = binarized,
                            inkRatio = inkRatio,
                            occupancyConfidence = occ.confidence,
                            isLikelyBlank = isLikelyBlank
                        )
                    )
                }
            }
        }
        stageTimings["Cell Analysis"] = System.currentTimeMillis() - tOccStart
        val tOcrStart = System.currentTimeMillis()

        // Step 2: OCR all non-blank occupied board tiles via spaced contact sheet + retry pass
        val nonBlankCells = occupied.filterNot { it.isLikelyBlank }
        val boardOcrHits = recognizeGlyphBatch(
            rawGlyphs = nonBlankCells.map { it.glyphCrop },
            binarizedGlyphs = nonBlankCells.map { it.binarizedGlyph }
        )

        val cellDebugList = mutableListOf<BoardCellDebug>()
        val ambiguousCells = mutableSetOf<Pair<Int, Int>>()
        var detectedCount = 0
        var recognizedConfidenceSum = 0

        // Add blank tiles first
        occupied.filter { it.isLikelyBlank }.forEach { work ->
            grid[work.row][work.col] = BoardCell(letter = '?', isBlank = true)
            detectedCount++
            recognizedConfidenceSum += 70
            cellDebugList.add(
                BoardCellDebug(
                    row = work.row,
                    col = work.col,
                    cropBitmap = work.rawCellCrop,
                    letter = '?',
                    isBlank = true,
                    occupancyConfidence = work.occupancyConfidence,
                    isAmbiguous = true
                )
            )
            ambiguousCells.add(work.row to work.col)
        }

        nonBlankCells.forEachIndexed { idx, work ->
            val hit = boardOcrHits[idx]
            val finalLetter = hit.letter
            val cellConf = ((work.occupancyConfidence * 0.45f) + (hit.confidence * 0.55f)).roundToInt()
            val isAmb = hit.isAmbiguous || finalLetter == null || cellConf < 68

            if (finalLetter != null) {
                grid[work.row][work.col] = BoardCell(letter = finalLetter, isBlank = false)
                detectedCount++
                recognizedConfidenceSum += cellConf
            } else {
                // Keep tile flagged on board for user review without fabricating a bogus letter
                ambiguousCells.add(work.row to work.col)
            }
            if (isAmb) {
                ambiguousCells.add(work.row to work.col)
            }

            cellDebugList.add(
                BoardCellDebug(
                    row = work.row,
                    col = work.col,
                    cropBitmap = work.rawCellCrop,
                    letter = finalLetter,
                    isBlank = false,
                    occupancyConfidence = cellConf,
                    isAmbiguous = isAmb
                )
            )
        }

        stageTimings["Board OCR"] = System.currentTimeMillis() - tOcrStart

        // Save compact 450x450 canonical warped board preview for Dedicated Board Scanner Studio
        val warpedPreview = runCatching {
            Bitmap.createScaledBitmap(warpedBoard, 450, 450, true)
        }.getOrNull()

        // Recycle temporary warped & glyph bitmaps (keep rawCellCrop & preview for review studio)
        nonBlankCells.forEach {
            it.glyphCrop.recycle()
            it.binarizedGlyph.recycle()
        }
        occupied.filter { it.isLikelyBlank }.forEach {
            it.glyphCrop.recycle()
            it.binarizedGlyph.recycle()
        }
        warpedBoard.recycle()

        // Step 3: Dedicated 7-tile rack slicing strictly BELOW the detected board bottom
        val tRackStart = System.currentTimeMillis()
        val boardBottomPx = (max(quad.bottomLeft.y, quad.bottomRight.y) * bitmap.height).roundToInt()
        val rackSearchTop = (boardBottomPx + 4).coerceIn(0, (bitmap.height * 0.90f).toInt())
        val rackSearchBottom = (bitmap.height * 0.97f).roundToInt().coerceAtLeast(rackSearchTop + 16)
        val (rackResult, rackBounds) = extractRackByIndividualSlicing(
            bitmap = bitmap,
            searchTop = rackSearchTop,
            searchBottom = rackSearchBottom,
            logSink = ::logLine
        )
        stageTimings["Rack Slice + OCR"] = System.currentTimeMillis() - tRackStart

        val avgBoardTileConf = if (detectedCount > 0) {
            recognizedConfidenceSum / detectedCount
        } else {
            if (alignmentConf >= 70) 75 else 35
        }

        val overallConf = computeOverallConfidence(
            alignmentConf = alignmentConf,
            avgBoardTileConf = avgBoardTileConf,
            boardTilesDetected = detectedCount,
            ambiguousCount = ambiguousCells.size,
            rackConf = rackResult.rackConfidence,
            rackLength = rackResult.rack.length
        )

        logLine("BoardTiles=$detectedCount ambiguous=${ambiguousCells.size} overall=${overallConf}%")
        if (ambiguousCells.isNotEmpty()) {
            val ambLabels = ambiguousCells.sortedWith(compareBy({ it.first }, { it.second }))
                .joinToString(",") { "${'A' + it.first}${it.second + 1}" }
            logLine("AmbiguousCells=[$ambLabels]")
        }

        val modeHint = when (detectedMode) {
            GameMode.WWF -> "WWF board"
            GameMode.SCRABBLE_US -> "Scrabble GO board"
            else -> "Board scanned"
        }

        val msg = buildString {
            append(modeHint)
            append(" · $detectedCount tile${if (detectedCount == 1) "" else "s"}")
            if (rackResult.rack.isNotEmpty()) {
                append(" · Rack \"${rackResult.rack}\"")
            }
            if (ambiguousCells.isNotEmpty()) {
                append(" · ${ambiguousCells.size} to verify")
            } else if (overallConf < 75) {
                append(" · Review crop & alignment")
            }
        }

        val debugData = ScanDebugData(
            sourceBitmap = bitmap,
            boardQuad = quad,
            rackBounds = rackBounds,
            rackTiles = rackResult.rackTiles,
            boardCells = cellDebugList.sortedWith(compareBy({ it.row }, { it.col })),
            alignmentConfidence = alignmentConf,
            rackConfidence = rackResult.rackConfidence,
            overallConfidence = overallConf,
            debugLogSummary = logBuf.toString(),
            warpedBoardPreview = warpedPreview,
            engineLabel = activeEngine,
            engineVersion = NativeBoardScanner.engineVersion,
            stageTimingsMs = stageTimings
        )

        return Result.success(
            OcrScanResult(
                board = grid,
                detectedRack = rackResult.rack,
                blankTilesFound = rackResult.blankCount,
                tilesDetected = detectedCount,
                statusMessage = msg,
                detectedMode = detectedMode,
                confidencePercent = overallConf,
                ambiguousCells = ambiguousCells,
                debugData = debugData
            )
        )
    }

    /**
     * Dedicated 7-tile rack screenshot detector. Works on both full portrait screenshots and
     * cropped rack strips using individual tile slicing + subscript-free OCR.
     */
    suspend fun scanRackScreenshot(
        context: Context,
        uri: Uri,
        debugLogger: ((String) -> Unit)? = null
    ): Result<RackScanResult> =
        withContext(Dispatchers.IO) {
            try {
                val (bitmap, exifNote) = decodeScaledBitmapWithExif(context, uri, maxDimension = 1280)
                    ?: return@withContext Result.failure(IllegalArgumentException("Could not decode image"))
                val aspect = bitmap.height.toFloat() / max(1, bitmap.width)
                val isCroppedStrip = aspect < 0.65f
                val top = if (isCroppedStrip) 0 else (bitmap.height * 0.62f).toInt()
                val bottom = if (isCroppedStrip) bitmap.height else (bitmap.height * 0.97f).toInt()
                val logSink: (String) -> Unit = { line ->
                    Log.d(TAG, line)
                    debugLogger?.invoke(line)
                }
                logSink("RackScan image=${bitmap.width}x${bitmap.height} exif=$exifNote band=[$top..$bottom]")
                val (result, _) = extractRackByIndividualSlicing(bitmap, top, bottom, logSink)
                Result.success(result)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    // --- Board Grid Detection (Dual-Axis 16-Line Periodicity + Color Signature) ---

    private fun detectBoardCandidate(bitmap: Bitmap): GridDetectionCandidate {
        val origW = bitmap.width
        val origH = bitmap.height
        val aspect = origH.toFloat() / max(1, origW)

        // If already tightly cropped near-square, lock onto full square with border refinement
        if (aspect in 0.85f..1.18f) {
            val side = min(origW, origH)
            val l = (origW - side) / 2
            val t = (origH - side) / 2
            return GridDetectionCandidate(l, t, l + side, t + side, confidence = 86)
        }

        // Work on a compact downscaled copy for fast multi-scale periodicity search
        val workW = 300
        val scale = workW.toFloat() / origW
        val workH = (origH * scale).roundToInt().coerceAtLeast(100)
        val small = Bitmap.createScaledBitmap(bitmap, workW, workH, true)

        val pixels = IntArray(workW * workH)
        small.getPixels(pixels, 0, workW, 0, 0, workW, workH)
        small.recycle()

        val lumaMap = FloatArray(workW * workH)
        val boardLikeMap = BooleanArray(workW * workH)
        val adWhiteOrBlackRow = FloatArray(workH)

        for (y in 0 until workH) {
            var extremeCnt = 0
            val rowOff = y * workW
            for (x in 0 until workW) {
                val p = pixels[rowOff + x]
                val r = Color.red(p)
                val g = Color.green(p)
                val b = Color.blue(p)
                val l = BoardScanGeometry.rgbLuma(r, g, b)
                lumaMap[rowOff + x] = l
                val cls = BoardScanGeometry.classifyPixel(r, g, b)
                boardLikeMap[rowOff + x] = (cls != PixelClass.FLOATING_BADGE)
                if (l > 246f || l < 16f) extremeCnt++
            }
            adWhiteOrBlackRow[y] = extremeCnt.toFloat() / workW
        }

        // Compute Sobel 3x3 directional horizontal & vertical edge maps
        val (rowEdgeMap, colEdgeMap) = BoardCvMath.computeSobelEdgeMaps(lumaMap, workW, workH)

        // Search candidate squares representing a 15x15 portrait board (86%..100% width)
        val minTop = (workH * 0.05f).roundToInt()
        val maxBottom = (workH * 0.86f).roundToInt()
        val widthFractions = floatArrayOf(0.90f, 0.94f, 0.97f, 0.99f)

        var bestScore = -1f
        var bestL = (workW * 0.02f).roundToInt()
        var bestT = (workH * 0.22f).roundToInt()
        var bestSize = (workW * 0.96f).roundToInt()

        val rowProfile = FloatArray(workH)
        val colProfile = FloatArray(workW)

        for (wf in widthFractions) {
            val size = (workW * wf).roundToInt()
            val left = ((workW - size) / 2).coerceIn(0, workW - size)
            val right = (left + size - 1).coerceAtMost(workW - 1)

            // Precompute vertical edge profile across this horizontal span? Do per candidate fast step.
            var top = minTop
            val yStep = max(3, workH / 140)
            while (top + size <= maxBottom) {
                val bottom = top + size - 1

                // Quick reject if top/bottom edge band is mostly solid ad white or black
                var extremeBand = 0f
                var samples = 0
                for (yy in top..bottom step max(4, size / 18)) {
                    extremeBand += adWhiteOrBlackRow[yy]
                    samples++
                }
                val avgExtreme = if (samples > 0) extremeBand / samples else 1f
                if (avgExtreme > 0.68f) {
                    top += yStep
                    continue
                }

                // Compute 1D row edge projection inside [left..right]
                for (y in top..bottom) {
                    var s = 0f
                    val rowOff = y * workW
                    var x = left
                    while (x <= right) {
                        s += rowEdgeMap[rowOff + x]
                        x += 3
                    }
                    rowProfile[y] = s
                }
                // Compute 1D col edge projection inside [top..bottom]
                for (x in left..right) {
                    var s = 0f
                    var y = top
                    while (y <= bottom) {
                        s += colEdgeMap[y * workW + x]
                        y += 3
                    }
                    colProfile[x] = s
                }

                val hPeriod = BoardScanGeometry.scoreGridPeriodicity(rowProfile, top, bottom)
                val vPeriod = BoardScanGeometry.scoreGridPeriodicity(colProfile, left, right)

                // Both axes must show strong 15x15 periodicity — strongly rejects ads, banners & racks!
                val dualPeriodicity = min(hPeriod, vPeriod) * 1.4f + (hPeriod + vPeriod) * 0.5f

                // Reward centered-board regions and penalize extreme white/black ad bands
                val centerBias = 1f - abs(((top + bottom) * 0.5f / workH) - 0.45f) * 0.35f
                val nonAdPenalty = (1f - (avgExtreme * 0.85f)).coerceIn(0.2f, 1f)
                val score = dualPeriodicity * centerBias * nonAdPenalty

                if (score > bestScore) {
                    bestScore = score
                    bestL = left
                    bestT = top
                    bestSize = size
                }
                top += yStep
            }
        }

        // Fine-tune exact outer borders by locking onto strongest horizontal/vertical grid edges near best box
        val refined = refineOuterBorders(
            rowEdgeMap = rowEdgeMap,
            colEdgeMap = colEdgeMap,
            w = workW,
            h = workH,
            initL = bestL,
            initT = bestT,
            initR = min(workW - 1, bestL + bestSize - 1),
            initB = min(workH - 1, bestT + bestSize - 1)
        )

        val invScale = 1f / scale
        val origL = (refined[0] * invScale).roundToInt().coerceIn(0, origW - 20)
        val origT = (refined[1] * invScale).roundToInt().coerceIn(0, origH - 20)
        val origR = (refined[2] * invScale).roundToInt().coerceIn(origL + 20, origW)
        val origB = (refined[3] * invScale).roundToInt().coerceIn(origT + 20, origH)

        // Convert dual periodicity score into honest alignment confidence (25..95)
        val conf = ((bestScore / 2.2f) * 95f).roundToInt().coerceIn(22, 95)

        return GridDetectionCandidate(
            left = origL,
            top = origT,
            right = origR,
            bottom = origB,
            confidence = conf
        )
    }

    private fun refineOuterBorders(
        rowEdgeMap: FloatArray,
        colEdgeMap: FloatArray,
        w: Int,
        h: Int,
        initL: Int,
        initT: Int,
        initR: Int,
        initB: Int
    ): IntArray {
        val tol = max(4, (initR - initL) / 32)

        fun bestHorizontalEdge(approxY: Int, l: Int, r: Int): Int {
            var bestY = approxY
            var bestE = -1f
            for (y in (approxY - tol).coerceIn(1, h - 2)..(approxY + tol).coerceIn(1, h - 2)) {
                var s = 0f
                val off = y * w
                for (x in l..r step 2) s += rowEdgeMap[off + x]
                if (s > bestE) {
                    bestE = s
                    bestY = y
                }
            }
            return bestY
        }

        fun bestVerticalEdge(approxX: Int, t: Int, b: Int): Int {
            var bestX = approxX
            var bestE = -1f
            for (x in (approxX - tol).coerceIn(1, w - 2)..(approxX + tol).coerceIn(1, w - 2)) {
                var s = 0f
                for (y in t..b step 2) s += colEdgeMap[y * w + x]
                if (s > bestE) {
                    bestE = s
                    bestX = x
                }
            }
            return bestX
        }

        val refinedT = bestHorizontalEdge(initT, initL, initR)
        val refinedB = bestHorizontalEdge(initB, initL, initR)
        val refinedL = bestVerticalEdge(initL, refinedT, refinedB)
        val refinedR = bestVerticalEdge(initR, refinedT, refinedB)

        // Keep aspect close to square so a stray banner line can't stretch one axis
        val finalW = (refinedR - refinedL).coerceAtLeast(30)
        val finalH = (refinedB - refinedT).coerceAtLeast(30)
        return if (abs(finalW - finalH) > min(finalW, finalH) * 0.14f) {
            intArrayOf(initL, initT, initR, initB)
        } else {
            intArrayOf(refinedL, refinedT, refinedR, refinedB)
        }
    }

    private fun warpQuadToSquare(source: Bitmap, quad: NormalizedQuad, size: Int): Bitmap {
        val dst = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        // Prefer zero-copy C++17 DLT homography warp when native library is loaded
        if (NativeBoardScanner.warpBoardQuad(source, quad, dst)) {
            return dst
        }
        val canvas = Canvas(dst)
        val srcPts = quad.asFloatArray(source.width, source.height)
        val dstPts = floatArrayOf(
            0f, 0f,
            size.toFloat(), 0f,
            size.toFloat(), size.toFloat(),
            0f, size.toFloat()
        )
        val matrix = Matrix()
        matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return dst
    }

    // --- Tile Occupancy Classification ---

    private data class OccupancyResult(val isOccupied: Boolean, val confidence: Int)

    private fun analyzeCellOccupancy(
        warpedBoard: Bitmap,
        cellX: Int,
        cellY: Int,
        cellSize: Int
    ): OccupancyResult {
        val pad = (cellSize * 0.12f).roundToInt()
        val xStart = cellX + pad
        val xEnd = cellX + cellSize - pad
        val yStart = cellY + pad
        val yEnd = cellY + cellSize - pad
        val midX = (xStart + xEnd) / 2
        val midY = (yStart + yEnd) / 2

        var totalSamples = 0
        var tileCount = 0
        var bonusCount = 0
        var emptyCount = 0
        var badgeCount = 0
        val quadTileHits = IntArray(4)
        val quadTotals = IntArray(4)

        val step = max(2, cellSize / 20)
        for (y in yStart until yEnd step step) {
            for (x in xStart until xEnd step step) {
                val p = warpedBoard.getPixel(x, y)
                val cls = BoardScanGeometry.classifyPixel(Color.red(p), Color.green(p), Color.blue(p))
                val q = (if (y >= midY) 2 else 0) + (if (x >= midX) 1 else 0)
                quadTotals[q]++
                totalSamples++
                when (cls) {
                    PixelClass.TILE_FACE -> {
                        tileCount++
                        quadTileHits[q]++
                    }
                    PixelClass.GLYPH_INK -> {
                        // Dark strokes live on top of tile faces, NOT on empty bright tiles
                    }
                    PixelClass.BONUS_SQUARE -> bonusCount++
                    PixelClass.FLOATING_BADGE -> badgeCount++
                    PixelClass.EMPTY_BOARD -> emptyCount++
                }
            }
        }

        val validSamples = max(1, totalSamples - badgeCount)
        val tileFrac = tileCount.toFloat() / validSamples
        val bonusFrac = bonusCount.toFloat() / validSamples
        val emptyFrac = emptyCount.toFloat() / validSamples
        val badgeFrac = badgeCount.toFloat() / max(1, totalSamples)

        var quadsWithTile = 0
        for (q in 0..3) {
            val qFrac = quadTileHits[q].toFloat() / max(1, quadTotals[q])
            if (qFrac >= 0.24f) quadsWithTile++
        }

        val conf = BoardScanGeometry.scoreCellTileConfidence(
            tileFaceFraction = tileFrac,
            quadrantsWithTile = quadsWithTile,
            bonusFraction = bonusFrac,
            emptyFraction = emptyFrac,
            badgeFraction = badgeFrac
        )
        return OccupancyResult(isOccupied = conf >= 52 && quadsWithTile >= 3, confidence = conf)
    }

    // --- Subscript-Free Glyph Binarization & Contact-Sheet OCR ---

    private fun binarizeGlyph(glyphCrop: Bitmap, strictThreshold: Boolean): Bitmap {
        val w = glyphCrop.width
        val h = glyphCrop.height
        val pixels = IntArray(w * h)
        glyphCrop.getPixels(pixels, 0, w, 0, 0, w, h)

        val gray = FloatArray(w * h)
        val isBadge = BooleanArray(w * h)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = Color.red(p)
            val g = Color.green(p)
            val b = Color.blue(p)
            if (BoardScanGeometry.classifyPixel(r, g, b) == PixelClass.FLOATING_BADGE) {
                isBadge[i] = true
                gray[i] = 240f
            } else {
                gray[i] = BoardScanGeometry.rgbLuma(r, g, b)
            }
        }

        // Bradley-Roth integral-image adaptive thresholding handles uneven shading & drop shadows
        val sensitivity = if (strictThreshold) 0.24f else 0.17f
        val maxInkLuma = if (strictThreshold) 150f else 182f
        val inkMask = BoardCvMath.adaptiveThresholdBradley(
            gray = gray,
            w = w,
            h = h,
            sensitivity = sensitivity,
            maxInkLuma = maxInkLuma
        )

        val outPixels = IntArray(w * h)
        for (i in pixels.indices) {
            outPixels[i] = if (!isBadge[i] && inkMask[i]) Color.BLACK else Color.WHITE
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun measureInkRatio(binarized: Bitmap): Float {
        val w = binarized.width
        val h = binarized.height
        val padX = (w * 0.08f).roundToInt()
        val padY = (h * 0.08f).roundToInt()
        var dark = 0
        var total = 0
        for (y in padY until (h - padY).coerceAtLeast(padY + 1)) {
            for (x in padX until (w - padX).coerceAtLeast(padX + 1)) {
                if (Color.red(binarized.getPixel(x, y)) < 128) dark++
                total++
            }
        }
        return if (total > 0) dark.toFloat() / total else 0f
    }

    /**
     * Arranges all cropped binarized glyphs on a crisp spaced white contact sheet and runs ONE
     * ML Kit pass for speed + deterministic slot->letter mapping. Any missed/ambiguous slot gets
     * an individual single-tile retry pass with alternative thresholding.
     */
    private suspend fun recognizeGlyphBatch(
        rawGlyphs: List<Bitmap>,
        binarizedGlyphs: List<Bitmap>
    ): List<GlyphOcrHit> {
        if (binarizedGlyphs.isEmpty()) return emptyList()

        val count = binarizedGlyphs.size
        val cols = min(SHEET_COLS, count)
        val rows = (count + cols - 1) / cols
        val sheetW = cols * SLOT_SIZE + (cols + 1) * SLOT_GAP
        val sheetH = rows * SLOT_SIZE + (rows + 1) * SLOT_GAP

        val sheet = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

        val slotCenters = ArrayList<Pair<Int, Int>>(count)
        for (i in 0 until count) {
            val r = i / cols
            val c = i % cols
            val slotLeft = SLOT_GAP + c * (SLOT_SIZE + SLOT_GAP)
            val slotTop = SLOT_GAP + r * (SLOT_SIZE + SLOT_GAP)
            val drawLeft = slotLeft + (SLOT_SIZE - GLYPH_DRAW_SIZE) / 2
            val drawTop = slotTop + (SLOT_SIZE - GLYPH_DRAW_SIZE) / 2
            val dstRect = Rect(drawLeft, drawTop, drawLeft + GLYPH_DRAW_SIZE, drawTop + GLYPH_DRAW_SIZE)
            canvas.drawBitmap(binarizedGlyphs[i], null, dstRect, paint)
            slotCenters.add((slotLeft + SLOT_SIZE / 2) to (slotTop + SLOT_SIZE / 2))
        }

        val hits = MutableList(count) { GlyphOcrHit(letter = null, confidence = 0, isAmbiguous = true) }
        val visionText = runMlKitOcr(sheet)
        sheet.recycle()

        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                for (element in line.elements) {
                    val box = element.boundingBox ?: continue
                    val raw = element.text.trim().uppercase()
                    val letter = parseSingleTileLetter(raw) ?: continue
                    val cx = box.centerX()
                    val cy = box.centerY()
                    // Map deterministically to nearest slot center inside SLOT_SIZE bounds
                    var bestIdx = -1
                    var bestDist = Int.MAX_VALUE
                    for (i in slotCenters.indices) {
                        val (sx, sy) = slotCenters[i]
                        if (abs(cx - sx) <= SLOT_SIZE * 0.65f && abs(cy - sy) <= SLOT_SIZE * 0.65f) {
                            val d = abs(cx - sx) + abs(cy - sy)
                            if (d < bestDist) {
                                bestDist = d
                                bestIdx = i
                            }
                        }
                    }
                    if (bestIdx >= 0 && hits[bestIdx].letter == null) {
                        hits[bestIdx] = GlyphOcrHit(letter = letter, confidence = 90, isAmbiguous = false)
                    }
                }
            }
        }

        // Fallback single-tile retry pass for any slot missed on the contact sheet
        for (i in 0 until count) {
            if (hits[i].letter == null) {
                val strictBin = binarizeGlyph(rawGlyphs[i], strictThreshold = true)
                val retry1 = recognizeSingleGlyph(strictBin)
                strictBin.recycle()
                if (retry1 != null) {
                    hits[i] = GlyphOcrHit(letter = retry1, confidence = 78, isAmbiguous = false)
                } else {
                    // Try raw color glyph padded onto white canvas (sometimes ML Kit prefers antialiased edges)
                    val retry2 = recognizeSingleGlyph(rawGlyphs[i])
                    if (retry2 != null) {
                        hits[i] = GlyphOcrHit(letter = retry2, confidence = 64, isAmbiguous = true)
                    }
                }
            }
        }

        return hits
    }

    private suspend fun recognizeSingleGlyph(glyph: Bitmap): Char? {
        val canvasSize = 180
        val padded = Bitmap.createBitmap(canvasSize, canvasSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(padded)
        canvas.drawColor(Color.WHITE)
        val drawSize = 96
        val off = (canvasSize - drawSize) / 2
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        canvas.drawBitmap(glyph, null, Rect(off, off, off + drawSize, off + drawSize), paint)

        val text = runMlKitOcr(padded)
        padded.recycle()
        val combined = text.text.trim().uppercase().replace(" ", "")
        return parseSingleTileLetter(combined)
            ?: combined.firstNotNullOfOrNull { parseSingleTileLetter(it.toString()) }
    }

    // --- Individual 7-Tile Rack Slicing & OCR ---

    private suspend fun extractRackByIndividualSlicing(
        bitmap: Bitmap,
        searchTop: Int,
        searchBottom: Int,
        logSink: (String) -> Unit = {}
    ): Pair<RackScanResult, Rect?> {
        val w = bitmap.width
        val safeTop = searchTop.coerceIn(0, bitmap.height - 1)
        val safeBottom = searchBottom.coerceIn(safeTop + 1, bitmap.height)
        val height = safeBottom - safeTop
        val xMargin = (w * 0.02f).roundToInt()
        val xEnd = (w * 0.98f).roundToInt().coerceAtLeast(xMargin + 1)

        val nativeRack = NativeBoardScanner.segmentRack(bitmap, safeTop, safeBottom)
        val bandTop: Int
        val bandBottom: Int
        val bandH: Int
        val spans: List<IntSpan>
        val rackBounds: Rect

        if (nativeRack != null) {
            bandTop = nativeRack.bounds.top.coerceIn(0, bitmap.height - 2)
            bandBottom = nativeRack.bounds.bottom.coerceIn(bandTop + 10, bitmap.height)
            bandH = bandBottom - bandTop
            spans = nativeRack.spans
            rackBounds = nativeRack.bounds
        } else {
            // Step 1: Project warm tile-face density across rows to isolate the exact rack tile band
            val rowTileRatio = FloatArray(height)
            for (y in safeTop until safeBottom step 2) {
                var tilePx = 0
                var totalPx = 0
                for (x in xMargin until xEnd step 4) {
                    val p = bitmap.getPixel(x, y)
                    if (BoardScanGeometry.isTileFaceColor(Color.red(p), Color.green(p), Color.blue(p))) {
                        tilePx++
                    }
                    totalPx++
                }
                val ratio = if (totalPx > 0) tilePx.toFloat() / totalPx else 0f
                rowTileRatio[y - safeTop] = ratio
                if (y - safeTop + 1 < rowTileRatio.size) rowTileRatio[y - safeTop + 1] = ratio
            }

            val smoothedRows = BoardScanGeometry.smooth1D(rowTileRatio, 4)
            var peakRow = -1
            var peakVal = 0f
            for (i in smoothedRows.indices) {
                if (smoothedRows[i] > peakVal) {
                    peakVal = smoothedRows[i]
                    peakRow = i
                }
            }

            if (peakRow < 0 || peakVal < 0.25f) {
                return RackScanResult(
                    rack = "",
                    letterCount = 0,
                    blankCount = 0,
                    confidenceNote = "No rack strip found below the board. Try manual crop or Rack scan.",
                    rackTiles = emptyList(),
                    rackConfidence = 0
                ) to null
            }

            val bandThresh = (peakVal * 0.45f).coerceAtLeast(0.18f)
            var bandTopLocal = peakRow
            while (bandTopLocal > 0 && smoothedRows[bandTopLocal] >= bandThresh) bandTopLocal--
            var bandBottomLocal = peakRow
            while (bandBottomLocal < smoothedRows.lastIndex && smoothedRows[bandBottomLocal] >= bandThresh) bandBottomLocal++

            bandTop = (safeTop + bandTopLocal).coerceIn(0, bitmap.height - 2)
            bandBottom = (safeTop + bandBottomLocal).coerceIn(bandTop + 10, bitmap.height)
            bandH = bandBottom - bandTop

            // Step 2: Project warm tile-face density across columns to slice individual tiles
            val colTileRatio = FloatArray(w)
            for (x in 0 until w) {
                var tilePx = 0
                var totalPx = 0
                for (y in bandTop until bandBottom step max(1, bandH / 24)) {
                    val p = bitmap.getPixel(x, y)
                    if (BoardScanGeometry.isTileFaceColor(Color.red(p), Color.green(p), Color.blue(p))) {
                        tilePx++
                    }
                    totalPx++
                }
                colTileRatio[x] = if (totalPx > 0) tilePx.toFloat() / totalPx else 0f
            }

            spans = BoardScanGeometry.segmentRackSpans(
                colTileRatio = colTileRatio,
                minX = xMargin,
                maxX = min(w - 1, xEnd),
                threshold = 0.30f
            )

            if (spans.isEmpty()) {
                return RackScanResult(
                    rack = "",
                    letterCount = 0,
                    blankCount = 0,
                    confidenceNote = "Rack detected but individual tiles couldn't be separated.",
                    rackTiles = emptyList(),
                    rackConfidence = 15
                ) to Rect(xMargin, bandTop, xEnd, bandBottom)
            }

            rackBounds = Rect(
                spans.first().start.coerceAtLeast(0),
                bandTop,
                spans.last().end.coerceAtMost(bitmap.width),
                bandBottom
            )
        }
        val spanSummary = spans.joinToString(",") { "[${it.start}..${it.end}]" }
        logSink("RackBounds=[${rackBounds.left},${rackBounds.top},${rackBounds.right},${rackBounds.bottom}] spans(${spans.size})=$spanSummary")

        // Step 3: Crop every individual tile to its upper-center glyph zone (remove subscript!)
        val slices = spans.mapIndexed { idx, span ->
            val tileW = span.length.coerceAtLeast(12)
            val colorThumb = Bitmap.createBitmap(
                bitmap,
                span.start.coerceIn(0, bitmap.width - tileW),
                bandTop,
                tileW,
                bandH.coerceAtLeast(12)
            )
            val cropRect = BoardScanGeometry.computeRackGlyphCrop(colorThumb.width, colorThumb.height)
            val glyphCrop = Bitmap.createBitmap(
                colorThumb,
                cropRect[0],
                cropRect[1],
                (cropRect[2] - cropRect[0]).coerceAtLeast(8),
                (cropRect[3] - cropRect[1]).coerceAtLeast(8)
            )
            val bin = binarizeGlyph(glyphCrop, strictThreshold = false)
            val inkRatio = measureInkRatio(bin)
            val isBlank = inkRatio < 0.028f
            RackSliceWork(
                slotIndex = idx,
                colorThumb = colorThumb,
                glyphCrop = glyphCrop,
                binarizedGlyph = bin,
                inkRatio = inkRatio,
                isLikelyBlank = isBlank
            )
        }

        val nonBlankSlices = slices.filterNot { it.isLikelyBlank }
        val rackHits = recognizeGlyphBatch(
            rawGlyphs = nonBlankSlices.map { it.glyphCrop },
            binarizedGlyphs = nonBlankSlices.map { it.binarizedGlyph }
        )

        val hitBySlot = mutableMapOf<Int, GlyphOcrHit>()
        nonBlankSlices.forEachIndexed { idx, slice ->
            hitBySlot[slice.slotIndex] = rackHits[idx]
        }

        val debugTiles = mutableListOf<RackTileDebug>()
        val rackChars = StringBuilder()
        var blanks = 0
        var confSum = 0

        for (slice in slices) {
            if (slice.isLikelyBlank) {
                rackChars.append('?')
                blanks++
                confSum += 72
                debugTiles.add(
                    RackTileDebug(
                        slotIndex = slice.slotIndex,
                        cropBitmap = slice.colorThumb,
                        letter = '?',
                        isBlank = true,
                        confidence = 72,
                        isAmbiguous = true
                    )
                )
            } else {
                val hit = hitBySlot[slice.slotIndex] ?: GlyphOcrHit(null, 0, true)
                val ch = hit.letter
                if (ch != null) {
                    rackChars.append(ch)
                    confSum += hit.confidence
                }
                debugTiles.add(
                    RackTileDebug(
                        slotIndex = slice.slotIndex,
                        cropBitmap = slice.colorThumb,
                        letter = ch,
                        isBlank = false,
                        confidence = hit.confidence,
                        isAmbiguous = hit.isAmbiguous || ch == null
                    )
                )
            }
            slice.glyphCrop.recycle()
            slice.binarizedGlyph.recycle()
        }

        val rackStr = rackChars.toString()
        val avgConf = if (slices.isNotEmpty()) confSum / slices.size else 0
        val rackConfidence = when {
            rackStr.length == MAX_RACK_TILES -> avgConf.coerceIn(45, 98)
            rackStr.length >= 5 -> (avgConf * 0.85f).roundToInt().coerceIn(30, 88)
            rackStr.isNotEmpty() -> (avgConf * 0.65f).roundToInt().coerceIn(18, 70)
            else -> 0
        }

        val note = when {
            rackStr.length == MAX_RACK_TILES -> "Detected full 7-tile rack \"$rackStr\"."
            rackStr.isNotEmpty() -> "Detected ${rackStr.length}/${slices.size} rack tiles \"$rackStr\" — review thumbnails to fill any missed letters."
            else -> "Sliced ${slices.size} rack slots, but OCR couldn't read letters cleanly."
        }

        return RackScanResult(
            rack = rackStr,
            letterCount = rackStr.count { it in 'A'..'Z' },
            blankCount = blanks,
            confidenceNote = note,
            rackTiles = debugTiles,
            rackConfidence = rackConfidence
        ) to rackBounds
    }

    private fun computeOverallConfidence(
        alignmentConf: Int,
        avgBoardTileConf: Int,
        boardTilesDetected: Int,
        ambiguousCount: Int,
        rackConf: Int,
        rackLength: Int
    ): Int {
        val boardPart = if (boardTilesDetected > 0) avgBoardTileConf else (alignmentConf * 0.8f).roundToInt()
        val raw = (alignmentConf * 0.35f) + (boardPart * 0.30f) + (rackConf * 0.35f)
        val ambPenalty = (ambiguousCount * 3).coerceAtMost(24)
        val shortRackPenalty = if (rackLength < 5) 10 else 0
        return (raw - ambPenalty - shortRackPenalty).roundToInt().coerceIn(12, 98)
    }

    private fun detectGameModeFromWarpedBoard(warpedBoard: Bitmap): GameMode? {
        return try {
            var scrabbleScore = 0
            var wwfScore = 0
            val cornerPairs = listOf(0 to 0, 0 to 14, 14 to 0, 14 to 14)
            for ((r, c) in cornerPairs) {
                val px = (c + 0.5f) * CELL_PX
                val py = (r + 0.5f) * CELL_PX
                val p = warpedBoard.getPixel(px.toInt(), py.toInt())
                val red = Color.red(p)
                val green = Color.green(p)
                val blue = Color.blue(p)
                if (red > green + 40 && red > blue + 35) scrabbleScore += 2
                else if (green > red + 25 && green > blue + 15) wwfScore += 1
            }

            val wwfTwPairs = listOf(0 to 3, 3 to 0, 0 to 11, 11 to 0)
            for ((r, c) in wwfTwPairs) {
                val px = (c + 0.5f) * CELL_PX
                val py = (r + 0.5f) * CELL_PX
                val p = warpedBoard.getPixel(px.toInt(), py.toInt())
                val red = Color.red(p)
                val green = Color.green(p)
                val blue = Color.blue(p)
                if (red > green + 25 && green > blue + 25) wwfScore += 2
                else if (blue > red + 25) scrabbleScore += 2
            }

            when {
                wwfScore > scrabbleScore + 2 -> GameMode.WWF
                scrabbleScore >= 2 -> GameMode.SCRABBLE_US
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseSingleTileLetter(raw: String): Char? {
        if (raw.length != 1) return null
        return when (val ch = raw[0]) {
            in 'A'..'Z' -> ch
            '0' -> 'O'
            '|', '1' -> 'I'
            '5' -> 'S'
            '8' -> 'B'
            else -> null
        }
    }

    private suspend fun runMlKitOcr(bitmap: Bitmap): Text {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val image = InputImage.fromBitmap(bitmap, 0)
        return try {
            suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(result)
                    }
                    .addOnFailureListener { error ->
                        if (cont.isActive) cont.resumeWithException(error)
                    }
            }
        } finally {
            recognizer.close()
        }
    }

    private fun decodeScaledBitmapWithExif(
        context: Context,
        uri: Uri,
        maxDimension: Int
    ): Pair<Bitmap, String>? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
        var sample = 1
        val largest = max(opts.outWidth, opts.outHeight)
        while (largest / sample > maxDimension) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null

        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        val label = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> {
                matrix.postRotate(90f); "rot90"
            }
            ExifInterface.ORIENTATION_ROTATE_180 -> {
                matrix.postRotate(180f); "rot180"
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> {
                matrix.postRotate(270f); "rot270"
            }
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> {
                matrix.postScale(-1f, 1f); "flipH"
            }
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.postScale(1f, -1f); "flipV"
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f); matrix.postScale(-1f, 1f); "transpose"
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f); matrix.postScale(-1f, 1f); "transverse"
            }
            else -> "normal"
        }

        if (matrix.isIdentity) return decoded to label

        val rotated = runCatching {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        }.getOrNull() ?: return decoded to "$label(failed)"

        if (rotated !== decoded) decoded.recycle()
        return rotated to label
    }
}
