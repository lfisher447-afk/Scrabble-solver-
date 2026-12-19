#include "native_board_scanner.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <limits>
#include <numeric>
#include <queue>

namespace tilefinder::cv {

namespace {

inline double nowMs() {
    using namespace std::chrono;
    return duration<double, std::milli>(steady_clock::now().time_since_epoch()).count();
}

inline int clampInt(int v, int lo, int hi) {
    return std::max(lo, std::min(v, hi));
}

inline float clampFloat(float v, float lo, float hi) {
    return std::max(lo, std::min(v, hi));
}

// Solves 8x8 linear system A*x = b via Gaussian elimination with partial pivoting.
bool solve8x8(double A[8][9], double x[8]) {
    for (int col = 0; col < 8; ++col) {
        int pivot = col;
        double maxAbs = std::fabs(A[col][col]);
        for (int row = col + 1; row < 8; ++row) {
            double v = std::fabs(A[row][col]);
            if (v > maxAbs) {
                maxAbs = v;
                pivot = row;
            }
        }
        if (maxAbs < 1e-12) return false;
        if (pivot != col) {
            for (int j = col; j < 9; ++j) std::swap(A[col][j], A[pivot][j]);
        }
        const double inv = 1.0 / A[col][col];
        for (int j = col; j < 9; ++j) A[col][j] *= inv;
        for (int row = 0; row < 8; ++row) {
            if (row == col) continue;
            const double factor = A[row][col];
            for (int j = col; j < 9; ++j) A[row][j] -= factor * A[col][j];
        }
    }
    for (int i = 0; i < 8; ++i) x[i] = A[i][8];
    return true;
}

void refineOuterBorders(
    const std::vector<float>& rowEdgeMap,
    const std::vector<float>& colEdgeMap,
    int w,
    int h,
    int initL,
    int initT,
    int initR,
    int initB,
    int& outL,
    int& outT,
    int& outR,
    int& outB
) {
    const int tol = std::max(4, (initR - initL) / 32);

    auto bestH = [&](int approxY, int l, int r) -> int {
        int bestY = approxY;
        float bestE = -1.0f;
        const int y0 = clampInt(approxY - tol, 1, h - 2);
        const int y1 = clampInt(approxY + tol, 1, h - 2);
        for (int y = y0; y <= y1; ++y) {
            float s = 0.0f;
            const int off = y * w;
            for (int x = l; x <= r; x += 2) s += rowEdgeMap[off + x];
            if (s > bestE) {
                bestE = s;
                bestY = y;
            }
        }
        return bestY;
    };

    auto bestV = [&](int approxX, int t, int b) -> int {
        int bestX = approxX;
        float bestE = -1.0f;
        const int x0 = clampInt(approxX - tol, 1, w - 2);
        const int x1 = clampInt(approxX + tol, 1, w - 2);
        for (int x = x0; x <= x1; ++x) {
            float s = 0.0f;
            for (int y = t; y <= b; y += 2) s += colEdgeMap[y * w + x];
            if (s > bestE) {
                bestE = s;
                bestX = x;
            }
        }
        return bestX;
    };

    int rT = bestH(initT, initL, initR);
    int rB = bestH(initB, initL, initR);
    int rL = bestV(initL, rT, rB);
    int rR = bestV(initR, rT, rB);

    const int fw = std::max(30, rR - rL);
    const int fh = std::max(30, rB - rT);
    if (std::abs(fw - fh) > std::min(fw, fh) * 0.14f) {
        outL = initL;
        outT = initT;
        outR = initR;
        outB = initB;
    } else {
        outL = rL;
        outT = rT;
        outR = rR;
        outB = rB;
    }
}

int scoreCellTileConfidence(
    float tileFaceFrac,
    int quadsWithTile,
    float bonusFrac,
    float emptyFrac,
    float badgeFrac
) {
    if (bonusFrac > 0.35f && tileFaceFrac < 0.45f) return 0;
    if (emptyFrac > 0.55f && tileFaceFrac < 0.35f) return 0;
    float score = clampFloat(tileFaceFrac * 105.0f, 0.0f, 65.0f);
    score += (static_cast<float>(quadsWithTile) / 4.0f) * 35.0f;
    if (bonusFrac > 0.25f) score -= 22.0f;
    if (badgeFrac > 0.35f) score -= 18.0f;
    return clampInt(static_cast<int>(std::lround(score)), 0, 100);
}

std::vector<IntSpan> splitWideRackSpans(
    const std::vector<float>& colTileRatio,
    int minX,
    int maxX,
    float threshold
) {
    const int lastIdx = static_cast<int>(colTileRatio.size()) - 1;
    if (lastIdx <= 0) return {};
    const int safeMin = clampInt(minX, 0, lastIdx);
    const int safeMax = clampInt(maxX, safeMin, lastIdx);

    std::vector<IntSpan> rawSpans;
    bool inSpan = false;
    int start = safeMin;
    const int minGap = std::max(2, static_cast<int>(std::lround((safeMax - safeMin) * 0.008f)));
    int gapCount = 0;

    for (int x = safeMin; x <= safeMax; ++x) {
        if (colTileRatio[x] >= threshold) {
            if (!inSpan) {
                inSpan = true;
                start = x;
            }
            gapCount = 0;
        } else if (inSpan) {
            ++gapCount;
            if (gapCount >= minGap) {
                int end = x - gapCount;
                if (end > start) rawSpans.push_back({start, end});
                inSpan = false;
                gapCount = 0;
            }
        }
    }
    if (inSpan) {
        int end = safeMax - gapCount;
        if (end > start) rawSpans.push_back({start, end});
    }

    const int searchW = std::max(1, safeMax - safeMin);
    const int minTileW = std::max(6, static_cast<int>(std::lround(searchW * 0.045f)));
    std::vector<IntSpan> filtered;
    for (const auto& s : rawSpans) {
        if (s.length() >= minTileW) filtered.push_back(s);
    }
    if (filtered.empty()) return {};

    const float expectedW = (searchW * 0.88f) / kMaxRackTiles;
    std::vector<int> singles;
    for (const auto& s : filtered) {
        if (s.length() >= static_cast<int>(expectedW * 0.65f) &&
            s.length() <= static_cast<int>(expectedW * 1.38f)) {
            singles.push_back(s.length());
        }
    }
    std::sort(singles.begin(), singles.end());
    const float estW = singles.empty() ? expectedW : static_cast<float>(singles[singles.size() / 2]);

    std::vector<IntSpan> split;
    for (const auto& s : filtered) {
        const int count = clampInt(static_cast<int>(std::lround(s.length() / estW)), 1, kMaxRackTiles);
        if (count == 1) {
            split.push_back(s);
        } else {
            // Refine split boundaries by searching local minima (valleys) in colTileRatio!
            std::vector<int> cuts;
            cuts.push_back(s.start);
            const float pieceW = static_cast<float>(s.length()) / count;
            for (int k = 1; k < count; ++k) {
                const int approx = static_cast<int>(std::lround(s.start + k * pieceW));
                const int rad = std::max(2, static_cast<int>(pieceW * 0.18f));
                int bestCut = approx;
                float minDensity = std::numeric_limits<float>::max();
                for (int x = clampInt(approx - rad, s.start + 3, s.end - 3);
                     x <= clampInt(approx + rad, s.start + 3, s.end - 3);
                     ++x) {
                    if (colTileRatio[x] < minDensity) {
                        minDensity = colTileRatio[x];
                        bestCut = x;
                    }
                }
                cuts.push_back(bestCut);
            }
            cuts.push_back(s.end);
            for (size_t i = 0; i + 1 < cuts.size(); ++i) {
                if (cuts[i + 1] > cuts[i] + 3) {
                    split.push_back({cuts[i], cuts[i + 1]});
                }
            }
        }
    }

    std::sort(split.begin(), split.end(), [](const IntSpan& a, const IntSpan& b) {
        return a.start < b.start;
    });
    if (static_cast<int>(split.size()) > kMaxRackTiles) {
        split.resize(kMaxRackTiles);
    }
    return split;
}

} // namespace

const char* engineVersion() {
    return "TileFinder NativeCV C++17 v2.0 (Sobel + DLT + Bradley + CC28)";
}

float rgbLuma(uint8_t r, uint8_t g, uint8_t b) {
    return r * 0.299f + g * 0.587f + b * 0.114f;
}

float rgbSaturation(uint8_t r, uint8_t g, uint8_t b) {
    const uint8_t maxC = std::max(r, std::max(g, b));
    const uint8_t minC = std::min(r, std::min(g, b));
    return maxC == 0 ? 0.0f : static_cast<float>(maxC - minC) / static_cast<float>(maxC);
}

PixelClass classifyPixel(uint8_t r, uint8_t g, uint8_t b) {
    const float luma = rgbLuma(r, g, b);
    const float sat = rgbSaturation(r, g, b);

    // 1. Floating blue/cyan/violet score pills (Scrabble GO bright blue "10" pill, WWF badges)
    if (b > 135 && static_cast<int>(b) - static_cast<int>(r) > 45 && sat > 0.42f && luma > 75.0f) {
        return PixelClass::FloatingBadge;
    }

    // 2. Cream / ivory / warm tan / light maple tile face
    const bool isWarmCream = luma >= 158.0f && static_cast<int>(r) >= static_cast<int>(g) - 10 &&
                             static_cast<int>(r) >= static_cast<int>(b) + 12 &&
                             sat >= 0.04f && sat <= 0.46f;
    const bool isLightIvory = luma >= 198.0f && sat <= 0.22f &&
                              std::abs(static_cast<int>(r) - static_cast<int>(b)) <= 45;
    const bool isAmberWood = r >= 178 && g >= 130 && g <= 215 && b >= 65 && b <= 165 &&
                             (static_cast<int>(r) - static_cast<int>(b)) >= 35 &&
                             sat >= 0.20f && sat <= 0.60f;
    if (isWarmCream || isLightIvory || isAmberWood) {
        return PixelClass::TileFace;
    }

    // 3. Dark glyph ink (black, charcoal, deep espresso)
    if (luma <= 105.0f && sat <= 0.45f) {
        return PixelClass::GlyphInk;
    }

    // 4. Saturated bonus squares (TW red/orange, DW pink, TL/DL blue/teal)
    if (sat >= 0.30f && luma >= 45.0f && luma <= 215.0f) {
        return PixelClass::BonusSquare;
    }

    return PixelClass::EmptyBoard;
}

std::vector<float> smooth1D(const std::vector<float>& values, int radius) {
    if (radius <= 0 || values.empty()) return values;
    std::vector<float> out(values.size(), 0.0f);
    const int n = static_cast<int>(values.size());
    for (int i = 0; i < n; ++i) {
        const int s = std::max(0, i - radius);
        const int e = std::min(n - 1, i + radius);
        float sum = 0.0f;
        for (int j = s; j <= e; ++j) sum += values[j];
        out[i] = sum / static_cast<float>(e - s + 1);
    }
    return out;
}

float scoreGridPeriodicity(const std::vector<float>& profile, int start, int end) {
    const int span = end - start;
    if (span < kBoardSize * 6 || start < 0 || end >= static_cast<int>(profile.size())) {
        return 0.0f;
    }

    float maxVal = 0.0f;
    float sumVal = 0.0f;
    for (int i = start; i <= end; ++i) {
        maxVal = std::max(maxVal, profile[i]);
        sumVal += profile[i];
    }
    const float meanVal = sumVal / static_cast<float>(std::max(1, span + 1));
    if (meanVal <= 0.001f || maxVal <= 0.001f) return 0.0f;

    const float cellStep = static_cast<float>(span) / kBoardSize;
    float onLineSum = 0.0f;
    float offLineSum = 0.0f;

    // 16 expected grid-line peaks
    const int onTol = std::max(1, static_cast<int>(std::lround(cellStep * 0.10f)));
    for (int k = 0; k <= kBoardSize; ++k) {
        const int pos = start + static_cast<int>(std::lround(k * cellStep));
        float peak = 0.0f;
        for (int d = -onTol; d <= onTol; ++d) {
            peak = std::max(peak, profile[clampInt(pos + d, start, end)]);
        }
        onLineSum += peak;
    }

    // 15 expected cell interiors
    const int offTol = std::max(1, static_cast<int>(std::lround(cellStep * 0.12f)));
    for (int k = 0; k < kBoardSize; ++k) {
        const int mid = start + static_cast<int>(std::lround((k + 0.5f) * cellStep));
        float s = 0.0f;
        int cnt = 0;
        for (int d = -offTol; d <= offTol; ++d) {
            s += profile[clampInt(mid + d, start, end)];
            ++cnt;
        }
        offLineSum += s / static_cast<float>(std::max(1, cnt));
    }

    const float onMean = onLineSum / (kBoardSize + 1);
    const float offMean = offLineSum / kBoardSize;
    return std::max(0.0f, (onMean - offMean * 0.72f) / std::max(1.0f, meanVal));
}

GridCandidate detectBoardCandidate(const RgbaBuffer& src) {
    const double t0 = nowMs();
    GridCandidate result;
    const int origW = src.width;
    const int origH = src.height;
    if (!src.pixels || origW < 64 || origH < 64) {
        return result;
    }

    const float aspect = static_cast<float>(origH) / static_cast<float>(origW);
    if (aspect >= 0.85f && aspect <= 1.18f) {
        const int side = std::min(origW, origH);
        const int l = (origW - side) / 2;
        const int t = (origH - side) / 2;
        result.rect = {l, t, l + side, t + side};
        result.confidence = 88;
        result.hPeriodicity = 1.6f;
        result.vPeriodicity = 1.6f;
        result.elapsedMs = nowMs() - t0;
        return result;
    }

    // Downscale into compact 320px-wide luma buffer using bilinear-lite sampling
    const int workW = 320;
    const float scale = static_cast<float>(workW) / static_cast<float>(origW);
    const int workH = std::max(100, static_cast<int>(std::lround(origH * scale)));
    std::vector<float> luma(workW * workH, 0.0f);
    std::vector<float> extremeRow(workH, 0.0f);

    for (int y = 0; y < workH; ++y) {
        const int sy = clampInt(static_cast<int>(y / scale), 0, origH - 1);
        int extCnt = 0;
        for (int x = 0; x < workW; ++x) {
            const int sx = clampInt(static_cast<int>(x / scale), 0, origW - 1);
            const float l = rgbLuma(src.r(sx, sy), src.g(sx, sy), src.b(sx, sy));
            luma[y * workW + x] = l;
            if (l > 246.0f || l < 16.0f) ++extCnt;
        }
        extremeRow[y] = static_cast<float>(extCnt) / static_cast<float>(workW);
    }

    // Sobel 3x3 directional gradient maps (stronger noise rejection than 1px finite differences)
    std::vector<float> rowEdge(workW * workH, 0.0f);
    std::vector<float> colEdge(workW * workH, 0.0f);
    for (int y = 1; y < workH - 1; ++y) {
        for (int x = 1; x < workW - 1; ++x) {
            const float tl = luma[(y - 1) * workW + (x - 1)];
            const float tc = luma[(y - 1) * workW + x];
            const float tr = luma[(y - 1) * workW + (x + 1)];
            const float ml = luma[y * workW + (x - 1)];
            const float mr = luma[y * workW + (x + 1)];
            const float bl = luma[(y + 1) * workW + (x - 1)];
            const float bc = luma[(y + 1) * workW + x];
            const float br = luma[(y + 1) * workW + (x + 1)];
            const float gy = std::fabs((bl + 2.0f * bc + br) - (tl + 2.0f * tc + tr));
            const float gx = std::fabs((tr + 2.0f * mr + br) - (tl + 2.0f * ml + bl));
            rowEdge[y * workW + x] = gy;
            colEdge[y * workW + x] = gx;
        }
    }

    const int minTop = static_cast<int>(std::lround(workH * 0.05f));
    const int maxBottom = static_cast<int>(std::lround(workH * 0.86f));
    const float widthFractions[] = {0.88f, 0.92f, 0.95f, 0.97f, 0.99f};

    float bestScore = -1.0f;
    float bestHP = 0.0f;
    float bestVP = 0.0f;
    int bestL = static_cast<int>(workW * 0.02f);
    int bestT = static_cast<int>(workH * 0.22f);
    int bestSize = static_cast<int>(workW * 0.96f);

    std::vector<float> rowProfile(workH, 0.0f);
    std::vector<float> colProfile(workW, 0.0f);
    const int yStep = std::max(2, workH / 160);

    for (float wf : widthFractions) {
        const int size = static_cast<int>(std::lround(workW * wf));
        const int left = clampInt((workW - size) / 2, 0, workW - size);
        const int right = std::min(workW - 1, left + size - 1);

        for (int top = minTop; top + size <= maxBottom; top += yStep) {
            const int bottom = top + size - 1;
            float extSum = 0.0f;
            int samples = 0;
            const int sampleStep = std::max(4, size / 18);
            for (int yy = top; yy <= bottom; yy += sampleStep) {
                extSum += extremeRow[yy];
                ++samples;
            }
            const float avgExt = samples > 0 ? extSum / samples : 1.0f;
            if (avgExt > 0.68f) continue;

            for (int y = top; y <= bottom; ++y) {
                float s = 0.0f;
                const int off = y * workW;
                for (int x = left; x <= right; x += 2) s += rowEdge[off + x];
                rowProfile[y] = s;
            }
            for (int x = left; x <= right; ++x) {
                float s = 0.0f;
                for (int y = top; y <= bottom; y += 2) s += colEdge[y * workW + x];
                colProfile[x] = s;
            }

            const float hP = scoreGridPeriodicity(rowProfile, top, bottom);
            const float vP = scoreGridPeriodicity(colProfile, left, right);
            const float dual = std::min(hP, vP) * 1.4f + (hP + vP) * 0.5f;
            const float centerBias = 1.0f - std::fabs(((top + bottom) * 0.5f / workH) - 0.45f) * 0.35f;
            const float nonAd = clampFloat(1.0f - avgExt * 0.85f, 0.2f, 1.0f);
            const float score = dual * centerBias * nonAd;

            if (score > bestScore) {
                bestScore = score;
                bestHP = hP;
                bestVP = vP;
                bestL = left;
                bestT = top;
                bestSize = size;
            }
        }
    }

    int rL = 0, rT = 0, rR = 0, rB = 0;
    refineOuterBorders(
        rowEdge, colEdge, workW, workH,
        bestL, bestT, std::min(workW - 1, bestL + bestSize - 1), std::min(workH - 1, bestT + bestSize - 1),
        rL, rT, rR, rB
    );

    const float invScale = 1.0f / scale;
    result.rect.left = clampInt(static_cast<int>(std::lround(rL * invScale)), 0, origW - 20);
    result.rect.top = clampInt(static_cast<int>(std::lround(rT * invScale)), 0, origH - 20);
    result.rect.right = clampInt(static_cast<int>(std::lround(rR * invScale)), result.rect.left + 20, origW);
    result.rect.bottom = clampInt(static_cast<int>(std::lround(rB * invScale)), result.rect.top + 20, origH);
    result.hPeriodicity = bestHP;
    result.vPeriodicity = bestVP;
    result.confidence = clampInt(static_cast<int>(std::lround((bestScore / 2.2f) * 96.0f)), 22, 96);
    result.elapsedMs = nowMs() - t0;
    return result;
}

Homography computeHomography(const std::array<Point2f, 4>& dst, const std::array<Point2f, 4>& src) {
    Homography out;
    double A[8][9] = {};
    for (int i = 0; i < 4; ++i) {
        const double x = dst[i].x;
        const double y = dst[i].y;
        const double u = src[i].x;
        const double v = src[i].y;

        A[2 * i][0] = x;
        A[2 * i][1] = y;
        A[2 * i][2] = 1.0;
        A[2 * i][3] = 0.0;
        A[2 * i][4] = 0.0;
        A[2 * i][5] = 0.0;
        A[2 * i][6] = -u * x;
        A[2 * i][7] = -u * y;
        A[2 * i][8] = u;

        A[2 * i + 1][0] = 0.0;
        A[2 * i + 1][1] = 0.0;
        A[2 * i + 1][2] = 0.0;
        A[2 * i + 1][3] = x;
        A[2 * i + 1][4] = y;
        A[2 * i + 1][5] = 1.0;
        A[2 * i + 1][6] = -v * x;
        A[2 * i + 1][7] = -v * y;
        A[2 * i + 1][8] = v;
    }

    double sol[8] = {};
    if (!solve8x8(A, sol)) {
        return out;
    }
    for (int i = 0; i < 8; ++i) out.h[i] = sol[i];
    out.h[8] = 1.0;
    out.valid = true;
    return out;
}

Point2f Homography::map(float x, float y) const {
    const double denom = h[6] * x + h[7] * y + h[8];
    if (std::fabs(denom) < 1e-12) return {0.0f, 0.0f};
    return {
        static_cast<float>((h[0] * x + h[1] * y + h[2]) / denom),
        static_cast<float>((h[3] * x + h[4] * y + h[5]) / denom)
    };
}

bool warpPerspectiveRgba(
    const RgbaBuffer& src,
    const Quad& srcQuad,
    uint8_t* dstPixels,
    int dstSize,
    int dstStrideBytes
) {
    if (!src.pixels || !dstPixels || dstSize <= 0) return false;
    const float maxDst = static_cast<float>(dstSize - 1);
    const std::array<Point2f, 4> dstPts = {{{0.0f, 0.0f}, {maxDst, 0.0f}, {maxDst, maxDst}, {0.0f, maxDst}}};
    const std::array<Point2f, 4> srcPts = {{srcQuad.tl, srcQuad.tr, srcQuad.br, srcQuad.bl}};
    const Homography H = computeHomography(dstPts, srcPts);
    if (!H.valid) return false;

    const int maxX = src.width - 1;
    const int maxY = src.height - 1;

    for (int dy = 0; dy < dstSize; ++dy) {
        uint8_t* rowPtr = dstPixels + dy * dstStrideBytes;
        for (int dx = 0; dx < dstSize; ++dx) {
            const Point2f sp = H.map(static_cast<float>(dx), static_cast<float>(dy));
            const float fx = clampFloat(sp.x, 0.0f, static_cast<float>(maxX));
            const float fy = clampFloat(sp.y, 0.0f, static_cast<float>(maxY));
            const int x0 = static_cast<int>(fx);
            const int y0 = static_cast<int>(fy);
            const int x1 = std::min(x0 + 1, maxX);
            const int y1 = std::min(y0 + 1, maxY);
            const float wx = fx - x0;
            const float wy = fy - y0;
            const float w00 = (1.0f - wx) * (1.0f - wy);
            const float w10 = wx * (1.0f - wy);
            const float w01 = (1.0f - wx) * wy;
            const float w11 = wx * wy;

            for (int c = 0; c < 3; ++c) {
                const float v =
                    src.pixels[y0 * src.strideBytes + x0 * 4 + c] * w00 +
                    src.pixels[y0 * src.strideBytes + x1 * 4 + c] * w10 +
                    src.pixels[y1 * src.strideBytes + x0 * 4 + c] * w01 +
                    src.pixels[y1 * src.strideBytes + x1 * 4 + c] * w11;
                rowPtr[dx * 4 + c] = static_cast<uint8_t>(clampInt(static_cast<int>(v + 0.5f), 0, 255));
            }
            rowPtr[dx * 4 + 3] = 255;
        }
    }
    return true;
}

std::vector<CellAnalysis> analyzeAllCells(const RgbaBuffer& warpedBoard) {
    std::vector<CellAnalysis> out;
    out.reserve(kBoardSize * kBoardSize);
    if (!warpedBoard.pixels || warpedBoard.width < kBoardSize * 10 || warpedBoard.height < kBoardSize * 10) {
        return out;
    }

    const int cellSize = std::min(warpedBoard.width, warpedBoard.height) / kBoardSize;
    const int pad = static_cast<int>(std::lround(cellSize * 0.12f));
    const int step = std::max(2, cellSize / 20);

    for (int r = 0; r < kBoardSize; ++r) {
        for (int c = 0; c < kBoardSize; ++c) {
            const int x0 = c * cellSize + pad;
            const int x1 = (c + 1) * cellSize - pad;
            const int y0 = r * cellSize + pad;
            const int y1 = (r + 1) * cellSize - pad;
            const int midX = (x0 + x1) / 2;
            const int midY = (y0 + y1) / 2;

            int total = 0, tileCnt = 0, bonusCnt = 0, emptyCnt = 0, badgeCnt = 0, inkCnt = 0;
            int qTile[4] = {0, 0, 0, 0};
            int qTotal[4] = {0, 0, 0, 0};

            for (int y = y0; y < y1; y += step) {
                for (int x = x0; x < x1; x += step) {
                    const PixelClass cls = classifyPixel(warpedBoard.r(x, y), warpedBoard.g(x, y), warpedBoard.b(x, y));
                    const int q = (y >= midY ? 2 : 0) + (x >= midX ? 1 : 0);
                    ++qTotal[q];
                    ++total;
                    switch (cls) {
                        case PixelClass::TileFace:
                            ++tileCnt;
                            ++qTile[q];
                            break;
                        case PixelClass::GlyphInk:
                            ++inkCnt;
                            break;
                        case PixelClass::BonusSquare:
                            ++bonusCnt;
                            break;
                        case PixelClass::FloatingBadge:
                            ++badgeCnt;
                            break;
                        case PixelClass::EmptyBoard:
                            ++emptyCnt;
                            break;
                    }
                }
            }

            const int validSamples = std::max(1, total - badgeCnt);
            CellAnalysis ca;
            ca.row = r;
            ca.col = c;
            ca.tileFaceFraction = static_cast<float>(tileCnt) / validSamples;
            ca.bonusFraction = static_cast<float>(bonusCnt) / validSamples;
            ca.emptyFraction = static_cast<float>(emptyCnt) / validSamples;
            ca.badgeFraction = static_cast<float>(badgeCnt) / std::max(1, total);
            ca.inkRatio = static_cast<float>(inkCnt) / validSamples;
            for (int q = 0; q < 4; ++q) {
                if (static_cast<float>(qTile[q]) / std::max(1, qTotal[q]) >= 0.24f) {
                    ++ca.quadrantsWithTile;
                }
            }
            ca.occupancyConfidence = scoreCellTileConfidence(
                ca.tileFaceFraction, ca.quadrantsWithTile, ca.bonusFraction, ca.emptyFraction, ca.badgeFraction
            );
            ca.isOccupied = ca.occupancyConfidence >= 52 && ca.quadrantsWithTile >= 3;
            ca.isLikelyBlank = ca.isOccupied && ca.inkRatio < 0.032f && ca.occupancyConfidence >= 60;
            out.push_back(ca);
        }
    }
    return out;
}

void adaptiveBinarizeBradley(
    const RgbaBuffer& tileRgba,
    std::vector<uint8_t>& outBinary,
    float sensitivity
) {
    const int w = tileRgba.width;
    const int h = tileRgba.height;
    outBinary.assign(w * h, 255);
    if (!tileRgba.pixels || w <= 0 || h <= 0) return;

    std::vector<float> gray(w * h, 255.0f);
    std::vector<bool> badgeMask(w * h, false);
    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            const uint8_t r = tileRgba.r(x, y);
            const uint8_t g = tileRgba.g(x, y);
            const uint8_t b = tileRgba.b(x, y);
            if (classifyPixel(r, g, b) == PixelClass::FloatingBadge) {
                badgeMask[y * w + x] = true;
                gray[y * w + x] = 240.0f;
            } else {
                gray[y * w + x] = rgbLuma(r, g, b);
            }
        }
    }

    // Integral image of grayscale intensities
    const int iw = w + 1;
    std::vector<double> integral((w + 1) * (h + 1), 0.0);
    for (int y = 1; y <= h; ++y) {
        double rowSum = 0.0;
        for (int x = 1; x <= w; ++x) {
            rowSum += gray[(y - 1) * w + (x - 1)];
            integral[y * iw + x] = integral[(y - 1) * iw + x] + rowSum;
        }
    }

    const int halfWin = std::max(4, std::min(w, h) / 4);
    const double threshMul = 1.0 - static_cast<double>(clampFloat(sensitivity, 0.05f, 0.40f));

    for (int y = 0; y < h; ++y) {
        const int y0 = std::max(0, y - halfWin);
        const int y1 = std::min(h, y + halfWin + 1);
        for (int x = 0; x < w; ++x) {
            if (badgeMask[y * w + x]) {
                outBinary[y * w + x] = 255;
                continue;
            }
            const int x0 = std::max(0, x - halfWin);
            const int x1 = std::min(w, x + halfWin + 1);
            const double sum = integral[y1 * iw + x1] - integral[y0 * iw + x1] -
                               integral[y1 * iw + x0] + integral[y0 * iw + x0];
            const double count = static_cast<double>((x1 - x0) * (y1 - y0));
            const double mean = sum / std::max(1.0, count);
            const float px = gray[y * w + x];
            outBinary[y * w + x] = (px < mean * threshMul && px < 175.0f) ? 0 : 255;
        }
    }
}

