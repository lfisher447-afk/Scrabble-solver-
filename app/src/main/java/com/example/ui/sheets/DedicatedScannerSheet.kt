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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.BoardLayout
import com.example.domain.solver.AmbiguousCellSuggestion
import com.example.domain.solver.BoardCellDebug
import com.example.domain.solver.NativeBoardScanner
import com.example.domain.solver.NormalizedPoint
import com.example.domain.solver.NormalizedQuad
import com.example.domain.solver.RackTileDebug
import com.example.domain.solver.ScanDebugData
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalExtendedColors
import com.example.ui.theme.SpaceGroteskFontFamily
import kotlin.math.min
import kotlin.math.roundToInt

private enum class ScannerStudioTab(val label: String) {
    OVERLAY("Crop"),
    WARPED("Warped"),
    TILES("Tiles"),
    TELEMETRY("Engine")
}

/**
 * Dedicated full-screen Scrabble Board Scanner Studio powered by the hybrid C++17 Native CV /
 * Kotlin CV v2.0 pipeline (Sobel 3x3 + DLT Homography + Bradley-Roth + Valley Rack Slicer +
 * NWL2023 Crossword Sanity Checker).
 *
 * Uses zero-permission Android Photo Picker supplied via [onPickScreenshot].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DedicatedScannerDialog(
    debugData: ScanDebugData?,
    isScanning: Boolean,
    statusMessage: String?,
    onPickScreenshot: () -> Unit,
    onRescanWithQuad: (NormalizedQuad) -> Unit,
    onApplyCellSuggestion: (row: Int, col: Int, letter: Char) -> Unit,
    onEditBoardCell: (row: Int, col: Int) -> Unit,
    onEditRackSlot: (slotIndex: Int, newLetter: Char?) -> Unit,
    onApplyAndClose: () -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalExtendedColors.current
    var activeTab by remember(debugData == null) {
        mutableStateOf(
            when {
                debugData == null -> ScannerStudioTab.OVERLAY
                debugData.alignmentConfidence < 70 -> ScannerStudioTab.OVERLAY
                debugData.boardCells.any { it.isAmbiguous } || debugData.rackTiles.any { it.isAmbiguous } -> ScannerStudioTab.TILES
                else -> ScannerStudioTab.WARPED
            }
        )
    }
    var showGridOverlay by remember { mutableStateOf(true) }
    var showWarpedGrid by remember { mutableStateOf(true) }
    var adjustCorners by remember(debugData?.alignmentConfidence) {
        mutableStateOf((debugData?.alignmentConfidence ?: 100) < 76)
    }
    var quad by remember(debugData?.boardQuad) {
        mutableStateOf(debugData?.boardQuad ?: NormalizedQuad.fromRect(20, 200, 980, 1160, 1000, 2000))
    }
    var editingRackSlot by remember { mutableStateOf<Int?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A111A))
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag("dedicated_scanner_studio"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Studio header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Board Scanner",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 22.sp,
                            color = Color.White
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (NativeBoardScanner.isNativeLoaded) Color(0xFF0D47A1) else Color(0xFF1F3A4D)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Memory,
                                    contentDescription = null,
                                    tint = Color(0xFF80D8FF),
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = debugData?.engineLabel ?: NativeBoardScanner.engineLabel,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    color = Color(0xFF80D8FF)
                                )
                            }
                        }
                    }
                    Text(
                        text = "Sobel 15×15 · DLT Warp · Bradley Threshold · NWL2023 Check",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = Color(0xFF90A4AE),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onPickScreenshot,
                    modifier = Modifier.testTag("studio_pick_screenshot_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.AddPhotoAlternate,
                        contentDescription = "Choose screenshot",
                        tint = Color(0xFF00E5FF)
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("studio_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close board scanner",
                        tint = Color.White
                    )
                }
            }

            if (isScanning) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF132234),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = Color(0xFF00E5FF)
                        )
                        Text(
                            text = statusMessage ?: "Running CV pipeline & NWL2023 verification…",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = Color(0xFFB3E5FC)
                        )
                    }
                }
            }

            if (debugData == null) {
                // Dedicated empty studio welcome state
                StudioEmptyState(
                    onPickScreenshot = onPickScreenshot,
                    modifier = Modifier.weight(1f)
                )
            } else {
                // Confidence KPI bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioMetricPill("GRID", "${debugData.alignmentConfidence}%", debugData.alignmentConfidence >= 72, Modifier.weight(1f))
                    StudioMetricPill("RACK", "${debugData.rackConfidence}%", debugData.rackConfidence >= 72, Modifier.weight(1f))
                    StudioMetricPill("OVERALL", "${debugData.overallConfidence}%", debugData.overallConfidence >= 76, Modifier.weight(1f))
                    val ambCount = debugData.boardCells.count { it.isAmbiguous } + debugData.rackTiles.count { it.isAmbiguous }
                    StudioMetricPill("CHECK", if (ambCount == 0) "OK" else "$ambCount!", ambCount == 0, Modifier.weight(1f))
                }

                // Studio tab bar
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ScannerStudioTab.entries.forEachIndexed { idx, tab ->
                        val ambCount = debugData.boardCells.count { it.isAmbiguous } + debugData.rackTiles.count { it.isAmbiguous }
                        SegmentedButton(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            shape = SegmentedButtonDefaults.itemShape(idx, ScannerStudioTab.entries.size),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = Color(0xFF00E5FF).copy(alpha = 0.22f),
                                activeContentColor = Color(0xFF80E5FF),
                                inactiveContainerColor = Color(0xFF121D2A),
                                inactiveContentColor = Color(0xFF90A4AE)
                            ),
                            modifier = Modifier.testTag("studio_tab_${tab.name.lowercase()}")
                        ) {
                            Text(
                                text = if (tab == ScannerStudioTab.TILES && ambCount > 0) "Tiles ($ambCount)" else tab.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }

                when (activeTab) {
                    ScannerStudioTab.OVERLAY -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = showGridOverlay,
                                onClick = { showGridOverlay = !showGridOverlay },
                                label = { Text("15×15 Grid", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Filled.GridOn, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                modifier = Modifier.testTag("studio_toggle_grid")
                            )
                            FilterChip(
                                selected = adjustCorners,
                                onClick = {
                                    adjustCorners = !adjustCorners
                                    if (adjustCorners) showGridOverlay = true
                                },
                                label = { Text("Drag 4 Corners", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Filled.Crop, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                modifier = Modifier.testTag("studio_toggle_corners")
                            )
                            OutlinedButton(
                                onClick = { quad = debugData.boardQuad },
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reset", fontSize = 12.sp)
                            }
                        }

                        // Interactive screenshot with cyan perspective quad & 4-corner handles
                        BoxWithConstraints(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.Black)
                                .border(1.dp, Color(0xFF1F3246), RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            val density = LocalDensity.current
                            val cw = constraints.maxWidth.toFloat()
                            val ch = constraints.maxHeight.toFloat()
                            val bmp = debugData.sourceBitmap
                            val imgBmp = remember(bmp) { bmp.asImageBitmap() }
                            val scale = min(cw / bmp.width.coerceAtLeast(1), ch / bmp.height.coerceAtLeast(1))
                            val dispW = bmp.width * scale
                            val dispH = bmp.height * scale
                            val ox = (cw - dispW) / 2f
                            val oy = (ch - dispH) / 2f

                            Image(
                                bitmap = imgBmp,
                                contentDescription = "Scrabble screenshot for crop alignment",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )

                            if (showGridOverlay) {
                                val cyan = Color(0xFF00E5FF)
                                val rackGreen = ext.validGreen
                                val amber = Color(0xFFFFB74D)
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    fun toScr(pt: NormalizedPoint) = Offset(ox + pt.x * dispW, oy + pt.y * dispH)
                                    fun bilerp(u: Float, v: Float): Offset {
                                        val tx = quad.topLeft.x + (quad.topRight.x - quad.topLeft.x) * u
                                        val ty = quad.topLeft.y + (quad.topRight.y - quad.topLeft.y) * u
                                        val bx = quad.bottomLeft.x + (quad.bottomRight.x - quad.bottomLeft.x) * u
                                        val by = quad.bottomLeft.y + (quad.bottomRight.y - quad.bottomLeft.y) * u
                                        return toScr(NormalizedPoint(tx + (bx - tx) * v, ty + (by - ty) * v))
                                    }
                                    for (i in 1 until BoardLayout.SIZE) {
                                        val f = i.toFloat() / BoardLayout.SIZE
                                        drawLine(cyan.copy(alpha = 0.55f), bilerp(f, 0f), bilerp(f, 1f), strokeWidth = 1.2f)
                                        drawLine(cyan.copy(alpha = 0.55f), bilerp(0f, f), bilerp(1f, f), strokeWidth = 1.2f)
                                    }
                                    for (cell in debugData.boardCells) {
                                        val pt = bilerp((cell.col + 0.5f) / BoardLayout.SIZE, (cell.row + 0.5f) / BoardLayout.SIZE)
                                        drawCircle(
                                            color = if (cell.isAmbiguous) amber else Color(0xFF00E676),
                                            radius = if (cell.isAmbiguous) 6.5f else 4f,
                                            center = pt
                                        )
                                    }
                                    val path = Path().apply {
                                        val tl = toScr(quad.topLeft)
                                        val tr = toScr(quad.topRight)
                                        val br = toScr(quad.bottomRight)
                                        val bl = toScr(quad.bottomLeft)
                                        moveTo(tl.x, tl.y)
                                        lineTo(tr.x, tr.y)
                                        lineTo(br.x, br.y)
                                        lineTo(bl.x, bl.y)
                                        close()
                                    }
                                    drawPath(path, cyan, style = Stroke(width = 3.5f))
                                    debugData.rackBounds?.let { rb ->
                                        drawRect(
                                            color = rackGreen,
                                            topLeft = Offset(ox + rb.left.toFloat() / bmp.width * dispW, oy + rb.top.toFloat() / bmp.height * dispH),
                                            size = Size(rb.width().toFloat() / bmp.width * dispW, rb.height().toFloat() / bmp.height * dispH),
                                            style = Stroke(width = 3.5f)
                                        )
                                    }
                                }
                            }

                            if (adjustCorners) {
                                val handlePx = with(density) { 48.dp.toPx() }
                                val corners = listOf(
                                    "TL" to quad.topLeft,
                                    "TR" to quad.topRight,
                                    "BR" to quad.bottomRight,
                                    "BL" to quad.bottomLeft
                                )
                                corners.forEach { (label, pt) ->
                                    val px = ox + pt.x * dispW - handlePx / 2f
                                    val py = oy + pt.y * dispH - handlePx / 2f
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .offset { IntOffset(px.roundToInt(), py.roundToInt()) }
                                            .size(48.dp)
                                            .pointerInput(label, dispW, dispH) {
                                                detectDragGestures { change, drag ->
                                                    change.consume()
                                                    val dx = drag.x / dispW.coerceAtLeast(1f)
                                                    val dy = drag.y / dispH.coerceAtLeast(1f)
                                                    quad = when (label) {
                                                        "TL" -> quad.copy(topLeft = NormalizedPoint(quad.topLeft.x + dx, quad.topLeft.y + dy).clamped())
                                                        "TR" -> quad.copy(topRight = NormalizedPoint(quad.topRight.x + dx, quad.topRight.y + dy).clamped())
                                                        "BR" -> quad.copy(bottomRight = NormalizedPoint(quad.bottomRight.x + dx, quad.bottomRight.y + dy).clamped())
                                                        else -> quad.copy(bottomLeft = NormalizedPoint(quad.bottomLeft.x + dx, quad.bottomLeft.y + dy).clamped())
                                                    }
                                                }
                                            }
                                            .testTag("studio_corner_$label"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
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

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onRescanWithQuad(quad) },
                                enabled = !isScanning,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00B8D4), contentColor = Color.Black),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("studio_rescan_button")
                            ) {
                                Icon(Icons.Filled.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Re-Scan Crop", fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = onApplyAndClose,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("studio_apply_button")
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Solve", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    ScannerStudioTab.WARPED -> {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Filled.Transform, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(16.dp))
                                    Text(
                                        text = "Perspective-Corrected 900×900 Board",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = Color(0xFFB3E5FC)
                                    )
                                }
                                FilterChip(
                                    selected = showWarpedGrid,
                                    onClick = { showWarpedGrid = !showWarpedGrid },
                                    label = { Text("Slice Lines", fontSize = 11.sp) }
                                )
                            }

                            val warped = debugData.warpedBoardPreview
                            if (warped != null) {
                                val warpedImg = remember(warped) { warped.asImageBitmap() }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .border(1.5.dp, Color(0xFF00E5FF).copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                                ) {
                                    Image(
                                        bitmap = warpedImg,
                                        contentDescription = "Canonical warped 15x15 Scrabble board",
                                        contentScale = ContentScale.FillBounds,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (showWarpedGrid) {
                                        Canvas(modifier = Modifier.fillMaxSize()) {
                                            val stepX = size.width / BoardLayout.SIZE
                                            val stepY = size.height / BoardLayout.SIZE
                                            for (i in 1 until BoardLayout.SIZE) {
                                                drawLine(Color(0x9900E5FF), Offset(i * stepX, 0f), Offset(i * stepX, size.height), strokeWidth = 1.2f)
                                                drawLine(Color(0x9900E5FF), Offset(0f, i * stepY), Offset(size.width, i * stepY), strokeWidth = 1.2f)
                                            }
                                            for (cell in debugData.boardCells) {
                                                val cx = (cell.col + 0.5f) * stepX
                                                val cy = (cell.row + 0.5f) * stepY
                                                drawCircle(
                                                    color = if (cell.isAmbiguous) Color(0xFFFFB74D) else Color(0xFF00E676),
                                                    radius = 5.5f,
                                                    center = Offset(cx, cy)
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = "Re-scan to generate the canonical warped preview.",
                                    color = Color(0xFF90A4AE),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }

                            Text(
                                text = "Every cyan line should land squarely between tiles. Green dots = confident tile reads; amber dots = tap in Tiles tab to verify.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF90A4AE),
                                textAlign = TextAlign.Center
                            )
                        }

                        Button(
                            onClick = onApplyAndClose,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Apply & Solve with NWL2023", fontWeight = FontWeight.Bold)
                        }
                    }

                    ScannerStudioTab.TILES -> {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // NWL2023 quick-fix cards for ambiguous cells with crossword matches
                            val suggestions = debugData.suggestedBoardFixes.values.toList()
                            if (suggestions.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color(0xFF1E2914),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, Color(0xFFFFB74D).copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Icon(Icons.Filled.AutoFixHigh, contentDescription = null, tint = Color(0xFFFFD54F), modifier = Modifier.size(16.dp))
                                            Text(
                                                text = "NWL2023 AUTO-SUGGESTIONS",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp,
                                                letterSpacing = 0.8.sp,
                                                color = Color(0xFFFFD54F)
                                            )
                                        }
                                        suggestions.forEach { sug ->
                                            SuggestionFixRow(
                                                suggestion = sug,
                                                onPickLetter = { ch -> onApplyCellSuggestion(sug.row, sug.col, ch) }
                                            )
                                        }
                                    }
                                }
                            }

                            // Sliced Rack Tiles
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFF121D2A),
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
                                        letterSpacing = 0.8.sp,
                                        color = Color(0xFF00E5FF)
                                    )
                                    if (debugData.rackTiles.isEmpty()) {
                                        Text(
                                            text = "No rack found below the board. Adjust bottom edge in Crop tab.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color(0xFF90A4AE)
                                        )
                                    } else {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            debugData.rackTiles.forEach { rt ->
                                                StudioRackThumb(
                                                    tile = rt,
                                                    selected = editingRackSlot == rt.slotIndex,
                                                    onClick = { editingRackSlot = if (editingRackSlot == rt.slotIndex) null else rt.slotIndex }
                                                )
                                            }
                                        }
                                        editingRackSlot?.let { slot ->
                                            Text(
                                                text = "Replace Rack Slot #${slot + 1}:",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 11.sp,
                                                color = Color(0xFF80D8FF)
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
                                                        color = Color(0xFF1D2D3E),
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .size(36.dp)
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Text(
                                                                text = ch.toString(),
                                                                fontFamily = JetBrainsMonoFontFamily,
                                                                fontWeight = FontWeight.Bold,
                                                                color = Color.White
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Board Cell Crops
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFF121D2A),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val amb = debugData.boardCells.count { it.isAmbiguous }
                                    Text(
                                        text = "BOARD TILE CROPS (${debugData.boardCells.size}" +
                                            if (amb > 0) " · $amb TO CHECK)" else ")",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        letterSpacing = 0.8.sp,
                                        color = if (amb > 0) Color(0xFFFFB74D) else Color(0xFF00E5FF)
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val ordered = debugData.boardCells.sortedWith(
                                            compareByDescending<BoardCellDebug> { it.isAmbiguous }
                                                .thenBy { it.row }
                                                .thenBy { it.col }
                                        )
                                        ordered.forEach { cell ->
                                            StudioCellThumb(cell = cell, onClick = { onEditBoardCell(cell.row, cell.col) })
                                        }
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = onApplyAndClose,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Apply & View NWL2023 Moves", fontWeight = FontWeight.Bold)
                        }
                    }

                    ScannerStudioTab.TELEMETRY -> {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFF121D2A),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Filled.Speed, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(18.dp))
                                        Text(
                                            text = "PIPELINE TELEMETRY",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = Color(0xFF00E5FF)
                                        )
                                    }
                                    Text(
                                        text = debugData.engineVersion,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 11.sp,
                                        color = Color.White
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    debugData.stageTimingsMs.forEach { (stage, ms) ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(text = stage, fontSize = 12.sp, color = Color(0xFFB0BEC5))
                                            Text(
                                                text = "${ms} ms",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = Color(0xFF80D8FF)
                                            )
                                        }
                                    }
                                    val totalMs = debugData.stageTimingsMs.values.sum()
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Total CV + OCR Time", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White)
                                        Text(
                                            text = "$totalMs ms",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 12.sp,
                                            color = ext.validGreen
                                        )
                                    }
                                }
                            }

                            if (debugData.debugLogSummary.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color(0xFF121D2A),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "RAW CV DIAGNOSTICS",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp,
                                            color = Color(0xFF90A4AE)
                                        )
                                        Text(
                                            text = debugData.debugLogSummary,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            lineHeight = 14.sp,
                                            color = Color(0xFFCFD8DC)
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFF10253A),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Native C++17 Status: " + if (NativeBoardScanner.isNativeLoaded) {
                                        "ACTIVE — running compiled libtilefinder_scanner.so (Sobel 3×3, DLT homography warp, Bradley integral-image threshold, 4-CC 28×28 glyph extractor, valley rack splitter)."
                                    } else {
                                        "FALLBACK — running matching Kotlin CV v2.0 engine. Release APK builds compiled with NDK/CMake automatically activate libtilefinder_scanner.so."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFB3E5FC),
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        Button(
                            onClick = onApplyAndClose,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text("Back to Solver Board", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioEmptyState(
    onPickScreenshot: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF12273B))
                .border(1.5.dp, Color(0xFF00E5FF).copy(alpha = 0.5f), RoundedCornerShape(24.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.CenterFocusStrong,
                contentDescription = null,
                tint = Color(0xFF00E5FF),
                modifier = Modifier.size(40.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Ready to Scan a Game Board",
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            color = Color.White,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Select any Scrabble GO, Classic, or Words With Friends screenshot. Our hybrid C++17 / Kotlin CV pipeline detects the 15×15 grid, perspective-warps it to 900×900, masks floating score badges, slices all 7 rack tiles, and validates ambiguous letters with NWL2023.",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF90A4AE),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(22.dp))
        Button(
            onClick = onPickScreenshot,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF), contentColor = Color.Black),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .height(52.dp)
                .testTag("studio_empty_pick_button")
        ) {
            Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Choose Screenshot", fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun StudioMetricPill(label: String, value: String, isGood: Boolean, modifier: Modifier = Modifier) {
    val bg = if (isGood) Color(0xFF123026) else Color(0xFF332613)
    val fg = if (isGood) Color(0xFF69F0AE) else Color(0xFFFFB74D)
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, fontFamily = JetBrainsMonoFontFamily, fontSize = 9.sp, color = fg.copy(alpha = 0.8f))
            Text(value, fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, color = fg)
        }
    }
}

@Composable
private fun SuggestionFixRow(
    suggestion: AmbiguousCellSuggestion,
    onPickLetter: (Char) -> Unit
) {
    val coord = "${'A' + suggestion.row}${suggestion.col + 1}"
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.width(88.dp)) {
            Text(
                text = coord,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = Color(0xFFFFD54F)
            )
            Text(
                text = suggestion.contextWord,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                color = Color(0xFFCFD8DC)
            )
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            suggestion.suggestedLetters.forEach { ch ->
                Surface(
                    onClick = { onPickLetter(ch) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (ch == suggestion.currentLetter) Color(0xFF2E7D32) else Color(0xFF3E4A24),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(36.dp)
                        .width(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = ch.toString(),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioRackThumb(tile: RackTileDebug, selected: Boolean, onClick: () -> Unit) {
    val bmp = remember(tile.cropBitmap) { tile.cropBitmap.asImageBitmap() }
    val borderColor = when {
        selected -> Color(0xFF00E5FF)
        tile.isAmbiguous -> Color(0xFFFFB74D)
        else -> Color(0xFF2A3E52)
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFF1A2838),
        modifier = Modifier
            .width(56.dp)
            .border(if (selected || tile.isAmbiguous) 2.dp else 1.dp, borderColor, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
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
                    .height(42.dp)
                    .clip(RoundedCornerShape(6.dp))
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = tile.letter?.toString() ?: "?",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.sp,
                    color = if (tile.isAmbiguous) Color(0xFFFFB74D) else Color.White
                )
                if (tile.isAmbiguous) {
                    Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = Color(0xFFFFB74D), modifier = Modifier.size(11.dp))
                }
            }
            Text("${tile.confidence}%", fontFamily = JetBrainsMonoFontFamily, fontSize = 9.sp, color = Color(0xFF90A4AE))
        }
    }
}

@Composable
private fun StudioCellThumb(cell: BoardCellDebug, onClick: () -> Unit) {
    val bmp = remember(cell.cropBitmap) { cell.cropBitmap.asImageBitmap() }
    val borderColor = if (cell.isAmbiguous) Color(0xFFFFB74D) else Color(0xFF2A3E52)
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFF1A2838),
        modifier = Modifier
            .width(64.dp)
            .border(if (cell.isAmbiguous) 2.dp else 1.dp, borderColor, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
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
                color = if (cell.isAmbiguous) Color(0xFFFFB74D) else Color(0xFF80D8FF)
            )
            Image(
                bitmap = bmp,
                contentDescription = "Cell ${cell.coordinateLabel}",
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
                color = if (cell.isAmbiguous) Color(0xFFFFB74D) else Color.White
            )
        }
    }
}
