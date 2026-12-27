# Glyphr Mobile

An Android font editor for building and editing OpenType fonts. Works with **Glyphr Studio 2** (`.gs2`) project files.

## Features

- Set UPM, ascent, descent, cap/x-height, default advance width, line gap, and overshoot when creating a font or later in Settings
- Draw and edit glyphs with Move, Node, Pen (tap for corner, drag to pull handles, open paths), Nib, Rectangle, Oval, Knife, Scissors, Ruler, and Anchor tools
- Boolean operations (Union, Subtract, Intersect, Exclude), optional remove-overlap on export, expand stroke, join open paths, align/distribute, slant/rotate, corner rounding (fillet, chamfer, ink trap), and path cleanup
- Two-finger tap undo, three-finger tap redo, box-select, zoom loupe, grid snapping, symmetry guides, linked components, and per-glyph joining types
- Scale X/Y separately (with Keep Stroke Width), flip path direction (with colorblind-safe direction arrows), and edit advance width, LSB, and RSB with linked sidebearings and Auto-Space
- In-context canvas strip (such as `nn[x]nn` or custom text) with live kerning and double-tap switching to neighboring glyphs
- Negative advance widths for spacing and combining marks
- Searchable Unicode blocks (including PUA) and custom hex ranges
- Editable visual builders for ligatures, contextual rules, anchors, kerning, and custom classes, plus an optional raw `.fea` editor
- Import and export `.ttf`, `.otf`, `.woff`, `.woff2`, `.ufo` (`.zip`), `.glyphs`, `.svg`, and `.gs2` files (including large fonts)
- Full font info metadata editor, optional auto-hinting (`gasp` / blue zones / stem analysis), and named local snapshots with compare and restore
- Multiple masters and variable font axes (`fvar`, `avar`, `HVAR`, `gvar`) with point-compatibility checks/fixes, live axis preview sliders, and static instance export
- Color font palettes (`COLR` v0 / `CPAL`) with per-shape color swatches on canvas
- Overshoot shading, curvature comb overlay, draggable H/V/italic custom guides with snapping, inline path segment length/angle labels, and `⋮` toggles for ruler and direction arrows
- Multi-select batch tools in Glyphs for transform, outline cleanup, metrics/auto-space, and anchor-aligned composites
- Type Lab with `Proof`, `Kern` (draggable strip with Class vs. Exception toggle), and `Waterfall` (12–144 pt with PNG/PDF export), plus OpenType feature toggles (`liga`, `dlig`, `calt`, `kern`, `mark`, `mkmk`, `curs`, `vert`, `ss01–ss20`, `cv01–cv99`) and lookup trace
- Adaptive portrait and multi-pane landscape layouts, animations, and an interactive in-app guide
- Material You dynamic colors, plus Cobalt, Paper, and OLED themes

## Build

Requires JDK 21 and Android SDK 36 (`minSdk 26`, `arm64-v8a`).

```bash
git clone https://github.com/12B3-E730/glyphr-mobile.git
cd glyphr-mobile
```

Create `local.properties` with your SDK path:

```properties
sdk.dir=/path/to/android-sdk
```

> Remove the two Termux-specific lines from `gradle.properties` if you're building on desktop.

```bash
./gradlew :core:test
./gradlew :app:assembleDebug
```

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Report bugs or request features in [Issues](https://github.com/12B3-E730/glyphr-mobile/issues).

## Credits & license

- Bundles [Font Flux JS](app/src/main/assets/font-flux-js.js) v2.9.1 (Copyright (c) 2026 Matt LaGrandeur, `GPL-3.0-only`).
- Compatible with **Glyphr Studio 2** (`.gs2`) files.
- Licensed under `GPL-3.0-only` — see [LICENSE](LICENSE).
