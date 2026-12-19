package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.AppAccentPalette
import com.example.data.AppThemeMode
import com.example.data.BoardCell
import com.example.data.BoardLayout
import com.example.data.BonusType
import com.example.data.DictionaryRepository
import com.example.data.DictionarySlot
import com.example.data.DictionaryStats
import com.example.data.GameMode
import com.example.data.LetterStatus
import com.example.data.MoveResult
import com.example.data.PreferencesRepository
import com.example.data.SortMode
import com.example.data.SpellingBeeWord
import com.example.data.UnscrambleFilter
import com.example.data.UnscrambleResult
import com.example.data.UpdateCheckState
import com.example.data.UpdateChecker
import com.example.data.WordCheckResult
import com.example.domain.solver.BoardSolverEngine
import com.example.domain.solver.OcrBoardScanner
import com.example.domain.solver.QueensSolver
import com.example.domain.solver.SpellingBeeSolver
import com.example.domain.solver.UnscramblerEngine
import com.example.domain.solver.WordleSlot
import com.example.domain.solver.WordleSolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BoardUiState(
    val tiles: Array<Array<BoardCell>> = BoardLayout.emptyTileGrid(),
    val bonusGrid: Array<Array<BonusType>> = BoardLayout.cloneBonusGrid(BoardLayout.getStandardBoard(GameMode.SCRABBLE_US)),
    val version: Int = 0, // triggers recomposition on grid mutation
    val rack: String = "",
    val selectedCell: Pair<Int, Int>? = null,
    val isEditingBonuses: Boolean = false,
    val selectedBonusBrush: BonusType = BonusType.TW,
    val topMoves: List<MoveResult> = emptyList(),
    val selectedMove: MoveResult? = null,
    val isSolving: Boolean = false,
    val isScanningOcr: Boolean = false,
    val ocrMessage: String? = null,
    val autoSuggest: Boolean = true
) {
    val tileCount: Int get() = tiles.sumOf { row -> row.count { !it.isEmpty } }
}

data class PuzzlesUiState(
    val wordleSlots: List<WordleSlot> = List(5) { WordleSlot() },
    val wordleExcluded: String = "",
    val wordleExtraYellows: String = "",
    val wordleMatches: List<String> = emptyList(),
    val beeCenter: String = "",
    val beeOuter: String = "",
    val beeMatches: List<SpellingBeeWord> = emptyList(),
    val queenSize: Int = 5,
    val queenRegions: Array<IntArray> = QueensSolver.defaultRegions(5),
    val queenVersion: Int = 0,
    val queenPaintRegion: Int = 0,
    val queenSolution: QueensSolver.QueenSolution? = null,
    val queenRevealedCount: Int = 0,
    val queenError: String? = null
)

class TileFinderViewModel(application: Application) : AndroidViewModel(application) {
    private val dictionaryRepo = DictionaryRepository(application)
    private val prefsRepo = PreferencesRepository(application)

    val dictionaryStats: StateFlow<DictionaryStats> = dictionaryRepo.stats

