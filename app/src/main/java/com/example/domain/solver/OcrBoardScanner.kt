package com.example.domain.solver

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import com.example.data.BoardCell
import com.example.data.BoardLayout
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

data class OcrScanResult(
    val board: Array<Array<BoardCell>>,
    val detectedRack: String,
    val blankTilesFound: Int,
    val tilesDetected: Int,
    val statusMessage: String,
    val detectedMode: com.example.data.GameMode? = null,
    val confidencePercent: Int = 0
)

data class RackScanResult(
    val rack: String,
    val letterCount: Int,
    val blankCount: Int,
    val confidenceNote: String
)

private data class RackGlyph(
    val letter: Char,
    val box: Rect,
    val isFromSmallDigit: Boolean = false
)

/**
 * On-device ML Kit Text Recognition + Bitmap color sampling scanner for
 * Scrabble / Scrabble GO / Words With Friends board and 7-tile rack screenshots.
 */
object OcrBoardScanner {
    private const val SIZE = BoardLayout.SIZE
    private const val MAX_RACK_TILES = 7

    private val ignoredUiWords = setOf(
        "TW", "DW", "TL", "DL", "TRIPLE", "DOUBLE",
        "PLAY", "PASS", "SWAP", "SHUFFLE", "RECALL",
        "MORE", "MENU", "CHAT", "HINT", "SCORE", "YOUR",
        "TURN", "TILE", "TILES", "LEFT", "WORD", "WORDS",
        "GAME", "OVER", "HELP", "SHOP", "SKIP", "SUBMIT",
        "RESIGN", "BOOST", "CHEST", "REWARD", "VS", "GO"
    )

