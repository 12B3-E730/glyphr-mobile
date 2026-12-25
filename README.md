# Glyphr Mobile

An Android font editor for building and editing OpenType fonts. Works with **Glyphr Studio 2** (`.gs2`) project files.

## Features

- Set UPM, ascent, descent, cap/x-height, default advance width, line gap, and overshoot when creating a font or later in Settings
- Draw and edit glyphs with Move, Node, Pen, Nib, Rectangle, Oval, and Anchor tools
- Box-select, zoom loupe, grid snapping, symmetry guides, linked components, and per-glyph joining types
- Scale X/Y separately (with Keep Stroke Width), rotate, flip path direction (with colorblind-safe direction arrows), and tweak exact width / LSB / RSB
- Negative advance widths for spacing and combining marks
- Searchable Unicode blocks (including PUA) and custom hex ranges
- Editable visual builders for ligatures, contextual rules, anchors, kerning, and custom classes, plus an optional raw `.fea` editor
- Import and export `.ttf`, `.otf`, `.woff`, and `.gs2` files (including large fonts)
- Preview text in LTR, RTL, and TTB in Type Lab with Canvas and HarfBuzz rendering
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
