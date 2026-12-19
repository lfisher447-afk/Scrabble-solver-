#include <android/bitmap.h>
#include <android/log.h>
#include <jni.h>

#include <cstring>
#include <vector>

#include "native_board_scanner.h"

#define LOG_TAG "TileFinderNativeCV"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace {

using namespace tilefinder::cv;

struct BitmapLockGuard {
    JNIEnv* env;
    jobject bitmap;
    void* pixels = nullptr;
    AndroidBitmapInfo info{};
    bool locked = false;

    BitmapLockGuard(JNIEnv* e, jobject bmp) : env(e), bitmap(bmp) {
        if (!bitmap) return;
        if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_SUCCESS) return;
        if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return;
        if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_SUCCESS) {
            pixels = nullptr;
            return;
        }
        locked = true;
    }

    ~BitmapLockGuard() {
        if (locked) {
            AndroidBitmap_unlockPixels(env, bitmap);
        }
    }

    RgbaBuffer buffer() const {
        return {
            static_cast<const uint8_t*>(pixels),
            static_cast<int>(info.width),
            static_cast<int>(info.height),
            static_cast<int>(info.stride)
        };
    }
};

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_example_domain_solver_NativeBoardScanner_nativeGetEngineVersion(
    JNIEnv* env,
    jobject /* thiz */
) {
    return env->NewStringUTF(engineVersion());
}

/**
 * Detects 15x15 board rect using Sobel 3x3 + dual-axis 16-line periodicity.
 * Returns int[6]: [left, top, right, bottom, confidence, elapsedMs*10].
 */
JNIEXPORT jintArray JNICALL
Java_com_example_domain_solver_NativeBoardScanner_nativeDetectBoardRect(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap
) {
    BitmapLockGuard guard(env, bitmap);
    if (!guard.locked) return nullptr;

    const GridCandidate cand = detectBoardCandidate(guard.buffer());
    jint out[6] = {
        cand.rect.left,
        cand.rect.top,
        cand.rect.right,
        cand.rect.bottom,
        cand.confidence,
        static_cast<jint>(cand.elapsedMs * 10.0)
    };
    jintArray arr = env->NewIntArray(6);
    if (arr) env->SetIntArrayRegion(arr, 0, 6, out);
    return arr;
}

/**
 * Warps a 4-corner quad from srcBitmap into dstBitmap (canonical square ARGB_8888)
 * using exact 4-point DLT homography + bilinear sampling.
 */
JNIEXPORT jboolean JNICALL
Java_com_example_domain_solver_NativeBoardScanner_nativeWarpBoardQuad(
    JNIEnv* env,
    jobject /* thiz */,
    jobject srcBitmap,
    jfloatArray quadPoints,
    jobject dstBitmap
) {
    if (!quadPoints || env->GetArrayLength(quadPoints) < 8) return JNI_FALSE;
    BitmapLockGuard srcGuard(env, srcBitmap);
    BitmapLockGuard dstGuard(env, dstBitmap);
    if (!srcGuard.locked || !dstGuard.locked) return JNI_FALSE;

    jfloat pts[8];
    env->GetFloatArrayRegion(quadPoints, 0, 8, pts);
    Quad quad{
        {pts[0], pts[1]},
        {pts[2], pts[3]},
        {pts[4], pts[5]},
        {pts[6], pts[7]}
    };
    const bool ok = warpPerspectiveRgba(
        srcGuard.buffer(),
        quad,
        static_cast<uint8_t*>(dstGuard.pixels),
        static_cast<int>(dstGuard.info.width),
        static_cast<int>(dstGuard.info.stride)
    );
    return ok ? JNI_TRUE : JNI_FALSE;
}

/**
 * Analyzes all 225 cells in a warped canonical board bitmap.
 * Returns int[225 * 4]: [row, col, occupancyConfidence, flags(1=occupied, 2=likelyBlank)].
 */
JNIEXPORT jintArray JNICALL
Java_com_example_domain_solver_NativeBoardScanner_nativeAnalyzeCells(
    JNIEnv* env,
    jobject /* thiz */,
    jobject warpedBitmap
) {
    BitmapLockGuard guard(env, warpedBitmap);
    if (!guard.locked) return nullptr;

    const std::vector<CellAnalysis> cells = analyzeAllCells(guard.buffer());
    if (cells.empty()) return nullptr;

    std::vector<jint> packed;
    packed.reserve(cells.size() * 4);
    for (const auto& c : cells) {
        jint flags = 0;
        if (c.isOccupied) flags |= 1;
        if (c.isLikelyBlank) flags |= 2;
        packed.push_back(c.row);
        packed.push_back(c.col);
        packed.push_back(c.occupancyConfidence);
        packed.push_back(flags);
    }

    jintArray arr = env->NewIntArray(static_cast<jsize>(packed.size()));
    if (arr) env->SetIntArrayRegion(arr, 0, static_cast<jsize>(packed.size()), packed.data());
    return arr;
}

/**
 * Segments individual rack tile spans below the board using warm-tile projection + valley splitting.
 * Returns int[5 + spanCount * 2]: [left, top, right, bottom, spanCount, s0, e0, s1, e1, ...].
 */
JNIEXPORT jintArray JNICALL
Java_com_example_domain_solver_NativeBoardScanner_nativeSegmentRack(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap,
    jint searchTop,
    jint searchBottom
) {
    BitmapLockGuard guard(env, bitmap);
    if (!guard.locked) return nullptr;

    const RackSegmentation seg = segmentRackBand(guard.buffer(), searchTop, searchBottom);
    const jint count = static_cast<jint>(seg.spans.size());
    std::vector<jint> packed;
    packed.reserve(5 + count * 2);
    packed.push_back(seg.bounds.left);
    packed.push_back(seg.bounds.top);
    packed.push_back(seg.bounds.right);
    packed.push_back(seg.bounds.bottom);
    packed.push_back(count);
    for (const auto& s : seg.spans) {
        packed.push_back(s.start);
        packed.push_back(s.end);
    }

    jintArray arr = env->NewIntArray(static_cast<jsize>(packed.size()));
    if (arr) env->SetIntArrayRegion(arr, 0, static_cast<jsize>(packed.size()), packed.data());
    return arr;
}

/**
 * Runs Bradley-Roth adaptive thresholding + largest central connected-component extraction
 * to produce a normalized 28x28 grayscale glyph byte array (784 bytes).
 */
JNIEXPORT jbyteArray JNICALL
Java_com_example_domain_solver_NativeBoardScanner_nativeExtractGlyph28(
    JNIEnv* env,
    jobject /* thiz */,
    jobject tileBitmap
) {
    BitmapLockGuard guard(env, tileBitmap);
    if (!guard.locked) return nullptr;

    std::vector<uint8_t> glyph28;
    if (!extractNormalizedGlyph28(guard.buffer(), glyph28)) return nullptr;

    jbyteArray arr = env->NewByteArray(static_cast<jsize>(glyph28.size()));
    if (arr) {
        env->SetByteArrayRegion(
            arr,
            0,
            static_cast<jsize>(glyph28.size()),
            reinterpret_cast<const jbyte*>(glyph28.data())
        );
    }
    return arr;
}

} // extern "C"