    suspend fun scanBoardScreenshot(context: Context, uri: Uri): Result<OcrScanResult> =
        withContext(Dispatchers.IO) {
            try {
                val bitmap = decodeScaledBitmap(context, uri, maxDimension = 1440)
                    ?: return@withContext Result.failure(IllegalArgumentException("Could not decode image"))

                val boardBounds = detectBoardBounds(bitmap)
                val detectedMode = detectGameModeFromBoard(bitmap, boardBounds)
                val visionText = runMlKitOcr(bitmap)

                val grid = BoardLayout.emptyTileGrid()
                val cellWidth = boardBounds.width().toFloat() / SIZE
                val cellHeight = boardBounds.height().toFloat() / SIZE
                var detectedCount = 0

                for (block in visionText.textBlocks) {
                    for (line in block.lines) {
                        for (element in line.elements) {
                            val box = element.boundingBox ?: continue
                            val rawUpper = element.text.trim().uppercase()
                            if (rawUpper in ignoredUiWords) continue

                            val cx = box.centerX()
                            val cy = box.centerY()
                            if (cy !in boardBounds.top..boardBounds.bottom ||
                                cx !in boardBounds.left..boardBounds.right
                            ) continue

                            val letter = parseSingleTileLetter(rawUpper) ?: continue
                            // Ignore tiny corner point-value digits relative to cell height
                            if (box.height() < cellHeight * 0.28f) continue

                            val col = ((cx - boardBounds.left) / cellWidth).toInt().coerceIn(0, SIZE - 1)
                            val row = ((cy - boardBounds.top) / cellHeight).toInt().coerceIn(0, SIZE - 1)

                            if (isLikelyPlacedTile(bitmap, cx, cy, (cellWidth * 0.35f).toInt())) {
                                if (grid[row][col].isEmpty) {
                                    grid[row][col] = BoardCell(letter = letter, isBlank = false)
                                    detectedCount++
                                }
                            }
                        }
                    }
                }

                // Use dedicated 7-tile rack band detector below the board
                val rackRegionTop = (boardBounds.bottom).coerceIn(0, (bitmap.height * 0.88f).toInt())
                val rackRegionBottom = (bitmap.height * 0.96f).toInt()
                val rackResult = extractSevenTileRack(
                    bitmap = bitmap,
                    visionText = visionText,
                    searchTop = rackRegionTop,
                    searchBottom = rackRegionBottom
                )

                val modeHint = when (detectedMode) {
                    com.example.data.GameMode.WWF -> "WWF board detected"
                    com.example.data.GameMode.SCRABBLE_US -> "Scrabble GO board detected"
                    else -> "Board scanned"
                }

                val confidence = buildConfidencePercent(detectedCount, rackResult.rack.length)

                val msg = buildString {
                    append(modeHint)
                    if (detectedCount > 0) {
                        append(" · $detectedCount tiles")
                    } else {
                        append(" · 0 board tiles")
                    }
                    if (rackResult.rack.isNotEmpty()) {
                        append(" · Rack \"${rackResult.rack}\"")
                        if (rackResult.blankCount > 0) {
                            append(" (${rackResult.blankCount} blank)")
                        }
                    }
                    append(" · Tap any square to tweak.")
                }

                Result.success(
                    OcrScanResult(
                        board = grid,
                        detectedRack = rackResult.rack,
                        blankTilesFound = rackResult.blankCount,
                        tilesDetected = detectedCount,
                        statusMessage = msg,
                        detectedMode = detectedMode,
                        confidencePercent = confidence
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun buildConfidencePercent(boardTiles: Int, rackTiles: Int): Int {
        val boardScore = (boardTiles.coerceAtMost(25) * 2)
        val rackScore = when {
            rackTiles == 7 -> 48
            rackTiles >= 5 -> 36
            rackTiles >= 3 -> 24
            rackTiles >= 1 -> 12
            else -> 0
        }
        return (boardScore + rackScore).coerceIn(10, 98)
    }

    /**
     * Heuristic game detector: Words With Friends places strong orange/green bonus squares at
     * (0,3)/(3,0) and (3,3)/(5,5), while Scrabble GO / Classic places red TW on corners (0,0)
     * and blue/teal TL/DL along the outer rim.
     */
    private fun detectGameModeFromBoard(bitmap: Bitmap, bounds: Rect): com.example.data.GameMode? {
        return try {
            val cw = bounds.width().toFloat() / SIZE
            val ch = bounds.height().toFloat() / SIZE
            var scrabbleScore = 0
            var wwfScore = 0

            val cornerPairs = listOf(0 to 0, 0 to 14, 14 to 0, 14 to 14)
            for ((r, c) in cornerPairs) {
                val px = (bounds.left + (c + 0.5f) * cw).toInt().coerceIn(0, bitmap.width - 1)
                val py = (bounds.top + (r + 0.5f) * ch).toInt().coerceIn(0, bitmap.height - 1)
                val color = bitmap.getPixel(px, py)
                val red = Color.red(color)
                val green = Color.green(color)
                val blue = Color.blue(color)
                if (red > green + 40 && red > blue + 35) scrabbleScore += 2
                else if (green > red + 25 && green > blue + 15) wwfScore += 1
            }

            val wwfTwPairs = listOf(0 to 3, 3 to 0, 0 to 11, 11 to 0)
            for ((r, c) in wwfTwPairs) {
                val px = (bounds.left + (c + 0.5f) * cw).toInt().coerceIn(0, bitmap.width - 1)
                val py = (bounds.top + (r + 0.5f) * ch).toInt().coerceIn(0, bitmap.height - 1)
                val color = bitmap.getPixel(px, py)
                val red = Color.red(color)
                val green = Color.green(color)
                val blue = Color.blue(color)
                if (red > green + 25 && green > blue + 25) wwfScore += 2 // Orange TW
                else if (blue > red + 25) scrabbleScore += 2 // Light-blue DL
            }

            when {
                wwfScore > scrabbleScore + 2 -> com.example.data.GameMode.WWF
                scrabbleScore >= 2 -> com.example.data.GameMode.SCRABBLE_US
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Dedicated 7-tile rack screenshot detector. Works on both full portrait game screenshots
     * (Scrabble GO, Scrabble Classic, Words With Friends) and tightly cropped rack screenshots.
     */
    suspend fun scanRackScreenshot(context: Context, uri: Uri): Result<RackScanResult> =
        withContext(Dispatchers.IO) {
            try {
                val bitmap = decodeScaledBitmap(context, uri, maxDimension = 1440)
                    ?: return@withContext Result.failure(IllegalArgumentException("Could not decode image"))

                val aspect = bitmap.height.toFloat() / max(1, bitmap.width)
                val isCroppedRackStrip = aspect < 0.65f
                val visionText = runMlKitOcr(bitmap)

                val primaryTop = if (isCroppedRackStrip) 0 else (bitmap.height * 0.60f).toInt()
                val primaryBottom = if (isCroppedRackStrip) bitmap.height else (bitmap.height * 0.96f).toInt()

                var rackResult = extractSevenTileRack(
                    bitmap = bitmap,
                    visionText = visionText,
                    searchTop = primaryTop,
                    searchBottom = primaryBottom
                )

                // If nothing found in the lower band of a full screenshot, fall back to scanning the whole image
                if (rackResult.rack.isEmpty() && !isCroppedRackStrip) {
                    rackResult = extractSevenTileRack(
                        bitmap = bitmap,
                        visionText = visionText,
                        searchTop = 0,
                        searchBottom = bitmap.height
                    )
                }

                // Final pass: if ML Kit saw almost nothing (e.g., stylized tile font), crop the detected
                // horizontal tile band and upscale 2x before running OCR again.
                if (rackResult.rack.length < 3) {
                    val boostedBand = findBrightTileStrip(bitmap, primaryTop, primaryBottom)
                    if (boostedBand != null && boostedBand.height() > 16) {
                        val cropped = Bitmap.createBitmap(
                            bitmap,
                            boostedBand.left,
                            boostedBand.top,
                            boostedBand.width(),
                            boostedBand.height()
                        )
                        val upscaled = Bitmap.createScaledBitmap(
                            cropped,
                            min(1800, cropped.width * 2),
                            min(800, cropped.height * 2),
                            true
                        )
                        val retryText = runMlKitOcr(upscaled)
                        val retryResult = extractSevenTileRack(
                            bitmap = upscaled,
                            visionText = retryText,
                            searchTop = 0,
                            searchBottom = upscaled.height
                        )
                        if (retryResult.rack.length > rackResult.rack.length) {
                            rackResult = retryResult
                        }
                        if (upscaled !== cropped) upscaled.recycle()
                        cropped.recycle()
                    }
                }

                Result.success(rackResult)
            } catch (e: Exception) {
                Result.failure(e)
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

    /**
     * Groups single-letter tile glyphs along a shared horizontal baseline inside [searchTop, searchBottom],
     * filters out tiny subscript point values & UI words, and inspects bright gaps for blank ('?') tiles.
     */
    private fun extractSevenTileRack(
        bitmap: Bitmap,
        visionText: Text,
        searchTop: Int,
        searchBottom: Int
    ): RackScanResult {
        val candidates = mutableListOf<RackGlyph>()

        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                for (element in line.elements) {
                    val box = element.boundingBox ?: continue
                    val cy = box.centerY()
                    if (cy < searchTop || cy > searchBottom) continue

                    val rawUpper = element.text.trim().uppercase()
                    if (rawUpper in ignoredUiWords) continue

                    // Pure numeric token? Ignore (these are tile point values or scores)
                    if (rawUpper.all { it.isDigit() }) continue

                    // Single letter token on a rack tile
                    val single = parseSingleTileLetter(rawUpper)
                    if (single != null) {
                        val isLikelyTile = isLikelyPlacedTile(
                            bitmap,
                            box.centerX(),
                            box.centerY(),
                            max(6, (box.height() * 0.45f).toInt())
                        )
                        if (isLikelyTile || (searchBottom - searchTop) < bitmap.height * 0.5f) {
                            candidates.add(RackGlyph(single, box))
                        }
                    } else if (rawUpper.length in 2..MAX_RACK_TILES && rawUpper.all { it in 'A'..'Z' }) {
                        // Sometimes ML Kit merges adjacent rack letters into one token (e.g. "SAT")
                        val stepW = box.width().toFloat() / rawUpper.length
                        rawUpper.forEachIndexed { idx, ch ->
                            val subBox = Rect(
                                (box.left + idx * stepW).roundToInt(),
                                box.top,
                                (box.left + (idx + 1) * stepW).roundToInt(),
                                box.bottom
                            )
                            if (isLikelyPlacedTile(bitmap, subBox.centerX(), subBox.centerY(), max(6, (stepW * 0.35f).toInt()))) {
                                candidates.add(RackGlyph(ch, subBox))
                            }
                        }
                    }
                }
            }
        }

        if (candidates.isEmpty()) {
            // Even with 0 letters, check if there is a pure row of blank tiles
            val blankOnly = detectBlankOnlyRack(bitmap, searchTop, searchBottom)
            return if (blankOnly > 0) {
                RackScanResult(
                    rack = "?".repeat(min(2, blankOnly)),
                    letterCount = 0,
                    blankCount = min(2, blankOnly),
                    confidenceNote = "Detected bright tile slots without letters — verify manually."
                )
            } else {
                RackScanResult(
                    rack = "",
                    letterCount = 0,
                    blankCount = 0,
                    confidenceNote = "No rack tiles detected. Try cropping tightly around the 7-tile rack."
                )
            }
        }

        // Cluster candidates by similar vertical center (row baseline) and prefer the row with the largest
        // tile glyphs and up to 7 evenly spaced elements.
        val sortedByY = candidates.sortedBy { it.box.centerY() }
        val rows = mutableListOf<MutableList<RackGlyph>>()
        for (glyph in sortedByY) {
            val matchingRow = rows.firstOrNull { row ->
                val avgY = row.map { it.box.centerY() }.average()
                val avgH = row.map { it.box.height() }.average()
                abs(glyph.box.centerY() - avgY) <= max(24.0, avgH * 0.65)
            }
            if (matchingRow != null) matchingRow.add(glyph) else rows.add(mutableListOf(glyph))
        }

        val bestRow = rows.maxByOrNull { row ->
            val maxH = row.maxOf { it.box.height() }
            val filtered = row.filter { it.box.height() >= maxH * 0.52f }
            // Score favors rows with 3..7 tall glyphs
            filtered.size.coerceAtMost(MAX_RACK_TILES) * 100 + filtered.sumOf { it.box.height() }
        } ?: emptyList()

        // Filter out tiny corner subscript numerals misclassified as letters (e.g. '1'->'I', '5'->'S')
        val maxGlyphHeight = bestRow.maxOfOrNull { it.box.height() } ?: 1
        val tallGlyphs = bestRow
            .filter { it.box.height() >= maxGlyphHeight * 0.58f }
            .sortedBy { it.box.centerX() }

        // Deduplicate glyphs sitting practically on top of the same X coordinate (keep tallest)
        val deduped = mutableListOf<RackGlyph>()
        val estimatedSlotW = estimateSlotWidth(tallGlyphs, bitmap.width)
        for (g in tallGlyphs) {
            val last = deduped.lastOrNull()
            if (last != null && abs(g.box.centerX() - last.box.centerX()) < estimatedSlotW * 0.42f) {
                if (g.box.height() > last.box.height()) {
                    deduped[deduped.lastIndex] = g
                }
            } else {
                deduped.add(g)
            }
        }

        // Now detect any blank/wildcard ('?') tiles sitting in empty horizontal gaps between/beside detected letters
        val finalChars = mutableListOf<Char>()
        var blankCount = 0
        val avgCenterY = deduped.map { it.box.centerY() }.average().roundToInt()

        for (idx in deduped.indices) {
            val cur = deduped[idx]
            // Check inner gap between previous tile and current tile
            if (idx > 0 && finalChars.size < MAX_RACK_TILES && blankCount < 2) {
                val prev = deduped[idx - 1]
                val gap = cur.box.centerX() - prev.box.centerX()
                val missingSlots = ((gap / estimatedSlotW) - 1f).roundToInt().coerceIn(0, 2)
                for (m in 1..missingSlots) {
                    if (finalChars.size >= MAX_RACK_TILES || blankCount >= 2) break
                    val probeX = (prev.box.centerX() + m * (gap / (missingSlots + 1f))).roundToInt()
                    if (isLikelyBlankTile(bitmap, probeX, avgCenterY, (estimatedSlotW * 0.30f).toInt())) {
                        finalChars.add('?')
                        blankCount++
                    }
                }
            }
            if (finalChars.size < MAX_RACK_TILES) {
                finalChars.add(cur.letter)
            }
        }

        // Check one slot immediately left & right for leading/trailing blank tiles
        if (deduped.isNotEmpty() && finalChars.size < MAX_RACK_TILES && blankCount < 2) {
            val rightX = (deduped.last().box.centerX() + estimatedSlotW).roundToInt()
            if (rightX < bitmap.width - 10 &&
                isLikelyBlankTile(bitmap, rightX, avgCenterY, (estimatedSlotW * 0.30f).toInt())
            ) {
                finalChars.add('?')
                blankCount++
            }
        }
        if (deduped.isNotEmpty() && finalChars.size < MAX_RACK_TILES && blankCount < 2) {
            val leftX = (deduped.first().box.centerX() - estimatedSlotW).roundToInt()
            if (leftX > 10 &&
                isLikelyBlankTile(bitmap, leftX, avgCenterY, (estimatedSlotW * 0.30f).toInt())
            ) {
                finalChars.add(0, '?')
                blankCount++
            }
        }

        val rackStr = finalChars.joinToString("")
        val letterCount = rackStr.count { it in 'A'..'Z' }
        val note = when {
            rackStr.length == MAX_RACK_TILES && blankCount > 0 ->
                "Detected full 7-tile rack \"$rackStr\" ($blankCount blank tile${if (blankCount > 1) "s" else ""})."
            rackStr.length == MAX_RACK_TILES ->
                "Detected full 7-tile rack \"$rackStr\"."
            rackStr.isNotEmpty() ->
                "Detected ${rackStr.length} tiles \"$rackStr\". Tap to verify or add any missed tiles."
            else ->
                "Could not clearly read rack letters. Try cropping tightly to the tile rack."
        }

        return RackScanResult(
            rack = rackStr,
            letterCount = letterCount,
            blankCount = blankCount,
            confidenceNote = note
        )
    }

    private fun estimateSlotWidth(glyphs: List<RackGlyph>, bitmapWidth: Int): Float {
        if (glyphs.size >= 2) {
            val diffs = mutableListOf<Int>()
            for (i in 1 until glyphs.size) {
                val d = glyphs[i].box.centerX() - glyphs[i - 1].box.centerX()
                if (d in (bitmapWidth / 16)..(bitmapWidth / 4)) {
                    diffs.add(d)
                }
            }
            if (diffs.isNotEmpty()) {
                diffs.sort()
                return diffs[diffs.size / 2].toFloat()
            }
        }
        // Typical 7-tile mobile rack fills ~88% of screen width
        return (bitmapWidth * 0.88f) / MAX_RACK_TILES
    }

    private fun parseSingleTileLetter(raw: String): Char? {
        if (raw.length != 1) return null
        return when (val ch = raw[0]) {
            in 'A'..'Z' -> ch
            '0' -> 'O'
            '|' -> 'I'
            else -> null
        }
    }

    private fun detectBlankOnlyRack(bitmap: Bitmap, top: Int, bottom: Int): Int {
        val strip = findBrightTileStrip(bitmap, top, bottom) ?: return 0
        val cy = strip.centerY()
        val slotW = strip.width() / MAX_RACK_TILES.toFloat()
        var count = 0
        for (i in 0 until MAX_RACK_TILES) {
            val cx = (strip.left + (i + 0.5f) * slotW).roundToInt()
            if (isLikelyBlankTile(bitmap, cx, cy, (slotW * 0.28f).toInt())) count++
        }
        return count
    }

    private fun findBrightTileStrip(bitmap: Bitmap, top: Int, bottom: Int): Rect? {
        val safeTop = top.coerceIn(0, bitmap.height - 1)
        val safeBottom = bottom.coerceIn(safeTop + 1, bitmap.height)
        val w = bitmap.width
        val rowBrightFraction = FloatArray(safeBottom - safeTop)
        var bestRowIdx = -1
        var bestFraction = 0f

        for (y in safeTop until safeBottom step 2) {
            var bright = 0
            var total = 0
            for (x in (w * 0.04f).toInt() until (w * 0.96f).toInt() step 8) {
                val p = bitmap.getPixel(x, y)
                val r = Color.red(p)
                val g = Color.green(p)
                val b = Color.blue(p)
                val luma = r * 0.299 + g * 0.587 + b * 0.114
                if (luma > 165 || (r > 180 && g > 140 && b < 135)) bright++
                total++
            }
            val frac = if (total > 0) bright.toFloat() / total else 0f
            rowBrightFraction[y - safeTop] = frac
            if (frac > bestFraction) {
                bestFraction = frac
                bestRowIdx = y - safeTop
            }
        }

        if (bestRowIdx < 0 || bestFraction < 0.35f) return null
        val threshold = bestFraction * 0.55f
        var stripTop = bestRowIdx
        while (stripTop > 0 && rowBrightFraction[stripTop] >= threshold) stripTop--
        var stripBottom = bestRowIdx
        while (stripBottom < rowBrightFraction.lastIndex && rowBrightFraction[stripBottom] >= threshold) stripBottom++

        val padY = 12
        return Rect(
            (w * 0.02f).toInt(),
            (safeTop + stripTop - padY).coerceAtLeast(0),
            (w * 0.98f).toInt(),
            (safeTop + stripBottom + padY).coerceAtMost(bitmap.height)
        )
    }

    /**
     * Checks whether (cx, cy) sits on a bright cream/ivory/wood/amber tile face WITHOUT dark ink
     * strokes in the center — distinguishing blank/wildcard tiles from empty background slots.
     */
    private fun isLikelyBlankTile(bitmap: Bitmap, cx: Int, cy: Int, radius: Int): Boolean {
        if (radius < 4) return false
        val cornerOffsets = listOf(
            -radius to -radius,
            radius to -radius,
            -radius to radius,
            radius to radius
        )
        var brightCorners = 0
        for ((dx, dy) in cornerOffsets) {
            val px = (cx + dx).coerceIn(0, bitmap.width - 1)
            val py = (cy + dy).coerceIn(0, bitmap.height - 1)
            val p = bitmap.getPixel(px, py)
            val r = Color.red(p)
            val g = Color.green(p)
            val b = Color.blue(p)
            val luma = r * 0.299 + g * 0.587 + b * 0.114
            if (luma > 165 || (r > 180 && g > 140 && b < 135)) brightCorners++
        }
        if (brightCorners < 3) return false

        // Center must be mostly uniform & bright (no dark printed letter glyph)
        var darkCenterPixels = 0
        var totalCenter = 0
        val innerR = max(3, radius / 2)
        val step = max(1, innerR / 3)
        for (dy in -innerR..innerR step step) {
            for (dx in -innerR..innerR step step) {
                val px = (cx + dx).coerceIn(0, bitmap.width - 1)
                val py = (cy + dy).coerceIn(0, bitmap.height - 1)
                val luma = luma(bitmap.getPixel(px, py))
                if (luma < 115) darkCenterPixels++
                totalCenter++
            }
        }
        return totalCenter > 0 && darkCenterPixels.toFloat() / totalCenter < 0.08f
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri, maxDimension: Int): Bitmap? {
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
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        }
    }

    private fun detectBoardBounds(bitmap: Bitmap): Rect {
        val w = bitmap.width
        val h = bitmap.height
        val aspect = h.toFloat() / max(1, w)
        if (aspect < 1.25f) {
            val side = min(w, h)
            val left = (w - side) / 2
            val top = (h - side) / 2
            return Rect(left, top, left + side, top + side)
        }

        val scanTop = (h * 0.10f).toInt()
        val scanBottom = (h * 0.78f).toInt()
        var bestStartY = (h * 0.22f).toInt()
        val boardSize = (w * 0.96f).toInt()
        val left = (w - boardSize) / 2

        var bestScore = -1.0
        val step = max(4, h / 120)
        var y = scanTop
        while (y + boardSize <= scanBottom + (boardSize / 5)) {
            var score = 0.0
            for (dy in listOf(0.15f, 0.35f, 0.5f, 0.65f, 0.85f)) {
                val sampleY = (y + boardSize * dy).toInt().coerceIn(0, h - 1)
                var prevLuma = luma(bitmap.getPixel(left, sampleY))
                var x = left + 8
                while (x < left + boardSize) {
                    val cur = luma(bitmap.getPixel(x, sampleY))
                    score += abs(cur - prevLuma)
                    prevLuma = cur
                    x += 12
                }
            }
            if (score > bestScore) {
                bestScore = score
                bestStartY = y
            }
            y += step
        }

        val clampedTop = bestStartY.coerceIn(0, max(0, h - boardSize))
        return Rect(left, clampedTop, min(w, left + boardSize), min(h, clampedTop + boardSize))
    }

    private fun isLikelyPlacedTile(bitmap: Bitmap, cx: Int, cy: Int, radius: Int): Boolean {
        val safeR = max(4, radius)
        val offsets = listOf(
            -safeR to -safeR,
            safeR to -safeR,
            -safeR to safeR,
            safeR to safeR
        )
        var brightCount = 0
        for ((dx, dy) in offsets) {
            val px = (cx + dx).coerceIn(0, bitmap.width - 1)
            val py = (cy + dy).coerceIn(0, bitmap.height - 1)
            val pixel = bitmap.getPixel(px, py)
            val r = Color.red(pixel)
            val g = Color.green(pixel)
            val b = Color.blue(pixel)
            val brightness = (r * 0.299 + g * 0.587 + b * 0.114)
            if (brightness > 155 || (r > 175 && g > 135 && b < 130)) {
                brightCount++
            }
        }
        return brightCount >= 2
    }

    private fun luma(pixel: Int): Double {
        return Color.red(pixel) * 0.299 + Color.green(pixel) * 0.587 + Color.blue(pixel) * 0.114
    }
}
