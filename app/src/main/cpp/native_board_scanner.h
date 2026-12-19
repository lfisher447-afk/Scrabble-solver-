#pragma once

#include <array>
#include <cstdint>
#include <string>
#include <vector>

namespace tilefinder::cv {

constexpr int kBoardSize = 15;
constexpr int kMaxRackTiles = 7;
constexpr int kCanonicalWarpSize = 900;
constexpr int kCanonicalCellSize = kCanonicalWarpSize / kBoardSize; // 60 px

enum class PixelClass : uint8_t {
    TileFace = 0,       // Cream / ivory / warm tan / light maple tile face
    GlyphInk = 1,       // Dark printed letter stroke
    FloatingBadge = 2,  // High-sat blue/cyan/violet score badge (e.g. Scrabble GO "10")
    BonusSquare = 3,    // Red/orange TW, pink DW, blue/teal TL/DL
    EmptyBoard = 4      // Neutral muted slate/teal/green/tan empty board square
};

struct Point2f {
    float x = 0.0f;
    float y = 0.0f;
};

struct Quad {
    Point2f tl;
    Point2f tr;
    Point2f br;
    Point2f bl;
};

struct RectI {
    int left = 0;
    int top = 0;
    int right = 0;
    int bottom = 0;
    int width() const { return right - left; }
    int height() const { return bottom - top; }
};

struct IntSpan {
    int start = 0;
    int end = 0;
    int length() const { return end > start ? end - start : 0; }
};

struct GridCandidate {
    RectI rect;
    int confidence = 0; // 0..100
    float hPeriodicity = 0.0f;
    float vPeriodicity = 0.0f;
    double elapsedMs = 0.0;
};

struct CellAnalysis {
    int row = 0;
    int col = 0;
    float tileFaceFraction = 0.0f;
    float bonusFraction = 0.0f;
    float emptyFraction = 0.0f;
    float badgeFraction = 0.0f;
    float inkRatio = 0.0f;
    int quadrantsWithTile = 0;
    int occupancyConfidence = 0; // 0..100
    bool isOccupied = false;
    bool isLikelyBlank = false;
};

struct RackSegmentation {
    RectI bounds;
    std::vector<IntSpan> spans;
    int confidence = 0; // 0..100
    double elapsedMs = 0.0;
};

struct Homography {
    std::array<double, 9> h{}; // Row-major 3x3 mapping (dstX, dstY) -> (srcX, srcY)
    bool valid = false;

    Point2f map(float x, float y) const;
};

struct RgbaBuffer {
    const uint8_t* pixels = nullptr;
    int width = 0;
    int height = 0;
    int strideBytes = 0;

    inline uint8_t r(int x, int y) const { return pixels[y * strideBytes + x * 4 + 0]; }
    inline uint8_t g(int x, int y) const { return pixels[y * strideBytes + x * 4 + 1]; }
    inline uint8_t b(int x, int y) const { return pixels[y * strideBytes + x * 4 + 2]; }
    inline uint8_t a(int x, int y) const { return pixels[y * strideBytes + x * 4 + 3]; }
};

// Core pixel & color-space utilities
float rgbLuma(uint8_t r, uint8_t g, uint8_t b);
float rgbSaturation(uint8_t r, uint8_t g, uint8_t b);
PixelClass classifyPixel(uint8_t r, uint8_t g, uint8_t b);

// Grid localization using Sobel 3x3 directional edges + dual-axis 16-line periodicity
float scoreGridPeriodicity(const std::vector<float>& profile, int start, int end);
std::vector<float> smooth1D(const std::vector<float>& values, int radius);
GridCandidate detectBoardCandidate(const RgbaBuffer& src);

// Exact 4-point DLT homography solver + bilinear perspective warp
Homography computeHomography(const std::array<Point2f, 4>& dst, const std::array<Point2f, 4>& src);
bool warpPerspectiveRgba(
    const RgbaBuffer& src,
    const Quad& srcQuad,
    uint8_t* dstPixels,
    int dstSize,
    int dstStrideBytes
);

// 225-cell occupancy & floating-badge masking
std::vector<CellAnalysis> analyzeAllCells(const RgbaBuffer& warpedBoard);

// Bradley-Roth integral-image adaptive thresholding + 4-connected-component glyph extraction
void adaptiveBinarizeBradley(
    const RgbaBuffer& tileRgba,
    std::vector<uint8_t>& outBinary, // 0 = ink, 255 = background
    float sensitivity = 0.18f
);

bool extractNormalizedGlyph28(
    const RgbaBuffer& tileRgba,
    std::vector<uint8_t>& outGlyph28 // 28x28 grayscale (0 = ink, 255 = white bg)
);

// Normalized Cross-Correlation (NCC) template matcher for fast zero-ML glyph scoring
float computeNcc(const uint8_t* a, const uint8_t* b, int length);

// Dedicated 7-tile rack band isolation & valley splitting
RackSegmentation segmentRackBand(const RgbaBuffer& src, int searchTop, int searchBottom);

const char* engineVersion();

} // namespace tilefinder::cv
