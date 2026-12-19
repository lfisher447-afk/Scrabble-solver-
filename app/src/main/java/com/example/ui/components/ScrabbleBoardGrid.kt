package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.BoardCell
import com.example.data.BoardLayout
import com.example.data.BonusType
import com.example.data.Direction
import com.example.data.GameMode
import com.example.data.MoveResult
import com.example.data.PlacedTile
import com.example.data.ScoringEngine
import com.example.ui.theme.AmbiguousAlertBorder
import com.example.ui.theme.BoardBgDark
import com.example.ui.theme.BoardBgLight
import com.example.ui.theme.BoardCellEmptyDark
import com.example.ui.theme.BoardCellEmptyLight
import com.example.ui.theme.BoardCellEmptyWwf
import com.example.ui.theme.BoardFrameRim
import com.example.ui.theme.BoardGridLine
import com.example.ui.theme.BonusDLScrabble
import com.example.ui.theme.BonusDLScrabbleTop
import com.example.ui.theme.BonusDLWwf
import com.example.ui.theme.BonusDLWwfTop
import com.example.ui.theme.BonusDWScrabble
import com.example.ui.theme.BonusDWScrabbleTop
import com.example.ui.theme.BonusDWWwf
import com.example.ui.theme.BonusDWWwfTop
import com.example.ui.theme.BonusStar
import com.example.ui.theme.BonusStarTop
import com.example.ui.theme.BonusTLScrabble
import com.example.ui.theme.BonusTLScrabbleTop
import com.example.ui.theme.BonusTLWwf
import com.example.ui.theme.BonusTLWwfTop
import com.example.ui.theme.BonusTWScrabble
import com.example.ui.theme.BonusTWScrabbleTop
import com.example.ui.theme.BonusTWWwf
import com.example.ui.theme.BonusTWWwfTop
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LastPlayedBorder
import com.example.ui.theme.ScoreBadgeBingo
import com.example.ui.theme.ScoreBadgeBingoTop
import com.example.ui.theme.ScoreBadgeBlue
import com.example.ui.theme.ScoreBadgeBlueTop
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.TileBevelIvory
import com.example.ui.theme.TileBevelPreview
import com.example.ui.theme.TileBorderIvory
import com.example.ui.theme.TileFaceBlank
import com.example.ui.theme.TileFaceIvory
import com.example.ui.theme.TileFaceIvoryTop
import com.example.ui.theme.TileFacePreview
import com.example.ui.theme.TileFacePreviewTop
import com.example.ui.theme.TileTextDark
import com.example.ui.theme.TileTextWildcard
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Authentic, high-craft Scrabble GO 15x15 interactive board clone.
 *
 * Features:
 * - Iconic recessed teal-navy frame with inner bevel & crisp classic slate-ivory cells.
 * - Vibrant TW / DW / TL / DL multiplier tiles with gradients, specular top rim, and vector center Star.
 * - True 3D beveled ivory/maple letter tiles with espresso typography AND point subscripts on all 225 cells.
 * - Luminous golden-amber preview tiles with spring bounce animations.
 * - Signature floating royal-blue (emerald for Bingos) score badge pill anchored to the previewed word.
 * - Last-played emerald glow, active cell selection cursor, and amber scan-verification warning rings.
 * - Optional 1.55x horizontal zoom mode for pixel-precise editing on small phones.
 */
