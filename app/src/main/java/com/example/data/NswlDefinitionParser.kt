package com.example.data

import java.util.Locale

/**
 * Parses official NSWL2023 / NWL2023 lexicon entries into structured [WordEntry] objects.
 *
 * Example inputs:
 * - "rough, cindery lava [n AAS]"
 * - "an {advertisement=n} [n ADS]"
 * - "<be=v> [v]"
 * - "to make a hissing or sputtering sound [v FIZZED, FIZZES, FIZZING] : FIZZER [n]"
 */
object NswlDefinitionParser {
    private val bracketRegex = Regex("""\[([a-z]+)(?:\s+([^\]]+))?\]""")
    private val braceRefRegex = Regex("""\{([a-zA-Z-]+)=([a-z]+)\}""")
    private val angleRefRegex = Regex("""<([a-zA-Z-]+)=([a-z]+)>""")

    private val posExpandMap = mapOf(
        "n" to "noun",
        "v" to "verb",
        "adj" to "adjective",
        "adv" to "adverb",
        "interj" to "interjection",
        "prep" to "preposition",
        "conj" to "conjunction",
        "pron" to "pronoun",
        "article" to "article"
    )

    fun parse(word: String, rawLine: String): WordEntry {
        val cleanWord = word.trim().lowercase(Locale.ROOT)
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) {
            return WordEntry(word = cleanWord, source = "NWL2023 Official")
        }

        // Split main clause from optional ": DERIVED [pos]" suffix
        val mainAndDerived = trimmed.split(" : ", limit = 2)
        val mainPart = mainAndDerived[0].trim()
        val derivedPart = mainAndDerived.getOrNull(1)?.trim().orEmpty()

        // Extract primary bracketed POS & inflections
        val posMatch = bracketRegex.find(mainPart)
        val rawPos = posMatch?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT).orEmpty()
        val partOfSpeech = posExpandMap[rawPos] ?: rawPos.ifBlank { "word" }
        val inflectionsRaw = posMatch?.groupValues?.getOrNull(2)?.trim().orEmpty()

        // Extract definition text before the bracket
        val defRaw = if (posMatch != null) {
            mainPart.removeRange(posMatch.range).trim()
        } else {
            mainPart
        }

        // Resolve <base=pos> cross-reference as stemNote when definition is purely an inflection pointer
        val angleMatch = angleRefRegex.find(defRaw)
        val stemNote = if (angleMatch != null) {
            val base = angleMatch.groupValues[1].uppercase(Locale.ROOT)
            val basePos = posExpandMap[angleMatch.groupValues[2].lowercase(Locale.ROOT)] ?: angleMatch.groupValues[2]
            "Form of $base ($basePos)"
        } else {
            null
        }

        val cleanedDef = defRaw
            .replace(angleRefRegex) { mr ->
                val base = mr.groupValues[1]
                "a form of $base"
            }
            .replace(braceRefRegex) { mr ->
                mr.groupValues[1]
            }
            .replace(Regex("""\s+"""), " ")
            .trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }

        val notes = mutableListOf<String>()
        if (inflectionsRaw.isNotEmpty()) {
            notes.add("Forms: $inflectionsRaw")
        }
        if (derivedPart.isNotEmpty()) {
            val prettyDerived = derivedPart.replace(bracketRegex) { mr ->
                val p = posExpandMap[mr.groupValues[1]] ?: mr.groupValues[1]
                val extra = mr.groupValues[2].trim()
                if (extra.isNotEmpty()) "($p: $extra)" else "($p)"
            }
            notes.add("Related: $prettyDerived")
        }

        val exampleNote = notes.joinToString("  •  ").takeIf { it.isNotBlank() }

        // Put related/inflected tokens into synonyms chip tray only if clean single words
        val definitions = listOf(
            WordDefinition(
                definition = cleanedDef.ifBlank { "Valid official NWL2023 Scrabble word." },
                example = exampleNote
            )
        )

        return WordEntry(
            word = cleanWord,
            phonetic = "",
            origin = "Official NASPA NWL2023 / NSWL2023 Tournament Lexicon",
            meanings = listOf(
                WordMeaning(
                    partOfSpeech = partOfSpeech,
                    definitions = definitions
                )
            ),
            source = "NWL2023 Official",
            stemNote = stemNote
        )
    }

    /** Formats a short one-line plain definition suitable for inline lists & preview sheets. */
    fun parseShortDefinition(rawLine: String): String {
        val mainPart = rawLine.substringBefore(" : ").trim()
        val withoutBracket = mainPart.replace(bracketRegex, "").trim()
        return withoutBracket
            .replace(angleRefRegex) { "form of ${it.groupValues[1]}" }
            .replace(braceRefRegex) { it.groupValues[1] }
            .replace(Regex("""\s+"""), " ")
            .trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
    }
}
