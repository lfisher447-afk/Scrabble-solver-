package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.BonusType
import com.example.data.Direction
import com.example.data.MoveResult
import com.example.data.MoveSortMode
import com.example.data.ScoringEngine
import com.example.ui.TileFinderViewModel
import com.example.ui.components.GameModeSegmentedBar
import com.example.ui.components.PointBadge
import com.example.ui.components.ScrabbleBoardGrid
import com.example.ui.components.ScrabbleGoRackTray
import com.example.ui.components.TactileLetterTile
import com.example.ui.components.bonusSquareColor
import com.example.ui.sheets.DedicatedScannerDialog
import com.example.ui.sheets.MoveDetailSheet
import com.example.ui.sheets.SettingsSheet
import com.example.ui.sheets.TileTrackerSheet
import com.example.ui.sheets.WordToolTab
import com.example.ui.sheets.WordToolsSheet
import com.example.ui.theme.BoardCellEmptyDark
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalExtendedColors
import com.example.ui.theme.SpaceGroteskFontFamily

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UnifiedSolverScreen(viewModel: TileFinderViewModel) {
    val state by viewModel.boardState.collectAsStateWithLifecycle()
    val gameMode by viewModel.gameMode.collectAsStateWithLifecycle()
    val showCoordinates by viewModel.showCoordinates.collectAsStateWithLifecycle()
    val dictStats by viewModel.dictionaryStats.collectAsStateWithLifecycle()
    val tileBag by viewModel.tileBag.collectAsStateWithLifecycle()
    val inspectedMove by viewModel.inspectedMove.collectAsStateWithLifecycle()
    val savedWords by viewModel.savedWords.collectAsStateWithLifecycle()
    val scanDebugData by viewModel.scanDebugData.collectAsStateWithLifecycle()
    val showScanReview by viewModel.showScanReview.collectAsStateWithLifecycle()

    var showTileTracker by remember { mutableStateOf(false) }
    var showWordTools by remember { mutableStateOf(false) }
    var wordToolsInitialTab by remember { mutableStateOf(WordToolTab.CHECK) }
    var showSettings by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val ext = LocalExtendedColors.current

    val copyWord: (String) -> Unit = { word ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("TileFinder Word", word))
        viewModel.emitMessage("Copied \"$word\" to clipboard")
    }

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

    val previewMap = remember(state.selectedMove) {
        state.selectedMove?.tilesUsed?.associateBy { it.row to it.col } ?: emptyMap()
    }
    val displayedMoves = remember(state.topMoves, state.moveSortMode) { state.sortedMoves }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Compact Top Command Bar (Single-Tab Hub Header)
            item(key = "top_command_bar") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                    text = "TileFinder",
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 24.sp,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (dictStats.isLoading) MaterialTheme.colorScheme.surfaceContainerHigh
                                    else ext.validGreenContainer
                                ) {
                                    Text(
                                        text = if (dictStats.isLoading) "LOADING…" else "OFFLINE",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 9.sp,
                                        letterSpacing = 0.6.sp,
                                        color = if (dictStats.isLoading) MaterialTheme.colorScheme.onSurfaceVariant
                                        else ext.validGreen,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (dictStats.isLoading) "Loading NWL2023 Trie lexicon…"
                                else "${formatCompact(dictStats.twlCount)} NWL23 · ${formatCompact(dictStats.sowpodsCount)} CSW · ${formatCompact(dictStats.definitionCount)} Defs",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { viewModel.openScanReview() },
                                modifier = Modifier.testTag("open_scanner_studio_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DocumentScanner,
                                    contentDescription = "Open dedicated board scanner studio",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }

                            IconButton(
                                onClick = { showTileTracker = true },
                                modifier = Modifier.testTag("open_tile_tracker_button")
                            ) {
                                BadgedBox(
                                    badge = {
                                        Badge(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ) {
                                            Text(
                                                text = tileBag.totalUnseen.toString(),
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 9.sp
                                            )
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Inventory2,
                                        contentDescription = "Open unseen tile tracker",
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    wordToolsInitialTab = WordToolTab.CHECK
                                    showWordTools = true
                                },
                                modifier = Modifier.testTag("open_word_tools_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MenuBook,
                                    contentDescription = "Word check, anagram & puzzles",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            IconButton(
                                onClick = { showSettings = true },
                                modifier = Modifier.testTag("open_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Settings,
                                    contentDescription = "Settings and theme studio",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    GameModeSegmentedBar(
                        selectedMode = gameMode,
                        onSelectMode = { viewModel.setGameMode(it) }
                    )

                    AnimatedVisibility(visible = dictStats.isLoading) {
                        LinearWavyProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Hero Solve-From-Screenshot Card
            item(key = "hero_screenshot_card") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                            shape = RoundedCornerShape(18.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    )
                                )
                            )
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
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
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("import_screenshot_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DocumentScanner,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (state.isScanningOcr) "Scanning…" else "Solve from Screenshot",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    rackPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                enabled = !state.isScanningOcr,
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("scan_rack_only_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AddPhotoAlternate,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Rack", maxLines = 1)
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = state.isEditingBonuses,
                                onClick = { viewModel.toggleBonusEditMode() },
                                label = { Text(if (state.isEditingBonuses) "Done Painting" else "Bonuses") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (state.isEditingBonuses) Icons.Filled.Check else Icons.Filled.Edit,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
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
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ),
                                modifier = Modifier.testTag("toggle_auto_suggest_chip")
                            )

                            FilterChip(
                                selected = state.isBoardZoomed,
                                onClick = { viewModel.toggleBoardZoom() },
                                label = { Text(if (state.isBoardZoomed) "1× Fit" else "Zoom") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (state.isBoardZoomed) Icons.Filled.ZoomOut else Icons.Filled.ZoomIn,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                modifier = Modifier.testTag("toggle_board_zoom_chip")
                            )

                            AssistChip(
                                onClick = { viewModel.loadExamplePosition() },
                                label = { Text("Demo") },
                                modifier = Modifier.testTag("load_demo_board_chip")
                            )

                            if (state.canUndo) {
                                AssistChip(
                                    onClick = { viewModel.undoLastChange() },
                                    label = { Text("Undo") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Undo,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("undo_board_chip")
                                )
                            }

                            AssistChip(
                                onClick = { viewModel.clearBoard() },
                                label = { Text("Clear") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteSweep,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                modifier = Modifier.testTag("clear_board_button")
                            )
                        }

                        // Bonus Brush Palette when in Custom Board Edit Mode
                        AnimatedVisibility(visible = state.isEditingBonuses) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BonusType.entries.forEach { brush ->
                                    val selected = state.selectedBonusBrush == brush
                                    val color = bonusSquareColor(brush, gameMode)
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (brush == BonusType.NONE) BoardCellEmptyDark else color,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .border(
                                                width = if (selected) 2.dp else 0.5.dp,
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
                                        contentDescription = "Reset board multipliers"
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(visible = state.isScanningOcr || state.isSolving) {
                            LinearWavyProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        state.ocrMessage?.let { msg ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    state.lastScanConfidence?.let { conf ->
                                        Spacer(Modifier.width(8.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (conf >= 75) ext.validGreenContainer
                                            else MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                text = "$conf%",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp,
                                                color = if (conf >= 75) ext.validGreen
                                                else MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    if (state.hasScanDebug) {
                                        Spacer(Modifier.width(6.dp))
                                        Surface(
                                            onClick = { viewModel.openScanReview() },
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("open_scan_review_button")
                                        ) {
                                            Text(
                                                text = "Review / Crop",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 15x15 Authentic Scrabble GO Interactive Board
            item(key = "board_grid_${state.version}_${gameMode.name}_${showCoordinates}_${state.isBoardZoomed}_${state.selectedCell}_${state.selectedMove?.word}_${state.selectedMove?.row}_${state.selectedMove?.col}") {
                ScrabbleBoardGrid(
                    tiles = state.tiles,
                    bonusGrid = state.bonusGrid,
                    previewTiles = previewMap,
                    previewMove = state.selectedMove,
                    selectedCell = state.selectedCell,
                    lastPlayedCells = state.lastPlayedCells,
                    mode = gameMode,
                    showCoordinates = showCoordinates,
                    ambiguousCells = state.ambiguousCells,
                    isZoomed = state.isBoardZoomed,
                    onCellClick = { r, c -> viewModel.selectBoardCell(r, c) }
                )
            }

            // 7-Tile Rack & Solve Dock
            item(key = "rack_input_dock") {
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
                                        if (state.rack.length > 1) {
                                            IconButton(
                                                onClick = { viewModel.shuffleBoardRack() },
                                                modifier = Modifier.testTag("shuffle_rack_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Shuffle,
                                                    contentDescription = "Shuffle rack tiles",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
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
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("find_best_moves_button")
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

                        // Authentic carved wooden 7-slot Scrabble GO Rack Tray
                        val usedLetters = remember(state.selectedMove) {
                            state.selectedMove?.tilesUsed?.map { if (it.isBlank) '?' else it.letter } ?: emptyList()
                        }
                        var selectedRackSlot by remember { mutableStateOf<Int?>(null) }

                        ScrabbleGoRackTray(
                            rack = state.rack,
                            mode = gameMode,
                            usedPreviewLetters = usedLetters,
                            onSlotClick = { slot, ch ->
                                if (ch == null) {
                                    viewModel.appendBoardWildcard()
                                    selectedRackSlot = null
                                } else {
                                    val prev = selectedRackSlot
                                    if (prev == null) {
                                        selectedRackSlot = slot
                                    } else if (prev == slot) {
                                        selectedRackSlot = null
                                    } else {
                                        viewModel.swapRackTiles(prev, slot)
                                        selectedRackSlot = null
                                    }
                                }
                            }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = when {
                                    selectedRackSlot != null -> "Tap another tile to swap slots"
                                    state.rack.length < 7 -> "${state.rack.length}/7 tiles · Tap empty slot for blank (?)"
                                    else -> "7/7 full rack · Tap 2 tiles to rearrange"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (state.rack.length < 7) {
                                AssistChip(
                                    onClick = { viewModel.appendBoardWildcard() },
                                    label = { Text("+ Blank (?)") },
                                    modifier = Modifier.testTag("add_rack_wildcard_chip")
                                )
                            }
                        }

                        // Active Preview Commit Bar
                        AnimatedVisibility(visible = state.selectedMove != null) {
                            val move = state.selectedMove
                            if (move != null) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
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
                                                text = "${move.word} · ${move.coordinateLabel}",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${move.score} pts · ${move.equityScore} eq" +
                                                    if (move.crossWords.isNotEmpty()) " · +${move.crossWords.joinToString(",")}" else "",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = { viewModel.inspectMove(move) },
                                                modifier = Modifier.testTag("preview_inspect_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Info,
                                                    contentDescription = "Inspect move details",
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                            IconButton(
                                                onClick = { copyWord(move.word) },
                                                modifier = Modifier.testTag("preview_copy_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.ContentCopy,
                                                    contentDescription = "Copy word",
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                            Button(
                                                onClick = { viewModel.applySelectedMoveToBoard() },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("apply_move_button")
                                            ) {
                                                Text("Play", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Ranked Move List Header + Sort Chips
            item(key = "moves_header_and_sorts") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (state.topMoves.isEmpty()) "BEST MOVES"
                            else "${displayedMoves.size} OF ${state.topMoves.size} RANKED MOVES",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            letterSpacing = 1.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "${state.tileCount} on board · ${tileBag.totalUnseen} left",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MoveSortMode.entries.forEach { sort ->
                            FilterChip(
                                selected = state.moveSortMode == sort,
                                onClick = { viewModel.setMoveSortMode(sort) },
                                label = { Text(sort.label, maxLines = 1) },
                                modifier = Modifier.testTag("move_sort_${sort.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // Move Rows or Empty State
            if (displayedMoves.isEmpty() && !state.isSolving) {
                item(key = "moves_empty") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Spellcheck,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = if (state.moveSortMode == MoveSortMode.BINGO && state.topMoves.isNotEmpty())
                                    "No 7-tile bingos available on this rack"
                                else "Ready to solve from screenshot",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Import a Scrabble GO or WWF screenshot above to auto-fill the board & rack, or tap Demo to see Smart Equity, hooks, and offline definitions in action.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { viewModel.loadExamplePosition() },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Load Demo")
                                }
                                OutlinedButton(
                                    onClick = {
                                        wordToolsInitialTab = WordToolTab.CHECK
                                        showWordTools = true
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Word Check")
                                }
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = displayedMoves,
                    key = { idx, m -> "${idx}_${m.word}_${m.row}_${m.col}_${m.direction}" }
                ) { index, move ->
                    EnhancedMoveRow(
                        rank = index + 1,
                        move = move,
                        isSelected = state.selectedMove == move,
                        highlightEquity = state.moveSortMode == MoveSortMode.EQUITY,
                        onPreviewClick = { viewModel.selectMovePreview(move) },
                        onInspectClick = { viewModel.inspectMove(move) }
                    )
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    // --- Interactive Modal Bottom Sheets ---
    val editingCoord = state.selectedCell
    if (editingCoord != null) {
        val (row, col) = editingCoord
        val existingCell = state.tiles[row][col]
        var isBlankTile by remember(editingCoord, existingCell) { mutableStateOf(existingCell.isBlank) }
        var advanceDir by remember { mutableStateOf<Direction?>(Direction.ACROSS) }

        ModalBottomSheet(
            onDismissRequest = { viewModel.dismissCellEditor() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Square ${'A' + row}${col + 1}" +
                                if (!existingCell.isEmpty) " · ${existingCell.letter}" else "",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        val bonus = state.bonusGrid[row][col]
                        if (bonus != BonusType.NONE) {
                            Text(
                                text = "Multiplier: ${bonus.label}",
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

                // Rapid Word Entry Direction Stepper (Across / Down / Single)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = advanceDir == Direction.ACROSS,
                        onClick = { advanceDir = Direction.ACROSS },
                        label = { Text("→ Across") },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(15.dp))
                        },
                        modifier = Modifier.testTag("editor_advance_across")
                    )
                    FilterChip(
                        selected = advanceDir == Direction.DOWN,
                        onClick = { advanceDir = Direction.DOWN },
                        label = { Text("↓ Down") },
                        leadingIcon = {
                            Icon(Icons.Filled.ArrowDownward, contentDescription = null, modifier = Modifier.size(15.dp))
                        },
                        modifier = Modifier.testTag("editor_advance_down")
                    )
                    FilterChip(
                        selected = advanceDir == null,
                        onClick = { advanceDir = null },
                        label = { Text("Single") },
                        modifier = Modifier.testTag("editor_advance_single")
                    )
                    IconButton(
                        onClick = {
                            if (advanceDir == Direction.DOWN) viewModel.moveSelectedCell(-1, 0)
                            else viewModel.moveSelectedCell(0, -1)
                        },
                        modifier = Modifier.testTag("editor_prev_cell")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Previous square")
                    }
                    IconButton(
                        onClick = {
                            if (advanceDir == Direction.DOWN) viewModel.moveSelectedCell(1, 0)
                            else viewModel.moveSelectedCell(0, 1)
                        },
                        modifier = Modifier.testTag("editor_next_cell")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next square")
                    }
                }

                // Tactile Scrabble Tile Keyboard with Point Values
                val letters = ('A'..'Z').toList()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    letters.chunked(7).forEach { rowChars ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowChars.forEach { ch ->
                                val isCurrent = existingCell.letter == ch
                                val pts = if (isBlankTile) 0 else ScoringEngine.tileValue(ch, gameMode)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary
                                    else com.example.ui.theme.TileFaceIvory,
                                    shadowElevation = 2.dp,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .border(
                                            width = 0.8.dp,
                                            color = if (isCurrent) Color.White else com.example.ui.theme.TileBevelIvory,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            viewModel.setBoardCellTileAndAdvance(row, col, ch, isBlankTile, advanceDir)
                                        }
                                        .testTag("cell_key_$ch")
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        Text(
                                            text = ch.toString(),
                                            fontFamily = SpaceGroteskFontFamily,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 16.sp,
                                            color = if (isCurrent) MaterialTheme.colorScheme.onPrimary
                                            else com.example.ui.theme.TileTextDark,
                                            modifier = Modifier.align(Alignment.Center)
                                        )
                                        Text(
                                            text = pts.toString(),
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 8.sp,
                                            color = if (isCurrent) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                            else com.example.ui.theme.TileTextDark.copy(alpha = 0.7f),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(end = 4.dp, bottom = 2.dp)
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            viewModel.setBoardCellTile(row, col, null, false)
                            if (advanceDir == Direction.DOWN) viewModel.moveSelectedCell(-1, 0)
                            else if (advanceDir == Direction.ACROSS) viewModel.moveSelectedCell(0, -1)
                            else viewModel.dismissCellEditor()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("clear_cell_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Backspace, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear")
                    }
                    Button(
                        onClick = { viewModel.dismissCellEditor() },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("done_editing_cell_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Done")
                    }
                }
            }
        }
    }

    inspectedMove?.let { inspection ->
        val isSaved = savedWords.any { it.word == inspection.move.word }
        MoveDetailSheet(
            inspection = inspection,
            gameMode = gameMode,
            isSaved = isSaved,
            onToggleSave = { pos, snippet ->
                viewModel.toggleSavedWord(inspection.move.word, pos, snippet)
            },
            onWordTap = { word ->
                viewModel.dismissMoveInspection()
                viewModel.updateWordCheck(word)
                wordToolsInitialTab = WordToolTab.CHECK
                showWordTools = true
            },
            onDismiss = { viewModel.dismissMoveInspection() },
            onApplyMove = { viewModel.applyMoveToBoard(it) },
            onCopyWord = copyWord
        )
    }

    if (showTileTracker) {
        TileTrackerSheet(
            snapshot = tileBag,
            gameMode = gameMode,
            onDismiss = { showTileTracker = false }
        )
    }

    if (showWordTools) {
        WordToolsSheet(
            viewModel = viewModel,
            initialTab = wordToolsInitialTab,
            onDismiss = { showWordTools = false }
        )
    }

    if (showScanReview) {
        DedicatedScannerDialog(
            debugData = scanDebugData,
            isScanning = state.isScanningOcr,
            statusMessage = state.ocrMessage,
            onPickScreenshot = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onRescanWithQuad = { quad -> viewModel.rescanWithManualQuad(quad) },
            onApplyCellSuggestion = { r, c, ch -> viewModel.applySuggestedCellFix(r, c, ch) },
            onEditBoardCell = { r, c ->
                viewModel.dismissScanReview()
                viewModel.selectBoardCell(r, c)
            },
            onEditRackSlot = { slot, letter -> viewModel.updateRackSlotLetter(slot, letter) },
            onApplyAndClose = { viewModel.dismissScanReview() },
            onDismiss = { viewModel.dismissScanReview() }
        )
    }

    if (showSettings) {
        SettingsSheet(
            viewModel = viewModel,
            onDismiss = { showSettings = false }
        )
    }
}

@Composable
private fun EnhancedMoveRow(
    rank: Int,
    move: MoveResult,
    isSelected: Boolean,
    highlightEquity: Boolean,
    onPreviewClick: () -> Unit,
    onInspectClick: () -> Unit
) {
    val ext = LocalExtendedColors.current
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
            .clickable(onClick = onPreviewClick)
            .testTag("move_row_$rank")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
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
                Spacer(Modifier.width(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = move.word,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            letterSpacing = 1.sp,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface
                        )
                        if (move.hooks.totalCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(5.dp),
                                color = ext.validGreenContainer
                            ) {
                                Text(
                                    text = "${move.hooks.totalCount}H",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    color = ext.validGreen,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }

                    val leaveFormatted = if (move.leaveScore >= 0) "+${move.leaveScore}" else "${move.leaveScore}"
                    val metaText = buildString {
                        append(move.coordinateLabel)
                        if (highlightEquity) {
                            append(" · eq ${move.equityScore} ($leaveFormatted)")
                        } else if (move.rackLeave.isNotEmpty()) {
                            append(" · leave ${move.rackLeave}")
                        }
                        if (move.crossWords.isNotEmpty()) {
                            append(" · +${move.crossWords.joinToString(",")}")
                        }
                    }
                    Text(
                        text = metaText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                PointBadge(points = move.score, isBingo = move.isBingo)
                IconButton(
                    onClick = onInspectClick,
                    modifier = Modifier.testTag("inspect_move_$rank")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = "Definition, hooks and score breakdown for ${move.word}",
                        tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

private fun formatCompact(count: Int): String = when {
    count >= 1000 -> "${count / 1000}K"
    else -> count.toString()
}
