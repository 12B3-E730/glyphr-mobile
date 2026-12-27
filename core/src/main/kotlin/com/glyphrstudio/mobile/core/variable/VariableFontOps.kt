package com.glyphrstudio.mobile.core.variable

import com.glyphrstudio.mobile.core.geometry.BezierMath
import com.glyphrstudio.mobile.core.geometry.ShapeOps
import com.glyphrstudio.mobile.core.model.ComponentInstanceData
import com.glyphrstudio.mobile.core.model.ControlPointData
import com.glyphrstudio.mobile.core.model.CoordData
import com.glyphrstudio.mobile.core.model.FontAxisData
import com.glyphrstudio.mobile.core.model.FontMasterData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphLayerData
import com.glyphrstudio.mobile.core.model.GlyphShapeData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.model.PathPointData
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class CompatibilityIssue(
    val masterId: String,
    val masterName: String,
    val message: String,
    val shapeIndex: Int? = null
)

fun defaultMasterId(project: GlyphrProject): String? {
    val masters = project.masters
    if (masters.isEmpty()) return null
    val axes = project.axes
    if (axes.isEmpty()) return masters.firstOrNull()?.id
    return masters.minByOrNull { master ->
        axes.sumOf { axis ->
            val v = master.location[axis.tag] ?: axis.default
            val d = normalizeAxisValue(axis, v)
            d * d
        }
    }?.id
}

fun masterLayerOf(glyph: GlyphData, masterId: String, project: GlyphrProject): GlyphLayerData {
    val defId = defaultMasterId(project)
    if (masterId.isBlank() || masterId == defId) {
        return GlyphLayerData(
            masterId = masterId,
            advanceWidth = glyph.advanceWidth,
            shapes = glyph.shapes
        )
    }
    return glyph.layers[masterId] ?: GlyphLayerData(
        masterId = masterId,
        advanceWidth = glyph.advanceWidth,
        shapes = emptyList()
    )
}

fun withMasterLayer(
    glyph: GlyphData,
    masterId: String,
    layer: GlyphLayerData,
    project: GlyphrProject
): GlyphData {
    val defId = defaultMasterId(project)
    if (masterId.isBlank() || masterId == defId) {
        return glyph.copy(
            advanceWidth = layer.advanceWidth,
            shapes = layer.shapes
        )
    }
    val stored = layer.copy(masterId = masterId)
    return glyph.copy(layers = glyph.layers + (masterId to stored))
}

