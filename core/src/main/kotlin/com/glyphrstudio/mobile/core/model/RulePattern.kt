package com.glyphrstudio.mobile.core.model

/**
 * Pure-Kotlin recursive-descent parser & evaluator for the Glyphr Mobile Class Algebra DSL.
 *
 * Supported operators (`|` has been completely removed and is strictly rejected):
 * - **`&`** = **Union** (`A ∪ B`: flat deduplicated union)
 * - **`!`** = **Difference / Negation** (`A ! B` = `A \ B`; unary `!A` = `U \ A`)
 * - **`^`** = **Intersection** (`A ∩ B`: glyphs present in both sets)
 * - **`.suffix`** = **Suffix Transform** (`@c.init`: maps each `g` in `@c` to `g.suffix`, filtered to existing glyphs)
 * - **`( ... )`** = grouping
 *
 * Precedence: `( ... )` > postfix `.suffix` > unary `!` > `^` (intersection) > left-associative `{ &, ! }`.
 * Context-sensitive adjacency (`@c@v` or `@c @v`):
 * - In rule patterns (left side): consecutive glyph sequence slots `[@c] [@v]`.
 * - In class definitions & ligature generation: Cartesian product unrolled longest-sequence-first.
 */
object RulePattern {

    sealed interface Expr {
        data class Lit(val codePoint: Int) : Expr
        data class GlyphName(val name: String) : Expr
        data class ClassRef(val name: String) : Expr
        data class Not(val inner: Expr) : Expr
        data class Suffix(val inner: Expr, val suffix: String) : Expr
        data class Union(val left: Expr, val right: Expr) : Expr
        data class Intersect(val left: Expr, val right: Expr) : Expr
        data class Diff(val left: Expr, val right: Expr) : Expr
    }

    data class ClassAlgebraResult(
        val resolvedCodePoints: Map<String, List<Int>>,
        val resolvedGlyphNames: Map<String, List<String>>,
        val evaluationOrder: List<String>,
        val cycles: List<List<String>>,
        val emptyClasses: List<String>,
        val warnings: List<String>
    )

    private sealed interface Tok {
        data class Atom(val text: String) : Tok
        data object OpUnion : Tok
        data object OpIntersect : Tok
        data object OpDiff : Tok
    }

    private fun isHexDigit(c: Char): Boolean =
        c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'

    private fun isClassChar(c: Char): Boolean =
        c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_'

    private fun isSuffixChar(c: Char): Boolean =
        c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_'

    /** Returns true if [raw] contains the removed `|` operator. */
    fun containsPipeOperator(raw: String): Boolean = raw.contains('|')

