package com.example.data

class TrieNode {
    val children: Array<TrieNode?> = arrayOfNulls(26)
    var isWord: Boolean = false
}

class WordTrie {
    val root = TrieNode()
    var size: Int = 0
        private set

    fun insert(rawWord: String): Boolean {
        val word = rawWord.trim().uppercase()
        if (word.length < 2) return false
        var current = root
        for (i in word.indices) {
            val ch = word[i]
            if (ch !in 'A'..'Z') return false
            val idx = ch - 'A'
            var next = current.children[idx]
            if (next == null) {
                next = TrieNode()
                current.children[idx] = next
            }
            current = next
        }
        return if (!current.isWord) {
            current.isWord = true
            size++
            true
        } else {
            false
        }
    }

    fun contains(rawWord: String): Boolean {
        val word = rawWord.trim().uppercase()
        if (word.isEmpty()) return false
        var current: TrieNode? = root
        for (i in word.indices) {
            val ch = word[i]
            if (ch !in 'A'..'Z') return false
            current = current?.children?.get(ch - 'A') ?: return false
        }
        return current?.isWord == true
    }

    fun hasPrefix(rawPrefix: String): Boolean {
        var current: TrieNode? = root
        for (i in rawPrefix.indices) {
            val ch = rawPrefix[i].uppercaseChar()
            if (ch !in 'A'..'Z') return false
            current = current?.children?.get(ch - 'A') ?: return false
        }
        return current != null
    }

    fun nodeForPrefix(rawPrefix: String): TrieNode? {
        var current: TrieNode? = root
        for (i in rawPrefix.indices) {
            val ch = rawPrefix[i].uppercaseChar()
            if (ch !in 'A'..'Z') return null
            current = current?.children?.get(ch - 'A') ?: return null
        }
        return current
    }

    fun getWordsByLength(length: Int): List<String> {
        if (length < 2) return emptyList()
        val results = mutableListOf<String>()
        val buffer = CharArray(length)
        collectByLength(root, 0, length, buffer, results)
        return results
    }

    private fun collectByLength(
        node: TrieNode,
        depth: Int,
        targetLength: Int,
        buffer: CharArray,
        out: MutableList<String>
    ) {
        if (depth == targetLength) {
            if (node.isWord) out.add(String(buffer))
            return
        }
        for (i in 0 until 26) {
            val child = node.children[i] ?: continue
            buffer[depth] = 'A' + i
            collectByLength(child, depth + 1, targetLength, buffer, out)
        }
    }

    fun collectWithAllowedLetters(
        allowedMask: Int,
        requiredChar: Char,
        minLength: Int = 4
    ): List<String> {
        val reqIdx = requiredChar.uppercaseChar() - 'A'
        if (reqIdx !in 0..25) return emptyList()
        val results = mutableListOf<String>()
        val sb = StringBuilder()
        collectSpellingBee(root, allowedMask, reqIdx, minLength, hasRequired = false, sb, results)
        return results
    }

    private fun collectSpellingBee(
        node: TrieNode,
        allowedMask: Int,
        reqIdx: Int,
        minLength: Int,
        hasRequired: Boolean,
        sb: StringBuilder,
        out: MutableList<String>
    ) {
        if (node.isWord && hasRequired && sb.length >= minLength) {
            out.add(sb.toString())
        }
        for (i in 0 until 26) {
            if ((allowedMask and (1 shl i)) == 0) continue
            val child = node.children[i] ?: continue
            sb.append('A' + i)
            collectSpellingBee(
                node = child,
                allowedMask = allowedMask,
                reqIdx = reqIdx,
                minLength = minLength,
                hasRequired = hasRequired || i == reqIdx,
                sb = sb,
                out = out
            )
            sb.setLength(sb.length - 1)
        }
    }
}