@Composable
fun ScrabbleBoardGrid(
    tiles: Array<Array<BoardCell>>,
    bonusGrid: Array<Array<BonusType>>,
    previewTiles: Map<Pair<Int, Int>, PlacedTile>,
    mode: GameMode,
    showCoordinates: Boolean,
    onCellClick: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    previewMove: MoveResult? = null,
    selectedCell: Pair<Int, Int>? = null,
    lastPlayedCells: Set<Pair<Int, Int>> = emptySet(),
    ambiguousCells: Set<Pair<Int, Int>> = emptySet(),
    isZoomed: Boolean = false
) {
    val density = LocalDensity.current

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = BoardBgDark,
        shadowElevation = 10.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.5.dp,
                color = BoardFrameRim,
                shape = RoundedCornerShape(16.dp)
            )
            .testTag("scrabble_board_grid")
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(BoardBgLight, BoardBgDark)
                    )
                )
                .padding(horizontal = if (showCoordinates) 5.dp else 4.dp, vertical = if (showCoordinates) 5.dp else 4.dp)
        ) {
            val baseWidth = maxWidth
            val targetBoardWidth = if (isZoomed) baseWidth * 1.55f else baseWidth
            val coordRailWidth = if (showCoordinates) 13.dp else 0.dp
            val innerFramePad = 3.dp
            val cellGap = 1.5.dp
            val usableGridWidth = (targetBoardWidth - coordRailWidth - innerFramePad * 2).coerceAtLeast(180.dp)
            val cellSize = ((usableGridWidth - cellGap * (BoardLayout.SIZE - 1)) / BoardLayout.SIZE)

            val scrollModifier = if (isZoomed) {
                Modifier.horizontalScroll(rememberScrollState())
            } else {
                Modifier
            }

            Box(modifier = scrollModifier) {
                Column(modifier = Modifier.width(targetBoardWidth)) {
                    // Top Column Coordinates (1..15)
                    if (showCoordinates) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = coordRailWidth + innerFramePad, end = innerFramePad, bottom = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(cellGap)
                        ) {
                            for (c in 0 until BoardLayout.SIZE) {
                                Text(
                                    text = (c + 1).toString(),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 7.sp,
                                    color = Color(0xFFA7CFD9),
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    modifier = Modifier.width(cellSize)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        // Left Row Coordinates (A..O)
                        if (showCoordinates) {
                            Column(
                                modifier = Modifier
                                    .width(coordRailWidth)
                                    .padding(top = innerFramePad),
                                verticalArrangement = Arrangement.spacedBy(cellGap)
                            ) {
                                for (r in 0 until BoardLayout.SIZE) {
                                    Box(
                                        modifier = Modifier
                                            .width(coordRailWidth)
                                            .height(cellSize),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = ('A' + r).toString(),
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 7.sp,
                                            color = Color(0xFFA7CFD9),
                                            textAlign = TextAlign.Center,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        // Recessed 15x15 Mortar Board + Floating Score Badge Overlay
                        val boardPixelW = (cellSize * BoardLayout.SIZE + cellGap * (BoardLayout.SIZE - 1))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(BoardGridLine)
                                .border(1.dp, Color(0xFF93A3AC), RoundedCornerShape(8.dp))
                                .padding(innerFramePad)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(cellGap)) {
                                for (r in 0 until BoardLayout.SIZE) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(cellGap)) {
                                        for (c in 0 until BoardLayout.SIZE) {
                                            val cell = tiles[r][c]
                                            val bonus = bonusGrid[r][c]
                                            val preview = previewTiles[r to c]
                                            BoardSquareCell(
                                                cell = cell,
                                                bonus = bonus,
                                                preview = preview,
                                                mode = mode,
                                                cellSize = cellSize,
                                                isSelected = selectedCell == (r to c),
                                                isLastPlayed = (r to c) in lastPlayedCells,
                                                isAmbiguous = (r to c) in ambiguousCells,
                                                onClick = { onCellClick(r, c) }
                                            )
                                        }
                                    }
                                }
                            }

                            // Signature Scrabble GO Floating Score Badge Pill anchored to previewed word
                            if (previewMove != null && previewMove.tilesUsed.isNotEmpty()) {
                                val endRow = if (previewMove.direction == Direction.DOWN) {
                                    (previewMove.row + previewMove.word.length - 1).coerceIn(0, BoardLayout.SIZE - 1)
                                } else {
                                    previewMove.row.coerceIn(0, BoardLayout.SIZE - 1)
                                }
                                val endCol = if (previewMove.direction == Direction.ACROSS) {
                                    (previewMove.col + previewMove.word.length - 1).coerceIn(0, BoardLayout.SIZE - 1)
                                } else {
                                    previewMove.col.coerceIn(0, BoardLayout.SIZE - 1)
                                }

                                val stepPx = with(density) { (cellSize + cellGap).toPx() }
                                val badgeW = 30.dp
                                val badgeH = 20.dp
                                val badgeWPx = with(density) { badgeW.toPx() }
                                val badgeHPx = with(density) { badgeH.toPx() }
                                val totalBoardPx = with(density) { boardPixelW.toPx() }

                                val rawX = (endCol + 0.65f) * stepPx
                                val rawY = (endRow + 0.65f) * stepPx
                                val clampedX = rawX.coerceIn(2f, (totalBoardPx - badgeWPx - 2f).coerceAtLeast(2f))
                                val clampedY = rawY.coerceIn(2f, (totalBoardPx - badgeHPx - 2f).coerceAtLeast(2f))

                                Box(
                                    modifier = Modifier
                                        .zIndex(10f)
                                        .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
                                        .shadow(elevation = 6.dp, shape = RoundedCornerShape(10.dp))
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            Brush.verticalGradient(
                                                colors = if (previewMove.isBingo) {
                                                    listOf(ScoreBadgeBingoTop, ScoreBadgeBingo)
                                                } else {
                                                    listOf(ScoreBadgeBlueTop, ScoreBadgeBlue)
                                                }
                                            )
                                        )
                                        .border(1.2.dp, Color.White, RoundedCornerShape(10.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                        .testTag("floating_score_badge"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (previewMove.isBingo) "★${previewMove.score}" else previewMove.score.toString(),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 10.sp,
                                        color = Color.White,
                                        lineHeight = 11.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardSquareCell(
    cell: BoardCell,
    bonus: BonusType,
    preview: PlacedTile?,
    mode: GameMode,
    cellSize: Dp,
    isSelected: Boolean,
    isLastPlayed: Boolean,
    isAmbiguous: Boolean,
    onClick: () -> Unit
) {
    val isPreview = preview != null
    val hasTile = !cell.isEmpty

    val scale by animateFloatAsState(
        targetValue = when {
            isSelected -> 1.12f
            isPreview -> 1.07f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "scrabble_cell_scale"
    )

    val corner = (cellSize * 0.14f).coerceIn(2.5.dp, 5.dp)
    val bevelBottom = (cellSize * 0.085f).coerceIn(1.5.dp, 3.dp)
    val letterSp = (cellSize.value * 0.56f).coerceIn(8f, 20f).sp
    val pointSp = (cellSize.value * 0.25f).coerceIn(4.5f, 9.5f).sp
    val bonusSp = (cellSize.value * 0.30f).coerceIn(5.5f, 10.5f).sp

    val zIndex = when {
        isSelected -> 6f
        isPreview -> 4f
        isAmbiguous -> 3f
        hasTile -> 2f
        else -> 0f
    }

    val ringColor = when {
        isSelected -> Color(0xFF00E5FF)
        isAmbiguous -> AmbiguousAlertBorder
        isPreview -> Color(0xFFFFF8D6)
        isLastPlayed -> LastPlayedBorder
        else -> null
    }
    val ringWidth = when {
        isSelected -> 2.dp
        isAmbiguous -> 1.9.dp
        isLastPlayed -> 1.5.dp
        isPreview -> 1.dp
        else -> 0.dp
    }

    Box(
        modifier = Modifier
            .size(cellSize)
            .zIndex(zIndex)
            .scale(scale)
            .then(
                if (hasTile || isPreview) Modifier.shadow(elevation = if (isPreview) 3.dp else 1.5.dp, shape = RoundedCornerShape(corner))
                else Modifier
            )
            .clip(RoundedCornerShape(corner))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        when {
            isPreview && preview != null -> {
                val pts = if (preview.isBlank) 0 else ScoringEngine.tileValue(preview.letter, mode)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(TileBevelPreview)
                        .padding(bottom = bevelBottom)
                        .clip(RoundedCornerShape(corner))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(TileFacePreviewTop, TileFacePreview)
                            )
                        )
                ) {
                    Text(
                        text = preview.letter.toString(),
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = letterSp,
                        lineHeight = letterSp,
                        color = if (preview.isBlank) TileTextWildcard else TileTextDark,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset(x = if (!preview.isBlank) (-cellSize * 0.05f) else 0.dp, y = (-cellSize * 0.03f))
                    )
                    if (!preview.isBlank) {
                        Text(
                            text = pts.toString(),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = pointSp,
                            lineHeight = pointSp,
                            color = TileTextDark.copy(alpha = 0.85f),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = (cellSize * 0.07f), bottom = (cellSize * 0.03f))
                        )
                    }
                }
            }

            hasTile && cell.letter != null -> {
                val pts = if (cell.isBlank) 0 else ScoringEngine.tileValue(cell.letter, mode)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(TileBevelIvory)
                        .padding(bottom = bevelBottom)
                        .clip(RoundedCornerShape(corner))
                        .background(
                            Brush.verticalGradient(
                                colors = if (cell.isBlank) listOf(TileFaceBlank, TileFaceIvory)
                                else listOf(TileFaceIvoryTop, TileFaceIvory)
                            )
                        )
                        .border(0.4.dp, TileBorderIvory, RoundedCornerShape(corner))
                ) {
                    Text(
                        text = cell.letter.toString(),
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = letterSp,
                        lineHeight = letterSp,
                        color = if (cell.isBlank) TileTextWildcard else TileTextDark,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset(x = if (!cell.isBlank) (-cellSize * 0.05f) else 0.dp, y = (-cellSize * 0.03f))
                    )
                    if (!cell.isBlank) {
                        Text(
                            text = pts.toString(),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = pointSp,
                            lineHeight = pointSp,
                            color = TileTextDark.copy(alpha = 0.78f),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = (cellSize * 0.07f), bottom = (cellSize * 0.03f))
                        )
                    }
                }
            }

            bonus == BonusType.STAR -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(BonusStarTop, BonusStar)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    VectorStarIcon(
                        color = Color.White,
                        modifier = Modifier.size(cellSize * 0.68f)
                    )
                }
            }

            bonus != BonusType.NONE -> {
                val (topColor, bottomColor) = bonusSquareGradient(bonus, mode)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(topColor, bottomColor)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    // Subtle inner highlight square matching classic Scrabble GO tiles
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(0.8.dp)
                            .border(
                                width = 0.4.dp,
                                color = Color.White.copy(alpha = 0.30f),
                                shape = RoundedCornerShape((corner - 0.5.dp).coerceAtLeast(1.dp))
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = bonus.label,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = bonusSp,
                            lineHeight = bonusSp,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
            }

            else -> {
                val baseEmpty = if (mode == GameMode.WWF) BoardCellEmptyWwf else BoardCellEmptyDark
                val topEmpty = if (mode == GameMode.WWF) Color(0xFFEEF1F5) else BoardCellEmptyLight
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(topEmpty, baseEmpty)
                            )
                        )
                )
            }
        }

        // Crisp overlay highlight ring (Selected / Ambiguous / Preview / Last Played)
        if (ringColor != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(ringWidth, ringColor, RoundedCornerShape(corner))
            )
        }

        // Tiny amber dot on top-right corner of ambiguous OCR cells
        if (isAmbiguous) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(1.dp)
                    .size((cellSize * 0.22f).coerceIn(4.dp, 7.dp))
                    .clip(CircleShape)
                    .background(AmbiguousAlertBorder)
                    .border(0.6.dp, Color.Black, CircleShape)
            )
        }
    }
}

