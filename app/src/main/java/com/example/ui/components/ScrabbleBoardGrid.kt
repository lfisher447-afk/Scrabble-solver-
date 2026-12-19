package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BoardCell
import com.example.data.BoardLayout
import com.example.data.BonusType
import com.example.data.GameMode
import com.example.data.PlacedTile
import com.example.data.ScoringEngine
import com.example.ui.theme.BoardBgDark
import com.example.ui.theme.BoardBgLight
import com.example.ui.theme.BoardCellEmptyDark
import com.example.ui.theme.BoardGridLine
import com.example.ui.theme.BonusDLScrabble
import com.example.ui.theme.BonusDLWwf
import com.example.ui.theme.BonusDWScrabble
import com.example.ui.theme.BonusDWWwf
import com.example.ui.theme.BonusStar
import com.example.ui.theme.BonusTLScrabble
import com.example.ui.theme.BonusTLWwf
import com.example.ui.theme.BonusTWScrabble
import com.example.ui.theme.BonusTWWwf
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.TileBevelIvory
import com.example.ui.theme.TileBevelPreview
import com.example.ui.theme.TileFaceIvory
import com.example.ui.theme.TileFacePreview
import com.example.ui.theme.TileTextDark
import com.example.ui.theme.TileTextWildcard

@Composable
fun ScrabbleBoardGrid(
    tiles: Array<Array<BoardCell>>,
    bonusGrid: Array<Array<BonusType>>,
    previewTiles: Map<Pair<Int, Int>, PlacedTile>,
    mode: GameMode,
    showCoordinates: Boolean,
    onCellClick: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    ambiguousCells: Set<Pair<Int, Int>> = emptySet()
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = BoardBgDark,
        tonalElevation = 6.dp,
        shadowElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = Color(0xFF2B3E37),
                shape = RoundedCornerShape(16.dp)
            )
            .testTag("scrabble_board_grid")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(BoardBgLight.copy(alpha = 0.55f), BoardBgDark)
                    )
                )
                .padding(if (showCoordinates) 6.dp else 4.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(1.5.dp)
            ) {
                if (showCoordinates) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(1.5.dp)
                    ) {
                        Spacer(Modifier.width(12.dp))
                        for (c in 0 until BoardLayout.SIZE) {
                            Text(
                                text = (c + 1).toString(),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 7.sp,
                                color = Color(0xFF9AB2A9),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                for (r in 0 until BoardLayout.SIZE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(1.5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showCoordinates) {
                            Text(
                                text = ('A' + r).toString(),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 7.sp,
                                color = Color(0xFF9AB2A9),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(12.dp)
                            )
                        }
                        for (c in 0 until BoardLayout.SIZE) {
                            val cell = tiles[r][c]
                            val bonus = bonusGrid[r][c]
                            val preview = previewTiles[r to c]
                            BoardSquareCell(
                                cell = cell,
                                bonus = bonus,
                                preview = preview,
                                mode = mode,
                                isAmbiguous = (r to c) in ambiguousCells,
                                onClick = { onCellClick(r, c) },
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                            )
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
    isAmbiguous: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isPreview = preview != null
    val hasTile = !cell.isEmpty
    val scale by animateFloatAsState(
        targetValue = if (isPreview) 1.06f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "tile_scale"
    )

    val bgColor = when {
        isPreview -> TileBevelPreview
        hasTile -> TileBevelIvory
        bonus == BonusType.NONE -> BoardCellEmptyDark
        else -> bonusSquareColor(bonus, mode)
    }

    val borderWidth = when {
        isAmbiguous -> 1.8.dp
        isPreview -> 0.9.dp
        else -> 0.4.dp
    }
    val borderColor = when {
        isAmbiguous -> Color(0xFFFFB74D)
        isPreview -> Color(0xFFFFF2B2)
        else -> BoardGridLine
    }

    Box(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(3.dp))
            .background(bgColor)
            .border(
                width = borderWidth,
                color = borderColor,
                shape = RoundedCornerShape(3.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        when {
            isPreview && preview != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 1.dp)
                        .clip(RoundedCornerShape(2.5.dp))
                        .background(TileFacePreview),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = preview.letter.toString(),
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 11.sp,
                        color = if (preview.isBlank) TileTextWildcard else TileTextDark,
                        lineHeight = 11.sp
                    )
                }
            }
            hasTile -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 1.dp)
                        .clip(RoundedCornerShape(2.5.dp))
                        .background(TileFaceIvory),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = cell.letter.toString(),
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = if (cell.isBlank) TileTextWildcard else TileTextDark,
                        lineHeight = 11.sp
                    )
                    if (!cell.isBlank && cell.letter != null) {
                        val pts = ScoringEngine.tileValue(cell.letter, mode)
                        if (pts >= 8) {
                            Text(
                                text = "·",
                                fontSize = 7.sp,
                                fontWeight = FontWeight.Bold,
                                color = TileTextDark.copy(alpha = 0.8f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 1.dp)
                            )
                        }
                    }
                }
            }
            bonus != BonusType.NONE -> {
                Text(
                    text = bonus.label,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (bonus == BonusType.STAR) 11.sp else 7.sp,
                    color = Color.White.copy(alpha = 0.95f),
                    textAlign = TextAlign.Center,
                    lineHeight = 8.sp
                )
            }
        }
    }
}

fun bonusSquareColor(bonus: BonusType, mode: GameMode): Color = when (mode) {
    GameMode.WWF -> when (bonus) {
        BonusType.TW -> BonusTWWwf
        BonusType.DW -> BonusDWWwf
        BonusType.TL -> BonusTLWwf
        BonusType.DL -> BonusDLWwf
        BonusType.STAR -> BonusStar
        BonusType.NONE -> BoardCellEmptyDark
    }
    GameMode.SCRABBLE_US, GameMode.SCRABBLE_UK -> when (bonus) {
        BonusType.TW -> BonusTWScrabble
        BonusType.DW -> BonusDWScrabble
        BonusType.TL -> BonusTLScrabble
        BonusType.DL -> BonusDLScrabble
        BonusType.STAR -> BonusStar
        BonusType.NONE -> BoardCellEmptyDark
    }
}