    val themeMode: StateFlow<AppThemeMode> = prefsRepo.themeMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppThemeMode.DARK)

    val accentPalette: StateFlow<AppAccentPalette> = prefsRepo.accentPalette
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppAccentPalette.TOURNAMENT_GOLD)

    val useDynamicColor: StateFlow<Boolean> = prefsRepo.useDynamicColor
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val useExpressiveMotion: StateFlow<Boolean> = prefsRepo.useExpressiveMotion
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val showCoordinates: StateFlow<Boolean> = prefsRepo.showCoordinates
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private val _updateCheckState = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val updateCheckState: StateFlow<UpdateCheckState> = _updateCheckState.asStateFlow()

    private val _gameMode = MutableStateFlow(GameMode.SCRABBLE_US)
    val gameMode: StateFlow<GameMode> = _gameMode.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    // --- Unscrambler ---
    private val _rackInput = MutableStateFlow("")
    val rackInput: StateFlow<String> = _rackInput.asStateFlow()

    private val _unscrambleFilter = MutableStateFlow(UnscrambleFilter())
    val unscrambleFilter: StateFlow<UnscrambleFilter> = _unscrambleFilter.asStateFlow()

    private val _sortMode = MutableStateFlow(SortMode.BY_SCORE)
    val sortMode: StateFlow<SortMode> = _sortMode.asStateFlow()

    private val _unscrambleResults = MutableStateFlow<List<UnscrambleResult>>(emptyList())
    val unscrambleResults: StateFlow<List<UnscrambleResult>> = _unscrambleResults.asStateFlow()

    private val _isUnscrambling = MutableStateFlow(false)
    val isUnscrambling: StateFlow<Boolean> = _isUnscrambling.asStateFlow()

    private val _isScanningRack = MutableStateFlow(false)
    val isScanningRack: StateFlow<Boolean> = _isScanningRack.asStateFlow()

    // --- Board Solver ---
    private val _boardState = MutableStateFlow(BoardUiState())
    val boardState: StateFlow<BoardUiState> = _boardState.asStateFlow()

    // --- Word Check ---
    private val _wordCheckInput = MutableStateFlow("")
    val wordCheckInput: StateFlow<String> = _wordCheckInput.asStateFlow()

    private val _wordCheckResult = MutableStateFlow<WordCheckResult?>(null)
    val wordCheckResult: StateFlow<WordCheckResult?> = _wordCheckResult.asStateFlow()

    // --- Puzzles ---
    private val _puzzlesState = MutableStateFlow(PuzzlesUiState())
    val puzzlesState: StateFlow<PuzzlesUiState> = _puzzlesState.asStateFlow()

    private var unscrambleJob: Job? = null
    private var boardSolveJob: Job? = null

    init {
        viewModelScope.launch {
            prefsRepo.defaultGameMode.collect { savedMode ->
                if (_gameMode.value != savedMode && dictionaryStats.value.isLoading) {
                    _gameMode.value = savedMode
                    _boardState.update {
                        it.copy(
                            bonusGrid = BoardLayout.cloneBonusGrid(BoardLayout.getStandardBoard(savedMode)),
                            version = it.version + 1
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            dictionaryRepo.initialize()
            refreshWordle()
            refreshSpellingBee()
            if (_rackInput.value.isNotEmpty()) runUnscramble()
            if (_wordCheckInput.value.isNotEmpty()) updateWordCheck(_wordCheckInput.value)
        }
    }

    fun emitMessage(msg: String) {
        _snackbarEvents.tryEmit(msg)
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    }

    fun setAccentPalette(palette: AppAccentPalette) {
        viewModelScope.launch { prefsRepo.setAccentPalette(palette) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setDynamicColor(enabled) }
    }

    fun setExpressiveMotion(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setExpressiveMotion(enabled) }
    }

    fun setShowCoordinates(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setShowCoordinates(enabled) }
    }

    fun checkForUpdates() {
        if (_updateCheckState.value is UpdateCheckState.Checking) return
        viewModelScope.launch {
            _updateCheckState.value = UpdateCheckState.Checking
            val result = UpdateChecker.checkLatestRelease(BuildConfig.VERSION_NAME)
            _updateCheckState.value = result
            when (result) {
                is UpdateCheckState.UpdateAvailable -> emitMessage("Update ${result.latestTag} available!")
                is UpdateCheckState.UpToDate -> emitMessage("TileFinder v${result.currentVersion} is up to date")
                is UpdateCheckState.Error -> emitMessage(result.message)
                else -> Unit
            }
        }
    }

    fun setGameMode(mode: GameMode, persistDefault: Boolean = false) {
        _gameMode.value = mode
        if (persistDefault) {
            viewModelScope.launch { prefsRepo.setDefaultGameMode(mode) }
        }
        _boardState.update {
            it.copy(
                bonusGrid = BoardLayout.cloneBonusGrid(BoardLayout.getStandardBoard(mode)),
                version = it.version + 1,
                selectedMove = null
            )
        }
        runUnscramble()
        if (_boardState.value.autoSuggest && _boardState.value.rack.isNotBlank()) {
            solveBoard(debounced = true)
        }
    }

    // --- Unscrambler Actions ---
    fun updateRackInput(raw: String) {
        val sanitized = buildString {
            var letters = 0
            var wilds = 0
            for (ch in raw.uppercase()) {
                when {
                    ch in 'A'..'Z' && letters < UnscramblerEngine.MAX_LETTERS -> {
                        append(ch)
                        letters++
                    }
                    (ch == '?' || ch == '*') && wilds < UnscramblerEngine.MAX_WILDCARDS -> {
                        append('?')
                        wilds++
                    }
                }
            }
        }
        _rackInput.value = sanitized
        runUnscramble()
    }

    fun appendWildcard() {
        val cur = _rackInput.value
        val wildCount = cur.count { it == '?' || it == '*' }
        if (wildCount < UnscramblerEngine.MAX_WILDCARDS) {
            updateRackInput("$cur?")
        } else {
            emitMessage("Maximum of 3 wildcards allowed")
        }
    }

    fun clearRackInput() {
        _rackInput.value = ""
        _unscrambleResults.value = emptyList()
    }

    fun updateFilter(transform: (UnscrambleFilter) -> UnscrambleFilter) {
        _unscrambleFilter.update(transform)
        runUnscramble()
    }

    fun resetFilters() {
        _unscrambleFilter.value = UnscrambleFilter()
        runUnscramble()
    }

    fun setSortMode(mode: SortMode) {
        _sortMode.value = mode
    }

    private fun runUnscramble() {
        unscrambleJob?.cancel()
        val query = _rackInput.value
        if (query.isBlank()) {
            _unscrambleResults.value = emptyList()
            _isUnscrambling.value = false
            return
        }
        val filter = _unscrambleFilter.value
        val mode = _gameMode.value
        unscrambleJob = viewModelScope.launch {
            _isUnscrambling.value = true
            delay(80)
            val results = withContext(Dispatchers.Default) {
                UnscramblerEngine.unscramble(
                    rawRack = query,
                    trie = dictionaryRepo.getTrie(mode),
                    mode = mode,
                    filter = filter
                )
            }
            _unscrambleResults.value = results
            _isUnscrambling.value = false
        }
    }

    // --- Board Solver Actions ---
    fun selectBoardCell(row: Int, col: Int) {
        val state = _boardState.value
        if (state.isEditingBonuses) {
            val nextBonus = BoardLayout.cloneBonusGrid(state.bonusGrid)
            nextBonus[row][col] = if (nextBonus[row][col] == state.selectedBonusBrush) {
                BonusType.NONE
            } else {
                state.selectedBonusBrush
            }
            _boardState.update {
                it.copy(
                    bonusGrid = nextBonus,
                    version = it.version + 1,
                    selectedMove = null
                )
            }
            if (state.autoSuggest && state.rack.isNotBlank()) solveBoard(debounced = true)
        } else {
            _boardState.update { it.copy(selectedCell = row to col) }
        }
    }

    fun dismissCellEditor() {
        _boardState.update { it.copy(selectedCell = null) }
    }

    fun setBoardCellTile(row: Int, col: Int, letter: Char?, isBlank: Boolean = false) {
        _boardState.update { state ->
            val next = Array(BoardLayout.SIZE) { r ->
                Array(BoardLayout.SIZE) { c -> state.tiles[r][c] }
            }
            next[row][col] = if (letter == null) BoardCell() else BoardCell(letter.uppercaseChar(), isBlank)
            state.copy(
                tiles = next,
                version = state.version + 1,
                selectedMove = null
            )
        }
        if (_boardState.value.autoSuggest && _boardState.value.rack.isNotBlank()) {
            solveBoard(debounced = true)
        }
    }

    fun toggleBonusEditMode() {
        _boardState.update { it.copy(isEditingBonuses = !it.isEditingBonuses, selectedCell = null) }
    }

    fun selectBonusBrush(brush: BonusType) {
        _boardState.update { it.copy(selectedBonusBrush = brush) }
    }

    fun resetBonusGridToMode() {
        val mode = _gameMode.value
        _boardState.update {
            it.copy(
                bonusGrid = BoardLayout.cloneBonusGrid(BoardLayout.getStandardBoard(mode)),
                version = it.version + 1,
                selectedMove = null
            )
        }
        emitMessage("Reset board layout to ${mode.shortLabel}")
    }

    fun toggleAutoSuggest() {
        _boardState.update { it.copy(autoSuggest = !it.autoSuggest) }
    }

    fun updateBoardRack(raw: String) {
        val cleaned = buildString {
            var wilds = 0
            var count = 0
            for (ch in raw.uppercase()) {
                when {
                    ch in 'A'..'Z' && count < 7 -> {
                        append(ch)
                        count++
                    }
                    (ch == '?' || ch == '*') && wilds < 2 && count < 7 -> {
                        append('?')
                        wilds++
                        count++
                    }
                }
            }
        }
        _boardState.update { it.copy(rack = cleaned, selectedMove = null) }
        if (_boardState.value.autoSuggest && cleaned.isNotEmpty()) {
            solveBoard(debounced = true)
        } else if (cleaned.isEmpty()) {
            _boardState.update { it.copy(topMoves = emptyList(), selectedMove = null) }
        }
    }

    fun clearBoard() {
        _boardState.update {
            it.copy(
                tiles = BoardLayout.emptyTileGrid(),
                version = it.version + 1,
                topMoves = emptyList(),
                selectedMove = null,
                ocrMessage = null
            )
        }
    }

    fun selectMovePreview(move: MoveResult?) {
        _boardState.update { state ->
            state.copy(selectedMove = if (state.selectedMove == move) null else move)
        }
    }

    fun applySelectedMoveToBoard() {
        val move = _boardState.value.selectedMove ?: return
        _boardState.update { state ->
            val next = Array(BoardLayout.SIZE) { r ->
                Array(BoardLayout.SIZE) { c -> state.tiles[r][c] }
            }
            for (tile in move.tilesUsed) {
                next[tile.row][tile.col] = BoardCell(tile.letter, tile.isBlank)
            }
            // Remove used tiles from rack
            val remainingRack = state.rack.toMutableList()
            for (tile in move.tilesUsed) {
                val targetChar = if (tile.isBlank) '?' else tile.letter
                val idx = remainingRack.indexOf(targetChar)
                if (idx >= 0) remainingRack.removeAt(idx)
            }
            state.copy(
                tiles = next,
                version = state.version + 1,
                rack = remainingRack.joinToString(""),
                topMoves = emptyList(),
                selectedMove = null
            )
        }
        emitMessage("Played ${move.word} for ${move.score} pts")
    }

    fun loadExamplePosition() {
        val sample = BoardLayout.emptyTileGrid()
        val startWord = "BOARD"
        startWord.forEachIndexed { i, ch ->
            sample[7][5 + i] = BoardCell(ch)
        }
        val downWord = "PLAY"
        downWord.forEachIndexed { i, ch ->
            sample[4 + i][5] = BoardCell(ch)
        }
        _boardState.update {
            it.copy(
                tiles = sample,
                version = it.version + 1,
                rack = "SERTIA?",
                selectedMove = null,
                ocrMessage = "Loaded demo position. Tap any move below to preview on the board."
            )
        }
        solveBoard(debounced = false)
    }

    fun solveBoard(debounced: Boolean = false) {
        boardSolveJob?.cancel()
        val snapshot = _boardState.value
        if (snapshot.rack.isBlank()) {
            _boardState.update { it.copy(topMoves = emptyList(), selectedMove = null, isSolving = false) }
            return
        }
        val mode = _gameMode.value
        boardSolveJob = viewModelScope.launch {
            _boardState.update { it.copy(isSolving = true) }
            if (debounced) delay(160)
            val moves = withContext(Dispatchers.Default) {
                BoardSolverEngine.findBestMoves(
                    board = snapshot.tiles,
                    bonusGrid = snapshot.bonusGrid,
                    rawRack = snapshot.rack,
                    trie = dictionaryRepo.getTrie(mode),
                    mode = mode,
                    maxResults = 15
                )
            }
            _boardState.update {
                it.copy(
                    topMoves = moves,
                    selectedMove = moves.firstOrNull(),
                    isSolving = false
                )
            }
        }
    }

    fun importBoardScreenshot(uri: Uri) {
        viewModelScope.launch {
            _boardState.update { it.copy(isScanningOcr = true, ocrMessage = "Scanning screenshot with ML Kit…") }
            val result = OcrBoardScanner.scanBoardScreenshot(getApplication(), uri)
            result.onSuccess { scan ->
                _boardState.update { state ->
                    state.copy(
                        tiles = if (scan.tilesDetected > 0) scan.board else state.tiles,
                        version = state.version + 1,
                        rack = if (scan.detectedRack.isNotEmpty()) scan.detectedRack else state.rack,
                        isScanningOcr = false,
                        ocrMessage = scan.statusMessage,
                        selectedMove = null
                    )
                }
                if (scan.tilesDetected > 0 && _boardState.value.rack.isNotBlank()) {
                    solveBoard(debounced = false)
                }
                emitMessage(
                    if (scan.tilesDetected > 0 || scan.detectedRack.isNotEmpty()) {
                        "Imported ${scan.tilesDetected} tiles" +
                            if (scan.detectedRack.isNotEmpty()) " & rack ${scan.detectedRack}" else ""
                    } else "No tiles recognized—try cropping closer"
                )
            }.onFailure { err ->
                _boardState.update {
                    it.copy(
                        isScanningOcr = false,
                        ocrMessage = "Scan error: ${err.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun scanRackScreenshot(uri: Uri, targetBoard: Boolean) {
        viewModelScope.launch {
            _isScanningRack.value = true
            if (targetBoard) {
                _boardState.update { it.copy(isScanningOcr = true, ocrMessage = "Detecting 7-tile rack…") }
            }
            val result = OcrBoardScanner.scanRackScreenshot(getApplication(), uri)
            _isScanningRack.value = false
            result.onSuccess { rackScan ->
                if (rackScan.rack.isNotEmpty()) {
                    if (targetBoard) {
                        updateBoardRack(rackScan.rack)
                        _boardState.update {
                            it.copy(
                                isScanningOcr = false,
                                ocrMessage = rackScan.confidenceNote
                            )
                        }
                        if (!_boardState.value.autoSuggest) {
                            solveBoard(debounced = false)
                        }
                    } else {
                        updateRackInput(rackScan.rack)
                    }
                    emitMessage(rackScan.confidenceNote)
                } else {
                    if (targetBoard) {
                        _boardState.update {
                            it.copy(
                                isScanningOcr = false,
                                ocrMessage = rackScan.confidenceNote
                            )
                        }
                    }
                    emitMessage(rackScan.confidenceNote)
                }
            }.onFailure { err ->
                val msg = "Rack scan error: ${err.localizedMessage ?: "Unknown error"}"
                if (targetBoard) {
                    _boardState.update { it.copy(isScanningOcr = false, ocrMessage = msg) }
                }
                emitMessage(msg)
            }
        }
    }

    // --- Word Check Actions ---
    fun updateWordCheck(raw: String) {
        val clean = raw.uppercase().filter { it in 'A'..'Z' }.take(15)
        _wordCheckInput.value = clean
        _wordCheckResult.value = if (clean.length >= 2) {
            dictionaryRepo.checkWord(clean)
        } else {
            null
        }
    }

    // --- Wordle Solver Actions ---
    fun updateWordleSlotLetter(index: Int, letter: Char?) {
        _puzzlesState.update { state ->
            val updated = state.wordleSlots.toMutableList()
            updated[index] = updated[index].copy(letter = letter?.uppercaseChar())
            state.copy(wordleSlots = updated)
        }
        refreshWordle()
    }

    fun cycleWordleSlotStatus(index: Int) {
        _puzzlesState.update { state ->
            val updated = state.wordleSlots.toMutableList()
            updated[index] = updated[index].copy(status = updated[index].status.next())
            state.copy(wordleSlots = updated)
        }
        refreshWordle()
    }

    fun updateWordleExcluded(raw: String) {
        val clean = raw.uppercase().filter { it in 'A'..'Z' }.toList().distinct().joinToString("")
        _puzzlesState.update { it.copy(wordleExcluded = clean) }
        refreshWordle()
    }

    fun updateWordleExtraYellows(raw: String) {
        val clean = raw.uppercase().filter { it in 'A'..'Z' }.toList().distinct().joinToString("")
        _puzzlesState.update { it.copy(wordleExtraYellows = clean) }
        refreshWordle()
    }

    fun clearWordle() {
        _puzzlesState.update {
            it.copy(
                wordleSlots = List(5) { WordleSlot() },
                wordleExcluded = "",
                wordleExtraYellows = ""
            )
        }
        refreshWordle()
    }

    private fun refreshWordle() {
        val state = _puzzlesState.value
        val mode = _gameMode.value
        viewModelScope.launch {
            val matches = withContext(Dispatchers.Default) {
                WordleSolver.solve(
                    slots = state.wordleSlots,
                    excludedLetters = state.wordleExcluded,
                    yellowLetters = state.wordleExtraYellows,
                    trie = dictionaryRepo.getTrie(mode)
                )
            }
            _puzzlesState.update { it.copy(wordleMatches = matches) }
        }
    }

    // --- Spelling Bee Actions ---
    fun updateBeeCenter(raw: String) {
        val clean = raw.uppercase().filter { it in 'A'..'Z' }.take(1)
        _puzzlesState.update { it.copy(beeCenter = clean) }
        refreshSpellingBee()
    }

    fun updateBeeOuter(raw: String) {
        val center = _puzzlesState.value.beeCenter.firstOrNull()
        val clean = raw.uppercase().filter { it in 'A'..'Z' && it != center }
            .toList().distinct().take(6).joinToString("")
        _puzzlesState.update { it.copy(beeOuter = clean) }
        refreshSpellingBee()
    }

    fun clearSpellingBee() {
        _puzzlesState.update { it.copy(beeCenter = "", beeOuter = "", beeMatches = emptyList()) }
    }

    private fun refreshSpellingBee() {
        val state = _puzzlesState.value
        val mode = _gameMode.value
        if (state.beeCenter.isEmpty() || state.beeOuter.isEmpty()) {
            _puzzlesState.update { it.copy(beeMatches = emptyList()) }
            return
        }
        viewModelScope.launch {
            val matches = withContext(Dispatchers.Default) {
                SpellingBeeSolver.solve(
                    centerLetter = state.beeCenter.firstOrNull(),
                    outerLetters = state.beeOuter,
                    trie = dictionaryRepo.getTrie(mode)
                )
            }
            _puzzlesState.update { it.copy(beeMatches = matches) }
        }
    }

    // --- Queens Solver Actions ---
    fun setQueenSize(size: Int) {
        val clamped = size.coerceIn(4, 8)
        _puzzlesState.update {
            it.copy(
                queenSize = clamped,
                queenRegions = QueensSolver.defaultRegions(clamped),
                queenVersion = it.queenVersion + 1,
                queenPaintRegion = it.queenPaintRegion.coerceIn(0, clamped - 1),
                queenSolution = null,
                queenRevealedCount = 0,
                queenError = null
            )
        }
    }

    fun selectQueenPaintRegion(region: Int) {
        _puzzlesState.update { it.copy(queenPaintRegion = region) }
    }

    fun paintQueenCell(row: Int, col: Int) {
        _puzzlesState.update { state ->
            val next = Array(state.queenSize) { r -> state.queenRegions[r].copyOf() }
            next[row][col] = state.queenPaintRegion
            state.copy(
                queenRegions = next,
                queenVersion = state.queenVersion + 1,
                queenSolution = null,
                queenRevealedCount = 0,
                queenError = null
            )
        }
    }

    fun revealNextQueenStep() {
        val state = _puzzlesState.value
        if (state.queenSolution != null) {
            if (state.queenRevealedCount < state.queenSize) {
                _puzzlesState.update { it.copy(queenRevealedCount = it.queenRevealedCount + 1) }
            }
            return
        }
        viewModelScope.launch {
            val solution = withContext(Dispatchers.Default) {
                QueensSolver.solve(state.queenRegions)
            }
            if (solution != null) {
                _puzzlesState.update {
                    it.copy(
                        queenSolution = solution,
                        queenRevealedCount = 1,
                        queenError = null
                    )
                }
            } else {
                _puzzlesState.update {
                    it.copy(queenError = "No valid placement exists for this region layout. Adjust regions and retry.")
                }
            }
        }
    }

    fun solveAllQueens() {
        val state = _puzzlesState.value
        viewModelScope.launch {
            val solution = withContext(Dispatchers.Default) {
                QueensSolver.solve(state.queenRegions)
            }
            if (solution != null) {
                _puzzlesState.update {
                    it.copy(
                        queenSolution = solution,
                        queenRevealedCount = state.queenSize,
                        queenError = null
                    )
                }
            } else {
                _puzzlesState.update {
                    it.copy(queenError = "No valid solution found. Make sure each region allows one non-touching queen.")
                }
            }
        }
    }

    fun clearQueenSolution() {
        _puzzlesState.update { it.copy(queenSolution = null, queenRevealedCount = 0, queenError = null) }
    }

    // --- Custom Dictionary Import ---
    fun importCustomDictionary(uri: Uri, slot: DictionarySlot) {
        viewModelScope.launch {
            val result = dictionaryRepo.importCustomDictionary(uri, slot)
            result.onSuccess { count ->
                emitMessage("Loaded %,d words into %s".format(count, slot.displayName))
                runUnscramble()
                if (_wordCheckInput.value.isNotBlank()) updateWordCheck(_wordCheckInput.value)
                refreshWordle()
                refreshSpellingBee()
            }.onFailure { err ->
                emitMessage("Import failed: ${err.localizedMessage ?: "Invalid file"}")
            }
        }
    }

    fun resetDictionary(slot: DictionarySlot) {
        viewModelScope.launch {
            dictionaryRepo.resetDictionary(slot)
            emitMessage("Restored built-in ${slot.displayName} dictionary")
            runUnscramble()
            if (_wordCheckInput.value.isNotBlank()) updateWordCheck(_wordCheckInput.value)
            refreshWordle()
            refreshSpellingBee()
        }
    }
}
