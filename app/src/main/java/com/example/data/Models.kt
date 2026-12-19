package com.example.data

enum class GameMode(val label: String, val shortLabel: String, val bingoBonus: Int, val totalTiles: Int) {
    SCRABBLE_US("Scrabble GO (NWL2023)", "NWL23", 50, 100),
    SCRABBLE_UK("SOWPODS (CSW)", "CSW", 50, 100),
    WWF("Words With Friends", "WWF", 35, 104)
}

enum class DictionarySlot(val displayName: String, val fileName: String) {
    TWL("Scrabble GO (NWL2023 / NSWL23)", "custom_twl.txt"),
    SOWPODS("UK SOWPODS / CSW21", "custom_csw.txt"),
    WWF("Words With Friends", "custom_wwf.txt")
}

enum class BonusType(val label: String) {
    NONE(""),
    DL("DL"),
    TL("TL"),
    DW("DW"),
    TW("TW"),
    STAR("★")
}

enum class Direction(val label: String) {
    ACROSS("Across"),
    DOWN("Down")
}

enum class SortMode(val label: String) {
    BY_SCORE("Points"),
    BY_LENGTH("Length"),
    ALPHABETICAL("A–Z")
}

enum class MoveSortMode(val label: String) {
    SCORE("Top Score"),
    EQUITY("Smart Equity"),
    BINGO("Bingos"),
    LENGTH("Longest"),
    HOOKS("Most Hooks")
}

enum class LetterStatus {
    GRAY,
    YELLOW,
    GREEN;

    fun next(): LetterStatus = when (this) {
        GRAY -> YELLOW
        YELLOW -> GREEN
        GREEN -> GRAY
    }
}

data class BoardCell(
    val letter: Char? = null,
    val isBlank: Boolean = false
) {
    val isEmpty: Boolean get() = letter == null
}

data class PlacedTile(
    val row: Int,
    val col: Int,
    val letter: Char,
    val isBlank: Boolean = false
)

data class WordHooks(
    val frontHooks: List<Char> = emptyList(),
    val backHooks: List<Char> = emptyList()
) {
    val totalCount: Int get() = frontHooks.size + backHooks.size
    val isEmpty: Boolean get() = frontHooks.isEmpty() && backHooks.isEmpty()
}

data class MoveResult(
    val word: String,
    val row: Int,
    val col: Int,
    val direction: Direction,
    val score: Int,
    val tilesUsed: List<PlacedTile>,
    val crossWords: List<String>,
    val isBingo: Boolean,
    val mainWordScore: Int = score,
    val crossWordScores: List<Pair<String, Int>> = emptyList(),
    val bonusHits: List<String> = emptyList(),
    val bingoBonusApplied: Int = 0,
    val rackLeave: String = "",
    val leaveScore: Double = 0.0,
    val equityScore: Double = score.toDouble(),
    val hooks: WordHooks = WordHooks()
) {
    val coordinateLabel: String
        get() = "${'A' + row}${col + 1} ${direction.label}"

    val isPowerPlay: Boolean
        get() = isBingo || bonusHits.any { it == "TW" || it == "TL" }
}

data class UnscrambleResult(
    val word: String,
    val score: Int,
    val wildcardIndices: Set<Int> = emptySet(),
    val isBingo: Boolean = false
)

data class UnscrambleFilter(
    val startsWith: String = "",
    val endsWith: String = "",
    val contains: String = "",
    val exactLength: Int? = null
) {
    val isActive: Boolean
        get() = startsWith.isNotBlank() || endsWith.isNotBlank() || contains.isNotBlank() || exactLength != null
}

data class WordCheckResult(
    val word: String,
    val validInTwl: Boolean,
    val validInSowpods: Boolean,
    val validInWwf: Boolean,
    val scrabbleScore: Int,
    val wwfScore: Int,
    val letterCount: Int,
    val definition: String? = null,
    val origin: String? = null,
    val entry: WordEntry? = null,
    val suggestions: List<String> = emptyList(),
    val hooks: WordHooks = WordHooks(),
    val frequencyRank: Int? = null
)

data class SpellingBeeWord(
    val word: String,
    val isPangram: Boolean,
    val score: Int
)

data class DictionaryStats(
    val twlCount: Int = 0,
    val sowpodsCount: Int = 0,
    val wwfCount: Int = 0,
    val definitionCount: Int = 0,
    val etymologyCount: Int = 0,
    val frequencyCount: Int = 0,
    val offlineDbReady: Boolean = false,
    val customTwlLoaded: Boolean = false,
    val customSowpodsLoaded: Boolean = false,
    val customWwfLoaded: Boolean = false,
    val customTwlName: String? = null,
    val customSowpodsName: String? = null,
    val customWwfName: String? = null,
    val isLoading: Boolean = true,
    val lastError: String? = null
)