bool extractNormalizedGlyph28(const RgbaBuffer& tileRgba, std::vector<uint8_t>& outGlyph28) {
    const int w = tileRgba.width;
    const int h = tileRgba.height;
    outGlyph28.assign(28 * 28, 255);
    if (!tileRgba.pixels || w < 8 || h < 8) return false;

    std::vector<uint8_t> bin;
    adaptiveBinarizeBradley(tileRgba, bin, 0.19f);

    // Connected-component extraction keeping dominant central letter stroke (drops specks & borders)
    std::vector<int> labels(w * h, -1);
    struct Comp {
        int area = 0;
        int minX = 1e6, minY = 1e6, maxX = -1, maxY = -1;
        double sumX = 0.0, sumY = 0.0;
    };
    std::vector<Comp> comps;
    const int dx4[4] = {1, -1, 0, 0};
    const int dy4[4] = {0, 0, 1, -1};

    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            const int idx = y * w + x;
            if (bin[idx] != 0 || labels[idx] >= 0) continue;
            const int id = static_cast<int>(comps.size());
            Comp c;
            std::queue<int> q;
            q.push(idx);
            labels[idx] = id;
            while (!q.empty()) {
                const int cur = q.front();
                q.pop();
                const int cx = cur % w;
                const int cy = cur / w;
                ++c.area;
                c.minX = std::min(c.minX, cx);
                c.minY = std::min(c.minY, cy);
                c.maxX = std::max(c.maxX, cx);
                c.maxY = std::max(c.maxY, cy);
                c.sumX += cx;
                c.sumY += cy;
                for (int d = 0; d < 4; ++d) {
                    const int nx = cx + dx4[d];
                    const int ny = cy + dy4[d];
                    if (nx >= 0 && nx < w && ny >= 0 && ny < h) {
                        const int nIdx = ny * w + nx;
                        if (bin[nIdx] == 0 && labels[nIdx] < 0) {
                            labels[nIdx] = id;
                            q.push(nIdx);
                        }
                    }
                }
            }
            comps.push_back(c);
        }
    }

    if (comps.empty()) return false;

    const float cxMid = w * 0.48f;
    const float cyMid = h * 0.48f;
    int bestId = -1;
    float bestScore = -1.0f;
    for (int i = 0; i < static_cast<int>(comps.size()); ++i) {
        const auto& c = comps[i];
        if (c.area < std::max(6, (w * h) / 180)) continue;
        const float centX = static_cast<float>(c.sumX / c.area);
        const float centY = static_cast<float>(c.sumY / c.area);
        const float dist = std::hypot(centX - cxMid, centY - cyMid) / std::max(1.0f, static_cast<float>(std::min(w, h)));
        // Penalize edge noise & bottom-right subscript digits
        const bool isSubscriptCorner = centX > w * 0.72f && centY > h * 0.72f && c.area < (w * h) / 18;
        if (isSubscriptCorner) continue;
        const float score = static_cast<float>(c.area) * (1.25f - clampFloat(dist, 0.0f, 0.9f));
        if (score > bestScore) {
            bestScore = score;
            bestId = i;
        }
    }

    if (bestId < 0) return false;
    const Comp& best = comps[bestId];
    const int bw = std::max(1, best.maxX - best.minX + 1);
    const int bh = std::max(1, best.maxY - best.minY + 1);
    const float targetInner = 20.0f;
    const float s = targetInner / static_cast<float>(std::max(bw, bh));
    const float dstW = bw * s;
    const float dstH = bh * s;
    const float offX = (28.0f - dstW) * 0.5f;
    const float offY = (28.0f - dstH) * 0.5f;

    for (int dy = 0; dy < 28; ++dy) {
        for (int dx = 0; dx < 28; ++dx) {
            const float sxF = best.minX + (dx + 0.5f - offX) / s - 0.5f;
            const float syF = best.minY + (dy + 0.5f - offY) / s - 0.5f;
            if (sxF < best.minX || sxF > best.maxX || syF < best.minY || syF > best.maxY) {
                outGlyph28[dy * 28 + dx] = 255;
                continue;
            }
            const int sx = clampInt(static_cast<int>(std::lround(sxF)), best.minX, best.maxX);
            const int sy = clampInt(static_cast<int>(std::lround(syF)), best.minY, best.maxY);
            outGlyph28[dy * 28 + dx] = (labels[sy * w + sx] == bestId) ? 0 : 255;
        }
    }
    return true;
}