@Composable
private fun VectorStarIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val outerR = size.minDimension * 0.48f
        val innerR = outerR * 0.42f
        val path = Path()
        for (i in 0 until 10) {
            val angle = -PI / 2.0 + i * (PI / 5.0)
            val r = if (i % 2 == 0) outerR else innerR
            val x = cx + (cos(angle) * r).toFloat()
            val y = cy + (sin(angle) * r).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path = path, color = color)
    }
}

fun bonusSquareColor(bonus: BonusType, mode: GameMode): Color = bonusSquareGradient(bonus, mode).second

fun bonusSquareGradient(bonus: BonusType, mode: GameMode): Pair<Color, Color> = when (mode) {
    GameMode.WWF -> when (bonus) {
        BonusType.TW -> BonusTWWwfTop to BonusTWWwf
        BonusType.DW -> BonusDWWwfTop to BonusDWWwf
        BonusType.TL -> BonusTLWwfTop to BonusTLWwf
        BonusType.DL -> BonusDLWwfTop to BonusDLWwf
        BonusType.STAR -> BonusStarTop to BonusStar
        BonusType.NONE -> Color(0xFFEEF1F5) to BoardCellEmptyWwf
    }
    GameMode.SCRABBLE_US, GameMode.SCRABBLE_UK -> when (bonus) {
        BonusType.TW -> BonusTWScrabbleTop to BonusTWScrabble
        BonusType.DW -> BonusDWScrabbleTop to BonusDWScrabble
        BonusType.TL -> BonusTLScrabbleTop to BonusTLScrabble
        BonusType.DL -> BonusDLScrabbleTop to BonusDLScrabble
        BonusType.STAR -> BonusStarTop to BonusStar
        BonusType.NONE -> BoardCellEmptyLight to BoardCellEmptyDark
    }
}
