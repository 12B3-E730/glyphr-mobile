package com.glyphrstudio.mobile.ui.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration

enum class StudioWindowLayout {
    CompactPortrait,
    CompactLandscape,
    MediumExpandedLandscape
}

data class StudioLayoutInfo(
    val layout: StudioWindowLayout,
    val widthDp: Int,
    val heightDp: Int
) {
    val isLandscape: Boolean
        get() = layout != StudioWindowLayout.CompactPortrait

    val isCompactLandscape: Boolean
        get() = layout == StudioWindowLayout.CompactLandscape

    val isExpandedLandscape: Boolean
        get() = layout == StudioWindowLayout.MediumExpandedLandscape

    val railWidthDp: Int
        get() = when (layout) {
            StudioWindowLayout.CompactLandscape -> 56
            StudioWindowLayout.MediumExpandedLandscape -> 72
            StudioWindowLayout.CompactPortrait -> 0
        }

    val inspectorWidthDp: Int
        get() = when (layout) {
            StudioWindowLayout.CompactLandscape -> 248
            StudioWindowLayout.MediumExpandedLandscape -> 288
            StudioWindowLayout.CompactPortrait -> 0
        }

    val autoOpenInspector: Boolean
        get() = widthDp >= 840

    val gridMinCellDp: Int
        get() = when (layout) {
            StudioWindowLayout.CompactLandscape -> 72
            StudioWindowLayout.MediumExpandedLandscape -> 84
            StudioWindowLayout.CompactPortrait -> 76
        }
}

@Composable
fun rememberStudioLayoutInfo(): StudioLayoutInfo {
    val configuration = LocalConfiguration.current
    val widthDp = configuration.screenWidthDp
    val heightDp = configuration.screenHeightDp
    val layout = when {
        widthDp < 600 -> StudioWindowLayout.CompactPortrait
        heightDp < 520 -> StudioWindowLayout.CompactLandscape
        else -> StudioWindowLayout.MediumExpandedLandscape
    }
    return StudioLayoutInfo(
        layout = layout,
        widthDp = widthDp,
        heightDp = heightDp
    )
}

val LocalStudioLayoutInfo = staticCompositionLocalOf {
    StudioLayoutInfo(StudioWindowLayout.CompactPortrait, 412, 915)
}