float computeNcc(const uint8_t* a, const uint8_t* b, int length) {
    if (!a || !b || length <= 0) return 0.0f;
    double meanA = 0.0, meanB = 0.0;
    for (int i = 0; i < length; ++i) {
        meanA += a[i];
        meanB += b[i];
    }
    meanA /= length;
    meanB /= length;

    double num = 0.0, denA = 0.0, denB = 0.0;
    for (int i = 0; i < length; ++i) {
        const double da = a[i] - meanA;
        const double db = b[i] - meanB;
        num += da * db;
        denA += da * da;
        denB += db * db;
    }
    const double denom = std::sqrt(denA * denB);
    return denom < 1e-8 ? 0.0f : static_cast<float>(num / denom);
}

RackSegmentation segmentRackBand(const RgbaBuffer& src, int searchTop, int searchBottom) {
    const double t0 = nowMs();
    RackSegmentation out;
    if (!src.pixels || src.width < 32 || src.height < 32) return out;

    const int safeTop = clampInt(searchTop, 0, src.height - 1);
    const int safeBottom = clampInt(searchBottom, safeTop + 1, src.height);
    const int h = safeBottom - safeTop;
    const int xMargin = static_cast<int>(std::lround(src.width * 0.02f));
    const int xEnd = std::max(xMargin + 1, static_cast<int>(std::lround(src.width * 0.98f)));

    std::vector<float> rowTileRatio(h, 0.0f);
    for (int y = safeTop; y < safeBottom; y += 2) {
        int tilePx = 0, totalPx = 0;
        for (int x = xMargin; x < xEnd; x += 4) {
            if (classifyPixel(src.r(x, y), src.g(x, y), src.b(x, y)) == PixelClass::TileFace) {
                ++tilePx;
            }
            ++totalPx;
        }
        const float ratio = totalPx > 0 ? static_cast<float>(tilePx) / totalPx : 0.0f;
        rowTileRatio[y - safeTop] = ratio;
        if (y - safeTop + 1 < h) rowTileRatio[y - safeTop + 1] = ratio;
    }

    const std::vector<float> smoothed = smooth1D(rowTileRatio, 4);
    int peakRow = -1;
    float peakVal = 0.0f;
    for (int i = 0; i < h; ++i) {
        if (smoothed[i] > peakVal) {
            peakVal = smoothed[i];
            peakRow = i;
        }
    }
    if (peakRow < 0 || peakVal < 0.25f) {
        out.elapsedMs = nowMs() - t0;
        return out;
    }

    const float bandThresh = std::max(0.18f, peakVal * 0.45f);
    int bt = peakRow;
    while (bt > 0 && smoothed[bt] >= bandThresh) --bt;
    int bb = peakRow;
    while (bb < h - 1 && smoothed[bb] >= bandThresh) ++bb;

    const int bandTop = clampInt(safeTop + bt, 0, src.height - 2);
    const int bandBottom = clampInt(safeTop + bb, bandTop + 10, src.height);
    const int bandH = bandBottom - bandTop;

    std::vector<float> colTileRatio(src.width, 0.0f);
    const int yStep = std::max(1, bandH / 24);
    for (int x = 0; x < src.width; ++x) {
        int tilePx = 0, totalPx = 0;
        for (int y = bandTop; y < bandBottom; y += yStep) {
            if (classifyPixel(src.r(x, y), src.g(x, y), src.b(x, y)) == PixelClass::TileFace) {
                ++tilePx;
            }
            ++totalPx;
        }
        colTileRatio[x] = totalPx > 0 ? static_cast<float>(tilePx) / totalPx : 0.0f;
    }

    out.spans = splitWideRackSpans(colTileRatio, xMargin, std::min(src.width - 1, xEnd), 0.30f);
    if (!out.spans.empty()) {
        out.bounds = {
            std::max(0, out.spans.front().start),
            bandTop,
            std::min(src.width, out.spans.back().end),
            bandBottom
        };
        out.confidence = out.spans.size() == kMaxRackTiles ? 94 : clampInt(static_cast<int>(out.spans.size() * 13), 25, 86);
    }
    out.elapsedMs = nowMs() - t0;
    return out;
}

} // namespace tilefinder::cv