fun checkCompatibility(glyph: GlyphData, project: GlyphrProject): List<CompatibilityIssue> {
    val defId = defaultMasterId(project) ?: return emptyList()
    val defShapes = glyph.shapes
    val issues = mutableListOf<CompatibilityIssue>()

    for (master in project.masters) {
        if (master.id == defId) continue
        val mShapes = glyph.layers[master.id]?.shapes ?: emptyList()
        if (mShapes.size != defShapes.size) {
            issues += CompatibilityIssue(
                masterId = master.id,
                masterName = master.name,
                message = "Shape count mismatch: expected ${defShapes.size}, found ${mShapes.size}",
                shapeIndex = null
            )
            continue
        }
        for (i in defShapes.indices) {
            val ds = defShapes[i]
            val ms = mShapes[i]
            if (ds::class != ms::class) {
                issues += CompatibilityIssue(
                    masterId = master.id,
                    masterName = master.name,
                    message = "Shape #$i type mismatch: expected ${ds::class.simpleName}, found ${ms::class.simpleName}",
                    shapeIndex = i
                )
                continue
            }
            if (ds is PathData && ms is PathData) {
                if (ds.isClosed != ms.isClosed) {
                    val expectedState = if (ds.isClosed) "closed" else "open"
                    val foundState = if (ms.isClosed) "closed" else "open"
                    issues += CompatibilityIssue(
                        masterId = master.id,
                        masterName = master.name,
                        message = "Shape #$i closed state mismatch: expected $expectedState, found $foundState",
                        shapeIndex = i
                    )
                }
                if (ds.pathPoints.size != ms.pathPoints.size) {
                    issues += CompatibilityIssue(
                        masterId = master.id,
                        masterName = master.name,
                        message = "Shape #$i point count mismatch: expected ${ds.pathPoints.size}, found ${ms.pathPoints.size}",
                        shapeIndex = i
                    )
                } else {
                    for (pIdx in ds.pathPoints.indices) {
                        val dt = ds.pathPoints[pIdx].type
                        val mt = ms.pathPoints[pIdx].type
                        if (dt != mt) {
                            issues += CompatibilityIssue(
                                masterId = master.id,
                                masterName = master.name,
                                message = "Shape #$i point #$pIdx node type mismatch: expected '$dt', found '$mt'",
                                shapeIndex = i
                            )
                        }
                    }
                    if (ds.isClosed && ms.isClosed) {
                        val dw = ShapeOps.pathWindingDirection(ds)
                        val mw = ShapeOps.pathWindingDirection(ms)
                        if (dw != 0 && mw != 0 && dw != mw) {
                            val expectedDir = if (dw > 0) "CCW" else "CW"
                            val foundDir = if (mw > 0) "CCW" else "CW"
                            issues += CompatibilityIssue(
                                masterId = master.id,
                                masterName = master.name,
                                message = "Shape #$i winding direction mismatch: expected $expectedDir, found $foundDir",
                                shapeIndex = i
                            )
                        }
                    }
                }
            } else if (ds is ComponentInstanceData && ms is ComponentInstanceData) {
                if (ds.link != ms.link) {
                    issues += CompatibilityIssue(
                        masterId = master.id,
                        masterName = master.name,
                        message = "Shape #$i component link mismatch: expected '${ds.link}', found '${ms.link}'",
                        shapeIndex = i
                    )
                }
            }
        }
    }
    return issues
}

fun fixCompatibility(glyph: GlyphData, project: GlyphrProject): GlyphData {
    val defId = defaultMasterId(project) ?: return glyph
    val defShapes = glyph.shapes
    val updatedLayers = glyph.layers.toMutableMap()

    for (master in project.masters) {
        if (master.id == defId) continue
        val layer = updatedLayers[master.id] ?: continue
        val mShapes = layer.shapes
        if (mShapes.size != defShapes.size) continue

        val defPathCount = defShapes.count { it is PathData }
        val mPathCount = mShapes.count { it is PathData }

        val reordered: List<GlyphShapeData> = if (defPathCount == mPathCount) {
            val availPaths = mShapes.filterIsInstance<PathData>().toMutableList()
            val availComps = mShapes.filterIsInstance<ComponentInstanceData>().toMutableList()
            defShapes.map { ds ->
                when (ds) {
                    is PathData -> {
                        val refC = pathCentroid(ds)
                        val refB = BezierMath.pathBounds(ds)
                        val refSpan = (refB?.width ?: 0.0) + (refB?.height ?: 0.0)
                        val bestIdx = availPaths.indices.minWithOrNull(
                            compareBy<Int>(
                                { idx ->
                                    val c = pathCentroid(availPaths[idx])
                                    val d = hypot(c.x - refC.x, c.y - refC.y)
                                    // Bucket tiny centroid differences so concentric contours match by size.
                                    (d * 100.0).roundToInt() / 100.0
                                },
                                { idx ->
                                    val b = BezierMath.pathBounds(availPaths[idx])
                                    abs(((b?.width ?: 0.0) + (b?.height ?: 0.0)) - refSpan)
                                }
                            )
                        ) ?: 0
                        availPaths.removeAt(bestIdx)
                    }
                    is ComponentInstanceData -> {
                        val exactLinkIdx = availComps.indexOfFirst { it.link == ds.link }
                        if (exactLinkIdx >= 0) {
                            availComps.removeAt(exactLinkIdx)
                        } else {
                            availComps.removeAt(0)
                        }
                    }
                }
            }
        } else {
            mShapes
        }

        val fixedShapes = reordered.mapIndexed { i, ms ->
            val ds = defShapes[i]
            if (ds is PathData && ms is PathData) {
                var cur = ms
                if (ds.isClosed && cur.isClosed) {
                    val rw = ShapeOps.pathWindingDirection(ds)
                    val cw = ShapeOps.pathWindingDirection(cur)
                    if (rw != 0 && cw != 0 && rw != cw) {
                        cur = ShapeOps.reverseWinding(cur)
                    }
                }
                if (ds.pathPoints.size == cur.pathPoints.size && cur.pathPoints.isNotEmpty()) {
                    var pts = cur.pathPoints
                    if (ds.isClosed && cur.isClosed && pts.size >= 2) {
                        val bestShift = bestRotationShift(ds.pathPoints, pts)
                        if (bestShift != 0) {
                            pts = List(pts.size) { k -> pts[(k + bestShift) % pts.size] }
                        }
                    }
                    pts = pts.mapIndexed { k, pt ->
                        val refType = ds.pathPoints[k].type
                        if (pt.type == refType) pt else pt.copy(type = refType)
                    }
                    cur = cur.copy(pathPoints = pts)
                }
                cur
            } else {
                ms
            }
        }

        updatedLayers[master.id] = layer.copy(shapes = fixedShapes)
    }

    return glyph.copy(layers = updatedLayers)
}

