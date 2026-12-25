package com.glyphrstudio.mobile.feature.tutorial

enum class TutorialCta {
    NONE,
    NEW_SCRIPT,
    OPEN_GLYPHS,
    OPEN_RULES,
    OPEN_TYPE,
    OPEN_SETTINGS
}

data class TutorialChapter(
    val index: Int,
    val id: String,
    val title: String,
    val shortTitle: String,
    val subtitle: String,
    val keyPoints: List<String>,
    val ctaLabel: String?,
    val cta: TutorialCta,
    val requiresProject: Boolean = false
)

object TutorialContent {
    val chapters: List<TutorialChapter> = listOf(
        TutorialChapter(
            index = 0,
            id = "create_font",
            title = "Create a font & set metrics",
            shortTitle = "Create",
            subtitle = "Pick a writing direction and give every glyph a shared vertical frame.",
            keyPoints = listOf(
                "Set direction (LTR, RTL, or TTB) to match how text flows and shapes.",
                "Set UPM, ascent, descent, cap height, and x-height so proportions stay consistent.",
                "Choose a default advance width and add the Unicode blocks you plan to draw."
            ),
            ctaLabel = "New font",
            cta = TutorialCta.NEW_SCRIPT,
            requiresProject = false
        ),
        TutorialChapter(
            index = 1,
            id = "draw_outlines",
            title = "Draw & shape outlines",
            shortTitle = "Draw",
            subtitle = "Build clean shapes, check path direction, and reuse repeating parts.",
            keyPoints = listOf(
                "Switch between Pen, Nib, Rect, and Oval to sketch strokes or crisp geometric forms.",
                "Watch path direction: blue counter-clockwise outlines fill solid, orange clockwise paths cut holes.",
                "Use Corner, Smooth, or Symmetric nodes, and hold-and-drag to marquee-select points or shapes.",
                "Link repeating marks as components, scale X and Y separately while keeping stroke width, and place anchors for mark attachment."
            ),
            ctaLabel = "Open Glyphs",
            cta = TutorialCta.OPEN_GLYPHS,
            requiresProject = true
        ),
        TutorialChapter(
            index = 2,
            id = "rules_dsl",
            title = "Rules & class DSL",
            shortTitle = "Rules",
            subtitle = "Wire ligatures, joining forms, context tweaks, and spacing in plain rules.",
            keyPoints = listOf(
                "Add ligatures, positional forms (init, medi, fina, iso), and contextual calt substitutions.",
                "Build glyph groups with class DSL: & joins sets, ^ keeps overlap, ! removes items, and (...) groups steps.",
                "Block unwanted matches with backtrack and lookahead exclusions, edit rules anytime, and tune anchors and kerning pairs."
            ),
            ctaLabel = "Open Rules",
            cta = TutorialCta.OPEN_RULES,
            requiresProject = true
        ),
        TutorialChapter(
            index = 3,
            id = "type_lab",
            title = "Preview in Type Lab",
            shortTitle = "Type Lab",
            subtitle = "Test live text, OpenType features, and shaping before you export.",
            keyPoints = listOf(
                "Test live text with Canvas or HarfBuzz TTF rendering to compare fast previews against compiled shaping.",
                "Switch LTR, RTL, or TTB direction to verify text flow, alignment, and joining.",
                "Toggle OpenType features (calt, liga, kern, pos) and inspect multi-line shaping traces."
            ),
            ctaLabel = "Open Type Lab",
            cta = TutorialCta.OPEN_TYPE,
            requiresProject = true
        ),
        TutorialChapter(
            index = 4,
            id = "export_preflight",
            title = "Export & preflight",
            shortTitle = "Export",
            subtitle = "Verify spacing and outlines before building installable font files.",
            keyPoints = listOf(
                "Export TTF, OTF, or WOFF for apps and web use, and keep a .gs2 file as your editable backup.",
                "Run preflight checks to catch empty slots, broken links, or missing rule targets before compiling.",
                "Review negative advance widths and joining forms (init, medi, fina, iso) so words connect cleanly."
            ),
            ctaLabel = "Open Settings",
            cta = TutorialCta.OPEN_SETTINGS,
            requiresProject = false
        )
    )
}

object TutorialTips {
    const val DRAW = "Blue outlines fill solid and orange holes cut out; hold-and-drag to select several nodes at once."
    const val RULES = "Combine glyph classes with & (union), ^ (overlap), ! (remove), and (...) to keep rules compact."
    const val TYPE = "Compare Canvas and HarfBuzz TTF previews, switch LTR/RTL/TTB direction, and toggle calt, liga, kern, or pos."

    val byKey: Map<String, String> = mapOf(
        "draw" to DRAW,
        "rules" to RULES,
        "type" to TYPE
    )

    fun forKey(key: String): String? = byKey[key]
}
