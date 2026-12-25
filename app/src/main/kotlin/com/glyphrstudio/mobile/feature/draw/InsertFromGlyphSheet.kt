package com.glyphrstudio.mobile.feature.draw

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.core.geometry.ShapeResolver
import com.glyphrstudio.mobile.core.model.GlyphData
import com.glyphrstudio.mobile.core.model.GlyphrProject
import com.glyphrstudio.mobile.ui.designsystem.GlyphThumbnail
import com.glyphrstudio.mobile.ui.designsystem.PillActionChip
import com.glyphrstudio.mobile.ui.designsystem.StudioSegmentedGroup
import com.glyphrstudio.mobile.ui.designsystem.StudioToneBadge
import com.glyphrstudio.mobile.ui.rendering.GlyphPathCache

/**
 * Lets the user insert from any drawn glyph, component, ligature, or alternate:
 * - **Copy**: independent flattened [PathData] outlines
 * - **Link**: live linked [ComponentInstanceData] (updates everywhere when source changes!)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsertFromGlyphSheet(
    targetItemId: String,
    project: GlyphrProject,
    revision: Long,
    pathCache: GlyphPathCache,
    onInsert: (sourceId: String, asLinkedComponent: Boolean, scale: ResizeSpec) -> Unit,
    onDismiss: () -> Unit
) {
    var modeIdx by remember { mutableIntStateOf(0) } // 0 = Link (Component), 1 = Copy (Unlinked)
    var tabIdx by remember { mutableIntStateOf(0) } // 0 = All, 1 = Components, 2 = Glyphs
    var query by remember { mutableStateOf("") }
    var showScaleControls by remember { mutableStateOf(false) }
    var scaleSpec by remember { mutableStateOf(ResizeSpec()) }
    val font = project.settings.font

    val candidates = remember(revision, tabIdx, query, targetItemId, modeIdx) {
        val q = query.trim().lowercase()
        val list = mutableListOf<GlyphData>()
        if (tabIdx == 0 || tabIdx == 1) {
            list.addAll(project.components.values.filter { it.shapes.isNotEmpty() })
        }
        if (tabIdx == 0 || tabIdx == 2) {
            list.addAll(project.glyphs.values.filter { it.shapes.isNotEmpty() }.sortedBy { it.codePoint ?: Int.MAX_VALUE })
            if (tabIdx == 0) {
                list.addAll(project.ligatures.values.filter { it.shapes.isNotEmpty() })
                list.addAll(project.positionalAlternatives.values.filter { it.shapes.isNotEmpty() })
                list.addAll(project.contextualAlternatives.values.filter { it.shapes.isNotEmpty() })
            }
        }
        list.filter { item ->
            if (item.id == targetItemId) return@filter false
            if (modeIdx == 0 && ShapeResolver.wouldCreateCycle(targetItemId, item.id, project)) return@filter false
            val lbl = item.name.ifBlank { item.hexLabel }.lowercase()
            q.isEmpty() || lbl.contains(q) || item.id.lowercase().contains(q) || item.displayChar.lowercase().contains(q)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.8f)
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (modeIdx == 0) "Insert linked component" else "Copy glyph outlines",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            StudioSegmentedGroup(
                options = listOf("Link", "Copy"),
                selectedIndex = modeIdx,
                onSelect = { modeIdx = it },
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = if (modeIdx == 0) {
                    "Linked instances update automatically whenever the source glyph changes."
                } else {
                    "Copies independent editable paths without linking to the source glyph."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item { PillActionChip("All", tabIdx == 0, { tabIdx = 0 }) }
                item { PillActionChip("Components", tabIdx == 1, { tabIdx = 1 }) }
                item { PillActionChip("Glyphs", tabIdx == 2, { tabIdx = 2 }) }
                item {
                    PillActionChip(
                        label = if (scaleSpec.isIdentity) "Scale" else scaleSpec.shortLabel,
                        selected = showScaleControls || !scaleSpec.isIdentity,
                        onClick = { showScaleControls = !showScaleControls }
                    )
                }
            }

            if (showScaleControls) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ResizeControls(
                        spec = scaleSpec,
                        onSpecChange = { scaleSpec = it },
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search name, char, or U+…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear")
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth()
            )

            if (candidates.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "No drawn items available yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 76.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxWidth().weight(1f).then(if (showScaleControls) Modifier.heightIn(min = 120.dp) else Modifier)
                ) {
                    items(candidates, key = { it.id }) { item ->
                        val isComp = item.id.startsWith("comp-")
                        val title = item.name.ifBlank { item.hexLabel }
                        Box(
                            modifier = Modifier
                                .aspectRatio(0.92f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (isComp) MaterialTheme.colorScheme.tertiaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                                .clickable { onInsert(item.id, modeIdx == 0, scaleSpec) }
                                .padding(6.dp)
                        ) {
                            if (isComp) {
                                StudioToneBadge(
                                    text = "CMP",
                                    containerColor = MaterialTheme.colorScheme.tertiary,
                                    contentColor = MaterialTheme.colorScheme.onTertiary,
                                    modifier = Modifier.align(Alignment.TopEnd)
                                )
                            }
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Spacer(Modifier.height(2.dp))
                                GlyphThumbnail(
                                    glyph = item,
                                    revision = revision,
                                    pathCache = pathCache,
                                    tint = if (isComp) MaterialTheme.colorScheme.onTertiaryContainer
                                    else MaterialTheme.colorScheme.onSurface,
                                    upm = font.upm,
                                    ascent = font.ascent,
                                    descent = font.descent,
                                    project = project,
                                    modifier = Modifier.size(42.dp)
                                )
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