fun interpolateGlyph(
    glyph: GlyphData,
    project: GlyphrProject,
    location: Map<String, Double>
): GlyphData {
    val axes = project.axes
    val masters = project.masters
    if (axes.isEmpty() || masters.isEmpty()) return glyph
    val defId = defaultMasterId(project) ?: return glyph

    val candidates = mutableListOf<Pair<FontMasterData, GlyphLayerData>>()
    for (master in masters) {
        val layer = masterLayerOf(glyph, master.id, project)
        if (master.id == defId || areShapesCompatible(glyph.shapes, layer.shapes)) {
            candidates += master to layer
        }
    }
    if (candidates.size < 2) return glyph

    val weights = computeWeights(axes, candidates.map { it.first }, location)
    val exact = weights.firstOrNull { it.second >= 1.0 - 1e-9 && weights.size == 1 }
    if (exact != null) {
        val exactLayer = candidates.first { it.first.id == exact.first.id }.second
        return glyph.copy(
            advanceWidth = exactLayer.advanceWidth,
            shapes = exactLayer.shapes
        )
    }

    val layerById = candidates.associate { (m, l) -> m.id to l }
    val active = weights.mapNotNull { (m, w) ->
        if (w <= 0.0) null else layerById[m.id]?.let { it to w }
    }
    if (active.isEmpty()) return glyph

    val blendedAdvance = active.sumOf { (layer, w) -> layer.advanceWidth * w }
    val blendedShapes = glyph.shapes.mapIndexed { sIdx, defShape ->
        when (defShape) {
            is PathData -> {
                val activePaths = active.map { (layer, w) -> (layer.shapes[sIdx] as PathData) to w }
                val blendedPts = defShape.pathPoints.mapIndexed { pIdx, defPt ->
                    var px = 0.0
                    var py = 0.0
                    var h1x = 0.0
                    var h1y = 0.0
                    var h2x = 0.0
                    var h2y = 0.0
                    var useH1 = false
                    var useH2 = false

                    for ((path, w) in activePaths) {
                        val pt = path.pathPoints[pIdx]
                        val anchor = pt.p.coord
                        px += anchor.x * w
                        py += anchor.y * w
                        h1x += pt.h1.effectiveX(anchor) * w
                        h1y += pt.h1.effectiveY(anchor) * w
                        h2x += pt.h2.effectiveX(anchor) * w
                        h2y += pt.h2.effectiveY(anchor) * w
                        if (pt.h1.use) useH1 = true
                        if (pt.h2.use) useH2 = true
                    }

                    val blendedAnchor = CoordData(px, py)
                    PathPointData(
                        type = defPt.type,
                        p = defPt.p.copy(coord = blendedAnchor, use = true),
                        h1 = ControlPointData(
                            coord = if (useH1) CoordData(h1x, h1y) else blendedAnchor,
                            use = useH1,
                            xLock = defPt.h1.xLock,
                            yLock = defPt.h1.yLock
                        ),
                        h2 = ControlPointData(
                            coord = if (useH2) CoordData(h2x, h2y) else blendedAnchor,
                            use = useH2,
                            xLock = defPt.h2.xLock,
                            yLock = defPt.h2.yLock
                        )
                    )
                }
                defShape.copy(pathPoints = blendedPts)
            }
            is ComponentInstanceData -> {
                var tx = 0.0
                var ty = 0.0
                var rw = 0.0
                var rh = 0.0
                var rot = 0.0
                var sx = 0.0
                var sy = 0.0
                for ((layer, w) in active) {
                    val comp = layer.shapes[sIdx] as ComponentInstanceData
                    tx += comp.translateX * w
                    ty += comp.translateY * w
                    rw += comp.resizeWidth * w
                    rh += comp.resizeHeight * w
                    rot += comp.rotation * w
                    sx += comp.scaleX * w
                    sy += comp.scaleY * w
                }
                defShape.copy(
                    translateX = tx,
                    translateY = ty,
                    resizeWidth = rw,
                    resizeHeight = rh,
                    rotation = rot,
                    scaleX = sx,
                    scaleY = sy
                )
            }
        }
    }

    return glyph.copy(
        advanceWidth = blendedAdvance,
        shapes = blendedShapes
    )
}

