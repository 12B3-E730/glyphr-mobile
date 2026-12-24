package com.glyphrstudio.mobile.core.model

/**
 * Pure-Kotlin recursive-descent parser & evaluator for class-aware rule slot patterns.
 *
 * Set operators inside a single glyph slot:
 * - **`&`** = **Union** (`A ∪ B`: everything in `A` and everything in `B`)
 * - **`|`** = **XOR / Not-Intersection** (`(A ∪ B) \ (A ∩ B)`: in `A` or `B`, excluding overlap)
 * - **`!`** = **Difference / Negation** (`A ! B` = `A \ B`: everything in `A` not in `B`; unary `!A` = `U \ A`)
 * - **`( ... )`** = grouping
 *
 * Precedence: `( ... )` > unary `!` > left-associative `{ &, |, ! }`.
 * Adjacent atoms (e.g. `@c@v`, `(@c&@v)@x`, `@c(@v!@y)`, `fi`) or whitespace/`+` form
 * consecutive sequence slots ("followed by").
 */
object RulePattern {

    sealed interface Expr {
        data class Lit(val codePoint: Int) : Expr
        data class ClassRef(val name: String) : Expr
        data class Not(val inner: Expr) : Expr
        data class Union(val left: Expr, val right: Expr) : Expr
        data class Xor(val left: Expr, val right: Expr) : Expr
        data class Diff(val left: Expr, val right: Expr) : Expr
    }

    private sealed interface Tok {
        data class Atom(val text: String) : Tok
        data object OpUnion : Tok
        data object OpXor : Tok
        data object OpDiff : Tok
    }

    private fun isHexDigit(c: Char): Boolean =
        c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'

    private fun isClassChar(c: Char): Boolean =
        c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_'

    /**
     * Splits a sequence string (e.g. `"@c@v"`, `"(@c&@v)@x"`, `"@c!@v (@x|@y)"`, `"fi"`,
     * `"U+E000U+E001"`) into consecutive slot expression strings.
     *
     * Spaces around `&`, `|`, and binary `!` (or inside parentheses) stay inside the same slot.
     * Adjacent atoms with or without spaces form consecutive sequence slots.
     */
    fun parseSequence(raw: String): List<String> {
        val s = raw.trim()
        if (s.isEmpty()) return emptyList()

        val tokens = mutableListOf<Tok>()
        var i = 0
        val n = s.length

        fun readAtomAt(startIdx: Int): Pair<String?, Int> {
            var k = startIdx
            while (k < n && s[k].isWhitespace()) k++
            if (k >= n) return null to k
            val notPrefix = StringBuilder()
            while (k < n && s[k] == '!') {
                notPrefix.append('!')
                k++
                while (k < n && s[k].isWhitespace()) k++
            }
            if (k >= n) return null to k
            val c = s[k]
            return when {
                c == '(' -> {
                    var depth = 0
                    val pStart = k
                    while (k < n) {
                        val ch = s[k]
                        if (ch == '(') depth++
                        else if (ch == ')') {
                            depth--
                            if (depth == 0) {
                                k++
                                break
                            }
                        }
                        k++
                    }
                    "$notPrefix${s.substring(pStart, k).trim()}" to k
                }
                c == '@' -> {
                    val cStart = k
                    k++
                    while (k < n && isClassChar(s[k])) k++
                    if (k > cStart + 1) "$notPrefix${s.substring(cStart, k)}" to k
                    else null to k
                }
                (c == 'U' || c == 'u') && k + 2 < n && s[k + 1] == '+' && isHexDigit(s[k + 2]) -> {
                    val uStart = k
                    k += 2
                    while (k < n && isHexDigit(s[k])) k++
                    "$notPrefix${s.substring(uStart, k)}" to k
                }
                c == '0' && k + 2 < n && (s[k + 1] == 'x' || s[k + 1] == 'X') && isHexDigit(s[k + 2]) -> {
                    val hStart = k
                    k += 2
                    while (k < n && isHexDigit(s[k])) k++
                    "$notPrefix${s.substring(hStart, k)}" to k
                }
                c == '|' || c == '&' || c == ')' -> null to k
                else -> {
                    val cp = s.codePointAt(k)
                    val ch = String(Character.toChars(cp))
                    "$notPrefix$ch" to (k + Character.charCount(cp))
                }
            }
        }

        while (i < n) {
            val c = s[i]
            when {
                c.isWhitespace() || c == ',' || c == '+' -> i++
                c == '&' -> {
                    tokens.add(Tok.OpUnion)
                    i++
                }
                c == '|' -> {
                    tokens.add(Tok.OpXor)
                    i++
                }
                c == '!' && tokens.lastOrNull() is Tok.Atom -> {
                    tokens.add(Tok.OpDiff)
                    i++
                }
                c == ')' -> i++
                else -> {
                    val (atom, nextIdx) = readAtomAt(i)
                    if (atom != null) tokens.add(Tok.Atom(atom))
                    i = if (nextIdx > i) nextIdx else i + 1
                }
            }
        }

        if (tokens.isEmpty()) return emptyList()

        val slots = mutableListOf<String>()
        var ti = 0
        while (ti < tokens.size) {
            val tok = tokens[ti]
            if (tok is Tok.Atom) {
                val sb = StringBuilder(tok.text)
                ti++
                while (ti + 1 < tokens.size) {
                    val op = tokens[ti]
                    val rhs = tokens[ti + 1]
                    val sym = when (op) {
                        is Tok.OpUnion -> " & "
                        is Tok.OpXor -> " | "
                        is Tok.OpDiff -> " ! "
                        is Tok.Atom -> null
                    }
                    if (sym != null && rhs is Tok.Atom) {
                        sb.append(sym).append(rhs.text)
                        ti += 2
                    } else {
                        break
                    }
                }
                slots.add(sb.toString())
            } else {
                ti++
            }
        }
        return slots
    }

