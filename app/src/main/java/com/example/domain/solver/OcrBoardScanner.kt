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

data class OcrScanResult(
    val board: Array<Array<BoardCell>>,
    val detectedRack: String,
    val tilesDetected: Int,
    val statusMessage: String
)

/**
 * On-device ML Kit Text Recognition + Bitmap color sampling scanner for
 * Scrabble / Scrabble GO / Words With Friends board screenshots.
 */
object OcrBoardScanner {
    private const val SIZE = BoardLayout.SIZE

    suspend fun scanBoardScreenshot(context: Context, uri: Uri): Result<OcrScanResult> =
        withContext(Dispatchers.IO) {
            try {
                val bitmap = decodeScaledBitmap(context, uri, maxDimension = 1440)
                    ?: return@withContext Result.failure(IllegalArgumentException("Could not decode image"))

                val boardBounds = detectBoardBounds(bitmap)
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                val image = InputImage.fromBitmap(bitmap, 0)

                val visionText = suspendCancellableCoroutine { cont ->
                    recognizer.process(image)
                        .addOnSuccessListener { result ->
                            if (cont.isActive) cont.resume(result)
                        }
                        .addOnFailureListener { error ->
                            if (cont.isActive) cont.resumeWithException(error)
                        }
                }
                recognizer.close()

                val grid = BoardLayout.emptyTileGrid()
                val cellWidth = boardBounds.width().toFloat() / SIZE
                val cellHeight = boardBounds.height().toFloat() / SIZE
                val rackCandidates = mutableListOf<Pair<Int, Char>>()
                var detectedCount = 0

                for (block in visionText.textBlocks) {
                    for (line in block.lines) {
                        for (element in line.elements) {
                            val box = element.boundingBox ?: continue
                            val cleaned = element.text.trim().uppercase()
                                .replace('0', 'O')
                                .replace('1', 'I')
                                .replace('|', 'I')
                                .replace('5', 'S')

                            val letters = cleaned.filter { it in 'A'..'Z' }
                            if (letters.isEmpty()) continue

                            val cx = box.centerX()
                            val cy = box.centerY()

                            // Check if element lies inside detected 15x15 board bounds
                            if (cy in boardBounds.top..boardBounds.bottom &&
                                cx in boardBounds.left..boardBounds.right
                            ) {
                                // Only trust single-character tile symbols or split short runs
                                val charToUse = if (letters.length == 1) {
                                    letters[0]
                                } else {
                                    // Filter out multi-letter board labels like "TW", "DW", "TL", "DL", "PLAY"
                                    if (letters in setOf("TW", "DW", "TL", "DL", "TRIPLE", "DOUBLE")) continue
                                    continue
                                }

                                val col = ((cx - boardBounds.left) / cellWidth).toInt().coerceIn(0, SIZE - 1)
                                val row = ((cy - boardBounds.top) / cellHeight).toInt().coerceIn(0, SIZE - 1)

                                // Color sample around cell to confirm it looks like a placed tile vs. empty bonus square
                                if (isLikelyPlacedTile(bitmap, cx, cy, (cellWidth * 0.35f).toInt())) {
                                    if (grid[row][col].isEmpty) {
                                        grid[row][col] = BoardCell(letter = charToUse, isBlank = false)
                                        detectedCount++
                                    }
                                }
                            } else if (cy > boardBounds.bottom && cy < bitmap.height * 0.92f && letters.length == 1) {
                                rackCandidates.add(cx to letters[0])
                            }
                        }
                    }
                }

                // Also try fallback color-only blank tile detection for high-contrast tiles missed by OCR
                val detectedRack = rackCandidates
                    .sortedBy { it.first }
                    .take(7)
                    .joinToString("") { it.second.toString() }

                val msg = if (detectedCount > 0) {
                    "Detected $detectedCount board tiles" +
                        if (detectedRack.isNotEmpty()) " & rack \"$detectedRack\". Tap any cell to tweak."
                        else ". Tap any cell to verify or adjust."
                } else {
                    "No board tiles clearly recognized. Try a cropped Scrabble GO or WWF screenshot, or tap cells to enter manually."
                }

                Result.success(
                    OcrScanResult(
                        board = grid,
                        detectedRack = detectedRack,
                        tilesDetected = detectedCount,
                        statusMessage = msg
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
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

    /**
     * Estimates the square 15x15 board rectangle inside a typical portrait mobile screenshot.
     */
    private fun detectBoardBounds(bitmap: Bitmap): Rect {
        val w = bitmap.width
        val h = bitmap.height
        val aspect = h.toFloat() / max(1, w)
        if (aspect < 1.25f) {
            // Already cropped close to square
            val side = min(w, h)
            val left = (w - side) / 2
            val top = (h - side) / 2
            return Rect(left, top, left + side, top + side)
        }

        // Standard phone screenshot heuristic: scan middle vertical region for highest horizontal grid edge variance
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

    /**
     * Samples the corners of the tile cell to verify whether it is a bright/warm tile
     * (cream, ivory, wood, yellow/orange placed tile) rather than a dark empty board cell.
     */
    private fun isLikelyPlacedTile(bitmap: Bitmap, cx: Int, cy: Int, radius: Int): Boolean {
        val offsets = listOf(
            -radius to -radius,
            radius to -radius,
            -radius to radius,
            radius to radius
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
            // Ivory/cream/wood/amber tile faces are noticeably brighter than empty board squares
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
