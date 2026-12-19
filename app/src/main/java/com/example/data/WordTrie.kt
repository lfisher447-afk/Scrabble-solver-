package com.example.data

/**
 * Memory-compact flat Left-Child Right-Sibling (LCRS) trie backed by primitive arrays.
 * Stores 267k+ SOWPODS words in ~6 MB of heap instead of ~70+ MB for object-per-node tries.
 */
class WordTrie(initialCapacity: Int = 1024) {
    private var firstChild: IntArray = IntArray(initialCapacity.coerceAtLeast(16)) { NONE }
    private var nextSibling: IntArray = IntArray(initialCapacity.coerceAtLeast(16)) { NONE }
    private var label: ByteArray = ByteArray(initialCapacity.coerceAtLeast(16))
    private var isWordFlags: BooleanArray = BooleanArray(initialCapacity.coerceAtLeast(16))
    private var nodeCount: Int = 1

    val root: Int get() = ROOT

    var size: Int = 0
        private set

    fun isWordAt(node: Int): Boolean = node != NONE && isWordFlags[node]

    fun firstChildOf(node: Int): Int = if (node == NONE) NONE else firstChild[node]

    fun nextSiblingOf(node: Int): Int = if (node == NONE) NONE else nextSibling[node]

    fun labelIndexOf(node: Int): Int = label[node].toInt() and 0xFF

    fun childAt(node: Int, letterIdx: Int): Int {
        if (node == NONE) return NONE
        var child = firstChild[node]
        val target = letterIdx.toByte()
        while (child != NONE) {
            if (label[child] == target) return child
            child = nextSibling[child]
        }
        return NONE
    }

    fun insert(rawWord: String): Boolean {
        val trimmed = rawWord.trim()
        val len = trimmed.length
        if (len < 2) return false
        for (i in 0 until len) {
            val c = trimmed[i]
            val ok = (c in 'A'..'Z') || (c in 'a'..'z')
            if (!ok) return false
        }
        var current = ROOT
        for (i in 0 until len) {
            val raw = trimmed[i]
            val idx = if (raw in 'A'..'Z') raw - 'A' else raw - 'a'
            var next = childAt(current, idx)
            if (next == NONE) {
                next = allocateNode(current, idx.toByte())
            }
            current = next
        }
        return if (!isWordFlags[current]) {
            isWordFlags[current] = true
            size++
            true
        } else {
            false
        }
    }

    private fun allocateNode(parent: Int, letterIdx: Byte): Int {
        if (nodeCount >= firstChild.size) {
            grow()
        }
        val id = nodeCount++
        label[id] = letterIdx
        firstChild[id] = NONE
        nextSibling[id] = firstChild[parent]
        isWordFlags[id] = false
        firstChild[parent] = id
        return id
    }

    private fun grow() {
        val nextCap = (firstChild.size * 3) / 2 + 16
        val oldSize = firstChild.size
        firstChild = firstChild.copyOf(nextCap).also { it.fill(NONE, oldSize, nextCap) }
        nextSibling = nextSibling.copyOf(nextCap).also { it.fill(NONE, oldSize, nextCap) }
        label = label.copyOf(nextCap)
        isWordFlags = isWordFlags.copyOf(nextCap)
    }

    fun contains(rawWord: String): Boolean {
        val len = rawWord.length
        if (len == 0) return false
        var start = 0
        var end = len
        while (start < end && rawWord[start].isWhitespace()) start++
        while (end > start && rawWord[end - 1].isWhitespace()) end--
        if (start >= end) return false

        var current = ROOT
        for (i in start until end) {
            val raw = rawWord[i]
            val idx = when (raw) {
                in 'A'..'Z' -> raw - 'A'
                in 'a'..'z' -> raw - 'a'
                else -> return false
            }
            current = childAt(current, idx)
            if (current == NONE) return false
        }
        return isWordFlags[current]
    }

    fun hasPrefix(rawPrefix: String): Boolean = nodeForPrefix(rawPrefix) != NONE

    fun nodeForPrefix(rawPrefix: String): Int {
        var current = ROOT
        for (i in rawPrefix.indices) {
            val raw = rawPrefix[i]
            val idx = when (raw) {
                in 'A'..'Z' -> raw - 'A'
                in 'a'..'z' -> raw - 'a'
                else -> return NONE
            }
            current = childAt(current, idx)
            if (current == NONE) return NONE
        }
        return current
    }

    fun getWordsByLength(length: Int): List<String> {
        if (length < 2) return emptyList()
        val results = mutableListOf<String>()
        val buffer = CharArray(length)
        collectByLength(ROOT, 0, length, buffer, results)
        return results
    }

    private fun collectByLength(
        node: Int,
        depth: Int,
        targetLength: Int,
        buffer: CharArray,
        out: MutableList<String>
    ) {
        if (depth == targetLength) {
            if (isWordFlags[node]) out.add(String(buffer))
            return
        }
        var child = firstChild[node]
        while (child != NONE) {
            buffer[depth] = 'A' + labelIndexOf(child)
            collectByLength(child, depth + 1, targetLength, buffer, out)
            child = nextSibling[child]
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
        collectSpellingBee(ROOT, allowedMask, reqIdx, minLength, hasRequired = false, sb, results)
        return results
    }

    private fun collectSpellingBee(
        node: Int,
        allowedMask: Int,
        reqIdx: Int,
        minLength: Int,
        hasRequired: Boolean,
        sb: StringBuilder,
        out: MutableList<String>
    ) {
        if (isWordFlags[node] && hasRequired && sb.length >= minLength) {
            out.add(sb.toString())
        }
        var child = firstChild[node]
        while (child != NONE) {
            val i = labelIndexOf(child)
            if ((allowedMask and (1 shl i)) != 0) {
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
            child = nextSibling[child]
        }
    }

    val allocatedNodes: Int get() = nodeCount

    fun findBackHooks(rawWord: String): List<Char> {
        val node = nodeForPrefix(rawWord)
        if (node == NONE) return emptyList()
        val hooks = mutableListOf<Char>()
        var child = firstChild[node]
        while (child != NONE) {
            if (isWordFlags[child]) {
                hooks.add('A' + labelIndexOf(child))
            }
            child = nextSibling[child]
        }
        hooks.sort()
        return hooks
    }

    fun findFrontHooks(rawWord: String): List<Char> {
        val clean = rawWord.trim().uppercase()
        if (clean.isEmpty() || clean.length >= 15) return emptyList()
        val hooks = mutableListOf<Char>()
        for (i in 0 until 26) {
            val firstNode = childAt(ROOT, i)
            if (firstNode == NONE) continue
            var cur = firstNode
            var ok = true
            for (k in clean.indices) {
                val c = clean[k]
                if (c !in 'A'..'Z') {
                    ok = false
                    break
                }
                cur = childAt(cur, c - 'A')
                if (cur == NONE) {
                    ok = false
                    break
                }
            }
            if (ok && isWordFlags[cur]) {
                hooks.add('A' + i)
            }
        }
        return hooks
    }

    fun findHooks(rawWord: String): WordHooks {
        val clean = rawWord.trim().uppercase()
        if (clean.length < 2) return WordHooks()
        return WordHooks(
            frontHooks = findFrontHooks(clean),
            backHooks = findBackHooks(clean)
        )
    }

    companion object {
        const val ROOT = 0
        const val NONE = -1
    }
}
