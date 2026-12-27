package com.glyphrstudio.mobile.core.hinting

import com.glyphrstudio.mobile.core.geometry.BezierMath
import com.glyphrstudio.mobile.core.geometry.ShapeOps
import com.glyphrstudio.mobile.core.geometry.ShapeResolver
import com.glyphrstudio.mobile.core.geometry.Vec2
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.PathData
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class GaspRange(val maxPPEM: Int, val behavior: Int)

data class HintingProfile(
    val blueValues: List<Int>,
    val otherBlues: List<Int>,
    val stdHW: Int,
    val stdVW: Int,
    val stemSnapH: List<Int>,
    val stemSnapV: List<Int>,
    val gaspRanges: List<GaspRange>
)

private data class AxisSeg(
    val pos: Double,     // y for horizontal segments, x for vertical segments
    val span0: Double,   // min x (or min y)
    val span1: Double,   // max x (or max y)
    val inwardSign: Int, // +1 if ink lies in positive direction, -1 if negative
    val weight: Int
)

fun analyze(project: GlyphrProject): HintingProfile {
    val font = project.settings.font
    val upm = font.upm.coerceIn(16, 16384)
    val overshoot = font.overshoot.coerceAtLeast(0)

    val rawBlueZones = mutableListOf<Pair<Int, Int>>()
    rawBlueZones += (-overshoot) to 0
    if (font.xHeight > 0) {
        rawBlueZones += font.xHeight to (font.xHeight + overshoot)
    }
    if (font.capHeight > 0) {
        rawBlueZones += font.capHeight to (font.capHeight + overshoot)
    }
    if (font.ascent > font.capHeight) {
        rawBlueZones += font.ascent to (font.ascent + overshoot)
    }

    val blueValues = flattenNonOverlappingZones(rawBlueZones, maxPairs = 7)
    val otherBlues = if (font.descent < 0) {
        listOf(font.descent - overshoot, font.descent)
    } else {
        emptyList()
    }

    val hHist = mutableMapOf<Int, Int>()
    val vHist = mutableMapOf<Int, Int>()
    val minEdgeLen = max(4.0, upm * 0.03)
    val minStem = max(2.0, upm * 0.01)
    val maxStem = upm * 0.40
    val minOverlap = max(2.0, upm * 0.02)

    val allGlyphs = buildList {
        addAll(project.glyphs.values)
        addAll(project.ligatures.values)
        addAll(project.positionalAlternatives.values)
        addAll(project.contextualAlternatives.values)
    }

    for (glyph in allGlyphs) {
        if (glyph.shapes.isEmpty()) continue
        val resolved = ShapeResolver.resolvePaths(glyph, project)
        if (resolved.isEmpty()) continue
        // Normalize outer contours to CCW and holes to CW so left-hand normals point into ink.
        val normalized = ShapeOps.normalizeWindingForFormat(resolved, "otf")
        val hSegs = mutableListOf<AxisSeg>()
        val vSegs = mutableListOf<AxisSeg>()

        for (path in normalized) {
            if (!path.isClosed || path.pathPoints.size < 2) continue
            collectAxisSegments(path, minEdgeLen, hSegs, vSegs)
        }

        tallyStems(hSegs, minStem, maxStem, minOverlap, hHist)
        tallyStems(vSegs, minStem, maxStem, minOverlap, vHist)
    }

    val fallbackHW = max(1, (upm * 0.08).roundToInt())
    val fallbackVW = max(1, (upm * 0.09).roundToInt())

    val (stdHW, stemSnapH) = summarizeStemHistogram(hHist, fallbackHW)
    val (stdVW, stemSnapV) = summarizeStemHistogram(vHist, fallbackVW)

    val gaspRanges = listOf(
        GaspRange(maxPPEM = 8, behavior = 0x0002),
        GaspRange(maxPPEM = 16, behavior = 0x000F),
        GaspRange(maxPPEM = 65535, behavior = 0x000A)
    )

    return HintingProfile(
        blueValues = blueValues,
        otherBlues = otherBlues,
        stdHW = stdHW,
        stdVW = stdVW,
        stemSnapH = stemSnapH,
        stemSnapV = stemSnapV,
        gaspRanges = gaspRanges
    )
}

