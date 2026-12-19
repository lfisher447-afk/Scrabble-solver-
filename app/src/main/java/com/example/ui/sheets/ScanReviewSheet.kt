package com.example.ui.sheets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BoardLayout
import com.example.domain.solver.BoardCellDebug
import com.example.domain.solver.NormalizedPoint
import com.example.domain.solver.NormalizedQuad
import com.example.domain.solver.RackTileDebug
import com.example.domain.solver.ScanDebugData
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalExtendedColors
import kotlin.math.min
import kotlin.math.roundToInt

private enum class ScanReviewTab(val label: String) {
    OVERLAY("Grid & Crop"),
    CROPS("Thumbnails")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScanReviewSheet(
    debugData: ScanDebugData,
    isRescanning: Boolean,
    onRescanWithQuad: (NormalizedQuad) -> Unit,
    onEditBoardCell: (row: Int, col: Int) -> Unit,
    onEditRackSlot: (slotIndex: Int, newLetter: Char?) -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalExtendedColors.current
    var activeTab by remember {
        mutableStateOf(
            if (debugData.alignmentConfidence < 68) ScanReviewTab.OVERLAY else ScanReviewTab.CROPS
        )
    }
    var showDebugOverlay by remember { mutableStateOf(true) }
    var adjustCorners by remember { mutableStateOf(debugData.alignmentConfidence < 72) }
    var quad by remember(debugData.boardQuad) { mutableStateOf(debugData.boardQuad) }
    var editingRackSlot by remember { mutableStateOf<Int?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
                .testTag("scan_review_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Scan Verification",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Verify 15×15 grid alignment & cropped tile reads",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("scan_review_close_button")) {
                    Icon(Icons.Filled.Close, contentDescription = "Close review")
                }
            }

            // Confidence pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ScanMetricPill("GRID", "${debugData.alignmentConfidence}%", debugData.alignmentConfidence >= 70, Modifier.weight(1f))
                ScanMetricPill("RACK", "${debugData.rackConfidence}%", debugData.rackConfidence >= 70, Modifier.weight(1f))
                ScanMetricPill("OVERALL", "${debugData.overallConfidence}%", debugData.overallConfidence >= 75, Modifier.weight(1f))
            }

