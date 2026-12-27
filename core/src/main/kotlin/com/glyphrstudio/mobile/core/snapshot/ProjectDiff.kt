package com.glyphrstudio.mobile.core.snapshot

import com.glyphrstudio.mobile.core.model.GlyphrProject

/**
 * Structured comparison between a live [GlyphrProject] and a saved snapshot.
 */
data class SnapshotDiff(
    val addedGlyphs: List<String>,
    val removedGlyphs: List<String>,
    val changedGlyphs: List<String>,
    val kerningDelta: Int,
    val ligatureDelta: Int,
    val componentDelta: Int,
    val metricsChanged: Boolean,
    val summary: String
)

/**
 * Compares two [GlyphrProject] states to summarize edits, additions, removals, and metric changes.
 */
object ProjectDiff {

    /**
     * Compares [current] against [snapshot], returning added/removed/changed glyph IDs,
     * kerning/ligature/component count deltas, font metrics status, and a concise summary.
     */
    fun compare(current: GlyphrProject, snapshot: GlyphrProject): SnapshotDiff {
        val currentGlyphKeys = current.glyphs.keys
        val snapshotGlyphKeys = snapshot.glyphs.keys

        val addedGlyphs = (currentGlyphKeys - snapshotGlyphKeys).sorted()
        val removedGlyphs = (snapshotGlyphKeys - currentGlyphKeys).sorted()
        val changedGlyphs = (currentGlyphKeys intersect snapshotGlyphKeys)
            .filter { id -> current.glyphs[id] != snapshot.glyphs[id] }
            .sorted()

        val kerningDelta = current.kerning.size - snapshot.kerning.size
        val ligatureDelta = current.ligatures.size - snapshot.ligatures.size
        val componentDelta = current.components.size - snapshot.components.size
        val metricsChanged = current.settings.font != snapshot.settings.font

        val parts = mutableListOf<String>()
        if (addedGlyphs.isNotEmpty()) {
            parts += "+${addedGlyphs.size} ${if (addedGlyphs.size == 1) "glyph" else "glyphs"}"
        }
        if (removedGlyphs.isNotEmpty()) {
            parts += "-${removedGlyphs.size} ${if (removedGlyphs.size == 1) "glyph" else "glyphs"}"
        }
        if (changedGlyphs.isNotEmpty()) {
            parts += "${changedGlyphs.size} edited"
        }
        if (kerningDelta != 0) {
            parts += "${formatSigned(kerningDelta)} kern"
        }
        if (ligatureDelta != 0) {
            parts += "${formatSigned(ligatureDelta)} liga"
        }
        if (componentDelta != 0) {
            parts += "${formatSigned(componentDelta)} comp"
        }
        if (metricsChanged) {
            parts += "metrics changed"
        }

        val summary = if (parts.isEmpty()) "No changes" else parts.joinToString(", ")

        return SnapshotDiff(
            addedGlyphs = addedGlyphs,
            removedGlyphs = removedGlyphs,
            changedGlyphs = changedGlyphs,
            kerningDelta = kerningDelta,
            ligatureDelta = ligatureDelta,
            componentDelta = componentDelta,
            metricsChanged = metricsChanged,
            summary = summary
        )
    }

    private fun formatSigned(value: Int): String = if (value > 0) "+$value" else "$value"
}