fun instantiateStaticProject(
    project: GlyphrProject,
    location: Map<String, Double>,
    instanceName: String
): GlyphrProject {
    val baseFont = project.settings.font
    val newFont = if (project.axes.isNotEmpty() && project.masters.isNotEmpty()) {
        val weights = computeWeights(project.axes, project.masters, location)
        val ascent = weights.sumOf { (m, w) -> (m.ascent ?: baseFont.ascent) * w }.roundToInt()
        val descent = weights.sumOf { (m, w) -> (m.descent ?: baseFont.descent) * w }.roundToInt()
        val capHeight = weights.sumOf { (m, w) -> (m.capHeight ?: baseFont.capHeight) * w }.roundToInt()
        val xHeight = weights.sumOf { (m, w) -> (m.xHeight ?: baseFont.xHeight) * w }.roundToInt()
        baseFont.copy(
            style = instanceName.ifBlank { baseFont.style },
            ascent = ascent,
            descent = descent,
            capHeight = capHeight,
            xHeight = xHeight
        )
    } else {
        baseFont.copy(style = instanceName.ifBlank { baseFont.style })
    }

    fun instantiateMap(map: Map<String, GlyphData>): Map<String, GlyphData> =
        map.mapValues { (_, g) -> interpolateGlyph(g, project, location).copy(layers = emptyMap()) }

    return project.copy(
        settings = project.settings.copy(font = newFont),
        glyphs = instantiateMap(project.glyphs),
        ligatures = instantiateMap(project.ligatures),
        contextualAlternatives = instantiateMap(project.contextualAlternatives),
        positionalAlternatives = instantiateMap(project.positionalAlternatives),
        components = instantiateMap(project.components),
        axes = emptyList(),
        masters = emptyList()
    )
}

private fun normalizeAxisValue(axis: FontAxisData, value: Double): Double {
    val clamped = value.coerceIn(axis.min, axis.max)
    return when {
        clamped == axis.default -> 0.0
        clamped < axis.default -> {
            val span = axis.default - axis.min
            if (span > 1e-9) ((clamped - axis.default) / span).coerceIn(-1.0, 0.0) else 0.0
        }
        else -> {
            val span = axis.max - axis.default
            if (span > 1e-9) ((clamped - axis.default) / span).coerceIn(0.0, 1.0) else 0.0
        }
    }
}