            // Tab selector
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ScanReviewTab.entries.forEachIndexed { idx, tab ->
                    SegmentedButton(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        shape = SegmentedButtonDefaults.itemShape(idx, ScanReviewTab.entries.size),
                        modifier = Modifier.testTag("scan_tab_${tab.name.lowercase()}")
                    ) {
                        Text(
                            text = if (tab == ScanReviewTab.CROPS) {
                                val amb = debugData.boardCells.count { it.isAmbiguous } +
                                    debugData.rackTiles.count { it.isAmbiguous }
                                if (amb > 0) "Thumbnails ($amb!)" else "Thumbnails"
                            } else tab.label,
                            maxLines = 1
                        )
                    }
                }
            }

            if (isRescanning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            when (activeTab) {
                ScanReviewTab.OVERLAY -> {
                    // Overlay controls row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = showDebugOverlay,
                            onClick = { showDebugOverlay = !showDebugOverlay },
                            label = { Text("15×15 Overlay") },
                            leadingIcon = {
                                Icon(Icons.Filled.GridOn, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("toggle_debug_overlay_chip")
                        )
                        FilterChip(
                            selected = adjustCorners,
                            onClick = {
                                adjustCorners = !adjustCorners
                                if (adjustCorners) showDebugOverlay = true
                            },
                            label = { Text("Drag 4 Corners") },
                            leadingIcon = {
                                Icon(Icons.Filled.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("toggle_manual_crop_chip")
                        )
                        OutlinedButton(
                            onClick = { quad = debugData.boardQuad },
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reset")
                        }
                    }

                    // Interactive screenshot + quad + 15x15 grid overlay
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        val density = LocalDensity.current
                        val containerW = constraints.maxWidth.toFloat()
                        val containerH = constraints.maxHeight.toFloat()
                        val bmp = debugData.sourceBitmap
                        val imgBitmap = remember(bmp) { bmp.asImageBitmap() }

                        val scale = min(containerW / bmp.width.coerceAtLeast(1), containerH / bmp.height.coerceAtLeast(1))
                        val dispW = bmp.width * scale
                        val dispH = bmp.height * scale
                        val offsetX = (containerW - dispW) / 2f
                        val offsetY = (containerH - dispH) / 2f

                        Image(
                            bitmap = imgBitmap,
                            contentDescription = "Scanned game screenshot",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )

                        if (showDebugOverlay) {
                            val gridColor = MaterialTheme.colorScheme.primary
                            val lineColor = Color(0xFF00E5FF)
                            val rackColor = ext.validGreen
                            val amberColor = Color(0xFFFFB74D)

                            Canvas(modifier = Modifier.fillMaxSize()) {
                                fun toScreen(pt: NormalizedPoint): Offset =
                                    Offset(offsetX + pt.x * dispW, offsetY + pt.y * dispH)

                                fun bilerp(u: Float, v: Float): Offset {
                                    val topX = quad.topLeft.x + (quad.topRight.x - quad.topLeft.x) * u
                                    val topY = quad.topLeft.y + (quad.topRight.y - quad.topLeft.y) * u
                                    val botX = quad.bottomLeft.x + (quad.bottomRight.x - quad.bottomLeft.x) * u
                                    val botY = quad.bottomLeft.y + (quad.bottomRight.y - quad.bottomLeft.y) * u
                                    return toScreen(
                                        NormalizedPoint(
                                            topX + (botX - topX) * v,
                                            topY + (botY - topY) * v
                                        )
                                    )
                                }

                                // 15x15 internal grid lines
                                for (i in 1 until BoardLayout.SIZE) {
                                    val frac = i.toFloat() / BoardLayout.SIZE
                                    drawLine(
                                        color = lineColor.copy(alpha = 0.55f),
                                        start = bilerp(frac, 0f),
                                        end = bilerp(frac, 1f),
                                        strokeWidth = 1.2f
                                    )
                                    drawLine(
                                        color = lineColor.copy(alpha = 0.55f),
                                        start = bilerp(0f, frac),
                                        end = bilerp(1f, frac),
                                        strokeWidth = 1.2f
                                    )
                                }

                                // Highlight occupied & ambiguous cell centers
                                for (cell in debugData.boardCells) {
                                    val u = (cell.col + 0.5f) / BoardLayout.SIZE
                                    val v = (cell.row + 0.5f) / BoardLayout.SIZE
                                    val pt = bilerp(u, v)
                                    drawCircle(
                                        color = if (cell.isAmbiguous) amberColor else gridColor,
                                        radius = if (cell.isAmbiguous) 6f else 4f,
                                        center = pt
                                    )
                                }

                                // Outer detected board quad
                                val tl = toScreen(quad.topLeft)
                                val tr = toScreen(quad.topRight)
                                val br = toScreen(quad.bottomRight)
                                val bl = toScreen(quad.bottomLeft)
                                val borderPath = Path().apply {
                                    moveTo(tl.x, tl.y)
                                    lineTo(tr.x, tr.y)
                                    lineTo(br.x, br.y)
                                    lineTo(bl.x, bl.y)
                                    close()
                                }
                                drawPath(
                                    path = borderPath,
                                    color = lineColor,
                                    style = Stroke(width = 3.5f)
                                )

                                // Detected rack bounding box
                                debugData.rackBounds?.let { rb ->
                                    val rx = offsetX + (rb.left.toFloat() / bmp.width) * dispW
                                    val ry = offsetY + (rb.top.toFloat() / bmp.height) * dispH
                                    val rw = (rb.width().toFloat() / bmp.width) * dispW
                                    val rh = (rb.height().toFloat() / bmp.height) * dispH
                                    drawRect(
                                        color = rackColor,
                                        topLeft = Offset(rx, ry),
                                        size = Size(rw, rh),
                                        style = Stroke(width = 3.5f)
                                    )
                                }
                            }
                        }

                        // Draggable 4-corner handles (48.dp touch targets)
                        if (adjustCorners) {
                            val handleSizePx = with(density) { 48.dp.toPx() }
                            val corners = listOf(
                                Triple("TL", quad.topLeft) { np: NormalizedPoint -> quad = quad.copy(topLeft = np) },
                                Triple("TR", quad.topRight) { np: NormalizedPoint -> quad = quad.copy(topRight = np) },
                                Triple("BR", quad.bottomRight) { np: NormalizedPoint -> quad = quad.copy(bottomRight = np) },
                                Triple("BL", quad.bottomLeft) { np: NormalizedPoint -> quad = quad.copy(bottomLeft = np) }
                            )
                            corners.forEach { (label, pt, updater) ->
                                val px = offsetX + pt.x * dispW - handleSizePx / 2f
                                val py = offsetY + pt.y * dispH - handleSizePx / 2f
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .offset { IntOffset(px.roundToInt(), py.roundToInt()) }
                                        .size(48.dp)
                                        .pointerInput(label, dispW, dispH) {
                                            detectDragGestures { change, dragAmount ->
                                                change.consume()
                                                val dx = dragAmount.x / dispW.coerceAtLeast(1f)
                                                val dy = dragAmount.y / dispH.coerceAtLeast(1f)
                                                val cur = when (label) {
                                                    "TL" -> quad.topLeft
                                                    "TR" -> quad.topRight
                                                    "BR" -> quad.bottomRight
                                                    else -> quad.bottomLeft
                                                }
                                                updater(NormalizedPoint(cur.x + dx, cur.y + dy).clamped())
                                            }
                                        }
                                        .testTag("corner_handle_$label"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF00E5FF))
                                            .border(2.dp, Color.Black, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 8.sp,
                                            color = Color.Black
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Action row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onRescanWithQuad(quad) },
                            enabled = !isRescanning,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("rescan_manual_quad_button")
                        ) {
                            Icon(Icons.Filled.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Re-Scan with Crop", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Done")
                        }
                    }
                }

                ScanReviewTab.CROPS -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Rack Thumbnails
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "SLICED RACK TILES (${debugData.rackTiles.size})",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    letterSpacing = 1.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (debugData.rackTiles.isEmpty()) {
                                    Text(
                                        text = "No rack strip isolated below the detected board. Switch to Grid & Crop to adjust the board bottom edge.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        debugData.rackTiles.forEach { rt ->
                                            RackThumbCard(
                                                tile = rt,
                                                selected = editingRackSlot == rt.slotIndex,
                                                onClick = { editingRackSlot = if (editingRackSlot == rt.slotIndex) null else rt.slotIndex }
                                            )
                                        }
                                    }

                                    // Inline letter editor for tapped rack tile
                                    editingRackSlot?.let { slot ->
                                        Text(
                                            text = "Set Rack Slot #${slot + 1}:",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            (('A'..'Z') + '?').forEach { ch ->
                                                Surface(
                                                    onClick = {
                                                        onEditRackSlot(slot, ch)
                                                        editingRackSlot = null
                                                    },
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .size(36.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Text(
                                                            text = ch.toString(),
                                                            fontFamily = JetBrainsMonoFontFamily,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 13.sp
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Board Cell Thumbnails
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val ambiguousCount = debugData.boardCells.count { it.isAmbiguous }
                                Text(
                                    text = "BOARD CELL CROPS (${debugData.boardCells.size}" +
                                        if (ambiguousCount > 0) " · $ambiguousCount TO VERIFY)" else ")",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    letterSpacing = 1.sp,
                                    color = if (ambiguousCount > 0) Color(0xFFFFB74D) else MaterialTheme.colorScheme.primary
                                )
                                if (debugData.boardCells.isEmpty()) {
                                    Text(
                                        text = "No cream/tan board tiles detected inside the grid. Open Grid & Crop to verify the 15×15 box aligns tightly with the board.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        // Show ambiguous cells first so user fixes them immediately
                                        val ordered = debugData.boardCells.sortedWith(
                                            compareByDescending<BoardCellDebug> { it.isAmbiguous }
                                                .thenBy { it.row }
                                                .thenBy { it.col }
                                        )
                                        ordered.forEach { cell ->
                                            BoardCellThumbCard(
                                                cell = cell,
                                                onClick = { onEditBoardCell(cell.row, cell.col) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (debugData.debugLogSummary.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("scan_debug_log_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "DEBUG LOG (BOARD RECT & RACK SPANS)",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        letterSpacing = 0.8.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = debugData.debugLogSummary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        lineHeight = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("scan_review_done_button")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Apply & View Moves", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanMetricPill(label: String, value: String, isGood: Boolean, modifier: Modifier = Modifier) {
    val ext = LocalExtendedColors.current
    val bg = if (isGood) ext.validGreenContainer else MaterialTheme.colorScheme.primaryContainer
    val fg = if (isGood) ext.validGreen else MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 9.sp,
                color = fg.copy(alpha = 0.85f)
            )
            Text(
                text = value,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = fg
            )
        }
    }
}

@Composable
private fun RackThumbCard(
    tile: RackTileDebug,
    selected: Boolean,
    onClick: () -> Unit
) {
    val borderColor = when {
        selected -> MaterialTheme.colorScheme.primary
        tile.isAmbiguous -> Color(0xFFFFB74D)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val bmp = remember(tile.cropBitmap) { tile.cropBitmap.asImageBitmap() }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .width(56.dp)
            .border(if (selected || tile.isAmbiguous) 2.dp else 1.dp, borderColor, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag("rack_thumb_${tile.slotIndex}")
    ) {
        Column(
            modifier = Modifier.padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Image(
                bitmap = bmp,
                contentDescription = "Rack tile ${tile.slotIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(6.dp))
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = tile.letter?.toString() ?: "?",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.sp,
                    color = if (tile.isAmbiguous) Color(0xFFFFB74D) else MaterialTheme.colorScheme.onSurface
                )
                if (tile.isAmbiguous) {
                    Icon(
                        imageVector = Icons.Filled.WarningAmber,
                        contentDescription = "Needs verification",
                        tint = Color(0xFFFFB74D),
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
            Text(
                text = "${tile.confidence}%",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BoardCellThumbCard(
    cell: BoardCellDebug,
    onClick: () -> Unit
) {
    val bmp = remember(cell.cropBitmap) { cell.cropBitmap.asImageBitmap() }
    val borderColor = if (cell.isAmbiguous) Color(0xFFFFB74D) else MaterialTheme.colorScheme.outlineVariant
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .width(64.dp)
            .border(if (cell.isAmbiguous) 2.dp else 1.dp, borderColor, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag("board_cell_thumb_${cell.coordinateLabel}")
    ) {
        Column(
            modifier = Modifier.padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = cell.coordinateLabel,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 9.sp,
                color = if (cell.isAmbiguous) Color(0xFFFFB74D) else MaterialTheme.colorScheme.primary
            )
            Image(
                bitmap = bmp,
                contentDescription = "Board cell ${cell.coordinateLabel}",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(6.dp))
            )
            Text(
                text = cell.letter?.toString() ?: "Tap",
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                color = if (cell.isAmbiguous) Color(0xFFFFB74D) else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