    /** Parses a single slot expression. Returns null if empty or syntactically invalid. */
    fun parseSlotExpr(raw: String): Expr? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        val p = ExprParser(s)
        val expr = p.parseSetExpr() ?: return null
        p.skipWs()
        return if (p.pos == s.length) expr else null
    }

    /** Returns unknown `@class` names referenced in [slotExpr]. */
    fun findUnknownClasses(slotExpr: String, classes: Map<String, List<Int>>): List<String> {
        val expr = parseSlotExpr(slotExpr) ?: return emptyList()
        val missing = linkedSetOf<String>()
        fun walk(e: Expr) {
            when (e) {
                is Expr.ClassRef -> if (e.name !in classes) missing.add(e.name)
                is Expr.Not -> walk(e.inner)
                is Expr.Union -> { walk(e.left); walk(e.right) }
                is Expr.Xor -> { walk(e.left); walk(e.right) }
                is Expr.Diff -> { walk(e.left); walk(e.right) }
                is Expr.Lit -> Unit
            }
        }
        walk(expr)
        return missing.toList()
    }

    /** Returns true if [expr] matches [codePoint] under [classes]. */
    fun matchesSlot(expr: String, codePoint: Int, classes: Map<String, List<Int>>): Boolean {
        val parsed = parseSlotExpr(expr) ?: return false
        return evalMatch(parsed, codePoint, classes)
    }

    private fun evalMatch(expr: Expr, cp: Int, classes: Map<String, List<Int>>): Boolean = when (expr) {
        is Expr.Lit -> expr.codePoint == cp
        is Expr.ClassRef -> classes[expr.name]?.contains(cp) == true
        is Expr.Not -> !evalMatch(expr.inner, cp, classes)
        is Expr.Union -> evalMatch(expr.left, cp, classes) || evalMatch(expr.right, cp, classes)
        is Expr.Xor -> evalMatch(expr.left, cp, classes) xor evalMatch(expr.right, cp, classes)
        is Expr.Diff -> evalMatch(expr.left, cp, classes) && !evalMatch(expr.right, cp, classes)
    }

    /**
     * Evaluates a single slot expression into its ordered distinct Unicode code points.
     * - `&` (Union): `A ∪ B`
     * - `|` (XOR): `(A ∪ B) \ (A ∩ B)`
     * - `!` (Difference / Negation): `A ! B` = `A \ B`, unary `!A` filters [universe]
     */
    fun expandSlot(
        expr: String,
        classes: Map<String, List<Int>>,
        universe: Collection<Int> = emptyList()
    ): List<Int> {
        val parsed = parseSlotExpr(expr) ?: return emptyList()
        return evalExpand(parsed, classes, universe)
    }

    private fun evalExpand(
        expr: Expr,
        classes: Map<String, List<Int>>,
        universe: Collection<Int>
    ): List<Int> = when (expr) {
        is Expr.Lit -> listOf(expr.codePoint)
        is Expr.ClassRef -> classes[expr.name]?.distinct().orEmpty()
        is Expr.Not -> universe.filter { !evalMatch(expr.inner, it, classes) }.distinct()
        is Expr.Union -> {
            val out = linkedSetOf<Int>()
            out.addAll(evalExpand(expr.left, classes, universe))
            out.addAll(evalExpand(expr.right, classes, universe))
            out.toList()
        }
        is Expr.Xor -> {
            val left = evalExpand(expr.left, classes, universe)
            val right = evalExpand(expr.right, classes, universe)
            val leftSet = left.toHashSet()
            val rightSet = right.toHashSet()
            val out = linkedSetOf<Int>()
            left.forEach { if (it !in rightSet) out.add(it) }
            right.forEach { if (it !in leftSet) out.add(it) }
            out.toList()
        }
        is Expr.Diff -> {
            evalExpand(expr.left, classes, universe)
                .filter { !evalMatch(expr.right, it, classes) }
                .distinct()
        }
    }

    /**
     * Splits an exception string into top-level comma-separated forbidden sequence branches
     * (respecting parentheses; `,` avoids conflicting with `|` XOR, `&` union, and `-` diff).
     */
    fun splitExclusionBranches(excludeExpr: String): List<List<String>> {
        val s = excludeExpr.trim()
        if (s.isEmpty()) return emptyList()
        val branches = mutableListOf<String>()
        var depth = 0
        var start = 0
        for (i in s.indices) {
            when (s[i]) {
                '(' -> depth++
                ')' -> if (depth > 0) depth--
                ',' -> if (depth == 0) {
                    branches.add(s.substring(start, i).trim())
                    start = i + 1
                }
            }
        }
        branches.add(s.substring(start).trim())
        return branches.map(::parseSequence).filter { it.isNotEmpty() }
    }

    /** Returns true if [seqCodePoints] matches any comma-separated sequence branch in [excludeExpr]. */
    fun matchesSequenceExclusion(
        excludeExpr: String,
        seqCodePoints: List<Int>,
        classes: Map<String, List<Int>>
    ): Boolean {
        if (excludeExpr.isBlank() || seqCodePoints.isEmpty()) return false
        for (branch in splitExclusionBranches(excludeExpr)) {
            if (branch.size == seqCodePoints.size && branch.indices.all { idx ->
                    matchesSlot(branch[idx], seqCodePoints[idx], classes)
                }
            ) {
                return true
            }
        }
        return false
    }

    /** Returns true if the suffix of [tokensBefore] matches any comma-separated branch in [excludeExpr]. */
    fun matchesBacktrackExclusion(
        excludeExpr: String,
        tokensBefore: List<Int>,
        classes: Map<String, List<Int>>
    ): Boolean {
        if (excludeExpr.isBlank() || tokensBefore.isEmpty()) return false
        for (branch in splitExclusionBranches(excludeExpr)) {
            if (tokensBefore.size >= branch.size) {
                val offset = tokensBefore.size - branch.size
                if (branch.indices.all { k -> matchesSlot(branch[k], tokensBefore[offset + k], classes) }) {
                    return true
                }
            }
        }
        return false
    }

    /** Returns true if the prefix of [tokensAfter] matches any comma-separated branch in [excludeExpr]. */
    fun matchesLookaheadExclusion(
        excludeExpr: String,
        tokensAfter: List<Int>,
        classes: Map<String, List<Int>>
    ): Boolean {
        if (excludeExpr.isBlank() || tokensAfter.isEmpty()) return false
        for (branch in splitExclusionBranches(excludeExpr)) {
            if (tokensAfter.size >= branch.size &&
                branch.indices.all { k -> matchesSlot(branch[k], tokensAfter[k], classes) }
            ) {
                return true
            }
        }
        return false
    }

    /** Expands a sequence of slot expressions into concrete combinations (capped at [maxCombos]). */
    fun expandSequenceCombos(
        slots: List<String>,
        classes: Map<String, List<Int>>,
        maxCombos: Int = 256,
        universe: Collection<Int> = emptyList()
    ): List<List<Int>> {
        if (slots.isEmpty()) return emptyList()
        val expanded = slots.map { expandSlot(it, classes, universe) }
        if (expanded.any { it.isEmpty() }) return emptyList()
        var acc = mutableListOf(emptyList<Int>())
        for (slotSet in expanded) {
            val next = mutableListOf<List<Int>>()
            outer@ for (prefix in acc) {
                for (cp in slotSet) {
                    next.add(prefix + cp)
                    if (next.size >= maxCombos) break@outer
                }
            }
            acc = next
        }
        return acc
    }

    /** Evaluates a class-member definition string into distinct Unicode code points. */
    fun expandMembers(
        raw: String,
        classes: Map<String, List<Int>>,
        universe: Collection<Int> = emptyList()
    ): List<Int> =
        parseSequence(raw).flatMap { expandSlot(it, classes, universe) }.distinct()

    /** Formats a slot expression concisely for UI badges. */
    fun formatSlotDisplay(slotExpr: String): String {
        val parsed = parseSlotExpr(slotExpr) ?: return slotExpr.trim()
        fun fmt(e: Expr, parentIsBinary: Boolean = false): String = when (e) {
            is Expr.Lit -> {
                val cp = e.codePoint
                if (cp in 0x21..0x10FFFF && !Character.isISOControl(cp)) String(Character.toChars(cp))
                else "U+${cp.toString(16).uppercase().padStart(4, '0')}"
            }
            is Expr.ClassRef -> "@${e.name}"
            is Expr.Not -> "!${fmt(e.inner, parentIsBinary = true)}"
            is Expr.Union -> {
                val inner = "${fmt(e.left, false)} & ${fmt(e.right, false)}"
                if (parentIsBinary) "($inner)" else inner
            }
            is Expr.Xor -> {
                val inner = "${fmt(e.left, false)} | ${fmt(e.right, false)}"
                if (parentIsBinary) "($inner)" else inner
            }
            is Expr.Diff -> {
                val inner = "${fmt(e.left, false)} ! ${fmt(e.right, false)}"
                if (parentIsBinary) "($inner)" else inner
            }
        }
        return fmt(parsed)
    }

    /** Returns true if [slotExpr] uses `@class`, `&`, `|`, `!`, or parentheses. */
    fun isComplex(slotExpr: String): Boolean =
        slotExpr.any { it == '@' || it == '&' || it == '|' || it == '!' || it == '(' || it == ')' }

    private class ExprParser(private val s: String) {
        var pos = 0

        fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        // Left-associative equal precedence for & (Union), | (XOR), ! (Diff)
        fun parseSetExpr(): Expr? {
            var left = parseNot() ?: return null
            while (true) {
                skipWs()
                if (pos >= s.length) break
                val op = s[pos]
                if (op == '&' || op == '|' || op == '!') {
                    pos++
                    val right = parseNot() ?: return null
                    left = when (op) {
                        '&' -> Expr.Union(left, right)
                        '|' -> Expr.Xor(left, right)
                        else -> Expr.Diff(left, right)
                    }
                } else {
                    break
                }
            }
            return left
        }

        fun parseNot(): Expr? {
            skipWs()
            if (pos < s.length && s[pos] == '!') {
                pos++
                val inner = parseNot() ?: return null
                return Expr.Not(inner)
            }
            return parseAtom()
        }

        fun parseAtom(): Expr? {
            skipWs()
            if (pos >= s.length) return null
            val c = s[pos]
            return when {
                c == '(' -> {
                    pos++
                    val inner = parseSetExpr() ?: return null
                    skipWs()
                    if (pos >= s.length || s[pos] != ')') return null
                    pos++
                    inner
                }
                c == '@' -> {
                    pos++
                    val start = pos
                    while (pos < s.length && isClassChar(s[pos])) pos++
                    if (pos == start) null else Expr.ClassRef(s.substring(start, pos))
                }
                (c == 'U' || c == 'u') && pos + 2 < s.length && s[pos + 1] == '+' && isHexDigit(s[pos + 2]) -> {
                    pos += 2
                    val start = pos
                    while (pos < s.length && isHexDigit(s[pos])) pos++
                    s.substring(start, pos).toIntOrNull(16)?.takeIf { it in 0..0x10FFFF }?.let(Expr::Lit)
                }
                c == '0' && pos + 2 < s.length && (s[pos + 1] == 'x' || s[pos + 1] == 'X') && isHexDigit(s[pos + 2]) -> {
                    pos += 2
                    val start = pos
                    while (pos < s.length && isHexDigit(s[pos])) pos++
                    s.substring(start, pos).toIntOrNull(16)?.takeIf { it in 0..0x10FFFF }?.let(Expr::Lit)
                }
                c == '|' || c == '&' || c == ')' || c == '!' -> null
                else -> {
                    val cp = s.codePointAt(pos)
                    pos += Character.charCount(cp)
                    Expr.Lit(cp)
                }
            }
        }
    }
}
