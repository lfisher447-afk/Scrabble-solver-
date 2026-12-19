package com.example.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.SavedWordItem
import com.example.ui.TileFinderViewModel
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.PartOfSpeechBadge
import com.example.ui.screens.PuzzlesScreen
import com.example.ui.screens.UnscramblerScreen
import com.example.ui.screens.WordCheckScreen
import com.example.ui.theme.JetBrainsMonoFontFamily

enum class WordToolTab(val label: String) {
    CHECK("Check"),
    UNSCRAMBLE("Anagram"),
    SAVED("Saved"),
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
    val savedWords by viewModel.savedWords.collectAsStateWithLifecycle()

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
                            Text(
                                text = if (tab == WordToolTab.SAVED && savedWords.isNotEmpty()) {
                                    "Saved (${savedWords.size})"
                                } else {
                                    tab.label
                                },
                                maxLines = 1,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTab) {
                    WordToolTab.CHECK -> WordCheckScreen(viewModel = viewModel)
                    WordToolTab.UNSCRAMBLE -> UnscramblerScreen(viewModel = viewModel, dictLoading = dictStats.isLoading)
                    WordToolTab.SAVED -> SavedWordsPane(
                        items = savedWords,
                        onWordClick = { word ->
                            viewModel.updateWordCheck(word)
                            activeTab = WordToolTab.CHECK
                        },
                        onRemoveClick = { word -> viewModel.removeSavedWord(word) }
                    )
                    WordToolTab.PUZZLES -> PuzzlesScreen(viewModel = viewModel)
                }
            }
        }
    }
}

@Composable
private fun SavedWordsPane(
    items: List<SavedWordItem>,
    onWordClick: (String) -> Unit,
    onRemoveClick: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = "Saved Words",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = "Bookmarked tournament vocabulary & definitions stored offline",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(14.dp))

        if (items.isEmpty()) {
            EmptyStatePanel(
                icon = Icons.Filled.Bookmark,
                title = "No saved words yet",
                subtitle = "Tap the bookmark icon in Move Detail or Word Check to build your personal Scrabble study deck."
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(items, key = { it.word }) { item ->
                    Surface(
                        onClick = { onWordClick(item.word) },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("saved_word_item_${item.word}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = item.word,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        letterSpacing = 1.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (item.partOfSpeech.isNotBlank()) {
                                        PartOfSpeechBadge(partOfSpeech = item.partOfSpeech)
                                    }
                                }
                                if (item.snippet.isNotBlank()) {
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = item.snippet,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(Modifier.width(4.dp))
                            IconButton(
                                onClick = { onRemoveClick(item.word) },
                                modifier = Modifier.testTag("remove_saved_word_${item.word}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Remove ${item.word}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