    /**
     * Validates a DSL expression string, returning a human-readable error message or `null` if valid.
     * Strictly rejects the removed `|` operator.
     */
    fun validateExpression(raw: String): String? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        if (containsPipeOperator(s)) {
            return "Operator '|' was removed. Use '&' (union), '^' (intersection), or '!' (difference)."
        }
        val slots = parseSequence(s)
        if (slots.isEmpty()) return "Invalid pattern syntax: '$s'."
        for (slot in slots) {
            if (parseSlotExpr(slot) == null) return "Invalid slot expression: '$slot'."
        }
        return null
    }

    /**
     * Splits a sequence string (e.g. `"@c@v"`, `"@c.init@v.fina"`, `"(@c&@v)@x"`,
     * `"@c!@v (@x^@y)"`, `"fi"`, `"U+E000U+E001"`) into consecutive slot expression strings.
     *
     * Spaces around `&`, `^`, and binary `!` (or inside parentheses) stay inside the same slot.
     * Returns an empty list if the removed `|` operator is present.
     */
    fun parseSequence(raw: String): List<String> {
        val s = raw.trim()
        if (s.isEmpty() || containsPipeOperator(s)) return emptyList()

        val tokens = mutableListOf<Tok>()
        var i = 0
        val n = s.length

        fun readSuffixes(fromIdx: Int): Pair<String, Int> {
            var k = fromIdx
            val sb = StringBuilder()
            while (k + 1 < n && s[k] == '.' && isSuffixChar(s[k + 1])) {
                sb.append('.')
                k++
                while (k < n && isSuffixChar(s[k])) {
                    sb.append(s[k])
                    k++
                }
            }
            return sb.toString() to k
        }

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
            val base: Pair<String?, Int> = when {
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
                c == '^' || c == '&' || c == ')' -> null to k
                else -> {
                    val cp = s.codePointAt(k)
                    val ch = String(Character.toChars(cp))
                    "$notPrefix$ch" to (k + Character.charCount(cp))
                }
            }
            val atomText = base.first ?: return base
            val (suffix, afterSuffix) = readSuffixes(base.second)
            return "$atomText$suffix" to afterSuffix
        }

        while (i < n) {
            val c = s[i]
            when {
                c.isWhitespace() || c == ',' || c == '+' -> i++
                c == '&' -> {
                    tokens.add(Tok.OpUnion)
                    i++
                }
                c == '^' -> {
                    tokens.add(Tok.OpIntersect)
                    i++
                }
                c == '!' && tokens.lastOrNull() is Tok.Atom -> {
                    tokens.add(Tok.OpDiff)
                    i++
                }
                c == ')' -> return emptyList()
                else -> {
                    val (atom, nextIdx) = readAtomAt(i)
                    if (atom == null) return emptyList()
                    tokens.add(Tok.Atom(atom))
                    i = if (nextIdx > i) nextIdx else i + 1
                }
            }
        }

        if (tokens.isEmpty()) return emptyList()

        val slots = mutableListOf<String>()
        var ti = 0
        while (ti < tokens.size) {
            val tok = tokens[ti]
            if (tok !is Tok.Atom) return emptyList()
            val sb = StringBuilder(tok.text)
            ti++
            while (ti < tokens.size && tokens[ti] !is Tok.Atom) {
                if (ti + 1 >= tokens.size) return emptyList()
                val op = tokens[ti]
                val rhs = tokens[ti + 1]
                val sym = when (op) {
                    is Tok.OpUnion -> " & "
                    is Tok.OpIntersect -> " ^ "
                    is Tok.OpDiff -> " ! "
                    is Tok.Atom -> return emptyList()
                }
                if (rhs !is Tok.Atom) return emptyList()
                sb.append(sym).append(rhs.text)
                ti += 2
            }
            slots.add(sb.toString())
        }
        return slots
    }

    /** Parses a single slot expression. Returns null if empty, contains `|`, or is invalid. */
    fun parseSlotExpr(raw: String): Expr? {
        val s = raw.trim()
        if (s.isEmpty() || containsPipeOperator(s)) return null
        val p = ExprParser(s)
        val expr = p.parseUnionDiff() ?: return null
        p.skipWs()
        return if (p.pos == s.length) expr else null
    }

    /** Extracts all `@class` references inside a raw DSL string (ignoring invalid syntax). */
    fun extractClassRefs(raw: String): Set<String> {
        val refs = linkedSetOf<String>()
        val regex = Regex("@([A-Za-z0-9_]+)")
        for (m in regex.findAll(raw)) refs.add(m.groupValues[1])
        return refs
    }

    /** Returns unknown `@class` names referenced in [slotExpr]. */
    fun findUnknownClasses(slotExpr: String, classes: Map<String, List<Int>>): List<String> {
        val expr = parseSlotExpr(slotExpr) ?: return emptyList()
        val missing = linkedSetOf<String>()
        fun walk(e: Expr) {
            when (e) {
                is Expr.ClassRef -> if (e.name !in classes) missing.add(e.name)
                is Expr.Not -> walk(e.inner)
                is Expr.Suffix -> walk(e.inner)
                is Expr.Union -> { walk(e.left); walk(e.right) }
                is Expr.Intersect -> { walk(e.left); walk(e.right) }
                is Expr.Diff -> { walk(e.left); walk(e.right) }
                is Expr.Lit, is Expr.GlyphName -> Unit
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
        is Expr.GlyphName -> false
        is Expr.ClassRef -> classes[expr.name]?.contains(cp) == true
        is Expr.Not -> !evalMatch(expr.inner, cp, classes)
        is Expr.Suffix -> false // Suffix-transformed glyphs do not share the base code point
        is Expr.Union -> evalMatch(expr.left, cp, classes) || evalMatch(expr.right, cp, classes)
        is Expr.Intersect -> evalMatch(expr.left, cp, classes) && evalMatch(expr.right, cp, classes)
        is Expr.Diff -> evalMatch(expr.left, cp, classes) && !evalMatch(expr.right, cp, classes)
    }

    /**
     * Evaluates a single slot expression into its ordered distinct Unicode code points.
     * - `&` (Union): `A ∪ B`
     * - `^` (Intersection): `A ∩ B`
     * - `!` (Difference / Negation): `A ! B` = `A \ B`, unary `!A` filters [universe]
     * - `.suffix`: returns empty at the code-point level (use [expandSlotToGlyphNames] for glyph names).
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
        is Expr.GlyphName -> emptyList()
        is Expr.ClassRef -> classes[expr.name]?.distinct().orEmpty()
        is Expr.Not -> universe.filter { !evalMatch(expr.inner, it, classes) }.distinct()
        is Expr.Suffix -> emptyList()
        is Expr.Union -> {
            val out = linkedSetOf<Int>()
            out.addAll(evalExpand(expr.left, classes, universe))
            out.addAll(evalExpand(expr.right, classes, universe))
            out.toList()
        }
        is Expr.Intersect -> {
            if (expr.right is Expr.Not && universe.isEmpty()) {
                evalExpand(expr.left, classes, universe).filter { !evalMatch(expr.right.inner, it, classes) }.distinct()
            } else {
                val rightSet = evalExpand(expr.right, classes, universe).toHashSet()
                evalExpand(expr.left, classes, universe).filter { it in rightSet }.distinct()
            }
        }
        is Expr.Diff -> {
            if (expr.right is Expr.Not && universe.isEmpty()) {
                evalExpand(expr.left, classes, universe).filter { evalMatch(expr.right.inner, it, classes) }.distinct()
            } else {
                val rightSet = evalExpand(expr.right, classes, universe).toHashSet()
                evalExpand(expr.left, classes, universe).filter { it !in rightSet }.distinct()
            }
        }
    }

    /**
     * Evaluates a single slot expression into ordered distinct OpenType glyph names,
     * supporting `.suffix` transforms (filtered strictly to [existingGlyphNames]).
     */
    fun expandSlotToGlyphNames(
        expr: String,
        glyphClasses: Map<String, List<String>>,
        existingGlyphNames: Set<String>,
        codePointToGlyphName: (Int) -> String,
        universeGlyphNames: Collection<String> = emptyList()
    ): List<String> {
        val parsed = parseSlotExpr(expr) ?: return emptyList()
        val universe = if (universeGlyphNames.isNotEmpty()) universeGlyphNames.distinct()
        else existingGlyphNames.filterNot { it == ".notdef" }
        return evalExpandNames(parsed, glyphClasses, existingGlyphNames, codePointToGlyphName, universe)
    }

    private fun evalExpandNames(
        expr: Expr,
        glyphClasses: Map<String, List<String>>,
        existingGlyphNames: Set<String>,
        codePointToGlyphName: (Int) -> String,
        universe: List<String>
    ): List<String> = when (expr) {
        is Expr.Lit -> listOf(codePointToGlyphName(expr.codePoint))
        is Expr.GlyphName -> listOf(expr.name)
        is Expr.ClassRef -> glyphClasses[expr.name]?.distinct().orEmpty()
        is Expr.Not -> {
            val innerSet = evalExpandNames(expr.inner, glyphClasses, existingGlyphNames, codePointToGlyphName, universe).toHashSet()
            universe.filter { it !in innerSet }.distinct()
        }
        is Expr.Suffix -> {
            val bases = evalExpandNames(expr.inner, glyphClasses, existingGlyphNames, codePointToGlyphName, universe)
            bases.mapNotNull { base ->
                val candidate = "$base.${expr.suffix}"
                if (candidate in existingGlyphNames) candidate else null
            }.distinct()
        }
        is Expr.Union -> {
            val out = linkedSetOf<String>()
            out.addAll(evalExpandNames(expr.left, glyphClasses, existingGlyphNames, codePointToGlyphName, universe))
            out.addAll(evalExpandNames(expr.right, glyphClasses, existingGlyphNames, codePointToGlyphName, universe))
            out.toList()
        }
        is Expr.Intersect -> {
            val rightSet = evalExpandNames(expr.right, glyphClasses, existingGlyphNames, codePointToGlyphName, universe).toHashSet()
            evalExpandNames(expr.left, glyphClasses, existingGlyphNames, codePointToGlyphName, universe)
                .filter { it in rightSet }.distinct()
        }
        is Expr.Diff -> {
            val rightSet = evalExpandNames(expr.right, glyphClasses, existingGlyphNames, codePointToGlyphName, universe).toHashSet()
            evalExpandNames(expr.left, glyphClasses, existingGlyphNames, codePointToGlyphName, universe)
                .filter { it !in rightSet }.distinct()
        }
    }

    /**
     * Resolves static class lists plus DSL [classExpressions] with topological sorting,
     * cycle detection, `|` rejection, `.suffix` filtering, Cartesian `@c@v` expansion,
     * and empty-set guards (empty classes are skipped with a non-fatal warning).
     */
    fun evaluateClassDefinitions(
        staticClasses: Map<String, List<Int>>,
        classExpressions: Map<String, String>,
        existingGlyphNames: Set<String>,
        codePointToGlyphName: (Int) -> String,
        glyphNameToCodePoint: (String) -> Int? = { null },
        universeGlyphNames: Collection<String> = emptyList()
    ): ClassAlgebraResult {
        val warnings = mutableListOf<String>()
        val cycles = mutableListOf<List<String>>()
        val emptyClasses = mutableListOf<String>()
        val resolvedNames = linkedMapOf<String, List<String>>()
        val resolvedCps = linkedMapOf<String, List<Int>>()

        // Seed static classes (skip empty static classes with warning)
        for ((name, cps) in staticClasses) {
            if (name in classExpressions && classExpressions[name]!!.isNotBlank()) continue
            val clean = cps.distinct()
            if (clean.isEmpty()) {
                emptyClasses += name
                warnings += "Class @$name is empty and was skipped."
            } else {
                resolvedCps[name] = clean
                resolvedNames[name] = clean.map(codePointToGlyphName).distinct()
            }
        }

        val exprEntries = classExpressions.filterValues { it.isNotBlank() }
        val deps = mutableMapOf<String, Set<String>>()
        for ((name, rawExpr) in exprEntries) {
            if (containsPipeOperator(rawExpr)) {
                warnings += "Class @$name uses removed operator '|' and was skipped."
                continue
            }
            deps[name] = extractClassRefs(rawExpr).filter { it in exprEntries }.toSet()
        }

        // DFS topological sort with cycle detection
        val state = mutableMapOf<String, Int>() // 0=unvisited, 1=visiting, 2=done
        val stack = ArrayDeque<String>()
        val order = mutableListOf<String>()
        val cyclicNames = mutableSetOf<String>()

        fun visit(name: String) {
            val st = state[name] ?: 0
            if (st == 2) return
            if (st == 1) {
                val idx = stack.indexOf(name)
                val cycle = if (idx >= 0) stack.toList().subList(idx, stack.size) + name else listOf(name, name)
                cycles += cycle
                cyclicNames.addAll(cycle)
                warnings += "Cyclic class definition detected: ${cycle.joinToString(" -> ") { "@$it" }}."
                return
            }
            state[name] = 1
            stack.addLast(name)
            for (d in deps[name].orEmpty()) {
                visit(d)
            }
            stack.removeLast()
            state[name] = 2
            order += name
        }

        for (name in deps.keys) visit(name)

        val universe = if (universeGlyphNames.isNotEmpty()) universeGlyphNames.distinct()
        else existingGlyphNames.filterNot { it == ".notdef" }

        for (name in order) {
            if (name in cyclicNames) continue
            val rawExpr = exprEntries[name] ?: continue
            val groups = splitClassDefGroups(rawExpr)
            if (groups.isEmpty()) {
                warnings += "Class @$name has invalid expression '$rawExpr' and was skipped."
                continue
            }
            val unionNames = linkedSetOf<String>()
            var anyInvalid = false
            for (group in groups) {
                val slots = parseSequence(group)
                if (slots.isEmpty()) {
                    anyInvalid = true
                    continue
                }
                val groupNames = if (slots.size == 1) {
                    expandSlotToGlyphNames(slots[0], resolvedNames, existingGlyphNames, codePointToGlyphName, universe)
                } else {
                    // Truly adjacent tokens without whitespace/comma (@c@v) expand to Cartesian product!
                    val expandedSlots = slots.map {
                        expandSlotToGlyphNames(it, resolvedNames, existingGlyphNames, codePointToGlyphName, universe)
                    }
                    if (expandedSlots.any { it.isEmpty() }) {
                        emptyList()
                    } else {
                        var acc = listOf(emptyList<String>())
                        for (slotList in expandedSlots) {
                            val next = mutableListOf<List<String>>()
                            outer@ for (prefix in acc) {
                                for (g in slotList) {
                                    next.add(prefix + g)
                                    if (next.size >= 512) break@outer
                                }
                            }
                            acc = next
                        }
                        acc.mapNotNull { tuple ->
                            val underscored = tuple.joinToString("_")
                            val concatenated = tuple.joinToString("")
                            when {
                                underscored in existingGlyphNames -> underscored
                                concatenated in existingGlyphNames -> concatenated
                                existingGlyphNames.isEmpty() -> concatenated
                                else -> null
                            }
                        }.distinct()
                    }
                }
                unionNames.addAll(groupNames)
            }
            val names = unionNames.toList()
            if (names.isEmpty()) {
                if (anyInvalid) {
                    warnings += "Class @$name has invalid expression '$rawExpr' and was skipped."
                } else {
                    // Fallback to pre-seeded static members if the expression used literal glyphs
                    val staticFallback = staticClasses[name]?.distinct().orEmpty()
                    if (staticFallback.isNotEmpty()) {
                        resolvedCps[name] = staticFallback
                        resolvedNames[name] = staticFallback.map(codePointToGlyphName).distinct()
                        continue
                    }
                    emptyClasses += name
                    warnings += "Class @$name evaluated to empty for '$rawExpr' and was skipped."
                }
            } else {
                resolvedNames[name] = names
                val cps = names.mapNotNull(glyphNameToCodePoint).distinct()
                if (cps.isNotEmpty()) resolvedCps[name] = cps
            }
        }

        return ClassAlgebraResult(
            resolvedCodePoints = resolvedCps,
            resolvedGlyphNames = resolvedNames,
            evaluationOrder = order.filterNot { it in cyclicNames },
            cycles = cycles,
            emptyClasses = emptyClasses,
            warnings = warnings
        )
    }

    /**
     * Splits a class-definition expression into top-level union groups separated by whitespace/commas
     * (outside parentheses and NOT around `&`, `^`, or `!` operators), so `"a e i o u"` and
     * `"a, e, i, o, u"` expand as a union of 5 members while `"@c@v"` stays adjacent for Cartesian
     * expansion and `"@c & @v"` / `"(@c ! @x)"` stay intact.
     */
    fun splitClassDefGroups(raw: String): List<String> {
        val s = raw.trim()
        if (s.isEmpty()) return emptyList()
        val rawParts = mutableListOf<String>()
        var depth = 0
        var start = 0
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '(' -> depth++
                c == ')' -> depth = (depth - 1).coerceAtLeast(0)
                depth == 0 && (c.isWhitespace() || c == ',') -> {
                    if (i > start) rawParts += s.substring(start, i)
                    while (i < s.length && (s[i].isWhitespace() || s[i] == ',')) i++
                    start = i
                    continue
                }
            }
            i++
        }
        if (start < s.length) rawParts += s.substring(start)

        // Merge parts attached to binary/unary operators (&, ^, !)
        val merged = mutableListOf<String>()
        fun endsWithOp(t: String): Boolean = t.endsWith("&") || t.endsWith("^") || t.endsWith("!")
        fun startsWithBinOp(t: String): Boolean = t.startsWith("&") || t.startsWith("^") || t.startsWith("!")
        for (part in rawParts) {
            if (merged.isNotEmpty() && (endsWithOp(merged.last()) || startsWithBinOp(part))) {
                merged[merged.lastIndex] = "${merged.last()} $part"
            } else {
                merged += part
            }
        }
        return merged
    }

    /**
     * Splits an exclusion pattern into comma-separated sequence branches
     * (respecting parentheses; `,` avoids conflicting with `&` union, `^` intersect, and `!` diff).
     */
    fun splitExclusionBranches(excludeExpr: String): List<List<String>> {
        val s = excludeExpr.trim()
        if (s.isEmpty() || containsPipeOperator(s)) return emptyList()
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

    /** Expands a sequence of slot expressions into concrete glyph-name combinations (supporting `.suffix`). */
    fun expandSequenceCombosToNames(
        slots: List<String>,
        glyphClasses: Map<String, List<String>>,
        existingGlyphNames: Set<String>,
        codePointToGlyphName: (Int) -> String,
        maxCombos: Int = 512,
        universeGlyphNames: Collection<String> = emptyList()
    ): List<List<String>> {
        if (slots.isEmpty()) return emptyList()
        val expanded = slots.map {
            expandSlotToGlyphNames(it, glyphClasses, existingGlyphNames, codePointToGlyphName, universeGlyphNames)
        }
        if (expanded.any { it.isEmpty() }) return emptyList()
        var acc = mutableListOf(emptyList<String>())
        for (slotSet in expanded) {
            val next = mutableListOf<List<String>>()
            outer@ for (prefix in acc) {
                for (name in slotSet) {
                    next.add(prefix + name)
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
    ): List<Int> {
        if (containsPipeOperator(raw)) return emptyList()
        return parseSequence(raw).flatMap { expandSlot(it, classes, universe) }.distinct()
    }

    /** Formats a slot expression concisely for UI badges. */
    fun formatSlotDisplay(slotExpr: String): String {
        val parsed = parseSlotExpr(slotExpr) ?: return slotExpr.trim()
        fun fmt(e: Expr, parentIsBinary: Boolean = false): String = when (e) {
            is Expr.Lit -> {
                val cp = e.codePoint
                if (cp in 0x21..0x10FFFF && !Character.isISOControl(cp)) String(Character.toChars(cp))
                else "U+${cp.toString(16).uppercase().padStart(4, '0')}"
            }
            is Expr.GlyphName -> e.name
            is Expr.ClassRef -> "@${e.name}"
            is Expr.Not -> "!${fmt(e.inner, parentIsBinary = true)}"
            is Expr.Suffix -> "${fmt(e.inner, parentIsBinary = true)}.${e.suffix}"
            is Expr.Union -> {
                val inner = "${fmt(e.left, false)} & ${fmt(e.right, false)}"
                if (parentIsBinary) "($inner)" else inner
            }
            is Expr.Intersect -> {
                val inner = "${fmt(e.left, false)} ^ ${fmt(e.right, false)}"
                if (parentIsBinary) "($inner)" else inner
            }
            is Expr.Diff -> {
                val inner = "${fmt(e.left, false)} ! ${fmt(e.right, false)}"
                if (parentIsBinary) "($inner)" else inner
            }
        }
        return fmt(parsed)
    }

    /** Returns true if [slotExpr] uses `@class`, `&`, `^`, `!`, `.suffix`, or parentheses. */
    fun isComplex(slotExpr: String): Boolean =
        slotExpr.any { it == '@' || it == '&' || it == '^' || it == '!' || it == '(' || it == ')' || it == '.' }

    private class ExprParser(private val s: String) {
        var pos = 0

        fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        // Lowest binary precedence: & (Union) and ! (Difference), left-associative
        fun parseUnionDiff(): Expr? {
            var left = parseIntersect() ?: return null
            while (true) {
                skipWs()
                if (pos >= s.length) break
                val op = s[pos]
                if (op == '&' || op == '!') {
                    pos++
                    val right = parseIntersect() ?: return null
                    left = if (op == '&') Expr.Union(left, right) else Expr.Diff(left, right)
                } else {
                    break
                }
            }
            return left
        }

        // Higher binary precedence: ^ (Intersection), left-associative
        fun parseIntersect(): Expr? {
            var left = parseNot() ?: return null
            while (true) {
                skipWs()
                if (pos >= s.length) break
                if (s[pos] == '^') {
                    pos++
                    val right = parseNot() ?: return null
                    left = Expr.Intersect(left, right)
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
            return parsePostfix()
        }

        // Postfix .suffix transform (e.g. @c.init, (@c&@v).fina, a.alt)
        fun parsePostfix(): Expr? {
            var expr = parseAtom() ?: return null
            while (pos + 1 < s.length && s[pos] == '.' && isSuffixChar(s[pos + 1])) {
                pos++
                val start = pos
                while (pos < s.length && isSuffixChar(s[pos])) pos++
                expr = Expr.Suffix(expr, s.substring(start, pos))
            }
            return expr
        }

        fun parseAtom(): Expr? {
            skipWs()
            if (pos >= s.length) return null
            val c = s[pos]
            return when {
                c == '(' -> {
                    pos++
                    val inner = parseUnionDiff() ?: return null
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
                c == '|' || c == '^' || c == '&' || c == ')' || c == '!' -> null
                else -> {
                    val cp = s.codePointAt(pos)
                    pos += Character.charCount(cp)
                    Expr.Lit(cp)
                }
            }
        }
    }
}
