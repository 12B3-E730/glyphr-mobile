package com.glyphrstudio.mobile.ui.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * High-contrast custom 24dp drafting & editor vector icons with distinct silhouettes
 * and bold strokes tuned for small mobile touch bars (18–22dp).
 * Avoids pulling in material-icons-extended (keeps DEX & build fast on Termux).
 */
object StudioIcons {

    private fun strokeIcon(
        name: String,
        strokeWidth: Float = 2.15f,
        block: PathBuilder.() -> Unit
    ): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block
        ).build()

    private fun fillIcon(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).path(
            fill = SolidColor(Color.Black),
            pathBuilder = block
        ).build()

    private fun buildIcon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()

    val Undo: ImageVector by lazy {
        strokeIcon("Undo", 2.2f) {
            moveTo(9f, 14f)
            lineTo(4f, 9f)
            lineTo(9f, 4f)
            moveTo(4f, 9f)
            horizontalLineTo(14.5f)
            curveTo(17.54f, 9f, 20f, 11.46f, 20f, 14.5f)
            curveTo(20f, 17.54f, 17.54f, 20f, 14.5f, 20f)
            horizontalLineTo(11f)
        }
    }

    val Redo: ImageVector by lazy {
        strokeIcon("Redo", 2.2f) {
            moveTo(15f, 14f)
            lineTo(20f, 9f)
            lineTo(15f, 4f)
            moveTo(20f, 9f)
            horizontalLineTo(9.5f)
            curveTo(6.46f, 9f, 4f, 11.46f, 4f, 14.5f)
            curveTo(4f, 17.54f, 6.46f, 20f, 9.5f, 20f)
            horizontalLineTo(13f)
        }
    }

    /** Crisp filled pointer arrow with stem — unmistakably Select / Move. */
    val ToolMove: ImageVector by lazy {
        fillIcon("ToolMove") {
            moveTo(5.5f, 3.2f)
            lineTo(18.8f, 11.6f)
            lineTo(12.9f, 13.0f)
            lineTo(16.2f, 19.2f)
            lineTo(13.6f, 20.6f)
            lineTo(10.3f, 14.4f)
            lineTo(5.5f, 18.4f)
            close()
        }
    }

    /** Clean Bézier anchor: hollow square vertex, wide-spaced handle dots, arch curving cleanly below. */
    val ToolNode: ImageVector by lazy {
        buildIcon("ToolNode") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Curve wings drop clearly away from the horizontal tangent bar
                moveTo(3.5f, 19.5f)
                curveTo(4.2f, 14.5f, 6.8f, 11.8f, 9.6f, 10.6f)
                moveTo(14.4f, 10.6f)
                curveTo(17.2f, 11.8f, 19.8f, 14.5f, 20.5f, 19.5f)
                // Tangent arms stop cleanly outside anchor square and handle dots
                moveTo(6.2f, 7.2f)
                horizontalLineTo(9.4f)
                moveTo(14.6f, 7.2f)
                horizontalLineTo(17.8f)
                // Hollow square anchor
                moveTo(9.6f, 4.8f)
                horizontalLineTo(14.4f)
                verticalLineTo(9.6f)
                horizontalLineTo(9.6f)
                close()
            }
            // Filled endpoint handle dots
            path(fill = SolidColor(Color.Black)) {
                moveTo(4.1f, 7.2f)
                moveToRelative(-2.0f, 0f)
                arcToRelative(2.0f, 2.0f, 0f, true, true, 4.0f, 0f)
                arcToRelative(2.0f, 2.0f, 0f, true, true, -4.0f, 0f)
                moveTo(19.9f, 7.2f)
                moveToRelative(-2.0f, 0f)
                arcToRelative(2.0f, 2.0f, 0f, true, true, 4.0f, 0f)
                arcToRelative(2.0f, 2.0f, 0f, true, true, -4.0f, 0f)
            }
        }
    }

    /** Upright vector fountain-pen nib with breather hole and collar. */
    val ToolPen: ImageVector by lazy {
        buildIcon("ToolPen") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f)
                lineTo(18.5f, 12.2f)
                lineTo(15f, 17.5f)
                horizontalLineTo(9f)
                lineTo(5.5f, 12.2f)
                close()
                moveTo(12f, 3f)
                verticalLineTo(10.8f)
            }
            path(fill = SolidColor(Color.Black)) {
                // Solid collar bar
                moveTo(8f, 18.8f)
                horizontalLineTo(16f)
                verticalLineTo(21.4f)
                horizontalLineTo(8f)
                close()
                // Breather hole dot
                moveTo(12f, 12.4f)
                moveToRelative(-1.6f, 0f)
                arcToRelative(1.6f, 1.6f, 0f, true, true, 3.2f, 0f)
                arcToRelative(1.6f, 1.6f, 0f, true, true, -3.2f, 0f)
            }
        }
    }

    /** Sweeping filled calligraphic ribbon stroke — unmistakably the Nib / Brush tool (distinct from Pen!). */
    val ToolBrush: ImageVector by lazy {
        fillIcon("ToolBrush") {
            moveTo(3.5f, 19.5f)
            curveTo(4.0f, 15.2f, 7.6f, 13.0f, 11.4f, 11.8f)
            curveTo(14.5f, 10.8f, 16.5f, 8.2f, 18.2f, 4.0f)
            lineTo(20.8f, 5.4f)
            curveTo(19.0f, 10.4f, 16.2f, 13.8f, 12.2f, 15.4f)
            curveTo(9.0f, 16.7f, 7.0f, 17.7f, 5.8f, 20.5f)
            close()
        }
    }

    /** Wide bold rounded rectangle (3:2 aspect so it reads unmistakably as Rect). */
    val ToolRect: ImageVector by lazy {
        strokeIcon("ToolRect", 2.2f) {
            moveTo(5.5f, 6f)
            horizontalLineTo(18.5f)
            curveTo(19.88f, 6f, 21f, 7.12f, 21f, 8.5f)
            verticalLineTo(15.5f)
            curveTo(21f, 16.88f, 19.88f, 18f, 18.5f, 18f)
            horizontalLineTo(5.5f)
            curveTo(4.12f, 18f, 3f, 16.88f, 3f, 15.5f)
            verticalLineTo(8.5f)
            curveTo(3f, 7.12f, 4.12f, 6f, 5.5f, 6f)
            close()
        }
    }

    /** Bold ellipse. */
    val ToolOval: ImageVector by lazy {
        strokeIcon("ToolOval", 2.2f) {
            moveTo(12f, 12f)
            moveToRelative(-8.2f, 0f)
            arcToRelative(8.2f, 6.4f, 0f, true, true, 16.4f, 0f)
            arcToRelative(8.2f, 6.4f, 0f, true, true, -16.4f, 0f)
        }
    }

    val ToolAnchor: ImageVector by lazy {
        strokeIcon("ToolAnchor", 2.1f) {
            moveTo(12f, 4.5f)
            lineTo(19.5f, 12f)
            lineTo(12f, 19.5f)
            lineTo(4.5f, 12f)
            close()
            moveTo(12f, 2.5f)
            verticalLineTo(7f)
            moveTo(12f, 17f)
            verticalLineTo(21.5f)
            moveTo(2.5f, 12f)
            horizontalLineTo(7f)
            moveTo(17f, 12f)
            horizontalLineTo(21.5f)
        }
    }

    val Tune: ImageVector by lazy {
        buildIcon("Tune") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(4f, 6.5f); horizontalLineTo(8.5f)
                moveTo(13.5f, 6.5f); horizontalLineTo(20f)
                moveTo(4f, 12f); horizontalLineTo(13.5f)
                moveTo(18.5f, 12f); horizontalLineTo(20f)
                moveTo(4f, 17.5f); horizontalLineTo(6f)
                moveTo(11f, 17.5f); horizontalLineTo(20f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(11f, 6.5f); moveToRelative(-2.4f, 0f)
                arcToRelative(2.4f, 2.4f, 0f, true, true, 4.8f, 0f)
                arcToRelative(2.4f, 2.4f, 0f, true, true, -4.8f, 0f)
                moveTo(16f, 12f); moveToRelative(-2.4f, 0f)
                arcToRelative(2.4f, 2.4f, 0f, true, true, 4.8f, 0f)
                arcToRelative(2.4f, 2.4f, 0f, true, true, -4.8f, 0f)
                moveTo(8.5f, 17.5f); moveToRelative(-2.4f, 0f)
                arcToRelative(2.4f, 2.4f, 0f, true, true, 4.8f, 0f)
                arcToRelative(2.4f, 2.4f, 0f, true, true, -4.8f, 0f)
            }
        }
    }

    val DarkBoard: ImageVector by lazy {
        fillIcon("DarkBoard") {
            moveTo(20.2f, 14.4f)
            curveTo(19.1f, 15.0f, 17.8f, 15.3f, 16.4f, 15.3f)
            curveTo(12.0f, 15.3f, 8.5f, 11.8f, 8.5f, 7.4f)
            curveTo(8.5f, 6.0f, 8.9f, 4.7f, 9.5f, 3.6f)
            curveTo(6.1f, 4.8f, 3.7f, 8.0f, 3.7f, 11.9f)
            curveTo(3.7f, 16.7f, 7.6f, 20.6f, 12.4f, 20.6f)
            curveTo(16.2f, 20.6f, 19.3f, 18.0f, 20.2f, 14.4f)
            close()
        }
    }

    val OutlineMode: ImageVector by lazy {
        strokeIcon("OutlineMode", 2.2f) {
            moveTo(12f, 12f)
            moveToRelative(-7.2f, 0f)
            arcToRelative(7.2f, 7.2f, 0f, true, true, 14.4f, 0f)
            arcToRelative(7.2f, 7.2f, 0f, true, true, -14.4f, 0f)
        }
    }

    val FilledMode: ImageVector by lazy {
        fillIcon("FilledMode") {
            moveTo(12f, 12f)
            moveToRelative(-7.2f, 0f)
            arcToRelative(7.2f, 7.2f, 0f, true, true, 14.4f, 0f)
            arcToRelative(7.2f, 7.2f, 0f, true, true, -14.4f, 0f)
        }
    }

    /** Dotted center axis + mirror curved wings (distinct from FlipH triangles). */
    val Symmetry: ImageVector by lazy {
        strokeIcon("Symmetry", 2.0f) {
            moveTo(12f, 3.5f); verticalLineTo(6f)
            moveTo(12f, 10.5f); verticalLineTo(13.5f)
            moveTo(12f, 18f); verticalLineTo(20.5f)
            moveTo(9f, 5.5f); curveTo(3.5f, 7f, 3.5f, 17f, 9f, 18.5f)
            moveTo(15f, 5.5f); curveTo(20.5f, 7f, 20.5f, 17f, 15f, 18.5f)
        }
    }

    /** Connected baseline cursive joining forms (distinct from 2x2 Glyphs grid!). */
    val Forms: ImageVector by lazy {
        buildIcon("Forms") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Baseline joining bar
                moveTo(3f, 16.5f)
                horizontalLineTo(21f)
                // Initial stroke
                moveTo(6.5f, 16.5f)
                verticalLineTo(10.5f)
                // Medial taller stroke
                moveTo(12f, 16.5f)
                verticalLineTo(6.5f)
                // Final curl stroke
                moveTo(17.5f, 16.5f)
                verticalLineTo(11f)
                curveTo(17.5f, 9.5f, 19.5f, 9f, 20.5f, 10f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(6.5f, 7.2f); moveToRelative(-1.7f, 0f)
                arcToRelative(1.7f, 1.7f, 0f, true, true, 3.4f, 0f)
                arcToRelative(1.7f, 1.7f, 0f, true, true, -3.4f, 0f)
            }
        }
    }

    /** Vertical mirror axis + bold solid left triangle & outlined right triangle. */
    val FlipH: ImageVector by lazy {
        buildIcon("FlipH") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f); verticalLineTo(21f)
                moveTo(15f, 6.2f); lineTo(21f, 12f); lineTo(15f, 17.8f); close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(9f, 6.2f); lineTo(3f, 12f); lineTo(9f, 17.8f); close()
            }
        }
    }

    /** Horizontal mirror axis + bold solid top triangle & outlined bottom triangle. */
    val FlipV: ImageVector by lazy {
        buildIcon("FlipV") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 12f); horizontalLineTo(21f)
                moveTo(6.2f, 15f); lineTo(12f, 21f); lineTo(17.8f, 15f); close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(6.2f, 9f); lineTo(12f, 3f); lineTo(17.8f, 9f); close()
            }
        }
    }

    /** Duplicate = offset square WITH bold '+' inside (distinct from Copy sheets!). */
    val Duplicate: ImageVector by lazy {
        strokeIcon("Duplicate", 2.0f) {
            // Back offset frame
            moveTo(4f, 14.5f)
            verticalLineTo(5.5f)
            curveTo(4f, 4.7f, 4.7f, 4f, 5.5f, 4f)
            horizontalLineTo(14.5f)
            // Front square
            moveTo(8.5f, 8.5f)
            horizontalLineTo(19.5f)
            curveTo(20.1f, 8.5f, 20.5f, 8.9f, 20.5f, 9.5f)
            verticalLineTo(19.5f)
            curveTo(20.5f, 20.1f, 20.1f, 20.5f, 19.5f, 20.5f)
            horizontalLineTo(8.5f)
            close()
            // Bold plus inside
            moveTo(14.5f, 11.4f); verticalLineTo(17.6f)
            moveTo(11.4f, 14.5f); horizontalLineTo(17.6f)
        }
    }

    /** Corner node: sharp inverted-V meeting a bold FILLED square vertex. */
    val NodeCorner: ImageVector by lazy {
        buildIcon("NodeCorner") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 19.5f)
                lineTo(12f, 7.5f)
                lineTo(20f, 19.5f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(8.8f, 4.2f)
                horizontalLineTo(15.2f)
                verticalLineTo(10.6f)
                horizontalLineTo(8.8f)
                close()
            }
        }
    }

    /** Smooth (collinear, unequal) node: asymmetric curve + short/long handles + FILLED CIRCLE vertex. */
    val NodeSmooth: ImageVector by lazy {
        buildIcon("NodeSmooth") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round
            ) {
                // Steep left, long gentle right curve
                moveTo(3.5f, 19.5f)
                curveTo(3.5f, 13.5f, 6.2f, 11f, 9f, 9.8f)
                moveTo(11.5f, 9.5f)
                curveTo(16f, 11f, 19.5f, 14f, 21f, 19.5f)
                // Asymmetric tangent arms (short left, long right)
                moveTo(5.6f, 6.8f); horizontalLineTo(7.4f)
                moveTo(11.8f, 6.8f); horizontalLineTo(18.0f)
            }
            path(fill = SolidColor(Color.Black)) {
                // Main circle vertex shifted slightly left to highlight asymmetry
                moveTo(9.4f, 6.8f); moveToRelative(-2.7f, 0f)
                arcToRelative(2.7f, 2.7f, 0f, true, true, 5.4f, 0f)
                arcToRelative(2.7f, 2.7f, 0f, true, true, -5.4f, 0f)
                // Short left handle dot
                moveTo(4.0f, 6.8f); moveToRelative(-1.6f, 0f)
                arcToRelative(1.6f, 1.6f, 0f, true, true, 3.2f, 0f)
                arcToRelative(1.6f, 1.6f, 0f, true, true, -3.2f, 0f)
                // Long right handle dot
                moveTo(19.8f, 6.8f); moveToRelative(-1.8f, 0f)
                arcToRelative(1.8f, 1.8f, 0f, true, true, 3.6f, 0f)
                arcToRelative(1.8f, 1.8f, 0f, true, true, -3.6f, 0f)
            }
        }
    }

    /** Symmetric node: balanced arch + equal handles + bold FILLED DIAMOND vertex. */
    val NodeSymmetric: ImageVector by lazy {
        buildIcon("NodeSymmetric") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(3.5f, 19.5f)
                curveTo(4.8f, 14.5f, 7.2f, 12f, 10f, 10.6f)
                moveTo(14f, 10.6f)
                curveTo(16.8f, 12f, 19.2f, 14.5f, 20.5f, 19.5f)
                moveTo(5.6f, 6.8f); horizontalLineTo(8.5f)
                moveTo(15.5f, 6.8f); horizontalLineTo(18.4f)
            }
            path(fill = SolidColor(Color.Black)) {
                // Bold center diamond
                moveTo(12f, 3.2f)
                lineTo(15.6f, 6.8f)
                lineTo(12f, 10.4f)
                lineTo(8.4f, 6.8f)
                close()
                // Equal handle dots
                moveTo(3.8f, 6.8f); moveToRelative(-1.9f, 0f)
                arcToRelative(1.9f, 1.9f, 0f, true, true, 3.8f, 0f)
                arcToRelative(1.9f, 1.9f, 0f, true, true, -3.8f, 0f)
                moveTo(20.2f, 6.8f); moveToRelative(-1.9f, 0f)
                arcToRelative(1.9f, 1.9f, 0f, true, true, 3.8f, 0f)
                arcToRelative(1.9f, 1.9f, 0f, true, true, -3.8f, 0f)
            }
        }
    }

    val Grid: ImageVector by lazy {
        strokeIcon("Grid", 2.0f) {
            moveTo(4f, 4f); horizontalLineTo(20f); verticalLineTo(20f); horizontalLineTo(4f); close()
            moveTo(9.3f, 4f); verticalLineTo(20f)
            moveTo(14.7f, 4f); verticalLineTo(20f)
            moveTo(4f, 9.3f); horizontalLineTo(20f)
            moveTo(4f, 14.7f); horizontalLineTo(20f)
        }
    }

    val Backspace: ImageVector by lazy {
        strokeIcon("Backspace", 2.1f) {
            moveTo(9.2f, 5.5f)
            horizontalLineTo(20f)
            verticalLineTo(18.5f)
            horizontalLineTo(9.2f)
            lineTo(3.5f, 12f)
            close()
            moveTo(12.2f, 9.2f)
            lineTo(16.8f, 14.8f)
            moveTo(16.8f, 9.2f)
            lineTo(12.2f, 14.8f)
        }
    }

    val ReturnKey: ImageVector by lazy {
        strokeIcon("ReturnKey", 2.2f) {
            moveTo(19f, 5.5f)
            verticalLineTo(12.5f)
            curveTo(19f, 13.6f, 18.1f, 14.5f, 17f, 14.5f)
            horizontalLineTo(5.5f)
            moveTo(9.5f, 10.5f)
            lineTo(5.5f, 14.5f)
            lineTo(9.5f, 18.5f)
        }
    }

    /** Bold 2x2 rounded tile grid for the Glyphs workspace tab. */
    val WorkspaceGlyphs: ImageVector by lazy {
        fillIcon("WorkspaceGlyphs") {
            moveTo(5f, 3.5f); horizontalLineTo(9f); curveTo(10.1f, 3.5f, 10.8f, 4.2f, 10.8f, 5.3f); verticalLineTo(9f)
            curveTo(10.8f, 10.1f, 10.1f, 10.8f, 9f, 10.8f); horizontalLineTo(5.3f); curveTo(4.2f, 10.8f, 3.5f, 10.1f, 3.5f, 9f)
            verticalLineTo(5.3f); curveTo(3.5f, 4.2f, 4.2f, 3.5f, 5f, 3.5f); close()

            moveTo(15f, 3.5f); horizontalLineTo(18.7f); curveTo(19.8f, 3.5f, 20.5f, 4.2f, 20.5f, 5.3f); verticalLineTo(9f)
            curveTo(20.5f, 10.1f, 19.8f, 10.8f, 18.7f, 10.8f); horizontalLineTo(15f); curveTo(13.9f, 10.8f, 13.2f, 10.1f, 13.2f, 9f)
            verticalLineTo(5.3f); curveTo(13.2f, 4.2f, 13.9f, 3.5f, 15f, 3.5f); close()

            moveTo(5f, 13.2f); horizontalLineTo(9f); curveTo(10.1f, 13.2f, 10.8f, 13.9f, 10.8f, 15f); verticalLineTo(18.7f)
            curveTo(10.8f, 19.8f, 10.1f, 20.5f, 9f, 20.5f); horizontalLineTo(5.3f); curveTo(4.2f, 20.5f, 3.5f, 19.8f, 3.5f, 18.7f)
            verticalLineTo(15f); curveTo(3.5f, 13.9f, 4.2f, 13.2f, 5f, 13.2f); close()

            moveTo(15f, 13.2f); horizontalLineTo(18.7f); curveTo(19.8f, 13.2f, 20.5f, 13.9f, 20.5f, 15f); verticalLineTo(18.7f)
            curveTo(20.5f, 19.8f, 19.8f, 20.5f, 18.7f, 20.5f); horizontalLineTo(15f); curveTo(13.9f, 20.5f, 13.2f, 19.8f, 13.2f, 18.7f)
            verticalLineTo(15f); curveTo(13.2f, 13.9f, 13.9f, 13.2f, 15f, 13.2f); close()
        }
    }

    val WorkspaceRules: ImageVector by lazy {
        strokeIcon("WorkspaceRules", 2.2f) {
            moveTo(4f, 8f); horizontalLineTo(16f)
            moveTo(12.5f, 4.5f); lineTo(16f, 8f); lineTo(12.5f, 11.5f)
            moveTo(20f, 16f); horizontalLineTo(8f)
            moveTo(11.5f, 12.5f); lineTo(8f, 16f); lineTo(11.5f, 19.5f)
        }
    }

    val WorkspaceType: ImageVector by lazy {
        strokeIcon("WorkspaceType", 2.3f) {
            moveTo(4.5f, 5.5f); horizontalLineTo(19.5f)
            moveTo(4.5f, 5.5f); verticalLineTo(8f)
            moveTo(19.5f, 5.5f); verticalLineTo(8f)
            moveTo(12f, 5.5f); verticalLineTo(19f)
            moveTo(8.5f, 19f); horizontalLineTo(15.5f)
        }
    }

    /** Eye with solid filled pupil so visible/hidden reads instantly at 16–18dp. */
    val Eye: ImageVector by lazy {
        buildIcon("Eye") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(2.2f, 12f)
                curveTo(4.8f, 7.2f, 8.2f, 5.2f, 12f, 5.2f)
                curveTo(15.8f, 5.2f, 19.2f, 7.2f, 21.8f, 12f)
                curveTo(19.2f, 16.8f, 15.8f, 18.8f, 12f, 18.8f)
                curveTo(8.2f, 18.8f, 4.8f, 16.8f, 2.2f, 12f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 12f); moveToRelative(-2.8f, 0f)
                arcToRelative(2.8f, 2.8f, 0f, true, true, 5.6f, 0f)
                arcToRelative(2.8f, 2.8f, 0f, true, true, -5.6f, 0f)
            }
        }
    }

    val EyeOff: ImageVector by lazy {
        strokeIcon("EyeOff", 2.1f) {
            moveTo(3f, 3f); lineTo(21f, 21f)
            moveTo(10.2f, 5.5f)
            curveTo(10.8f, 5.3f, 11.4f, 5.2f, 12f, 5.2f)
            curveTo(15.8f, 5.2f, 19.2f, 7.2f, 21.8f, 12f)
            curveTo(20.9f, 13.7f, 19.6f, 15.2f, 18.1f, 16.3f)
            moveTo(6.0f, 7.8f)
            curveTo(4.5f, 8.9f, 3.3f, 10.3f, 2.2f, 12f)
            curveTo(4.8f, 16.8f, 8.2f, 18.8f, 12f, 18.8f)
            curveTo(13.5f, 18.8f, 14.9f, 18.4f, 16.1f, 17.7f)
        }
    }

    /** Solid padlock body + closed shackle. */
    val Lock: ImageVector by lazy {
        buildIcon("Lock") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(8f, 11f); verticalLineTo(8f)
                curveTo(8f, 5.7f, 9.8f, 4f, 12f, 4f)
                curveTo(14.2f, 4f, 16f, 5.7f, 16f, 8f)
                verticalLineTo(11f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(6.5f, 10.5f); horizontalLineTo(17.5f)
                curveTo(18.6f, 10.5f, 19.3f, 11.2f, 19.3f, 12.3f)
                verticalLineTo(18.7f)
                curveTo(19.3f, 19.8f, 18.6f, 20.5f, 17.5f, 20.5f)
                horizontalLineTo(6.5f)
                curveTo(5.4f, 20.5f, 4.7f, 19.8f, 4.7f, 18.7f)
                verticalLineTo(12.3f)
                curveTo(4.7f, 11.2f, 5.4f, 10.5f, 6.5f, 10.5f)
                close()
            }
        }
    }

    /** Outlined padlock body + lifted open shackle (clear contrast with Lock!). */
    val Unlock: ImageVector by lazy {
        strokeIcon("Unlock", 2.1f) {
            moveTo(6f, 11f); horizontalLineTo(18f); verticalLineTo(20f); horizontalLineTo(6f); close()
            moveTo(8f, 11f); verticalLineTo(8f)
            curveTo(8f, 5.7f, 9.8f, 4f, 12f, 4f)
            curveTo(13.8f, 4f, 15.2f, 5.0f, 15.8f, 6.5f)
        }
    }

    val ImportFile: ImageVector by lazy {
        strokeIcon("ImportFile", 2.15f) {
            moveTo(12f, 3.5f); verticalLineTo(14.5f)
            moveTo(7.5f, 10f); lineTo(12f, 14.5f); lineTo(16.5f, 10f)
            moveTo(4f, 16f); verticalLineTo(19.5f); horizontalLineTo(20f); verticalLineTo(16f)
        }
    }

    val Keyboard: ImageVector by lazy {
        buildIcon("Keyboard") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineJoin = StrokeJoin.Round,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(3f, 6.2f); horizontalLineTo(21f); verticalLineTo(17.8f); horizontalLineTo(3f); close()
                moveTo(7.5f, 14.4f); horizontalLineTo(16.5f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(6.5f, 9.6f); horizontalLineTo(8.5f); verticalLineTo(11.6f); horizontalLineTo(6.5f); close()
                moveTo(11f, 9.6f); horizontalLineTo(13f); verticalLineTo(11.6f); horizontalLineTo(11f); close()
                moveTo(15.5f, 9.6f); horizontalLineTo(17.5f); verticalLineTo(11.6f); horizontalLineTo(15.5f); close()
            }
        }
    }

    val Warning: ImageVector by lazy {
        buildIcon("Warning") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.5f); lineTo(21.2f, 19.8f); horizontalLineTo(2.8f); close()
                moveTo(12f, 9.2f); verticalLineTo(14.0f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 16.9f); moveToRelative(-1.3f, 0f)
                arcToRelative(1.3f, 1.3f, 0f, true, true, 2.6f, 0f)
                arcToRelative(1.3f, 1.3f, 0f, true, true, -2.6f, 0f)
            }
        }
    }

    /** Copy: two overlapping crisp paper sheets (back corner solid/clean, front sheet hollow). */
    val Copy: ImageVector by lazy {
        buildIcon("Copy") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 8.5f)
                horizontalLineTo(19f)
                verticalLineTo(20f)
                horizontalLineTo(9f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                // Solid shaded back sheet so Copy immediately separates from Duplicate (+)!
                moveTo(4.5f, 3.8f)
                horizontalLineTo(14.8f)
                verticalLineTo(6.6f)
                horizontalLineTo(7.2f)
                verticalLineTo(15.2f)
                horizontalLineTo(4.5f)
                close()
            }
        }
    }

    /** Paste: clipboard with solid top clip bar and content lines. */
    val Paste: ImageVector by lazy {
        buildIcon("Paste") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8.5f, 5.2f)
                horizontalLineTo(5.2f)
                verticalLineTo(20.5f)
                horizontalLineTo(18.8f)
                verticalLineTo(5.2f)
                horizontalLineTo(15.5f)
                moveTo(8.8f, 12.2f); horizontalLineTo(15.2f)
                moveTo(8.8f, 16.0f); horizontalLineTo(13.2f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(8.5f, 3f)
                horizontalLineTo(15.5f)
                verticalLineTo(7.4f)
                horizontalLineTo(8.5f)
                close()
            }
        }
    }

    /** Interlocking chain links tilted cleanly across the canvas. */
    val LinkIcon: ImageVector by lazy {
        strokeIcon("LinkIcon", 2.25f) {
            // Left capsule link
            moveTo(9.8f, 14.2f)
            lineTo(7.8f, 16.2f)
            curveTo(6.2f, 17.8f, 3.7f, 17.8f, 2.8f, 16.2f)
            curveTo(2.0f, 14.7f, 2.3f, 12.8f, 3.7f, 11.4f)
            lineTo(6.2f, 8.9f)
            curveTo(7.8f, 7.3f, 10.3f, 7.3f, 11.8f, 8.9f)
            // Right capsule link
            moveTo(14.2f, 9.8f)
            lineTo(16.2f, 7.8f)
            curveTo(17.8f, 6.2f, 20.3f, 6.2f, 21.2f, 7.8f)
            curveTo(22.0f, 9.3f, 21.7f, 11.2f, 20.3f, 12.6f)
            lineTo(17.8f, 15.1f)
            curveTo(16.2f, 16.7f, 13.7f, 16.7f, 12.2f, 15.1f)
            // Crisp linking center bar
            moveTo(9.4f, 14.6f)
            lineTo(14.6f, 9.4f)
        }
    }

    /** Broken chain links with bold diagonal strike. */
    val Unlink: ImageVector by lazy {
        strokeIcon("Unlink", 2.2f) {
            moveTo(9.2f, 14.8f)
            lineTo(7.4f, 16.6f)
            curveTo(5.8f, 18.2f, 3.4f, 17.6f, 2.8f, 15.8f)
            curveTo(2.2f, 14.2f, 2.8f, 12.4f, 4.1f, 11.1f)
            lineTo(5.8f, 9.4f)
            moveTo(14.8f, 9.2f)
            lineTo(16.6f, 7.4f)
            curveTo(18.2f, 5.8f, 20.6f, 6.4f, 21.2f, 8.2f)
            curveTo(21.8f, 9.8f, 21.2f, 11.6f, 19.9f, 12.9f)
            lineTo(18.2f, 14.6f)
            // Slash separating the two halves
            moveTo(4f, 4f); lineTo(20f, 20f)
        }
    }

    /** Iconic 4-diamond solid cluster (Figma-style Component mark — unmistakable at any size!). */
    val Component: ImageVector by lazy {
        fillIcon("Component") {
            // Top diamond
            moveTo(12f, 2.5f); lineTo(15.6f, 6.1f); lineTo(12f, 9.7f); lineTo(8.4f, 6.1f); close()
            // Right diamond
            moveTo(17.9f, 8.4f); lineTo(21.5f, 12f); lineTo(17.9f, 15.6f); lineTo(14.3f, 12f); close()
            // Bottom diamond
            moveTo(12f, 14.3f); lineTo(15.6f, 17.9f); lineTo(12f, 21.5f); lineTo(8.4f, 17.9f); close()
            // Left diamond
            moveTo(6.1f, 8.4f); lineTo(9.7f, 12f); lineTo(6.1f, 15.6f); lineTo(2.5f, 12f); close()
        }
    }

    /** Dashed marquee frame with bold corners (directly mirrors Hold & Drag marquee select!). */
    val SelectAll: ImageVector by lazy {
        strokeIcon("SelectAll", 2.1f) {
            // 4 corner brackets
            moveTo(3.8f, 8f); verticalLineTo(3.8f); horizontalLineTo(8f)
            moveTo(16f, 3.8f); horizontalLineTo(20.2f); verticalLineTo(8f)
            moveTo(20.2f, 16f); verticalLineTo(20.2f); horizontalLineTo(16f)
            moveTo(8f, 20.2f); horizontalLineTo(3.8f); verticalLineTo(16f)
            // Mid-edge dashes
            moveTo(11f, 3.8f); horizontalLineTo(13f)
            moveTo(11f, 20.2f); horizontalLineTo(13f)
            moveTo(3.8f, 11f); verticalLineTo(13f)
            moveTo(20.2f, 11f); verticalLineTo(13f)
        }
    }

    /** Crisp diagonal expand arrows inside frame brackets — unmistakably Resize / Scale. */
    val Resize: ImageVector by lazy {
        strokeIcon("Resize", 2.2f) {
            // Diagonal resize arrow
            moveTo(5.5f, 18.5f); lineTo(18.5f, 5.5f)
            // Top-right arrowhead
            moveTo(12.5f, 5.5f); horizontalLineTo(18.5f); verticalLineTo(11.5f)
            // Bottom-left arrowhead
            moveTo(11.5f, 18.5f); horizontalLineTo(5.5f); verticalLineTo(12.5f)
        }
    }

    /** Bold clockwise rotation arrow. */
    val RotateCW: ImageVector by lazy {
        strokeIcon("RotateCW", 2.2f) {
            moveTo(19.5f, 9.5f)
            lineTo(19.5f, 4.5f)
            moveTo(19.5f, 9.5f)
            lineTo(14.5f, 9.5f)
            moveTo(18.6f, 9.2f)
            curveTo(17.3f, 5.9f, 14.0f, 3.8f, 10.4f, 4.3f)
            curveTo(6.4f, 4.9f, 3.6f, 8.6f, 4.1f, 12.6f)
            curveTo(4.6f, 16.6f, 8.2f, 19.6f, 12.2f, 19.5f)
            curveTo(15.2f, 19.4f, 17.8f, 17.7f, 19.1f, 15.2f)
        }
    }

    /** Opposing curved arrows showing CCW ↔ CW contour winding reversal. */
    val ReverseWinding: ImageVector by lazy {
        strokeIcon("ReverseWinding", 2.15f) {
            // Top CW arc + right arrowhead
            moveTo(5.0f, 9.5f)
            curveTo(6.6f, 5.8f, 10.8f, 4.2f, 14.6f, 5.6f)
            curveTo(16.6f, 6.4f, 18.1f, 7.8f, 19.0f, 9.6f)
            moveTo(19.0f, 5.4f); lineTo(19.0f, 9.6f); lineTo(14.8f, 9.6f)
            // Bottom CCW arc + left arrowhead
            moveTo(19.0f, 14.5f)
            curveTo(17.4f, 18.2f, 13.2f, 19.8f, 9.4f, 18.4f)
            curveTo(7.4f, 17.6f, 5.9f, 16.2f, 5.0f, 14.4f)
            moveTo(5.0f, 18.6f); lineTo(5.0f, 14.4f); lineTo(9.2f, 14.4f)
        }
    }

    /** Compass guide icon. */
    val Guide: ImageVector by lazy {
        strokeIcon("Guide", 2.0f) {
            moveTo(12f, 12f)
            moveToRelative(-8.8f, 0f)
            arcToRelative(8.8f, 8.8f, 0f, true, true, 17.6f, 0f)
            arcToRelative(8.8f, 8.8f, 0f, true, true, -17.6f, 0f)
            moveTo(16.2f, 7.8f)
            lineTo(13.6f, 13.6f)
            lineTo(7.8f, 16.2f)
            lineTo(10.4f, 10.4f)
            close()
        }
    }

    /** Circle with question mark for contextual guide help actions. */
    val Help: ImageVector by lazy {
        buildIcon("Help") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 12f)
                moveToRelative(-8.8f, 0f)
                arcToRelative(8.8f, 8.8f, 0f, true, true, 17.6f, 0f)
                arcToRelative(8.8f, 8.8f, 0f, true, true, -17.6f, 0f)
                moveTo(9.3f, 9.2f)
                curveTo(9.3f, 7.5f, 10.6f, 6.4f, 12.1f, 6.4f)
                curveTo(13.7f, 6.4f, 14.9f, 7.5f, 14.9f, 9.0f)
                curveTo(14.9f, 10.6f, 13.3f, 11.2f, 12.4f, 12.0f)
                curveTo(12.1f, 12.3f, 12.0f, 12.8f, 12.0f, 13.6f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 16.9f)
                moveToRelative(-1.3f, 0f)
                arcToRelative(1.3f, 1.3f, 0f, true, true, 2.6f, 0f)
                arcToRelative(1.3f, 1.3f, 0f, true, true, -2.6f, 0f)
            }
        }
    }

    /** Lightbulb outline for collapsible contextual tips. */
    val Lightbulb: ImageVector by lazy {
        strokeIcon("Lightbulb", 2.0f) {
            moveTo(9.2f, 15.8f)
            curveTo(9.2f, 14.3f, 8.3f, 13.5f, 7.3f, 12.4f)
            curveTo(6.2f, 11.2f, 5.6f, 9.8f, 5.8f, 8.1f)
            curveTo(6.2f, 5.2f, 8.8f, 3.0f, 11.8f, 3.0f)
            curveTo(15.2f, 3.0f, 18.0f, 5.6f, 18.2f, 8.8f)
            curveTo(18.3f, 10.3f, 17.7f, 11.5f, 16.7f, 12.5f)
            curveTo(15.7f, 13.5f, 14.8f, 14.3f, 14.8f, 15.8f)
            close()
            moveTo(9.4f, 18.5f); horizontalLineTo(14.6f)
            moveTo(10.5f, 21.0f); horizontalLineTo(13.5f)
        }
    }

    /** Circle with checkmark for completed tutorial chapters. */
    val CheckCircle: ImageVector by lazy {
        strokeIcon("CheckCircle", 2.1f) {
            moveTo(12f, 12f)
            moveToRelative(-8.8f, 0f)
            arcToRelative(8.8f, 8.8f, 0f, true, true, 17.6f, 0f)
            arcToRelative(8.8f, 8.8f, 0f, true, true, -17.6f, 0f)
            moveTo(8.1f, 12.3f)
            lineTo(10.8f, 15.0f)
            lineTo(16.1f, 9.2f)
        }
    }

    /** Angled craft knife blade and handle for slicing paths. */
    val ToolKnife: ImageVector by lazy {
        strokeIcon("ToolKnife", 2.0f) {
            // Blade tapering sharply to bottom-left tip
            moveTo(11.6f, 8.4f)
            lineTo(5.2f, 14.8f)
            lineTo(4.0f, 20.0f)
            lineTo(9.2f, 18.8f)
            lineTo(15.6f, 12.4f)
            // Handle + ferrule band
            moveTo(11.6f, 8.4f)
            lineTo(16.6f, 3.4f)
            lineTo(20.6f, 7.4f)
            lineTo(15.6f, 12.4f)
            close()
            moveTo(13.8f, 6.2f)
            lineTo(17.8f, 10.2f)
        }
    }

    /** Crossing blades and dual handle rings for cutting contours open. */
    val ToolScissors: ImageVector by lazy {
        strokeIcon("ToolScissors", 2.0f) {
            // Upper handle ring
            moveTo(6.2f, 7.0f)
            moveToRelative(-2.8f, 0f)
            arcToRelative(2.8f, 2.8f, 0f, true, true, 5.6f, 0f)
            arcToRelative(2.8f, 2.8f, 0f, true, true, -5.6f, 0f)
            // Lower handle ring
            moveTo(6.2f, 17.0f)
            moveToRelative(-2.8f, 0f)
            arcToRelative(2.8f, 2.8f, 0f, true, true, 5.6f, 0f)
            arcToRelative(2.8f, 2.8f, 0f, true, true, -5.6f, 0f)
            // Crossing blades
            moveTo(8.3f, 8.9f)
            lineTo(20.2f, 17.4f)
            moveTo(8.3f, 15.1f)
            lineTo(20.2f, 6.6f)
        }
    }

    /** Diagonal drafting ruler with measurement ticks along its edge. */
    val ToolRuler: ImageVector by lazy {
        strokeIcon("ToolRuler", 2.0f) {
            moveTo(16.0f, 3.4f)
            lineTo(20.6f, 8.0f)
            lineTo(8.0f, 20.6f)
            lineTo(3.4f, 16.0f)
            close()
            // Tick marks along top-left edge
            moveTo(12.85f, 6.55f)
            lineTo(14.65f, 8.35f)
            moveTo(9.7f, 9.7f)
            lineTo(12.3f, 12.3f)
            moveTo(6.55f, 12.85f)
            lineTo(8.35f, 14.65f)
        }
    }

    /** Boolean union: merged outer boundary of two overlapping squares. */
    val BooleanUnion: ImageVector by lazy {
        strokeIcon("BooleanUnion", 2.15f) {
            moveTo(4f, 4f)
            horizontalLineTo(14.5f)
            verticalLineTo(9.5f)
            horizontalLineTo(20f)
            verticalLineTo(20f)
            horizontalLineTo(9.5f)
            verticalLineTo(14.5f)
            horizontalLineTo(4f)
            close()
        }
    }

    /** Boolean subtract: filled back square minus front cutout outline. */
    val BooleanSubtract: ImageVector by lazy {
        buildIcon("BooleanSubtract") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(4f, 4f)
                horizontalLineTo(14.5f)
                verticalLineTo(9.5f)
                horizontalLineTo(9.5f)
                verticalLineTo(14.5f)
                horizontalLineTo(4f)
                close()
            }
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 4f)
                horizontalLineTo(14.5f)
                verticalLineTo(9.5f)
                horizontalLineTo(9.5f)
                verticalLineTo(14.5f)
                horizontalLineTo(4f)
                close()
                moveTo(9.5f, 9.5f)
                horizontalLineTo(20f)
                verticalLineTo(20f)
                horizontalLineTo(9.5f)
                close()
            }
        }
    }

    /** Boolean intersect: overlapping squares with filled intersection region. */
    val BooleanIntersect: ImageVector by lazy {
        buildIcon("BooleanIntersect") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(9.5f, 9.5f)
                horizontalLineTo(14.5f)
                verticalLineTo(14.5f)
                horizontalLineTo(9.5f)
                close()
            }
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 4f)
                horizontalLineTo(14.5f)
                verticalLineTo(14.5f)
                horizontalLineTo(4f)
                close()
                moveTo(9.5f, 9.5f)
                horizontalLineTo(20f)
                verticalLineTo(20f)
                horizontalLineTo(9.5f)
                close()
            }
        }
    }

    /** Boolean exclude: overlapping squares with outer non-overlapping wings filled. */
    val BooleanExclude: ImageVector by lazy {
        buildIcon("BooleanExclude") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(4f, 4f)
                horizontalLineTo(14.5f)
                verticalLineTo(9.5f)
                horizontalLineTo(9.5f)
                verticalLineTo(14.5f)
                horizontalLineTo(4f)
                close()
                moveTo(14.5f, 9.5f)
                horizontalLineTo(20f)
                verticalLineTo(20f)
                horizontalLineTo(9.5f)
                verticalLineTo(14.5f)
                horizontalLineTo(14.5f)
                close()
            }
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 4f)
                horizontalLineTo(14.5f)
                verticalLineTo(14.5f)
                horizontalLineTo(4f)
                close()
                moveTo(9.5f, 9.5f)
                horizontalLineTo(20f)
                verticalLineTo(20f)
                horizontalLineTo(9.5f)
                close()
            }
        }
    }

    /** Angled broom icon for path cleanup and removing redundant nodes. */
    val Cleanup: ImageVector by lazy {
        strokeIcon("Cleanup", 2.0f) {
            moveTo(16.8f, 3.2f)
            lineTo(11.4f, 11.0f)
            moveTo(7.8f, 8.8f)
            lineTo(15.0f, 13.2f)
            lineTo(13.8f, 15.2f)
            lineTo(6.6f, 10.8f)
            close()
            moveTo(6.6f, 10.8f)
            lineTo(3.5f, 17.2f)
            lineTo(11.6f, 20.8f)
            lineTo(13.8f, 15.2f)
            moveTo(6.2f, 18.4f)
            lineTo(9.0f, 12.3f)
            moveTo(8.9f, 19.6f)
            lineTo(11.4f, 13.8f)
        }
    }

    /** Outlined stroke wall with dashed spine and outward expansion arrows. */
    val ExpandStroke: ImageVector by lazy {
        strokeIcon("ExpandStroke", 2.0f) {
            // Expanded contour box
            moveTo(8.5f, 4f)
            horizontalLineTo(15.5f)
            verticalLineTo(20f)
            horizontalLineTo(8.5f)
            close()
            // Dashed original stroke centerline
            moveTo(12f, 7f); verticalLineTo(8.8f)
            moveTo(12f, 11.1f); verticalLineTo(12.9f)
            moveTo(12f, 15.2f); verticalLineTo(17f)
            // Left outward arrow
            moveTo(6.0f, 12f); lineTo(3.2f, 12f)
            moveTo(4.8f, 9.8f); lineTo(3.2f, 12f); lineTo(4.8f, 14.2f)
            // Right outward arrow
            moveTo(18.0f, 12f); lineTo(20.8f, 12f)
            moveTo(19.2f, 9.8f); lineTo(20.8f, 12f); lineTo(19.2f, 14.2f)
        }
    }

    /** Two open path arms merging at a square anchor with a downward join arrow. */
    val JoinPaths: ImageVector by lazy {
        strokeIcon("JoinPaths", 2.0f) {
            // Downward join indicator arrow
            moveTo(12f, 3.2f); verticalLineTo(7.4f)
            moveTo(9.4f, 5.2f); lineTo(12f, 7.6f); lineTo(14.6f, 5.2f)
            // Central anchor node
            moveTo(9.5f, 9.5f)
            horizontalLineTo(14.5f)
            verticalLineTo(14.5f)
            horizontalLineTo(9.5f)
            close()
            // Open wings entering node
            moveTo(3.2f, 19.0f)
            curveTo(4.2f, 14.0f, 6.8f, 12.2f, 9.4f, 12.0f)
            moveTo(20.8f, 19.0f)
            curveTo(19.8f, 14.0f, 17.2f, 12.2f, 14.6f, 12.0f)
        }
    }

    /** Align left: vertical reference line on left with two flush horizontal bars. */
    val AlignLeft: ImageVector by lazy {
        strokeIcon("AlignLeft", 2.0f) {
            moveTo(4f, 3.5f); verticalLineTo(20.5f)
            moveTo(7.5f, 6.5f); horizontalLineTo(19.5f); verticalLineTo(10.5f); horizontalLineTo(7.5f); close()
            moveTo(7.5f, 13.5f); horizontalLineTo(14.5f); verticalLineTo(17.5f); horizontalLineTo(7.5f); close()
        }
    }

    /** Align horizontal center: center axis segments with two centered bars. */
    val AlignCenterH: ImageVector by lazy {
        strokeIcon("AlignCenterH", 2.0f) {
            moveTo(12f, 3.5f); verticalLineTo(6.5f)
            moveTo(12f, 10.5f); verticalLineTo(13.5f)
            moveTo(12f, 17.5f); verticalLineTo(20.5f)
            moveTo(5f, 6.5f); horizontalLineTo(19f); verticalLineTo(10.5f); horizontalLineTo(5f); close()
            moveTo(7.5f, 13.5f); horizontalLineTo(16.5f); verticalLineTo(17.5f); horizontalLineTo(7.5f); close()
        }
    }

    /** Align right: vertical reference line on right with two flush horizontal bars. */
    val AlignRight: ImageVector by lazy {
        strokeIcon("AlignRight", 2.0f) {
            moveTo(20f, 3.5f); verticalLineTo(20.5f)
            moveTo(4.5f, 6.5f); horizontalLineTo(16.5f); verticalLineTo(10.5f); horizontalLineTo(4.5f); close()
            moveTo(9.5f, 13.5f); horizontalLineTo(16.5f); verticalLineTo(17.5f); horizontalLineTo(9.5f); close()
        }
    }

    /** Align top: horizontal reference line on top with two flush vertical bars. */
    val AlignTop: ImageVector by lazy {
        strokeIcon("AlignTop", 2.0f) {
            moveTo(3.5f, 4f); horizontalLineTo(20.5f)
            moveTo(6.5f, 7.5f); horizontalLineTo(10.5f); verticalLineTo(19.5f); horizontalLineTo(6.5f); close()
            moveTo(13.5f, 7.5f); horizontalLineTo(17.5f); verticalLineTo(14.5f); horizontalLineTo(13.5f); close()
        }
    }

    /** Align vertical center: center axis segments with two centered vertical bars. */
    val AlignCenterV: ImageVector by lazy {
        strokeIcon("AlignCenterV", 2.0f) {
            moveTo(3.5f, 12f); horizontalLineTo(6.5f)
            moveTo(10.5f, 12f); horizontalLineTo(13.5f)
            moveTo(17.5f, 12f); horizontalLineTo(20.5f)
            moveTo(6.5f, 5f); horizontalLineTo(10.5f); verticalLineTo(19f); horizontalLineTo(6.5f); close()
            moveTo(13.5f, 7.5f); horizontalLineTo(17.5f); verticalLineTo(16.5f); horizontalLineTo(13.5f); close()
        }
    }

    /** Align bottom: horizontal reference line on bottom with two flush vertical bars. */
    val AlignBottom: ImageVector by lazy {
        strokeIcon("AlignBottom", 2.0f) {
            moveTo(3.5f, 20f); horizontalLineTo(20.5f)
            moveTo(6.5f, 4.5f); horizontalLineTo(10.5f); verticalLineTo(16.5f); horizontalLineTo(6.5f); close()
            moveTo(13.5f, 9.5f); horizontalLineTo(17.5f); verticalLineTo(16.5f); horizontalLineTo(13.5f); close()
        }
    }

    /** Distribute horizontally: outer vertical guides with centered vertical bar. */
    val DistributeH: ImageVector by lazy {
        strokeIcon("DistributeH", 2.0f) {
            moveTo(4f, 4f); verticalLineTo(20f)
            moveTo(20f, 4f); verticalLineTo(20f)
            moveTo(9.5f, 7f); horizontalLineTo(14.5f); verticalLineTo(17f); horizontalLineTo(9.5f); close()
        }
    }

    /** Distribute vertically: outer horizontal guides with centered horizontal bar. */
    val DistributeV: ImageVector by lazy {
        strokeIcon("DistributeV", 2.0f) {
            moveTo(4f, 4f); horizontalLineTo(20f)
            moveTo(4f, 20f); horizontalLineTo(20f)
            moveTo(7f, 9.5f); horizontalLineTo(17f); verticalLineTo(14.5f); horizontalLineTo(7f); close()
        }
    }

    /** Context editing strip: faint flanking ghost blocks around an active centered glyph frame. */
    val ContextStrip: ImageVector by lazy {
        buildIcon("ContextStrip") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 7.5f); horizontalLineTo(6.5f); verticalLineTo(16.5f); horizontalLineTo(3f)
                moveTo(21f, 7.5f); horizontalLineTo(17.5f); verticalLineTo(16.5f); horizontalLineTo(21f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(9f, 5.5f)
                horizontalLineTo(15f)
                verticalLineTo(18.5f)
                horizontalLineTo(9f)
                close()
            }
        }
    }

    /** Auto-space: inward sidebearing arrows framing a centered vertical stem. */
    val AutoSpace: ImageVector by lazy {
        strokeIcon("AutoSpace", 2.0f) {
            moveTo(12f, 4f); verticalLineTo(20f)
            moveTo(2.5f, 12f); horizontalLineTo(8f)
            moveTo(5.8f, 9.5f); lineTo(8.3f, 12f); lineTo(5.8f, 14.5f)
            moveTo(21.5f, 12f); horizontalLineTo(16f)
            moveTo(18.2f, 9.5f); lineTo(15.7f, 12f); lineTo(18.2f, 14.5f)
        }
    }

    /** Specimen waterfall: descending horizontal bars representing 12pt-144pt type sizes. */
    val Waterfall: ImageVector by lazy {
        strokeIcon("Waterfall", 2.15f) {
            moveTo(4f, 6.5f); horizontalLineTo(20f)
            moveTo(4f, 11f); horizontalLineTo(16.5f)
            moveTo(4f, 15f); horizontalLineTo(13f)
            moveTo(4f, 18.5f); horizontalLineTo(9.5f)
        }
    }

    /** Export specimen document (page with corner fold and downward arrow). */
    val ExportDocument: ImageVector by lazy {
        strokeIcon("ExportDocument", 2.0f) {
            moveTo(6f, 3.5f)
            horizontalLineTo(14.5f)
            lineTo(18.5f, 7.5f)
            verticalLineTo(20.5f)
            horizontalLineTo(6f)
            close()
            moveTo(14f, 3.5f); verticalLineTo(8f); horizontalLineTo(18.5f)
            moveTo(12f, 11f); verticalLineTo(17.5f)
            moveTo(9.5f, 15f); lineTo(12f, 17.5f); lineTo(14.5f, 15f)
        }
    }

    /** Smooth arch with perpendicular curvature comb ticks. */
    val CurvatureComb: ImageVector by lazy {
        strokeIcon("CurvatureComb", 1.95f) {
            moveTo(3.5f, 18.5f)
            curveTo(5.5f, 10.5f, 18.5f, 10.5f, 20.5f, 18.5f)
            moveTo(4.8f, 14.4f); lineTo(3.2f, 11.4f)
            moveTo(8.2f, 11.6f); lineTo(6.8f, 7.6f)
            moveTo(12f, 10.6f); verticalLineTo(5.8f)
            moveTo(15.8f, 11.6f); lineTo(17.2f, 7.6f)
            moveTo(19.2f, 14.4f); lineTo(20.8f, 11.4f)
            moveTo(3.2f, 11.4f); curveTo(6f, 5.2f, 18f, 5.2f, 20.8f, 11.4f)
        }
    }

    /** Rounded checkbox badge for Glyphs multi-select batch mode. */
    val MultiSelect: ImageVector by lazy {
        strokeIcon("MultiSelect", 2.0f) {
            moveTo(4f, 4f); horizontalLineTo(15.5f); verticalLineTo(15.5f); horizontalLineTo(4f); close()
            moveTo(6.8f, 9.8f); lineTo(9.0f, 12.1f); lineTo(13.0f, 7.6f)
            moveTo(8.5f, 20f); horizontalLineTo(20f); verticalLineTo(8.5f)
        }
    }

    /** Diagonal S-curve with square endpoints for SVG path import/export. */
    val SvgCurve: ImageVector by lazy {
        buildIcon("SvgCurve") {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.05f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.2f, 17.8f)
                curveTo(6.2f, 11f, 17.8f, 13f, 17.8f, 6.2f)
                moveTo(3.8f, 17.8f); horizontalLineTo(8.2f); verticalLineTo(20.8f); horizontalLineTo(3.8f); close()
                moveTo(15.8f, 3.2f); horizontalLineTo(20.2f); verticalLineTo(6.2f); horizontalLineTo(15.8f); close()
            }
        }
    }
}