private fun normalizedLocation(axes: List<FontAxisData>, loc: Map<String, Double>): DoubleArray =
    DoubleArray(axes.size) { i ->
        val axis = axes[i]
        normalizeAxisValue(axis, loc[axis.tag] ?: axis.default)
    }

private fun computeWeights(
    axes: List<FontAxisData>,
    masters: List<FontMasterData>,
    location: Map<String, Double>
): List<Pair<FontMasterData, Double>> {
    if (masters.isEmpty()) return emptyList()
    if (masters.size == 1) return listOf(masters[0] to 1.0)

    val target = normalizedLocation(axes, location)
    val coords = masters.map { normalizedLocation(axes, it.location) }

    // Exact match check returns weight 1.0 for the matching master.
    for (i in masters.indices) {
        var sq = 0.0
        for (a in axes.indices) {
            val d = target[a] - coords[i][a]
            sq += d * d
        }
        if (sqrt(sq) <= 1e-9) return listOf(masters[i] to 1.0)
    }

    // Smooth linear blend between bracketing masters on a single axis.
    if (axes.size == 1) {
        val tx = target[0]
        val sorted = masters.indices.sortedBy { coords[it][0] }
        val firstIdx = sorted.first()
        val lastIdx = sorted.last()
        if (tx <= coords[firstIdx][0]) return listOf(masters[firstIdx] to 1.0)
        if (tx >= coords[lastIdx][0]) return listOf(masters[lastIdx] to 1.0)
        for (k in 0 until sorted.lastIndex) {
            val i0 = sorted[k]
            val i1 = sorted[k + 1]
            val x0 = coords[i0][0]
            val x1 = coords[i1][0]
            if (tx in x0..x1) {
                val span = x1 - x0
                if (span <= 1e-9) return listOf(masters[i0] to 1.0)
                val t = (tx - x0) / span
                return listOf(masters[i0] to (1.0 - t), masters[i1] to t)
            }
        }
    }

    // Normalized inverse-distance weighting across multiple axes.
    val rawWeights = DoubleArray(masters.size)
    var sum = 0.0
    for (i in masters.indices) {
        var sq = 0.0
        for (a in axes.indices) {
            val d = target[a] - coords[i][a]
            sq += d * d
        }
        val w = 1.0 / sq
        rawWeights[i] = w
        sum += w
    }
    if (sum <= 0.0 || !sum.isFinite()) return listOf(masters[0] to 1.0)
    return masters.indices.map { i -> masters[i] to (rawWeights[i] / sum) }
}

private fun areShapesCompatible(
    refShapes: List<GlyphShapeData>,
    otherShapes: List<GlyphShapeData>
): Boolean {
    if (refShapes.size != otherShapes.size) return false
    for (i in refShapes.indices) {
        val ds = refShapes[i]
        val ms = otherShapes[i]
        if (ds::class != ms::class) return false
        if (ds is PathData && ms is PathData) {
            if (ds.isClosed != ms.isClosed) return false
            if (ds.pathPoints.size != ms.pathPoints.size) return false
        } else if (ds is ComponentInstanceData && ms is ComponentInstanceData) {
            if (ds.link != ms.link) return false
        }
    }
    return true
}

private fun pathCentroid(path: PathData): CoordData {
    val pts = path.pathPoints
    if (pts.isEmpty()) return CoordData(0.0, 0.0)
    val sx = pts.sumOf { it.p.coord.x }
    val sy = pts.sumOf { it.p.coord.y }
    return CoordData(sx / pts.size, sy / pts.size)
}

private fun bestRotationShift(ref: List<PathPointData>, candidate: List<PathPointData>): Int {
    val n = ref.size
    var bestShift = 0
    var bestCost = Double.POSITIVE_INFINITY
    for (shift in 0 until n) {
        var cost = 0.0
        for (k in 0 until n) {
            val a = ref[k].p.coord
            val b = candidate[(k + shift) % n].p.coord
            cost += hypot(a.x - b.x, a.y - b.y)
        }
        if (cost < bestCost) {
            bestCost = cost
            bestShift = shift
        }
    }
    return bestShift
}
