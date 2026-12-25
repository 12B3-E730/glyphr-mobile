package com.glyphrstudio.mobile.ui.designsystem

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

enum class StudioThemeMode {
    DYNAMIC,
    COBALT,
    INK_PAPER,
    OLED_SLATE
}

/**
 * Semantic tonal containers for distinguishing OpenType item types without harsh 1px borders.
 */
data class SemanticGlyphColors(
    val positionalContainer: Color,
    val onPositionalContainer: Color,
    val contextualContainer: Color,
    val onContextualContainer: Color,
    val ligatureContainer: Color,
    val onLigatureContainer: Color,
    val markContainer: Color,
    val onMarkContainer: Color
)

private val LightSemanticGlyphColors = SemanticGlyphColors(
    positionalContainer = Color(0xFFFFE6BF),
    onPositionalContainer = Color(0xFF4F2E00),
    contextualContainer = Color(0xFFEDE0FF),
    onContextualContainer = Color(0xFF2D0A63),
    ligatureContainer = Color(0xFFCDEFF7),
    onLigatureContainer = Color(0xFF003642),
    markContainer = Color(0xFFFFDCE3),
    onMarkContainer = Color(0xFF5A0B24)
)

private val DarkSemanticGlyphColors = SemanticGlyphColors(
    positionalContainer = Color(0xFF4D3208),
    onPositionalContainer = Color(0xFFFFDEB0),
    contextualContainer = Color(0xFF39205E),
    onContextualContainer = Color(0xFFE7D8FF),
    ligatureContainer = Color(0xFF0B414D),
    onLigatureContainer = Color(0xFFBDECF7),
    markContainer = Color(0xFF551A2C),
    onMarkContainer = Color(0xFFFFD5DE)
)

val LocalSemanticGlyphColors = staticCompositionLocalOf { LightSemanticGlyphColors }

private val CobaltLight = lightColorScheme(
    primary = Color(0xFF1D4ED8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE7FF),
    onPrimaryContainer = Color(0xFF0B2559),
    secondary = Color(0xFF475569),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF0F172A),
    tertiary = Color(0xFF059669),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF064E3B),
    background = Color(0xFFF3F5FA),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFF3F5FA),
    onSurface = Color(0xFF0F172A),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F9FD),
    surfaceContainer = Color(0xFFEEF2F8),
    surfaceContainerHigh = Color(0xFFE6EBF3),
    surfaceContainerHighest = Color(0xFFDDE3EE)
)

private val CobaltDark = darkColorScheme(
    primary = Color(0xFF93B4FF),
    onPrimary = Color(0xFF0A2154),
    primaryContainer = Color(0xFF1A3A7E),
    onPrimaryContainer = Color(0xFFDCE7FF),
    secondary = Color(0xFFB5C2D6),
    secondaryContainer = Color(0xFF273142),
    onSecondaryContainer = Color(0xFFE2E8F0),
    tertiary = Color(0xFF6EE7B7),
    tertiaryContainer = Color(0xFF0B4E38),
    onTertiaryContainer = Color(0xFFD1FAE5),
    background = Color(0xFF0E1218),
    onBackground = Color(0xFFE8EEF7),
    surface = Color(0xFF0E1218),
    onSurface = Color(0xFFE8EEF7),
    surfaceContainerLowest = Color(0xFF090C10),
    surfaceContainerLow = Color(0xFF141922),
    surfaceContainer = Color(0xFF1A202B),
    surfaceContainerHigh = Color(0xFF222938),
    surfaceContainerHighest = Color(0xFF2C3446)
)

private val InkPaperLight = lightColorScheme(
    primary = Color(0xFF9E301B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDAD2),
    onPrimaryContainer = Color(0xFF3E0902),
    secondary = Color(0xFF5D574F),
    secondaryContainer = Color(0xFFEAE3D8),
    onSecondaryContainer = Color(0xFF1E1B16),
    tertiary = Color(0xFF2E6B5E),
    tertiaryContainer = Color(0xFFCDECE4),
    onTertiaryContainer = Color(0xFF05332A),
    background = Color(0xFFF6F1E8),
    onBackground = Color(0xFF1F1B16),
    surface = Color(0xFFF6F1E8),
    onSurface = Color(0xFF1F1B16),
    surfaceContainerLowest = Color(0xFFFFFCF7),
    surfaceContainerLow = Color(0xFFF2ECE1),
    surfaceContainer = Color(0xFFEBE4D7),
    surfaceContainerHigh = Color(0xFFE3DBCC),
    surfaceContainerHighest = Color(0xFFDAD1C0)
)

private val InkPaperDark = darkColorScheme(
    primary = Color(0xFFFFB4A3),
    onPrimary = Color(0xFF561E11),
    primaryContainer = Color(0xFF7D2D1C),
    onPrimaryContainer = Color(0xFFFFDAD2),
    secondary = Color(0xFFD6C9B8),
    secondaryContainer = Color(0xFF3E372E),
    onSecondaryContainer = Color(0xFFEDE2D3),
    tertiary = Color(0xFF83D5C5),
    tertiaryContainer = Color(0xFF1E5046),
    onTertiaryContainer = Color(0xFFCDECE4),
    background = Color(0xFF16130F),
    onBackground = Color(0xFFEDE4D7),
    surface = Color(0xFF16130F),
    onSurface = Color(0xFFEDE4D7),
    surfaceContainerLowest = Color(0xFF100D0A),
    surfaceContainerLow = Color(0xFF1C1813),
    surfaceContainer = Color(0xFF221E18),
    surfaceContainerHigh = Color(0xFF2C2720),
    surfaceContainerHighest = Color(0xFF373128)
)

private val OledSlateDark = CobaltDark.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0B0E13),
    surfaceContainer = Color(0xFF12161E),
    surfaceContainerHigh = Color(0xFF191F2B),
    surfaceContainerHighest = Color(0xFF222A38)
)

val StudioTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum"
    )
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GlyphrStudioTheme(
    mode: StudioThemeMode = StudioThemeMode.DYNAMIC,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme: ColorScheme = when (mode) {
        StudioThemeMode.DYNAMIC -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (darkTheme) CobaltDark else CobaltLight
            }
        }
        StudioThemeMode.COBALT -> if (darkTheme) CobaltDark else CobaltLight
        StudioThemeMode.INK_PAPER -> if (darkTheme) InkPaperDark else InkPaperLight
        StudioThemeMode.OLED_SLATE -> OledSlateDark
    }
    val effectiveDark = darkTheme || mode == StudioThemeMode.OLED_SLATE
    val semantics = if (effectiveDark) {
        DarkSemanticGlyphColors
    } else {
        LightSemanticGlyphColors
    }
    val view = androidx.compose.ui.platform.LocalView.current
    if (!view.isInEditMode) {
        androidx.compose.runtime.SideEffect {
            val window = (view.context as? android.app.Activity)?.window
            if (window != null) {
                val ctrl = androidx.core.view.WindowCompat.getInsetsController(window, view)
                ctrl.isAppearanceLightStatusBars = !effectiveDark
                ctrl.isAppearanceLightNavigationBars = !effectiveDark
            }
        }
    }

    CompositionLocalProvider(LocalSemanticGlyphColors provides semantics) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            typography = StudioTypography,
            content = content
        )
    }
}
