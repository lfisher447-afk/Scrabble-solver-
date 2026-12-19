package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.GameMode
import com.example.ui.TileFinderViewModel
import com.example.ui.components.CompactStatPill
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.RichWordEntryCard
import com.example.ui.components.TactileLetterTile
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalExtendedColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WordCheckScreen(viewModel: TileFinderViewModel) {
    val input by viewModel.wordCheckInput.collectAsStateWithLifecycle()
    val result by viewModel.wordCheckResult.collectAsStateWithLifecycle()
    val savedWords by viewModel.savedWords.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = "Word Check",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = "Instant multi-dictionary lookup: Scrabble GO (NWL2023), SOWPODS (CSW) & WWF",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = input,
            onValueChange = { viewModel.updateWordCheck(it) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("word_check_input"),
            placeholder = { Text("Enter a word to verify…") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Spellcheck,
                    contentDescription = "Word checker",
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            trailingIcon = {
                if (input.isNotEmpty()) {
                    IconButton(
                        onClick = { viewModel.updateWordCheck("") },
                        modifier = Modifier.testTag("word_check_clear")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Clear,
                            contentDescription = stringResource(R.string.action_clear)
                        )
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false
            ),
            textStyle = MaterialTheme.typography.headlineSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                letterSpacing = 2.sp
            ),
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        )

        Spacer(Modifier.height(12.dp))

        if (result == null) {
            EmptyStatePanel(
                icon = Icons.Filled.Spellcheck,
                title = "Verify across 3 lexicons",
                subtitle = "Type any word of 2+ letters to instantly check legality and compare Scrabble vs. Words With Friends point values.",
                action = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        listOf("QI", "QUARTZ", "COLOUR", "EMOJI").forEach { sample ->
                            AssistChip(
                                onClick = { viewModel.updateWordCheck(sample) },
                                label = { Text(sample) },
                                modifier = Modifier.testTag("sample_check_$sample")
                            )
                        }
                    }
                }
            )
        } else {
            val res = result!!

            // Tile breakdown row
            AnimatedVisibility(visible = res.word.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val isSaved = savedWords.any { it.word == res.word }
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "TILE BREAKDOWN",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                IconButton(
                                    onClick = {
                                        val pos = res.entry?.meanings?.firstOrNull()?.partOfSpeech.orEmpty()
                                        val snippet = res.entry?.primaryDefinitionText
                                            ?: res.definition.orEmpty()
                                        viewModel.toggleSavedWord(res.word, pos, snippet)
                                    },
                                    modifier = Modifier.testTag("word_check_bookmark_button")
                                ) {
                                    Icon(
                                        imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                        contentDescription = if (isSaved) "Remove bookmark" else "Save word",
                                        tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                res.word.forEach { ch ->
                                    TactileLetterTile(
                                        letter = ch,
                                        mode = GameMode.SCRABBLE_US,
                                        size = 40.dp
                                    )
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CompactStatPill(
                                    label = "SCRABBLE",
                                    value = "${res.scrabbleScore} pts",
                                    accent = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                CompactStatPill(
                                    label = "WWF",
                                    value = "${res.wwfScore} pts",
                                    accent = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.weight(1f)
                                )
                                CompactStatPill(
                                    label = "LETTERS",
                                    value = "${res.letterCount}",
                                    accent = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(0.8f)
                                )
                            }
                        }
                    }

                    // Large VALID / INVALID verdict cards for all 3 dictionaries
                    VerdictCard(
                        title = "Scrabble GO (NWL2023)",
                        subtitle = "North American tournament lexicon (NWL)",
                        word = res.word,
                        isValid = res.validInTwl,
                        pointsText = "${res.scrabbleScore} base pts",
                        testTag = "verdict_twl"
                    )

                    VerdictCard(
                        title = "Scrabble UK (SOWPODS)",
                        subtitle = "International tournament lexicon (CSW)",
                        word = res.word,
                        isValid = res.validInSowpods,
                        pointsText = "${res.scrabbleScore} base pts",
                        testTag = "verdict_sowpods"
                    )

                    VerdictCard(
                        title = "Words With Friends",
                        subtitle = "WWF tile values & +35 pt bingo bonus",
                        word = res.word,
                        isValid = res.validInWwf,
                        pointsText = "${res.wwfScore} base pts",
                        testTag = "verdict_wwf"
                    )

                    // "Did you mean?" fuzzy suggestions when invalid across all 3 dictionaries
                    if (!res.validInTwl && !res.validInSowpods && !res.validInWwf && res.suggestions.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("did_you_mean_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "DID YOU MEAN?",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    letterSpacing = 1.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    res.suggestions.forEach { suggestion ->
                                        AssistChip(
                                            onClick = { viewModel.updateWordCheck(suggestion) },
                                            label = {
                                                Text(
                                                    text = suggestion,
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            },
                                            modifier = Modifier.testTag("suggestion_chip_$suggestion")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    com.example.ui.sheets.HooksCard(
                        word = res.word,
                        hooks = res.hooks,
                        modifier = Modifier.testTag("word_hooks_card")
                    )

                    if (res.entry != null) {
                        RichWordEntryCard(
                            entry = res.entry,
                            frequencyRank = res.frequencyRank,
                            onWordTap = { viewModel.updateWordCheck(it) },
                            modifier = Modifier.testTag("word_definition_card")
                        )
                    } else if (!res.definition.isNullOrBlank() || !res.origin.isNullOrBlank() || res.frequencyRank != null) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("word_definition_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "OFFLINE DEFINITION",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    res.frequencyRank?.let { rank ->
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerHighest
                                        ) {
                                            Text(
                                                text = "Common #%,d".format(rank),
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                if (!res.definition.isNullOrBlank()) {
                                    Text(
                                        text = res.definition,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (!res.origin.isNullOrBlank()) {
                                    Text(
                                        text = "ORIGIN",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = res.origin,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VerdictCard(
    title: String,
    subtitle: String,
    word: String,
    isValid: Boolean,
    pointsText: String,
    testTag: String
) {
    val ext = LocalExtendedColors.current
    val bgColor by animateColorAsState(
        targetValue = if (isValid) ext.validGreenContainer else ext.invalidRedContainer,
        animationSpec = tween(250),
        label = "verdict_bg"
    )
    val accentColor by animateColorAsState(
        targetValue = if (isValid) ext.validGreen else ext.invalidRed,
        animationSpec = tween(250),
        label = "verdict_fg"
    )

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = bgColor,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier.size(44.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isValid) Icons.Filled.CheckCircle else Icons.Filled.Cancel,
                        contentDescription = if (isValid) "Valid" else "Invalid",
                        tint = accentColor,
                        modifier = Modifier.size(36.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "$word · $pointsText",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = accentColor
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = accentColor.copy(alpha = 0.16f)
            ) {
                Text(
                    text = if (isValid) "VALID" else "INVALID",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = accentColor,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}
