package com.glyphrstudio.mobile.core.geometry

import com.glyphrstudio.mobile.core.model.CustomGuideData
import com.glyphrstudio.mobile.core.model.PathData
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

data class CombTick(val base: Vec2, val tip: Vec2, val curvature: Double)

data class CombSegment(val ticks: List<CombTick>)

/**
 * Computes analytical cubic Bézier curvature comb geometry and handles projection/snapping
 * against angled italic guides.
 */
object CurvatureComb {

    private const val CURVATURE_TO_SPIKE_FACTOR = 12000.0
    private const val EPS = 1e-6

    fun computeForPath(
        path: PathData,
        samplesPerCurve: Int = 20,
        scale: Double = 1.0,
        maxSpikeLen: Double = 160.0
    ): List<CombSegment> {
        val pts = path.pathPoints
        if (pts.size < 2 || !scale.isFinite()) return emptyList()
        val samples = samplesPerCurve.coerceAtLeast(2)
        val cap = if (maxSpikeLen.isFinite()) max(0.0, maxSpikeLen) else 160.0
        val segCount = if (path.isClosed) pts.size else pts.size - 1
        val segments = ArrayList<CombSegment>()

        for (i in 0 until segCount) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            if (!a.h2.use && !b.h1.use) continue

            val p0 = Vec2(a.p.coord.x, a.p.coord.y)
            val p1 = Vec2(a.h2.effectiveX(a.p.coord), a.h2.effectiveY(a.p.coord))
            val p2 = Vec2(b.h1.effectiveX(b.p.coord), b.h1.effectiveY(b.p.coord))
            val p3 = Vec2(b.p.coord.x, b.p.coord.y)

            val ticks = ArrayList<CombTick>(samples + 1)
            for (s in 0..samples) {
                val t = s.toDouble() / samples
                val mt = 1.0 - t

                val d1x = 3.0 * mt * mt * (p1.x - p0.x) +
                    6.0 * mt * t * (p2.x - p1.x) +
                    3.0 * t * t * (p3.x - p2.x)
                val d1y = 3.0 * mt * mt * (p1.y - p0.y) +
                    6.0 * mt * t * (p2.y - p1.y) +
                    3.0 * t * t * (p3.y - p2.y)
                val speedSq = d1x * d1x + d1y * d1y
                val speed = sqrt(speedSq)
                if (speed < EPS) continue

                val d2x = 6.0 * mt * (p2.x - 2.0 * p1.x + p0.x) +
                    6.0 * t * (p3.x - 2.0 * p2.x + p1.x)
                val d2y = 6.0 * mt * (p2.y - 2.0 * p1.y + p0.y) +
                    6.0 * t * (p3.y - 2.0 * p2.y + p1.y)

                val curvature = (d1x * d2y - d1y * d2x) / (speed * speedSq)
                if (!curvature.isFinite()) continue

                val normal = Vec2(-d1y / speed, d1x / speed)
                val spike = (curvature * CURVATURE_TO_SPIKE_FACTOR * scale).coerceIn(-cap, cap)
                val base = BezierMath.evalCubic(p0, p1, p2, p3, t)
                val tip = Vec2(base.x - normal.x * spike, base.y - normal.y * spike)
                ticks.add(CombTick(base = base, tip = tip, curvature = curvature))
            }
            if (ticks.isNotEmpty()) {
                segments.add(CombSegment(ticks))
            }
        }
        return segments
    }

    fun computeForPaths(
        paths: List<PathData>,
        samplesPerCurve: Int = 20,
        scale: Double = 1.0,
        maxSpikeLen: Double = 160.0
    ): List<CombSegment> {
        val out = ArrayList<CombSegment>()
        for (path in paths) {
            if (!path.visible) continue
            out.addAll(computeForPath(path, samplesPerCurve, scale, maxSpikeLen))
        }
        return out
    }

    /**
     * Projects [raw] orthogonally onto an angled custom guide (`axis == "a"`) passing through
     * `(guide.position, 0.0)` with clockwise angle `guide.angleDeg` from vertical.
     * Returns `null` when the guide is not angled or [raw] exceeds [threshold].
     */
    fun snapToAngledGuide(raw: Vec2, guide: CustomGuideData, threshold: Double): Vec2? {
        if (guide.axis != "a" || !threshold.isFinite() || threshold < 0.0) return null
        val closest = projectOntoAngledGuide(raw, guide)
        return if (raw.distanceTo(closest) <= threshold) closest else null
    }

    /**
     * Computes perpendicular distance from [pt] to [guide].
     */
    fun distanceToAngledGuide(pt: Vec2, guide: CustomGuideData): Double = when (guide.axis) {
        "h" -> abs(pt.y - guide.position)
        "v" -> abs(pt.x - guide.position)
        "a" -> pt.distanceTo(projectOntoAngledGuide(pt, guide))
        else -> Double.POSITIVE_INFINITY
    }

    private fun projectOntoAngledGuide(pt: Vec2, guide: CustomGuideData): Vec2 {
        val rad = Math.toRadians(guide.angleDeg.coerceIn(-89.0, 89.0))
        val dx = sin(rad)
        val dy = cos(rad)
        val vx = pt.x - guide.position
        val vy = pt.y
        val proj = vx * dx + vy * dy
        return Vec2(guide.position + dx * proj, dy * proj)
    }
}
