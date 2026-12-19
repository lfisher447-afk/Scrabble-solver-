package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.BoardCell
import com.example.data.BoardLayout
import com.example.data.BonusType
import com.example.data.GameMode
import com.example.data.MoveResult
import com.example.data.PlacedTile
import com.example.data.ScoringEngine
import com.example.ui.TileFinderViewModel
import com.example.ui.components.PointBadge
import com.example.ui.components.TactileLetterTile
import com.example.ui.theme.BoardBgDark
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BoardSolverScreen(viewModel: TileFinderViewModel) {
    val state by viewModel.boardState.collectAsStateWithLifecycle()
    val gameMode by viewModel.gameMode.collectAsStateWithLifecycle()
    val showCoordinates by viewModel.showCoordinates.collectAsStateWithLifecycle()

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.importBoardScreenshot(uri)
        }
    }

    val rackPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.scanRackScreenshot(uri, targetBoard = true)
        }
    }

    val previewMap: Map<Pair<Int, Int>, PlacedTile> = remember(state.selectedMove) {
        state.selectedMove?.tilesUsed?.associateBy { it.row to it.col } ?: emptyMap()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header & primary actions
        item(key = "board_header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Board Solver",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "${gameMode.label} · ${state.tileCount} tiles on board",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { viewModel.clearBoard() },
                        modifier = Modifier.testTag("clear_board_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = "Clear board",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Action toolbar: Screenshot OCR, Custom Layout Brush, Auto-Suggest, Example
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !state.isScanningOcr,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("import_screenshot_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddPhotoAlternate,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_import_screenshot))
                    }

                    FilterChip(
                        selected = state.isEditingBonuses,
                        onClick = { viewModel.toggleBonusEditMode() },
                        label = { Text(if (state.isEditingBonuses) "Done Painting" else "Custom Board") },
                        leadingIcon = {
                            Icon(
                                imageVector = if (state.isEditingBonuses) Icons.Filled.Check else Icons.Filled.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("toggle_custom_board_chip")
                    )

                    FilterChip(
                        selected = state.autoSuggest,
                        onClick = { viewModel.toggleAutoSuggest() },
                        label = { Text("Live") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        modifier = Modifier.testTag("toggle_auto_suggest_chip")
                    )

                    AssistChip(
                        onClick = { viewModel.loadExamplePosition() },
                        label = { Text("Demo Board") },
                        modifier = Modifier.testTag("load_demo_board_chip")
                    )
                }

                // Bonus Brush Palette when in Custom Board Edit Mode
                AnimatedVisibility(visible = state.isEditingBonuses) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BonusType.entries.forEach { brush ->
                                val selected = state.selectedBonusBrush == brush
                                val color = bonusColor(brush, gameMode)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (brush == BonusType.NONE) BoardCellEmptyDark else color,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable { viewModel.selectBonusBrush(brush) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = if (brush == BonusType.NONE) "CLR" else brush.label,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = Color.White
                                    )
                                }
                            }
                            IconButton(
                                onClick = { viewModel.resetBonusGridToMode() },
                                modifier = Modifier.testTag("reset_bonus_layout_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.RestartAlt,
                                    contentDescription = "Reset board layout"
                                )
                            }
                        }
                    }
                }

                // Status / Progress banner
                AnimatedVisibility(visible = state.isScanningOcr || state.isSolving) {
                    LinearWavyProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                state.ocrMessage?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // 15x15 Interactive Board Grid
        item(key = "board_grid_${state.version}_${gameMode.name}_${showCoordinates}") {
            ScrabbleBoardGrid(
                tiles = state.tiles,
                bonusGrid = state.bonusGrid,
                previewTiles = previewMap,
                mode = gameMode,
                showCoordinates = showCoordinates,
                onCellClick = { r, c -> viewModel.selectBoardCell(r, c) }
            )
        }

        // 7-Tile Rack Input Bar & Solve CTA
        item(key = "rack_input_bar") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = state.rack,
                            onValueChange = { viewModel.updateBoardRack(it) },
                            placeholder = { Text("7-tile rack (e.g. SERTIA?)") },
                            singleLine = true,
                            trailingIcon = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            rackPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        enabled = !state.isScanningOcr,
                                        modifier = Modifier.testTag("board_scan_rack_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.AddPhotoAlternate,
                                            contentDescription = "Scan 7-tile rack screenshot",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (state.rack.isNotEmpty()) {
                                        IconButton(onClick = { viewModel.updateBoardRack("") }) {
                                            Icon(
                                                imageVector = Icons.Filled.Clear,
                                                contentDescription = "Clear rack"
                                            )
                                        }
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                autoCorrectEnabled = false
                            ),
                            textStyle = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                letterSpacing = 2.sp
                            ),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("board_rack_input")
                        )

                        Button(
                            onClick = { viewModel.solveBoard(debounced = false) },
                            enabled = state.rack.isNotBlank() && !state.isSolving,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                            modifier = Modifier.testTag("find_best_moves_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Solve")
                        }
                    }

                    if (state.rack.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            state.rack.forEach { ch ->
                                TactileLetterTile(
                                    letter = ch,
                                    mode = gameMode,
                                    isWildcard = ch == '?' || ch == '*',
                                    size = 38.dp
                                )
                            }
                        }
                    }

                    // Active Preview Commit Bar
                    AnimatedVisibility(visible = state.selectedMove != null) {
                        val move = state.selectedMove
                        if (move != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${move.word} (${move.coordinateLabel})",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Text(
                                            text = "${move.score} pts" + if (move.crossWords.isNotEmpty()) {
                                                " · +${move.crossWords.joinToString(", ")}"
                                            } else "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                        )
                                    }
                                    Button(
                                        onClick = { viewModel.applySelectedMoveToBoard() },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("apply_move_button")
                                    ) {
                                        Text(stringResource(R.string.action_apply_move), fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Top 15 Move Suggestions Header
        item(key = "moves_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (state.topMoves.isEmpty()) "MOVE SUGGESTIONS" else "TOP ${state.topMoves.size} MOVES",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                if (state.topMoves.isNotEmpty()) {
                    Text(
                        text = "Tap to preview on board",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (state.topMoves.isEmpty() && !state.isSolving) {
            item(key = "moves_empty") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Import a Scrabble GO / WWF screenshot or enter board tiles & your 7-tile rack above. Suggestions appear instantly offline.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        } else {
            itemsIndexed(
                items = state.topMoves,
                key = { idx, m -> "${idx}_${m.word}_${m.row}_${m.col}_${m.direction}" }
            ) { index, move ->
                MoveSuggestionRow(
                    rank = index + 1,
                    move = move,
                    isSelected = state.selectedMove == move,
                    onClick = { viewModel.selectMovePreview(move) }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    // Cell Letter Picker Modal Sheet
    val editingCoord = state.selectedCell
    if (editingCoord != null) {
        val (row, col) = editingCoord
        val existingCell = state.tiles[row][col]
        var isBlankTile by remember(editingCoord, existingCell) { mutableStateOf(existingCell.isBlank) }

        ModalBottomSheet(
            onDismissRequest = { viewModel.dismissCellEditor() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Cell ${'A' + row}${col + 1}",
                            style = MaterialTheme.typography.titleLarge
                        )
                        val bonus = state.bonusGrid[row][col]
                        if (bonus != BonusType.NONE) {
                            Text(
                                text = "Bonus: ${bonus.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Blank (0 pt)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(6.dp))
                        Switch(
                            checked = isBlankTile,
                            onCheckedChange = { isBlankTile = it }
                        )
                    }
                }

                // A-Z Keyboard Grid
                val letters = ('A'..'Z').toList()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    letters.chunked(7).forEach { rowChars ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowChars.forEach { ch ->
                                val isCurrent = existingCell.letter == ch
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clickable {
                                            viewModel.setBoardCellTile(row, col, ch, isBlankTile)
                                            viewModel.dismissCellEditor()
                                        }
                                        .testTag("cell_key_$ch")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = ch.toString(),
                                            fontFamily = SpaceGroteskFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp,
                                            color = if (isCurrent) MaterialTheme.colorScheme.onPrimary
                                            else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                            repeat(7 - rowChars.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        viewModel.setBoardCellTile(row, col, null, false)
                        viewModel.dismissCellEditor()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("clear_cell_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.Backspace, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Clear Cell")
                }
            }
        }
    }
}

@Composable
private fun ScrabbleBoardGrid(
    tiles: Array<Array<BoardCell>>,
    bonusGrid: Array<Array<BonusType>>,
    previewTiles: Map<Pair<Int, Int>, PlacedTile>,
    mode: GameMode,
    showCoordinates: Boolean,
    onCellClick: (Int, Int) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = BoardBgDark,
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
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
                                fontSize = 7.sp,
                                color = Color(0xFF9FB0A8),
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
                                fontSize = 7.sp,
                                color = Color(0xFF9FB0A8),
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
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isPreview = preview != null
    val hasTile = !cell.isEmpty
    val scale by animateFloatAsState(
        targetValue = if (isPreview) 1.04f else 1f,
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
        else -> bonusColor(bonus, mode)
    }

    Box(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(3.dp))
            .background(bgColor)
            .border(0.4.dp, BoardGridLine, RoundedCornerShape(3.dp))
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
                        color = TileTextDark,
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
                        if (pts >= 10) {
                            Text(
                                text = "·",
                                fontSize = 6.sp,
                                color = TileTextDark,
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
                    color = Color.White.copy(alpha = 0.94f),
                    textAlign = TextAlign.Center,
                    lineHeight = 8.sp
                )
            }
        }
    }
}

@Composable
private fun MoveSuggestionRow(
    rank: Int,
    move: MoveResult,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isSelected) 1.5.dp else 0.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .testTag("move_row_$rank")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (rank == 1) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = rank.toString(),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = if (rank == 1) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = move.word,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        letterSpacing = 1.sp,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = move.coordinateLabel + if (move.crossWords.isNotEmpty()) {
                            " · ${move.crossWords.joinToString(", ")}"
                        } else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            PointBadge(points = move.score, isBingo = move.isBingo)
        }
    }
}

private fun bonusColor(bonus: BonusType, mode: GameMode): Color = when (mode) {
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
