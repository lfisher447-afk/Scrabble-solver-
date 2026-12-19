package com.example.domain.solver

import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Log

data class NativeCellAnalysis(
    val row: Int,
    val col: Int,
    val occupancyConfidence: Int,
    val isOccupied: Boolean,
    val isLikelyBlank: Boolean
)

data class NativeRackSegmentation(
    val bounds: Rect,
    val spans: List<IntSpan>
)

/**
 * Zero-copy JNI bridge to `libtilefinder_scanner.so` (C++17 Sobel + DLT Homography +
 * Bradley-Roth Adaptive Thresholding + Connected-Component Glyph Extraction + Valley Rack Slicing).
 *
 * Gracefully detects whether the native `.so` is packaged in the APK (enabled when built with
 * NDK/CMake) and reports [isNativeLoaded] so callers seamlessly run the matching pure-Kotlin CV
 * engine in JVM tests or NDK-less builds.
 */
object NativeBoardScanner {
    private const val TAG = "NativeBoardScanner"

    val isNativeLoaded: Boolean = try {
        System.loadLibrary("tilefinder_scanner")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    } catch (_: Throwable) {
        false
    }

    val engineLabel: String
        get() = if (isNativeLoaded) "C++17 Native CV" else "Kotlin CV v2.0"

    val engineVersion: String
        get() = if (isNativeLoaded) {
            runCatching { nativeGetEngineVersion() }.getOrDefault("TileFinder NativeCV C++17")
        } else {
            "TileFinder KotlinCV v2.0 (Sobel + DLT + Bradley + CC)"
        }

    fun detectBoardRect(bitmap: Bitmap): GridDetectionCandidate? {
        if (!isNativeLoaded || bitmap.config != Bitmap.Config.ARGB_8888) return null
        return runCatching {
            val res = nativeDetectBoardRect(bitmap) ?: return null
            if (res.size < 6) return null
            GridDetectionCandidate(
                left = res[0],
                top = res[1],
                right = res[2],
                bottom = res[3],
                confidence = res[4]
            )
        }.onFailure {
            Log.w(TAG, "nativeDetectBoardRect failed, falling back to Kotlin CV", it)
        }.getOrNull()
    }

    fun warpBoardQuad(srcBitmap: Bitmap, quad: NormalizedQuad, dstBitmap: Bitmap): Boolean {
        if (!isNativeLoaded ||
            srcBitmap.config != Bitmap.Config.ARGB_8888 ||
            dstBitmap.config != Bitmap.Config.ARGB_8888
        ) {
            return false
        }
        return runCatching {
            val pts = quad.asFloatArray(srcBitmap.width, srcBitmap.height)
            nativeWarpBoardQuad(srcBitmap, pts, dstBitmap)
        }.onFailure {
            Log.w(TAG, "nativeWarpBoardQuad failed, falling back to Matrix.setPolyToPoly", it)
        }.getOrDefault(false)
    }

    fun analyzeCells(warpedBoard: Bitmap): List<NativeCellAnalysis>? {
        if (!isNativeLoaded || warpedBoard.config != Bitmap.Config.ARGB_8888) return null
        return runCatching {
            val packed = nativeAnalyzeCells(warpedBoard) ?: return null
            if (packed.size < 4 || packed.size % 4 != 0) return null
            val out = ArrayList<NativeCellAnalysis>(packed.size / 4)
            var i = 0
            while (i + 3 < packed.size) {
                val flags = packed[i + 3]
                out.add(
                    NativeCellAnalysis(
                        row = packed[i],
                        col = packed[i + 1],
                        occupancyConfidence = packed[i + 2],
                        isOccupied = (flags and 1) != 0,
                        isLikelyBlank = (flags and 2) != 0
                    )
                )
                i += 4
            }
            out
        }.onFailure {
            Log.w(TAG, "nativeAnalyzeCells failed, falling back to Kotlin CV", it)
        }.getOrNull()
    }

    fun segmentRack(bitmap: Bitmap, searchTop: Int, searchBottom: Int): NativeRackSegmentation? {
        if (!isNativeLoaded || bitmap.config != Bitmap.Config.ARGB_8888) return null
        return runCatching {
            val packed = nativeSegmentRack(bitmap, searchTop, searchBottom) ?: return null
            if (packed.size < 5) return null
            val count = packed[4]
            if (count <= 0 || packed.size < 5 + count * 2) return null
            val spans = ArrayList<IntSpan>(count)
            for (k in 0 until count) {
                val s = packed[5 + k * 2]
                val e = packed[5 + k * 2 + 1]
                if (e > s) spans.add(IntSpan(s, e))
            }
            if (spans.isEmpty()) return null
            NativeRackSegmentation(
                bounds = Rect(packed[0], packed[1], packed[2], packed[3]),
                spans = spans
            )
        }.onFailure {
            Log.w(TAG, "nativeSegmentRack failed, falling back to Kotlin CV", it)
        }.getOrNull()
    }

    fun extractGlyph28(tileBitmap: Bitmap): ByteArray? {
        if (!isNativeLoaded || tileBitmap.config != Bitmap.Config.ARGB_8888) return null
        return runCatching { nativeExtractGlyph28(tileBitmap) }.getOrNull()
    }

    private external fun nativeGetEngineVersion(): String
    private external fun nativeDetectBoardRect(bitmap: Bitmap): IntArray?
    private external fun nativeWarpBoardQuad(srcBitmap: Bitmap, quadPoints: FloatArray, dstBitmap: Bitmap): Boolean
    private external fun nativeAnalyzeCells(warpedBitmap: Bitmap): IntArray?
    private external fun nativeSegmentRack(bitmap: Bitmap, searchTop: Int, searchBottom: Int): IntArray?
    private external fun nativeExtractGlyph28(tileBitmap: Bitmap): ByteArray?
}
