package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.WordEntry
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalExtendedColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RichWordEntryCard(
    entry: WordEntry,
    frequencyRank: Int? = null,
    onWordTap: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .testTag("rich_word_entry_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header: Source label + badge + optional frequency rank
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val sourceIcon = when (entry.source) {
                        "Curated" -> Icons.Filled.Verified
                        "Free Dictionary API" -> Icons.Filled.CloudDone
                        else -> Icons.Filled.AutoStories
                    }
                    val sourceTint = when (entry.source) {
                        "Curated" -> ext.validGreen
                        "Free Dictionary API" -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Icon(
                        imageVector = sourceIcon,
                        contentDescription = entry.source,
                        tint = sourceTint,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = entry.source.uppercase(),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 1.sp,
                        color = sourceTint
                    )
                }

                frequencyRank?.let { rank ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest
                    ) {
                        Text(
                            text = "Top #%,d".format(rank),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Phonetic + stem note pills
            if (entry.phonetic.isNotBlank() || !entry.stemNote.isNullOrBlank()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (entry.phonetic.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest
                        ) {
                            Text(
                                text = entry.phonetic,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (!entry.stemNote.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = entry.stemNote,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            // Meanings list
            entry.meanings.forEachIndexed { meaningIdx, meaning ->
                if (meaningIdx > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (meaning.partOfSpeech.isNotBlank()) {
                        PartOfSpeechBadge(partOfSpeech = meaning.partOfSpeech)
                    }

                    meaning.definitions.forEachIndexed { defIdx, def ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                if (meaning.definitions.size > 1) {
                                    Text(
                                        text = "${defIdx + 1}.",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(end = 6.dp, top = 2.dp)
                                    )
                                }
                                Text(
                                    text = def.definition,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (!def.example.isNullOrBlank()) {
                                Text(
                                    text = "\"${def.example}\"",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontStyle = FontStyle.Italic,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(
                                        start = if (meaning.definitions.size > 1) 18.dp else 6.dp
                                    )
                                )
                            }
                        }
                    }

                    val allSynonyms = (meaning.synonyms + meaning.definitions.flatMap { it.synonyms })
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .distinct()
                        .take(8)
                    val allAntonyms = (meaning.antonyms + meaning.definitions.flatMap { it.antonyms })
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .distinct()
                        .take(6)

                    if (allSynonyms.isNotEmpty()) {
                        RelatedWordChipsRow(
                            label = "SYNONYMS",
                            words = allSynonyms,
                            isSynonym = true,
                            onWordTap = onWordTap
                        )
                    }
                    if (allAntonyms.isNotEmpty()) {
                        RelatedWordChipsRow(
                            label = "ANTONYMS",
                            words = allAntonyms,
                            isSynonym = false,
                            onWordTap = onWordTap
                        )
                    }
                }
            }

            // Origin / Etymology
            if (entry.origin.isNotBlank()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "ORIGIN",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = entry.origin,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun PartOfSpeechBadge(partOfSpeech: String, modifier: Modifier = Modifier) {
    val ext = LocalExtendedColors.current
    val normalized = partOfSpeech.trim().lowercase()
    val (bg, fg) = when {
        normalized.startsWith("noun") ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        normalized.startsWith("verb") ->
            ext.validGreenContainer to ext.validGreen
        normalized.startsWith("adj") ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        normalized.startsWith("adv") ->
            MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        else ->
            MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg,
        modifier = modifier
    ) {
        Text(
            text = normalized.ifBlank { "definition" },
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            color = fg,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RelatedWordChipsRow(
    label: String,
    words: List<String>,
    isSynonym: Boolean,
    onWordTap: ((String) -> Unit)?
) {
    val ext = LocalExtendedColors.current
    val chipBg = if (isSynonym) ext.validGreenContainer.copy(alpha = 0.7f)
    else ext.invalidRedContainer.copy(alpha = 0.7f)
    val chipFg = if (isSynonym) ext.validGreen else ext.invalidRed

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            letterSpacing = 0.8.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            words.forEach { w ->
                val clickable = onWordTap != null && w.all { it.isLetter() }
                if (clickable) {
                    Surface(
                        onClick = { onWordTap?.invoke(w.uppercase()) },
                        shape = RoundedCornerShape(8.dp),
                        color = chipBg,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("related_word_chip_${w.lowercase()}")
                    ) {
                        Text(
                            text = w.lowercase(),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                            color = chipFg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = chipBg
                    ) {
                        Text(
                            text = w.lowercase(),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                            color = chipFg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
