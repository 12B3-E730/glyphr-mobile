package com.glyphrstudio.mobile.ui.rendering

import android.util.LruCache
import androidx.compose.ui.graphics.Path
import com.glyphrstudio.mobile.core.geometry.BezierMath
import com.glyphrstudio.mobile.core.geometry.BoundingBox
import com.glyphrstudio.mobile.core.geometry.ShapeResolver
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.core.model.PathData
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class CachedGlyphGeometry(
    val path: Path,
    val bounds: BoundingBox?
)

/**
 * O(1) LRU Compose Path cache keyed by (epoch, glyphKey, itemVersion, hasProject) so
 * LazyVerticalGrid scrolls cleanly and dragging a single glyph never evicts unaffected thumbnails.
 */
class GlyphPathCache(maxEntries: Int = 1024) {
    private data class CacheKey(
        val epoch: Long,
        val glyphKey: String,
        val version: Long,
        val resolved: Boolean
    )

    private val cache = LruCache<CacheKey, CachedGlyphGeometry>(maxEntries)
    private val itemVersions = ConcurrentHashMap<String, Long>()
    private val epoch = AtomicLong(0L)

    fun get(glyphKey: String, @Suppress("UNUSED_PARAMETER") revision: Long, glyph: GlyphData, project: GlyphrProject? = null): CachedGlyphGeometry {
        val currentEpoch = epoch.get()
        val ver = itemVersions[glyphKey] ?: 0L
        val key = CacheKey(currentEpoch, glyphKey, ver, project != null)
        cache.get(key)?.let { return it }
        val built = buildGeometry(glyph, project)
        if (epoch.get() == currentEpoch && (itemVersions[glyphKey] ?: 0L) == ver) {
            cache.put(key, built)
        }
        return built
    }

    /** O(1) invalidation — bumps only this glyph's version counter atomically. */
    fun invalidate(glyphKey: String) {
        itemVersions.merge(glyphKey, 1L, Long::plus)
    }

    /** Invalidates a glyph and every dependent glyph/component/alternate that links to it. */
    fun invalidateAll(glyphKeys: Iterable<String>) {
        for (k in glyphKeys) {
            itemVersions.merge(k, 1L, Long::plus)
        }
    }

    fun clear() {
        epoch.incrementAndGet()
        itemVersions.clear()
        cache.evictAll()
    }

    companion object {
        fun buildGeometry(glyph: GlyphData, project: GlyphrProject? = null): CachedGlyphGeometry {
            val paths = if (project != null) {
                ShapeResolver.resolvePaths(glyph, project)
            } else {
                glyph.shapes.filterIsInstance<PathData>().filter { it.visible }
            }
            val composePath = Path()
            for (shape in paths) {
                appendPath(composePath, shape)
            }
            return CachedGlyphGeometry(
                path = composePath,
                bounds = BezierMath.pathsBounds(paths)
            )
        }

        fun buildSinglePath(pathData: PathData): Path {
            val p = Path()
            appendPath(p, pathData)
            return p
        }

        private fun appendPath(target: Path, pathData: PathData) {
            val pts = pathData.pathPoints
            if (pts.size < 2) return
            target.moveTo(pts[0].p.coord.x.toFloat(), pts[0].p.coord.y.toFloat())
            val segCount = if (pathData.isClosed) pts.size else (pts.size - 1)
            for (i in 0 until segCount) {
                val a = pts[i]
                val b = pts[(i + 1) % pts.size]
                if (!a.h2.use && !b.h1.use) {
                    target.lineTo(b.p.coord.x.toFloat(), b.p.coord.y.toFloat())
                } else {
                    target.cubicTo(
                        a.h2.effectiveX(a.p.coord).toFloat(),
                        a.h2.effectiveY(a.p.coord).toFloat(),
                        b.h1.effectiveX(b.p.coord).toFloat(),
                        b.h1.effectiveY(b.p.coord).toFloat(),
                        b.p.coord.x.toFloat(),
                        b.p.coord.y.toFloat()
                    )
                }
            }
            if (pathData.isClosed) {
                target.close()
            }
        }
    }
}
