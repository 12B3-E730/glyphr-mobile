package com.glyphrstudio.mobile.core.batch

import com.glyphrstudio.mobile.core.geometry.BezierMath
import com.glyphrstudio.mobile.core.geometry.BooleanOps
import com.glyphrstudio.mobile.core.geometry.OutlineOps
import com.glyphrstudio.mobile.core.geometry.ShapeOps
import com.glyphrstudio.mobile.core.geometry.ShapeResolver
import com.glyphrstudio.mobile.core.metrics.MetricsOps
import com.glyphrstudio.mobile.core.model.ComponentInstanceData
import com.glyphrstudio.mobile.core.model.GlyphAnchorData
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphShapeData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.PathData
import com.glyphrstudio.mobile.core.model.ScaleAnchor
import kotlin.math.abs

enum class BatchMetricsMode {
    SET_LSB,
    SHIFT_LSB,
    SET_RSB,
    SHIFT_RSB,
    SET_ADVANCE,
    SHIFT_ADVANCE,
    AUTO_SPACE
}

/**
 * Pure-JVM batch glyph operations for transforms, outline cleanup, spacing adjustments,
 * and anchor-aligned composite glyph generation.
 */
object BatchGlyphOps {

    private const val MIN_ADVANCE = -32768.0
    private const val MAX_ADVANCE = 65535.0

    fun transformGlyph(
        glyph: GlyphData,
        project: GlyphrProject,
        scaleX: Double = 1.0,
        scaleY: Double = 1.0,
        keepStrokeWidth: Boolean = false,
        slantDeg: Double = 0.0,
        shiftX: Double = 0.0,
        shiftY: Double = 0.0
    ): GlyphData {
        if (glyph.shapes.isEmpty()) return glyph
        val hasComponents = glyph.shapes.any { it is ComponentInstanceData }
        val hasScale = abs(scaleX - 1.0) > 1e-4 || abs(scaleY - 1.0) > 1e-4
        val hasSlant = abs(slantDeg) > 1e-4
        val hasShift = abs(shiftX) > 1e-6 || abs(shiftY) > 1e-6
        if (!hasScale && !hasSlant && !hasShift) return glyph

        if (hasSlant || (hasComponents && keepStrokeWidth && hasScale)) {
            var paths = ShapeResolver.resolvePaths(glyph, project)
            if (paths.isEmpty()) return glyph
            if (hasScale) {
                paths = ShapeOps.scalePaths(paths, scaleX, scaleY, ScaleAnchor.CENTER, keepStrokeWidth)
            }
            if (hasSlant) {
                val pivotX = BezierMath.pathsBounds(paths)?.centerX ?: 0.0
                paths = paths.map { OutlineOps.slantPath(it, slantDeg, pivotX = pivotX, pivotY = 0.0) }
            }
            if (hasShift) {
                paths = paths.map { ShapeOps.translate(it, shiftX, shiftY) }
            }
            return glyph.copy(shapes = paths)
        }

        if (!hasComponents) {
            var paths = glyph.shapes.filterIsInstance<PathData>()
            if (hasScale) {
                paths = ShapeOps.scalePaths(paths, scaleX, scaleY, ScaleAnchor.CENTER, keepStrokeWidth)
            }
            if (hasShift) {
                paths = paths.map { ShapeOps.translate(it, shiftX, shiftY) }
            }
            return glyph.copy(shapes = paths)
        }

        val pathIndices = glyph.shapes.indices.filter { glyph.shapes[it] is PathData }
        val scaledPaths = if (pathIndices.isNotEmpty()) {
            var paths = pathIndices.map { glyph.shapes[it] as PathData }
            if (hasScale) {
                paths = ShapeOps.scalePaths(paths, scaleX, scaleY, ScaleAnchor.CENTER, keepStrokeWidth)
            }
            if (hasShift) {
                paths = paths.map { ShapeOps.translate(it, shiftX, shiftY) }
            }
            paths
        } else {
            emptyList()
        }

        var pathCursor = 0
        val nextShapes = glyph.shapes.map { shape ->
            when (shape) {
                is PathData -> scaledPaths[pathCursor++]
                is ComponentInstanceData -> shape.copy(
                    scaleX = if (hasScale) (shape.scaleX * scaleX).coerceIn(0.1, 4.0) else shape.scaleX,
                    scaleY = if (hasScale) (shape.scaleY * scaleY).coerceIn(0.1, 4.0) else shape.scaleY,
                    translateX = shape.translateX + shiftX,
                    translateY = shape.translateY + shiftY
                )
            }
        }
        return glyph.copy(shapes = nextShapes)
    }

