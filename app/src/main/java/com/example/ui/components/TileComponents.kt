package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.GameMode
import com.example.data.ScoringEngine
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalExtendedColors
import com.example.ui.theme.RackSlotRecess
import com.example.ui.theme.RackWoodDark
import com.example.ui.theme.RackWoodLip
import com.example.ui.theme.RackWoodMid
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

@Composable
fun GameModeSegmentedBar(
    selectedMode: GameMode,
    onSelectMode: (GameMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val modes = GameMode.entries
    SingleChoiceSegmentedButtonRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("game_mode_segmented_bar")
    ) {
        modes.forEachIndexed { index, mode ->
            SegmentedButton(
                selected = selectedMode == mode,
                onClick = { onSelectMode(mode) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    activeBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                    inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.testTag("mode_btn_${mode.shortLabel.lowercase()}")
            ) {
                Text(
                    text = when (mode) {
                        GameMode.SCRABBLE_US -> "Scrabble GO"
                        GameMode.SCRABBLE_UK -> "SOWPODS"
                        GameMode.WWF -> "WWF"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun PointBadge(
    points: Int,
    isBingo: Boolean = false,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val bgColor = if (isBingo) ext.validGreenContainer else MaterialTheme.colorScheme.primaryContainer
    val fgColor = if (isBingo) ext.validGreen else MaterialTheme.colorScheme.primary

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (isBingo) {
                Text(
                    text = "BINGO",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.sp,
                    color = fgColor
                )
            }
            Text(
                text = "$points pt",
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = fgColor
            )
        }
    }
}

/**
 * Authentic carved wooden 7-slot Scrabble GO rack tray showing all 7 slots with realistic 3D
 * beveled tiles, point subscripts, empty recessed grooves, and tap-to-swap/edit interaction.
 */
@Composable
fun ScrabbleGoRackTray(
    rack: String,
    mode: GameMode,
    usedPreviewLetters: List<Char> = emptyList(),
    onSlotClick: (slotIndex: Int, currentChar: Char?) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val usedRemaining = usedPreviewLetters.toMutableList()
    val tileUsedFlags = BooleanArray(rack.length) { idx ->
        val ch = rack[idx]
        val matchIdx = usedRemaining.indexOf(ch)
        if (matchIdx >= 0) {
            usedRemaining.removeAt(matchIdx)
            true
        } else {
            false
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = RackWoodDark,
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, RackWoodLip.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
            .testTag("scrabble_go_rack_tray")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(RackWoodMid, RackWoodDark)
                    )
                )
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 7.dp)
            ) {
                val gap = 5.dp
                val slotWidth = ((maxWidth - gap * 6) / 7f).coerceIn(32.dp, 56.dp)
                val slotHeight = (slotWidth * 1.04f).coerceIn(36.dp, 58.dp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (slot in 0 until 7) {
                        val ch = rack.getOrNull(slot)
                        val isUsedInPreview = if (ch != null) tileUsedFlags[slot] else false
                        val tileScale by animateFloatAsState(
                            targetValue = if (isUsedInPreview) 0.92f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            ),
                            label = "rack_tile_scale"
                        )

                        Box(
                            modifier = Modifier
                                .size(width = slotWidth, height = slotHeight)
                                .clip(RoundedCornerShape(8.dp))
                                .background(RackSlotRecess)
                                .border(0.6.dp, RackWoodLip.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                                .clickable { onSlotClick(slot, ch) }
                                .testTag("rack_tray_slot_$slot"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (ch != null) {
                                val isWild = ch == '?' || ch == '*'
                                TactileLetterTile(
                                    letter = if (isWild) ' ' else ch,
                                    mode = mode,
                                    isWildcard = isWild,
                                    isPreview = isUsedInPreview,
                                    size = slotWidth - 2.dp,
                                    modifier = Modifier
                                        .scale(tileScale)
                                        .offset(y = if (isUsedInPreview) (-2).dp else 0.dp)
                                )
                            } else {
                                Text(
                                    text = "·",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 14.sp,
                                    color = RackWoodLip.copy(alpha = 0.35f)
                                )
                            }
                        }
                    }
                }
            }
            // Signature lower beveled wood lip
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(RackWoodLip, RackWoodDark)
                        )
                    )
            )
        }
    }
}

@Composable
fun TactileLetterTile(
    letter: Char,
    mode: GameMode,
    isWildcard: Boolean = false,
    isPreview: Boolean = false,
    size: Dp = 36.dp,
    modifier: Modifier = Modifier
) {
    val topFace = when {
        isPreview -> TileFacePreviewTop
        isWildcard -> TileFaceBlank
        else -> TileFaceIvoryTop
    }
    val bottomFace = when {
        isPreview -> TileFacePreview
        else -> TileFaceIvory
    }
    val bevelColor = if (isPreview) TileBevelPreview else TileBevelIvory
    val textColor = if (isWildcard && !isPreview) TileTextWildcard else TileTextDark
    val pts = if (isWildcard) 0 else ScoringEngine.tileValue(letter, mode)
    val corner = (size * 0.16f).coerceIn(4.dp, 8.dp)
    val bevel = (size * 0.085f).coerceIn(2.dp, 4.dp)

    Box(
        modifier = modifier
            .size(size)
            .shadow(elevation = if (isPreview) 3.dp else 2.dp, shape = RoundedCornerShape(corner))
            .clip(RoundedCornerShape(corner))
            .background(bevelColor)
            .padding(bottom = bevel)
            .clip(RoundedCornerShape(corner))
            .background(Brush.verticalGradient(listOf(topFace, bottomFace)))
            .border(
                width = if (isWildcard) 1.dp else 0.5.dp,
                color = if (isWildcard) TileTextWildcard.copy(alpha = 0.55f) else TileBorderIvory,
                shape = RoundedCornerShape(corner)
            )
    ) {
        if (isWildcard && letter == ' ') {
            Text(
                text = "?",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.44f).sp,
                color = TileTextWildcard.copy(alpha = 0.55f),
                modifier = Modifier.align(Alignment.Center)
            )
        } else {
            Text(
                text = letter.uppercase(),
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = (size.value * 0.52f).sp,
                color = textColor,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(x = if (!isWildcard) (-size * 0.04f) else 0.dp, y = (-size * 0.03f))
            )
            if (!isWildcard && letter.isLetter()) {
                Text(
                    text = pts.toString(),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = (size.value * 0.23f).sp,
                    color = textColor.copy(alpha = 0.80f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = (size * 0.08f), bottom = (size * 0.04f))
                )
            }
        }
    }
}

@Composable
fun EmptyStatePanel(
    icon: ImageVector,
    title: String,
    subtitle: String,
    action: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            action()
        }
    }
}

@Composable
fun CompactStatPill(
    label: String,
    value: String,
    accent: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(accent)
            )
            Spacer(Modifier.width(7.dp))
            Column {
                Text(
                    text = value,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