data class TileBagEntry(
    val symbol: Char,
    val total: Int,
    val remaining: Int,
    val onBoard: Int,
    val inRack: Int,
    val pointValue: Int
) {
    val isDepleted: Boolean get() = remaining <= 0
    val isOverdrawn: Boolean get() = remaining < 0
}

data class TileBagSnapshot(
    val entries: List<TileBagEntry>,
    val totalInGame: Int,
    val totalUnseen: Int,
    val totalOnBoard: Int,
    val totalInRack: Int,
    val vowelsUnseen: Int,
    val consonantsUnseen: Int,
    val blanksUnseen: Int,
    val highValueUnseen: List<TileBagEntry>,
    val overdrawnSymbols: List<Char>
) {
    val percentPlayed: Float
        get() = if (totalInGame <= 0) 0f else ((totalOnBoard + totalInRack).toFloat() / totalInGame).coerceIn(0f, 1f)

    val vowelRatioPercent: Int
        get() = if (vowelsUnseen + consonantsUnseen <= 0) 0
        else ((vowelsUnseen.toFloat() / (vowelsUnseen + consonantsUnseen)) * 100f).toInt()
}

object BoardLayout {
    const val SIZE = 15
    const val CENTER = 7

    private val scrabbleLayout: Array<Array<BonusType>> = Array(SIZE) { r ->
        Array(SIZE) { c ->
            when {
                r == CENTER && c == CENTER -> BonusType.STAR
                (r == 0 || r == 7 || r == 14) && (c == 0 || c == 7 || c == 14) -> BonusType.TW
                (r == c || r + c == 14) && r in listOf(1, 2, 3, 4, 10, 11, 12, 13) -> BonusType.DW
                isScrabbleTL(r, c) -> BonusType.TL
                isScrabbleDL(r, c) -> BonusType.DL
                else -> BonusType.NONE
            }
        }
    }

    private fun isScrabbleTL(r: Int, c: Int): Boolean {
        val symR = if (r > 7) 14 - r else r
        val symC = if (c > 7) 14 - c else c
        return (symR == 1 && symC == 5) ||
            (symR == 5 && (symC == 1 || symC == 5))
    }

    private fun isScrabbleDL(r: Int, c: Int): Boolean {
        val symR = if (r > 7) 14 - r else r
        val symC = if (c > 7) 14 - c else c
        return (symR == 0 && symC == 3) ||
            (symR == 2 && symC == 6) ||
            (symR == 3 && (symC == 0 || symC == 7)) ||
            (symR == 6 && (symC == 2 || symC == 6)) ||
            (symR == 7 && symC == 3)
    }

    private val wwfLayout: Array<Array<BonusType>> = Array(SIZE) { r ->
        Array(SIZE) { c ->
            val symR = if (r > 7) 14 - r else r
            val symC = if (c > 7) 14 - c else c
            when {
                r == CENTER && c == CENTER -> BonusType.STAR
                (symR == 0 && symC == 3) || (symR == 3 && symC == 0) -> BonusType.TW
                (symR == 1 && symC == 5) || (symR == 5 && symC == 1) ||
                    (symR == 3 && symC == 7) || (symR == 7 && symC == 3) -> BonusType.DW
                (symR == 0 && symC == 6) || (symR == 6 && symC == 0) ||
                    (symR == 3 && symC == 3) || (symR == 5 && symC == 5) -> BonusType.TL
                (symR == 1 && symC == 2) || (symR == 2 && symC == 1) ||
                    (symR == 2 && symC == 4) || (symR == 4 && symC == 2) ||
                    (symR == 4 && symC == 6) || (symR == 6 && symC == 4) -> BonusType.DL
                else -> BonusType.NONE
            }
        }
    }

    fun getStandardBoard(mode: GameMode): Array<Array<BonusType>> =
        when (mode) {
            GameMode.WWF -> wwfLayout
            GameMode.SCRABBLE_US, GameMode.SCRABBLE_UK -> scrabbleLayout
        }

    fun cloneBonusGrid(source: Array<Array<BonusType>>): Array<Array<BonusType>> =
        Array(SIZE) { r -> Array(SIZE) { c -> source[r][c] } }

    fun emptyTileGrid(): Array<Array<BoardCell>> =
        Array(SIZE) { Array(SIZE) { BoardCell() } }
}
