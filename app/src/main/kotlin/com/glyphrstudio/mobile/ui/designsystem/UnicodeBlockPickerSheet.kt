package com.glyphrstudio.mobile.ui.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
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
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.core.model.CharacterRangeData
import com.glyphrstudio.mobile.core.model.UnicodeBlocks
import com.glyphrstudio.mobile.core.model.parseCodePointToken

private val BlockFilters = listOf("All", "BMP", "SMP", "PUA", "Active")

/**
 * Searchable picker across all 353 official Unicode blocks + PUA starter slices
 * + a custom hex range builder (supports 0x..., U+..., or decimal).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnicodeBlockPickerSheet(
    activeRanges: List<CharacterRangeData>,
    onAddRange: (CharacterRangeData) -> Unit,
    onRemoveRange: (begin: Int, end: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var filterIdx by remember { mutableIntStateOf(0) }
    var showCustom by remember { mutableStateOf(false) }

    var customName by remember { mutableStateOf("") }
    var customBegin by remember { mutableStateOf("0xE000") }
    var customEnd by remember { mutableStateOf("0xE07F") }

    val activePairs = remember(activeRanges) {
        activeRanges.filter { it.enabled }.map { it.begin to it.end }.toSet()
    }

    val filtered = remember(query, filterIdx, activePairs, activeRanges) {
        if (filterIdx == 4) {
            val q = query.trim().lowercase()
            activeRanges.filter { it.enabled }.map { r ->
                com.glyphrstudio.mobile.core.model.UnicodeBlockEntry(
                    name = r.name.ifBlank { "Custom Range" },
                    begin = r.begin,
                    end = r.end,
                    plane = if (r.begin <= 0xFFFF) "BMP" else "SMP"
                )
            }.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.hexRange.lowercase().contains(q) }
        } else {
            val base = UnicodeBlocks.search(query, onlyPua = filterIdx == 3)
            when (filterIdx) {
                1 -> base.filter { it.plane == "BMP" }
                2 -> base.filter { it.plane == "SMP" }
                else -> base
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Unicode Blocks", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                PillActionChip(
                    label = if (showCustom) "Browse" else "+ Custom",
                    selected = showCustom,
                    onClick = { showCustom = !showCustom }
                )
            }

            if (showCustom) {
                fun parseHexOnly(raw: String): Int? {
                    val s = raw.trim().removePrefix("0x").removePrefix("0X").removePrefix("U+").removePrefix("u+")
                    if (s.isEmpty() || !s.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
                    return s.toIntOrNull(16)?.takeIf { it in 0..0x10FFFF }
                }
                val b = parseHexOnly(customBegin)
                val e = parseHexOnly(customEnd)
                val hitsSurrogates = b != null && e != null && b <= 0xDFFF && e >= 0xD800
                val valid = b != null && e != null && e >= b && (e - b + 1) <= 65536 && !hitsSurrogates
                val count = if (b != null && e != null && e >= b) e - b + 1 else 0

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Custom hex range", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = customName,
                            onValueChange = { customName = it },
                            label = { Text("Range name") },
                            placeholder = { Text("My Script Block") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = customBegin,
                                onValueChange = { customBegin = it },
                                label = { Text("Begin (hex)") },
                                placeholder = { Text("0xE000") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = customEnd,
                                onValueChange = { customEnd = it },
                                label = { Text("End (hex)") },
                                placeholder = { Text("0xE07F") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = when {
                                b == null || e == null -> "Enter hex codes like E000, 0xE000, or U+2C80"
                                hitsSurrogates -> "Range cannot include UTF-16 surrogates (U+D800–U+DFFF)"
                                e < b -> "End must be ≥ Begin"
                                count > 65536 -> "Range capped at 65,536 slots"
                                else -> "$count slots"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (valid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                        )
                        Button(
                            enabled = valid,
                            onClick = {
                                val begin = b!!
                                val end = e!!
                                val fallback = "U+${begin.toString(16).uppercase()}–${end.toString(16).uppercase()}"
                                onAddRange(
                                    CharacterRangeData(
                                        name = customName.trim().ifBlank { fallback },
                                        begin = begin,
                                        end = end,
                                        enabled = true
                                    )
                                )
                                showCustom = false
                            },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(" Add Range")
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search Arabic, Runic, Latin, E000…") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth()
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(BlockFilters) { idx, lbl ->
                        PillActionChip(
                            label = lbl,
                            selected = filterIdx == idx,
                            onClick = { filterIdx = idx }
                        )
                    }
                }

                Text(
                    "${filtered.size} block${if (filtered.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filtered, key = { "${it.begin}-${it.end}-${it.name}" }) { block ->
                        val isAdded = (block.begin to block.end) in activePairs
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (isAdded) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                                .clickable {
                                    if (isAdded) onRemoveRange(block.begin, block.end)
                                    else onAddRange(block.toRangeData())
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = block.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isAdded) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurface
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "${block.hexRange} · ${block.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isAdded) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    StudioToneBadge(
                                        text = block.plane,
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier.size(30.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isAdded) Icons.Default.Check else Icons.Default.Add,
                                    contentDescription = if (isAdded) "Remove block" else "Add block",
                                    tint = if (isAdded) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