private fun flattenNonOverlappingZones(
    zones: List<Pair<Int, Int>>,
    maxPairs: Int
): List<Int> {
    if (zones.isEmpty()) return emptyList()
    val sorted = zones
        .map { (lo, hi) -> if (lo <= hi) lo to hi else hi to lo }
        .sortedWith(compareBy<Pair<Int, Int>> { it.first }.thenBy { it.second })

    val merged = mutableListOf<Pair<Int, Int>>()
    for (z in sorted) {
        val last = merged.lastOrNull()
        if (last == null) {
            merged += z
        } else if (z.first <= last.second) {
            merged[merged.lastIndex] = last.first to max(last.second, z.second)
        } else {
            merged += z
        }
    }

    val out = ArrayList<Int>(min(merged.size, maxPairs) * 2)
    for (i in 0 until min(merged.size, maxPairs)) {
        out += merged[i].first
        out += merged[i].second
    }
    return out
}

private fun collectAxisSegments(
    path: PathData,
    minEdgeLen: Double,
    hSegs: MutableList<AxisSeg>,
    vSegs: MutableList<AxisSeg>
) {
    val pts = path.pathPoints
    val n = pts.size
    for (i in 0 until n) {
        val a = pts[i]
        val b = pts[(i + 1) % n]
        val p0 = Vec2(a.p.coord.x, a.p.coord.y)
        val p3 = Vec2(b.p.coord.x, b.p.coord.y)
        if (!a.h2.use && !b.h1.use) {
            classifyEdge(p0, p3, minEdgeLen, weight = 3, hSegs, vSegs)
        } else {
            val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
            val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
            val steps = 8
            var prev = p0
            for (s in 1..steps) {
                val cur = BezierMath.evalCubic(p0, p1, p2, p3, s.toDouble() / steps)
                classifyEdge(prev, cur, minEdgeLen * 0.4, weight = 1, hSegs, vSegs)
                prev = cur
            }
        }
    }
}

private fun classifyEdge(
    a: Vec2,
    b: Vec2,
    minLen: Double,
    weight: Int,
    hSegs: MutableList<AxisSeg>,
    vSegs: MutableList<AxisSeg>
) {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val adx = abs(dx)
    val ady = abs(dy)
    // Left-hand normal for CCW outer / CW hole is (-dy, dx).
    if (adx >= minLen && ady <= max(2.0, adx * 0.08)) {
        val inwardY = if (dx > 0.0) 1 else -1
        hSegs += AxisSeg(
            pos = (a.y + b.y) * 0.5,
            span0 = min(a.x, b.x),
            span1 = max(a.x, b.x),
            inwardSign = inwardY,
            weight = weight
        )
    } else if (ady >= minLen && adx <= max(2.0, ady * 0.08)) {
        val inwardX = if (dy < 0.0) 1 else -1
        vSegs += AxisSeg(
            pos = (a.x + b.x) * 0.5,
            span0 = min(a.y, b.y),
            span1 = max(a.y, b.y),
            inwardSign = inwardX,
            weight = weight
        )
    }
}

private fun tallyStems(
    segs: List<AxisSeg>,
    minStem: Double,
    maxStem: Double,
    minOverlap: Double,
    histogram: MutableMap<Int, Int>
) {
    if (segs.size < 2) return
    val posFacing = segs.filter { it.inwardSign > 0 }
    val negFacing = segs.filter { it.inwardSign < 0 }
    if (posFacing.isEmpty() || negFacing.isEmpty()) return

    for (a in posFacing) {
        var bestDist = Double.POSITIVE_INFINITY
        var bestWeight = 0
        for (b in negFacing) {
            val d = b.pos - a.pos
            if (d < minStem || d > maxStem || d >= bestDist) continue
            val overlap = min(a.span1, b.span1) - max(a.span0, b.span0)
            if (overlap >= minOverlap) {
                bestDist = d
                bestWeight = min(a.weight, b.weight)
            }
        }
        if (bestDist.isFinite()) {
            val bucket = bestDist.roundToInt().coerceAtLeast(1)
            histogram[bucket] = (histogram[bucket] ?: 0) + bestWeight
        }
    }
}

private fun summarizeStemHistogram(
    histogram: Map<Int, Int>,
    fallback: Int
): Pair<Int, List<Int>> {
    if (histogram.isEmpty()) return fallback to listOf(fallback)
    val sorted = histogram.entries.sortedWith(
        compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key }
    )
    val std = sorted.first().key
    val top = sorted.take(4).map { it.key }.toMutableSet()
    top.add(std)
    return std to top.sorted()
}