    fun outlineCleanupGlyph(
        glyph: GlyphData,
        project: GlyphrProject,
        removeOverlap: Boolean = false,
        addExtrema: Boolean = false,
        fixWinding: Boolean = false,
        roundInteger: Boolean = false
    ): GlyphData {
        if (glyph.shapes.isEmpty()) return glyph
        if (!removeOverlap && !addExtrema && !fixWinding && !roundInteger) return glyph

        val hasComponents = glyph.shapes.any { it is ComponentInstanceData }
        if (removeOverlap && hasComponents) {
            val cleaned = applyPathCleanup(
                paths = ShapeResolver.resolvePaths(glyph, project),
                removeOverlap = true,
                addExtrema = addExtrema,
                fixWinding = fixWinding,
                roundInteger = roundInteger
            )
            return glyph.copy(shapes = cleaned)
        }

        if (!hasComponents) {
            val cleaned = applyPathCleanup(
                paths = glyph.shapes.filterIsInstance<PathData>(),
                removeOverlap = removeOverlap,
                addExtrema = addExtrema,
                fixWinding = fixWinding,
                roundInteger = roundInteger
            )
            return glyph.copy(shapes = cleaned)
        }

        val pathIndices = glyph.shapes.indices.filter { glyph.shapes[it] is PathData }
        if (pathIndices.isEmpty()) return glyph
        val cleanedPaths = applyPathCleanup(
            paths = pathIndices.map { glyph.shapes[it] as PathData },
            removeOverlap = false,
            addExtrema = addExtrema,
            fixWinding = fixWinding,
            roundInteger = roundInteger
        )
        val result = ArrayList<GlyphShapeData>(glyph.shapes)
        pathIndices.forEachIndexed { listIdx, origIdx ->
            result[origIdx] = cleanedPaths[listIdx]
        }
        return glyph.copy(shapes = result)
    }

    fun metricsGlyph(
        glyph: GlyphData,
        project: GlyphrProject,
        mode: BatchMetricsMode,
        value: Double = 0.0
    ): GlyphData = when (mode) {
        BatchMetricsMode.SET_LSB -> MetricsOps.applyLsb(glyph, value, project)
        BatchMetricsMode.SHIFT_LSB -> {
            val cur = MetricsOps.computeLsb(glyph, project) ?: return glyph
            MetricsOps.applyLsb(glyph, cur + value, project)
        }
        BatchMetricsMode.SET_RSB -> MetricsOps.applyRsb(glyph, value, project)
        BatchMetricsMode.SHIFT_RSB -> {
            val cur = MetricsOps.computeRsb(glyph, project) ?: return glyph
            MetricsOps.applyRsb(glyph, cur + value, project)
        }
        BatchMetricsMode.SET_ADVANCE -> {
            if (!value.isFinite()) glyph
            else glyph.copy(advanceWidth = value.coerceIn(MIN_ADVANCE, MAX_ADVANCE))
        }
        BatchMetricsMode.SHIFT_ADVANCE -> {
            if (!value.isFinite()) glyph
            else glyph.copy(advanceWidth = (glyph.advanceWidth + value).coerceIn(MIN_ADVANCE, MAX_ADVANCE))
        }
        BatchMetricsMode.AUTO_SPACE -> {
            if (value.isFinite() && value > 0.0) {
                MetricsOps.autoSpaceGlyph(glyph, project, value)
            } else {
                MetricsOps.autoSpaceGlyph(glyph, project)
            }
        }
    }

