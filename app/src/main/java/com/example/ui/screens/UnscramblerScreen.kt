package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.SortMode
import com.example.data.UnscrambleResult
import com.example.ui.TileFinderViewModel
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.GameModeSegmentedBar
import com.example.ui.components.PointBadge
import com.example.ui.components.TactileLetterTile
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UnscramblerScreen(
    viewModel: TileFinderViewModel,
    dictLoading: Boolean
) {
    val rackInput by viewModel.rackInput.collectAsStateWithLifecycle()
    val gameMode by viewModel.gameMode.collectAsStateWithLifecycle()
    val filter by viewModel.unscrambleFilter.collectAsStateWithLifecycle()
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()
    val results by viewModel.unscrambleResults.collectAsStateWithLifecycle()
    val isUnscrambling by viewModel.isUnscrambling.collectAsStateWithLifecycle()
    val isScanningRack by viewModel.isScanningRack.collectAsStateWithLifecycle()

    var filtersExpanded by rememberSaveable { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    val rackPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.scanRackScreenshot(uri, targetBoard = false)
        }
    }

    val groupedByLength = remember(results, sortMode) {
        if (sortMode == SortMode.BY_LENGTH) {
            results.groupBy { it.word.length }.toSortedMap(compareByDescending { it })
        } else {
            emptyMap()
        }
    }

    val flatSorted = remember(results, sortMode) {
        when (sortMode) {
            SortMode.BY_SCORE -> results
            SortMode.ALPHABETICAL -> results.sortedBy { it.word }
            SortMode.BY_LENGTH -> emptyList()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header + Input Console
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Anagram Unscrambler",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Trie-powered unscrambler · Up to 15 letters + 3 blanks",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (results.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = "${results.size}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            GameModeSegmentedBar(
                selectedMode = gameMode,
                onSelectMode = { viewModel.setGameMode(it) }
            )

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = rackInput,
                onValueChange = { viewModel.updateRackInput(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("unscrambler_rack_input"),
                placeholder = {
                    Text("Enter tiles (use ? or * for blanks)")
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = "Search rack",
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                rackPhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = !isScanningRack,
                            modifier = Modifier.testTag("scan_rack_screenshot_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AddPhotoAlternate,
                                contentDescription = "Scan 7-tile rack screenshot",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = { viewModel.appendWildcard() },
                            modifier = Modifier.testTag("add_wildcard_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "Add wildcard blank tile",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (rackInput.isNotEmpty()) {
                            IconButton(
                                onClick = { viewModel.clearRackInput() },
                                modifier = Modifier.testTag("clear_rack_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Clear,
                                    contentDescription = stringResource(R.string.action_clear)
                                )
                            }
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false
                ),
                textStyle = MaterialTheme.typography.titleLarge.copy(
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

            // Tactile rack tile strip preview
            AnimatedVisibility(visible = rackInput.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    rackInput.forEach { ch ->
                        TactileLetterTile(
                            letter = ch,
                            mode = gameMode,
                            isWildcard = ch == '?' || ch == '*',
                            size = 34.dp
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Filter toggle & Sort chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = filtersExpanded || filter.isActive,
                    onClick = { filtersExpanded = !filtersExpanded },
                    label = {
                        Text(
                            if (filter.isActive) "Filters •" else "Filters",
                            maxLines = 1
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.FilterList,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = if (filtersExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier.testTag("toggle_filters_chip")
                )

                SortMode.entries.forEach { mode ->
                    FilterChip(
                        selected = sortMode == mode,
                        onClick = { viewModel.setSortMode(mode) },
                        label = { Text(mode.label, maxLines = 1) },
                        modifier = Modifier.testTag("sort_${mode.name.lowercase()}")
                    )
                }
            }

            // Collapsible Filter Drawer
            AnimatedVisibility(
                visible = filtersExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = filter.startsWith,
                                onValueChange = { s ->
                                    viewModel.updateFilter {
                                        it.copy(startsWith = s.uppercase().filter { c -> c in 'A'..'Z' }.take(8))
                                    }
                                },
                                label = { Text("Starts with") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("filter_starts_with"),
                                shape = RoundedCornerShape(12.dp)
                            )
                            OutlinedTextField(
                                value = filter.endsWith,
                                onValueChange = { s ->
                                    viewModel.updateFilter {
                                        it.copy(endsWith = s.uppercase().filter { c -> c in 'A'..'Z' }.take(8))
                                    }
                                },
                                label = { Text("Ends with") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("filter_ends_with"),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = filter.contains,
                                onValueChange = { s ->
                                    viewModel.updateFilter {
                                        it.copy(contains = s.uppercase().filter { c -> c in 'A'..'Z' }.take(8))
                                    }
                                },
                                label = { Text("Contains") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("filter_contains"),
                                shape = RoundedCornerShape(12.dp)
                            )
                            OutlinedTextField(
                                value = filter.exactLength?.toString() ?: "",
                                onValueChange = { s ->
                                    val digits = s.filter { c -> c.isDigit() }.take(2)
                                    viewModel.updateFilter {
                                        it.copy(exactLength = digits.toIntOrNull())
                                    }
                                },
                                label = { Text("Length") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                                ),
                                modifier = Modifier
                                    .weight(0.65f)
                                    .testTag("filter_exact_length"),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                        if (filter.isActive) {
                            TextButton(
                                onClick = { viewModel.resetFilters() },
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text("Reset filters")
                            }
                        }
                    }
                }
            }
        }

        if (dictLoading || isUnscrambling || isScanningRack) {
            LinearWavyProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        }

        // Results List
        if (rackInput.isBlank()) {
            EmptyStatePanel(
                icon = Icons.Filled.TextFields,
                title = "Unscramble any rack",
                subtitle = "Type up to 15 letters and 3 wildcards (?), or scan a Scrabble GO / WWF screenshot to auto-detect your 7-tile rack.",
                action = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AssistChip(
                            onClick = {
                                rackPhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.AddPhotoAlternate,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            label = { Text("Scan 7-Tile Rack Screenshot") },
                            modifier = Modifier.testTag("empty_scan_rack_chip")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip(
                                onClick = { viewModel.updateRackInput("QATZEA?") },
                                label = { Text("Try QATZEA?") },
                                modifier = Modifier.testTag("sample_rack_1")
                            )
                            AssistChip(
                                onClick = { viewModel.updateRackInput("SERTIA?") },
                                label = { Text("Try SERTIA?") },
                                modifier = Modifier.testTag("sample_rack_2")
                            )
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            )
        } else if (!isUnscrambling && results.isEmpty()) {
            EmptyStatePanel(
                icon = Icons.Filled.Search,
                title = "No matching words",
                subtitle = "Try adding a wildcard (?) tile, relaxing your filters, or importing a full NWL2023/CSW21 dictionary in Settings.",
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("unscrambler_results_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp, top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (sortMode == SortMode.BY_LENGTH) {
                    groupedByLength.forEach { (len, groupWords) ->
                        stickyHeader(key = "header_$len") {
                            Surface(
                                color = MaterialTheme.colorScheme.background,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "$len-LETTER WORDS",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        letterSpacing = 1.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${groupWords.size} found",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        items(groupWords, key = { "len_${len}_${it.word}" }) { item ->
                            UnscrambleWordRow(
                                item = item,
                                onCopy = {
                                    clipboard.setText(AnnotatedString(item.word))
                                    viewModel.emitMessage("Copied \"${item.word}\" (${item.score} pts)")
                                }
                            )
                        }
                    }
                } else {
                    items(flatSorted, key = { it.word }) { item ->
                        UnscrambleWordRow(
                            item = item,
                            onCopy = {
                                clipboard.setText(AnnotatedString(item.word))
                                viewModel.emitMessage("Copied \"${item.word}\" (${item.score} pts)")
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UnscrambleWordRow(
    item: UnscrambleResult,
    onCopy: () -> Unit
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val wordAnnotated = remember(item.word, item.wildcardIndices, primaryColor) {
        buildAnnotatedString {
            item.word.forEachIndexed { idx, ch ->
                if (idx in item.wildcardIndices) {
                    withStyle(
                        SpanStyle(
                            color = primaryColor,
                            fontWeight = FontWeight.ExtraBold
                        )
                    ) {
                        append(ch)
                    }
                } else {
                    append(ch)
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCopy)
            .testTag("word_row_${item.word}")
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
                Text(
                    text = wordAnnotated,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    letterSpacing = 1.2.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${item.word.length}L",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PointBadge(points = item.score, isBingo = item.isBingo)
                Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "Copy ${item.word}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
