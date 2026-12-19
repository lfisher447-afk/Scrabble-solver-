package com.example.domain.solver

import com.example.data.GameMode
import com.example.data.ScoringEngine
import com.example.data.UnscrambleFilter
import com.example.data.UnscrambleResult
import com.example.data.WordTrie

object UnscramblerEngine {
    const val MAX_LETTERS = 15
    const val MAX_WILDCARDS = 3

    fun unscramble(
        rawRack: String,
        trie: WordTrie,
        mode: GameMode,
        filter: UnscrambleFilter = UnscrambleFilter()
    ): List<UnscrambleResult> {
        val counts = IntArray(26)
        var wildcards = 0
        var letterCount = 0

        for (ch in rawRack.uppercase()) {
            when {
                ch in 'A'..'Z' && letterCount < MAX_LETTERS -> {
                    counts[ch - 'A']++
                    letterCount++
                }
                (ch == '?' || ch == '*') && wildcards < MAX_WILDCARDS -> {
                    wildcards++
                }
            }
        }

        val totalRackTiles = letterCount + wildcards
        if (totalRackTiles == 0) return emptyList()

        val startsFilter = filter.startsWith.uppercase().filter { it in 'A'..'Z' }
        val endsFilter = filter.endsWith.uppercase().filter { it in 'A'..'Z' }
        val containsFilter = filter.contains.uppercase().filter { it in 'A'..'Z' }
        val exactLen = filter.exactLength?.takeIf { it in 2..15 }

        // Allow fixed filter characters to be used alongside the rack so pattern matching works intuitively
        val bestByWord = HashMap<String, UnscrambleResult>()
        val path = StringBuilder(MAX_LETTERS + MAX_WILDCARDS)
        val wildcardPos = mutableListOf<Int>()

        fun dfs(node: Int, remainingWildcards: Int) {
            if (trie.isWordAt(node) && path.length >= 2) {
                val word = path.toString()
                val matchesLen = exactLen == null || word.length == exactLen
                val matchesStart = startsFilter.isEmpty() || word.startsWith(startsFilter)
                val matchesEnd = endsFilter.isEmpty() || word.endsWith(endsFilter)
                val matchesContains = containsFilter.isEmpty() || word.contains(containsFilter)

                if (matchesLen && matchesStart && matchesEnd && matchesContains) {
                    val wcSet = wildcardPos.toSet()
                    val isBingo = (totalRackTiles >= 7) && (word.length >= 7)
                    val score = ScoringEngine.scoreWord(
                        word = word,
                        mode = mode,
                        wildcardIndices = wcSet,
                        includeBingoIfSeven = isBingo
                    )
                    val prev = bestByWord[word]
                    if (prev == null || score > prev.score) {
                        bestByWord[word] = UnscrambleResult(
                            word = word,
                            score = score,
                            wildcardIndices = wcSet,
                            isBingo = isBingo
                        )
                    }
                }
            }

            if (exactLen != null && path.length >= exactLen) return
            if (path.length >= totalRackTiles) return

            var child = trie.firstChildOf(node)
            while (child != WordTrie.NONE) {
                val i = trie.labelIndexOf(child)
                val ch = 'A' + i
                if (counts[i] > 0) {
                    counts[i]--
                    path.append(ch)
                    dfs(child, remainingWildcards)
                    path.setLength(path.length - 1)
                    counts[i]++
                } else if (remainingWildcards > 0) {
                    path.append(ch)
                    wildcardPos.add(path.length - 1)
                    dfs(child, remainingWildcards - 1)
                    wildcardPos.removeAt(wildcardPos.lastIndex)
                    path.setLength(path.length - 1)
                }
                child = trie.nextSiblingOf(child)
            }
        }

        dfs(trie.root, wildcards)
        return bestByWord.values.sortedWith(
            compareByDescending<UnscrambleResult> { it.score }
                .thenByDescending { it.word.length }
                .thenBy { it.word }
        )
    }
}