    fun findMatchingAnchorPair(
        baseId: String,
        markId: String,
        project: GlyphrProject,
        preferredAnchor: String? = null
    ): Pair<GlyphAnchorData, GlyphAnchorData>? {
        val anchorMap = project.neography.anchors
        val resolvedBaseId = project.getItem(baseId)?.id ?: baseId
        val resolvedMarkId = project.getItem(markId)?.id ?: markId
        val baseAnchors = anchorMap[baseId] ?: anchorMap[resolvedBaseId] ?: return null
        val markAnchors = anchorMap[markId] ?: anchorMap[resolvedMarkId] ?: return null
        if (baseAnchors.isEmpty() || markAnchors.isEmpty()) return null

        val preferred = preferredAnchor?.trim()?.removePrefix("_")?.takeIf { it.isNotEmpty() }
        if (preferred != null) {
            val baseMatch = baseAnchors.firstOrNull {
                !it.name.startsWith("_") && it.name.equals(preferred, ignoreCase = true)
            }
            val markMatch = markAnchors.firstOrNull {
                it.name.startsWith("_") && it.name.substring(1).equals(preferred, ignoreCase = true)
            }
            if (baseMatch != null && markMatch != null) return baseMatch to markMatch
        }

        for (baseAnchor in baseAnchors) {
            if (baseAnchor.name.startsWith("_")) continue
            val markName = "_${baseAnchor.name}"
            val markMatch = markAnchors.firstOrNull { it.name.equals(markName, ignoreCase = true) }
            if (markMatch != null) return baseAnchor to markMatch
        }
        return null
    }

    fun generateCompositeGlyph(
        targetId: String,
        baseId: String,
        markId: String,
        project: GlyphrProject,
        preferredAnchor: String? = null
    ): GlyphData? {
        val base = project.getItem(baseId) ?: return null
        val mark = project.getItem(markId) ?: return null
        if (ShapeResolver.wouldCreateCycle(targetId, base.id, project)) return null
        if (ShapeResolver.wouldCreateCycle(targetId, mark.id, project)) return null

        val pair = findMatchingAnchorPair(base.id, mark.id, project, preferredAnchor)
        val dx: Double
        val dy: Double
        if (pair != null) {
            dx = pair.first.x - pair.second.x
            dy = pair.first.y - pair.second.y
        } else {
            val baseBounds = BezierMath.glyphBounds(base, project)
            val markBounds = BezierMath.glyphBounds(mark, project)
            val gap = project.settings.font.upm * 0.04
            dx = if (baseBounds != null && markBounds != null) {
                baseBounds.centerX - markBounds.centerX
            } else {
                0.0
            }
            dy = if (markBounds != null) {
                val baseTop = baseBounds?.maxY ?: project.settings.font.capHeight.toDouble()
                baseTop + gap - markBounds.minY
            } else {
                0.0
            }
        }

        val baseInst = ComponentInstanceData(
            name = base.name.ifBlank { base.id },
            link = base.id
        )
        val markInst = ComponentInstanceData(
            name = mark.name.ifBlank { mark.id },
            link = mark.id,
            translateX = dx,
            translateY = dy
        )
        return GlyphData(
            id = targetId,
            advanceWidth = base.advanceWidth,
            shapes = listOf(baseInst, markInst)
        )
    }

    private fun applyPathCleanup(
        paths: List<PathData>,
        removeOverlap: Boolean,
        addExtrema: Boolean,
        fixWinding: Boolean,
        roundInteger: Boolean
    ): List<PathData> {
        var cur = paths
        if (removeOverlap && fixWinding) cur = OutlineOps.correctPathDirection(cur)
        if (removeOverlap) cur = BooleanOps.union(cur)
        if (addExtrema) cur = cur.map(OutlineOps::addExtrema)
        if (roundInteger) cur = cur.map(OutlineOps::roundToInteger)
        if (fixWinding) cur = OutlineOps.correctPathDirection(cur)
        return cur
    }
}
