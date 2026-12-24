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

data class CachedGlyphGeometry(
    val path: Path,
    val bounds: BoundingBox?
)

/**
 * O(1) LRU Compose Path cache keyed by (glyphKey, itemVersion) so LazyVerticalGrid
 * scrolls 6,400+ PUA glyphs cleanly and dragging a single glyph NEVER snapshots the cache
 * or evicts unaffected thumbnails!
 */
class GlyphPathCache(maxEntries: Int = 1024) {
    private val cache = LruCache<Pair<String, Long>, CachedGlyphGeometry>(maxEntries)
    private val itemVersions = ConcurrentHashMap<String, Long>()

    fun get(glyphKey: String, @Suppress("UNUSED_PARAMETER") revision: Long, glyph: GlyphData, project: GlyphrProject? = null): CachedGlyphGeometry {
        val ver = itemVersions[glyphKey] ?: 0L
        val key = glyphKey to ver
        cache.get(key)?.let { return it }
        val built = buildGeometry(glyph, project)
        cache.put(key, built)
        return built
    }

    /** O(1) invalidation — bumps only this glyph's version counter (never clones cache!). */
    fun invalidate(glyphKey: String) {
        itemVersions[glyphKey] = (itemVersions[glyphKey] ?: 0L) + 1L
    }

    /** Invalidates a glyph and every dependent glyph/component/alternate that links to it. */
    fun invalidateAll(glyphKeys: Iterable<String>) {
        for (k in glyphKeys) {
            itemVersions[k] = (itemVersions[k] ?: 0L) + 1L
        }
    }

    fun clear() {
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
            for (i in pts.indices) {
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
            target.close()
        }
    }
}
