package com.example.ui.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.TileFinderViewModel
import com.example.ui.screens.PuzzlesScreen
import com.example.ui.screens.UnscramblerScreen
import com.example.ui.screens.WordCheckScreen

enum class WordToolTab(val label: String) {
    CHECK("Check"),
    UNSCRAMBLE("Anagram"),
    PUZZLES("Puzzles")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordToolsSheet(
    viewModel: TileFinderViewModel,
    initialTab: WordToolTab = WordToolTab.CHECK,
    onDismiss: () -> Unit
) {
    var activeTab by rememberSaveable { mutableStateOf(initialTab) }
    val dictStats by viewModel.dictionaryStats.collectAsStateWithLifecycle()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.90f)
                .testTag("word_tools_sheet"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    WordToolTab.entries.forEachIndexed { idx, tab ->
                        SegmentedButton(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            shape = SegmentedButtonDefaults.itemShape(idx, WordToolTab.entries.size),
                            modifier = Modifier.testTag("tool_tab_${tab.name.lowercase()}")
                        ) {
                            Text(tab.label, maxLines = 1)
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTab) {
                    WordToolTab.CHECK -> WordCheckScreen(viewModel = viewModel)
                    WordToolTab.UNSCRAMBLE -> UnscramblerScreen(viewModel = viewModel, dictLoading = dictStats.isLoading)
                    WordToolTab.PUZZLES -> PuzzlesScreen(viewModel = viewModel)
                }
            }
        }
    }
}
