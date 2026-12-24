package com.glyphrstudio.mobile.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.glyphrstudio.mobile.StudioViewModel
import com.glyphrstudio.mobile.core.validation.PreflightCheck
import com.glyphrstudio.mobile.core.validation.PreflightValidator
import com.glyphrstudio.mobile.ui.designsystem.StudioContainedLoader
import com.glyphrstudio.mobile.ui.designsystem.StudioIcons
import com.glyphrstudio.mobile.ui.designsystem.StudioSegmentedGroup
import com.glyphrstudio.mobile.ui.designsystem.StudioThemeMode
import com.glyphrstudio.mobile.ui.designsystem.UnicodeBlockPickerSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class MetricEditRequest(
    val label: String,
    val initial: Int,
    val min: Int,
    val max: Int,
    val onApply: (Int) -> Unit
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    vm: StudioViewModel,
    inProject: Boolean
) {
    val context = LocalContext.current
    val project = if (inProject) vm.currentProject else null
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var editMetric by remember { mutableStateOf<MetricEditRequest?>(null) }
    var showBlockPicker by remember { mutableStateOf(false) }

    val saveTtfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("font/ttf")
    ) { uri -> if (uri != null) vm.exportFontToUri(context, uri, "ttf") }

    val saveOtfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("font/otf")
    ) { uri -> if (uri != null) vm.exportFontToUri(context, uri, "otf") }

    val saveWoffLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("font/woff")
    ) { uri -> if (uri != null) vm.exportFontToUri(context, uri, "woff") }

    val saveGs2Launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) vm.exportGs2ToUri(uri) }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        text = if (project != null) "Font Settings" else "App Settings",
                        fontWeight = FontWeight.Bold
                    )
                },
                subtitle = if (project != null) {
                    { Text(project.settings.project.name) }
                } else {
                    { Text("Glyphr Mobile") }
                },
                navigationIcon = {
                    IconButton(onClick = { vm.navigateBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (project == null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Appearance", style = MaterialTheme.typography.titleMedium)
                            val modes = StudioThemeMode.entries
                            StudioSegmentedGroup(
                                options = listOf("You", "Cobalt", "Paper", "OLED"),
                                selectedIndex = modes.indexOf(vm.themeMode),
                                onSelect = { vm.themeMode = modes[it] },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                item {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("About", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Glyphr Mobile · Native Material 3 Expressive",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                "${vm.projects.size} saved script${if (vm.projects.size == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                val font = project.settings.font
                item {
                    var ascent by remember(font.ascent) { mutableFloatStateOf(font.ascent.toFloat()) }
                    var cap by remember(font.capHeight) { mutableFloatStateOf(font.capHeight.toFloat()) }
                    var xh by remember(font.xHeight) { mutableFloatStateOf(font.xHeight.toFloat()) }
                    var desc by remember(font.descent) { mutableFloatStateOf(font.descent.toFloat()) }

                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Metrics (${font.upm} UPM)", style = MaterialTheme.typography.titleMedium)

                            // Live visual metrics diagram
                            val ascColor = Color(0xFF60A5FA)
                            val capColor = Color(0xFF34D399)
                            val xhColor = Color(0xFFA78BFA)
                            val baseColor = MaterialTheme.colorScheme.primary
                            val descColor = Color(0xFFF59E0B)
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                modifier = Modifier.fillMaxWidth().height(92.dp)
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp)) {
                                    val topVal = maxOf(font.upm.toFloat(), ascent, 100f)
                                    val botVal = minOf(-(font.upm * 0.45f), desc, -50f)
                                    val span = (topVal - botVal).coerceAtLeast(100f)
                                    fun mapY(v: Float): Float = ((topVal - v) / span) * size.height
                                    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                                    listOf(
                                        Triple(ascent, ascColor, false),
                                        Triple(cap, capColor, false),
                                        Triple(xh, xhColor, false),
                                        Triple(0f, baseColor, true),
                                        Triple(desc, descColor, false)
                                    ).forEach { (v, col, solid) ->
                                        val sy = mapY(v)
                                        drawLine(
                                            color = col,
                                            start = Offset(0f, sy),
                                            end = Offset(size.width, sy),
                                            strokeWidth = if (solid) 3f else 2f,
                                            pathEffect = if (solid) null else dash
                                        )
                                    }
                                }
                            }

                            MetricSliderRow(
                                label = "Ascent",
                                value = ascent.toInt(),
                                dotColor = ascColor,
                                range = (font.upm * 0.4f)..(font.upm * 1.1f),
                                onValueChange = { ascent = it },
                                onCommit = { v ->
                                    ascent = v.toFloat()
                                    vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(ascent = v))) }
                                },
                                onRequestExact = {
                                    editMetric = MetricEditRequest(
                                        "Ascent", ascent.toInt(), (font.upm * 0.4).toInt(), (font.upm * 1.1).toInt()
                                    ) { v ->
                                        ascent = v.toFloat()
                                        vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(ascent = v))) }
                                    }
                                }
                            )
                            MetricSliderRow(
                                label = "Cap height",
                                value = cap.toInt(),
                                dotColor = capColor,
                                range = (font.upm * 0.3f)..font.upm.toFloat(),
                                onValueChange = { cap = it },
                                onCommit = { v ->
                                    cap = v.toFloat()
                                    vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(capHeight = v))) }
                                },
                                onRequestExact = {
                                    editMetric = MetricEditRequest(
                                        "Cap height", cap.toInt(), (font.upm * 0.3).toInt(), font.upm
                                    ) { v ->
                                        cap = v.toFloat()
                                        vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(capHeight = v))) }
                                    }
                                }
                            )
                            MetricSliderRow(
                                label = "x-Height",
                                value = xh.toInt(),
                                dotColor = xhColor,
                                range = (font.upm * 0.15f)..(font.upm * 0.85f),
                                onValueChange = { xh = it },
                                onCommit = { v ->
                                    xh = v.toFloat()
                                    vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(xHeight = v))) }
                                },
                                onRequestExact = {
                                    editMetric = MetricEditRequest(
                                        "x-Height", xh.toInt(), (font.upm * 0.15).toInt(), (font.upm * 0.85).toInt()
                                    ) { v ->
                                        xh = v.toFloat()
                                        vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(xHeight = v))) }
                                    }
                                }
                            )
                            MetricSliderRow(
                                label = "Descent",
                                value = desc.toInt(),
                                dotColor = descColor,
                                range = -(font.upm * 0.5f)..0f,
                                onValueChange = { desc = it },
                                onCommit = { v ->
                                    desc = v.toFloat()
                                    vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(descent = v))) }
                                },
                                onRequestExact = {
                                    editMetric = MetricEditRequest(
                                        "Descent", desc.toInt(), -(font.upm * 0.5).toInt(), 0
                                    ) { v ->
                                        desc = v.toFloat()
                                        vm.updateProject { it.copy(settings = it.settings.copy(font = it.settings.font.copy(descent = v))) }
                                    }
                                }
                            )
                        }
                    }
                }

                item {
                    val ranges = project.settings.project.characterRanges
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Character ranges", style = MaterialTheme.typography.titleMedium)
                                Button(
                                    onClick = { showBlockPicker = true },
                                    shape = RoundedCornerShape(50),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Blocks")
                                }
                            }
                            if (ranges.isEmpty()) {
                                Text(
                                    "No ranges enabled yet. Tap Blocks to search 350+ Unicode blocks or define a custom hex range.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                ranges.forEach { r ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(
                                                MaterialTheme.colorScheme.surfaceContainerLowest,
                                                RoundedCornerShape(14.dp)
                                            )
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(r.name.ifBlank { "Custom Range" }, style = MaterialTheme.typography.bodyMedium)
                                            Text(
                                                "U+${r.begin.toString(16).uppercase().padStart(4, '0')}–${r.end.toString(16).uppercase().padStart(4, '0')} · ${r.size}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(
                                            checked = r.enabled,
                                            onCheckedChange = { v -> vm.toggleRangeEnabled(r.begin, r.end, v) }
                                        )
                                        IconButton(
                                            onClick = { vm.removeRange(r.begin, r.end) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = "Remove range", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    val checks by produceState(initialValue = emptyList<PreflightCheck>(), project, vm.revision) {
                        value = withContext(Dispatchers.Default) { PreflightValidator.validate(project) }
                    }
                    val okBg = if (isDark) Color(0xFF0B3B2E) else Color(0xFFD1FAE5)
                    val okFg = if (isDark) Color(0xFF6EE7B7) else Color(0xFF065F46)
                    val warnBg = if (isDark) Color(0xFF422C06) else Color(0xFFFEF3C7)
                    val warnFg = if (isDark) Color(0xFFFCD34D) else Color(0xFF92400E)

                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Export & preflight", style = MaterialTheme.typography.titleMedium)
                                if (vm.isExporting) StudioContainedLoader()
                            }
                            checks.forEach { c ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (c.ok) okBg else warnBg,
                                            RoundedCornerShape(12.dp)
                                        )
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (c.ok) Icons.Default.Check else StudioIcons.Warning,
                                            contentDescription = null,
                                            tint = if (c.ok) okFg else warnFg,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            c.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (c.ok) okFg else warnFg
                                        )
                                    }
                                    Text(
                                        c.detail,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (c.ok) okFg.copy(alpha = 0.85f) else warnFg.copy(alpha = 0.9f)
                                    )
                                }
                            }
                            val baseFile = font.family.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "Script" }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { saveTtfLauncher.launch("$baseFile.ttf") },
                                    enabled = !vm.isExporting,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.weight(1f)
                                ) { Text("TTF") }
                                Button(
                                    onClick = { saveOtfLauncher.launch("$baseFile.otf") },
                                    enabled = !vm.isExporting,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.weight(1f)
                                ) { Text("OTF") }
                                Button(
                                    onClick = { saveWoffLauncher.launch("$baseFile.woff") },
                                    enabled = !vm.isExporting,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.weight(1f)
                                ) { Text("WOFF") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { vm.exportAndShareFont(context, "ttf") },
                                    enabled = !vm.isExporting,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.weight(1f)
                                ) { Text("Share TTF") }
                                OutlinedButton(
                                    onClick = { saveGs2Launcher.launch("$baseFile.gs2") },
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.weight(1f)
                                ) { Text("Save .gs2") }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showBlockPicker && project != null) {
        UnicodeBlockPickerSheet(
            activeRanges = project.settings.project.characterRanges,
            onAddRange = { vm.addRange(it) },
            onRemoveRange = { b, e -> vm.removeRange(b, e) },
            onDismiss = { showBlockPicker = false }
        )
    }

    editMetric?.let { req ->
        var txt by remember(req.label) { mutableStateOf(req.initial.toString()) }
        AlertDialog(
            onDismissRequest = { editMetric = null },
            title = { Text(req.label) },
            text = {
                OutlinedTextField(
                    value = txt,
                    onValueChange = { txt = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    placeholder = { Text("${req.min}..${req.max}") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val parsed = txt.trim().toIntOrNull()?.coerceIn(req.min, req.max)
                    if (parsed != null) req.onApply(parsed)
                    editMetric = null
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { editMetric = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun MetricSliderRow(
    label: String,
    value: Int,
    dotColor: Color,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onCommit: (Int) -> Unit,
    onRequestExact: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                Text(label, style = MaterialTheme.typography.labelMedium)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable { onCommit((value - 10).coerceIn(range.start.toInt(), range.endInclusive.toInt())) }
                ) { Box(contentAlignment = Alignment.Center) { Text("-", style = MaterialTheme.typography.labelMedium) } }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onRequestExact)
                ) {
                    Text(
                        value.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable { onCommit((value + 10).coerceIn(range.start.toInt(), range.endInclusive.toInt())) }
                ) { Box(contentAlignment = Alignment.Center) { Text("+", style = MaterialTheme.typography.labelMedium) } }
            }
        }
        Slider(
            value = value.toFloat(),
            onValueChange = onValueChange,
            onValueChangeFinished = { onCommit(value) },
            valueRange = range
        )
    }
}
