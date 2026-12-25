# Glyphr Mobile

An Android font editor for making custom scripts, conlangs, and OpenType fonts on your phone. Built with Kotlin, Jetpack Compose, and Material 3 Expressive, and works with **Glyphr Studio 2** (`.gs2`) project files.

## What it does

- **Draw & edit glyphs**
  - Move, Node, Pen, Nib (width, angle, pressure), Rectangle, Oval, and Anchor tools.
  - Hold and drag to box-select shapes or nodes, zoom loupe with live coordinates, grid and guide snapping, symmetry lines, and ghost base-glyph overlays.
  - Linked components that update everywhere when you edit the source.
  - Separate X/Y scaling with **Keep Stroke Width**, rotation, path direction arrows (`CW` / `CCW`), and flip-winding.
  - **Negative advance width** works everywhere — canvas guides, inspector, shaper, and exported fonts (stored as `hmtx = 0` plus a `GPOS` Type 1 `dist` shift so `uint16` doesn't underflow).
- **Unicode blocks**
  - Search and pick from 350+ Unicode blocks (including BMP and Supplementary PUA), or add custom hex ranges.
- **OpenType compiler**
  - Generates `GDEF` (`GlyphClassDef`, `LigCaretList`, `MarkAttachClassDef`, `MarkGlyphSetsDef` v1.2), `GSUB` (Types 1, 2, 3, 4, 5/6, 8), `GPOS` (Types 1–8), and vertical tables (`vhea`/`vmtx`, `vert`/`vrt2`).
  - Recognizes glyph suffixes automatically: `.init`, `.medi`, `.fina`, `.isol`, `.med2`, `.fin2`, `.fin3` (routed into `calt`/`rclt` with `IgnoreMarks` for Latin and PUA), `.alt`, `.ss01`–`.ss20`, `.cv01`–`.cv99`, `.loclXXX`, and `a_b_c` ligatures.
  - Orders lookups properly: `ccmp` → `locl` → `rvrn` → positional/`calt`/`rclt` → `liga`/`rlig`/`clig`/`dlig` → `ss01`–`ss20`/`cv01`–`cv99` → `vert`/`vrt2` → `curs` → `mark` → `mkmk` → `kern`/`vkrn`/`dist`.
  - Includes an optional raw `.fea` box (append after generated rules or replace them) with warnings and errors shown inline.
- **Class expressions**
  - `&` union, `!` difference (or unary negation), `^` intersection, `.suffix` transform (like `@c.init`, keeping only glyphs that exist), parentheses, and `@c@v` (sequence in rules, expanded pairs in ligatures and classes, sorted longest-first).
  - The old `|` operator is gone and won't be accepted.
  - Catches cycles and skips empty sets with a warning instead of breaking the export.
- **Four visual rule builders**
  1. **Sequence → Glyph** — ligatures and 1-to-many rules (`liga`, `rlig`, `dlig`, `clig`, `ccmp`).
  2. **Context Swap** — contextual swaps and positional forms with backtrack/lookahead and exceptions (`calt`, `rclt`).
  3. **Anchor Drop** — drop `top`, `bottom`, `_top`, `_bottom`, `entry`, and `exit` on the canvas (`curs`, `mark`, `mkmk`, mark-to-ligature).
  4. **Spacing & Shift** — pair kerning, multi-glyph/contextual kerning, and `Δx`, `Δy`, `Δadv` nudges (`kern`, `vkrn`, `dist`).
- **Import, export & Type Lab**
  - Imports and exports `.ttf`, `.otf`, and `.woff` using [Font Flux JS](app/src/main/assets/font-flux-js.js) inside an on-demand `androidx.javascriptengine` V8 isolate (closed right after, so it uses no RAM while editing).
  - Fixes contour winding per format (CW outer / CCW hole for TTF/WOFF; CCW outer / CW hole for OTF/CFF), flattens components, keeps `.notdef` at index `0`, keeps unencoded glyphs, and checks exported TTF/OTF files with `Typeface.createFromFile`.
  - Test text in LTR, RTL, or TTB in **Type Lab**, view shaping steps, and preview real HarfBuzz rendering.
- **UI & theming**
  - Material You dynamic colors plus Cobalt, Paper, and OLED themes, portrait and landscape layouts, separate App and Font settings, and `.gs2` import/export.

## Layout

```text
.
├── core/                         # Pure Kotlin library (no Android code)
│   └── src/main/kotlin/com/glyphrstudio/mobile/core/
│       ├── fontio/               # FontFluxJsonImporter
│       ├── geometry/             # Bézier math, snapping, history, shape ops, winding
│       │   └── clipper/          # Polygon offset and Bézier refit (keep stroke width)
│       ├── model/                # .gs2 model, RulePattern, Unicode block list
│       ├── opentype/             # OpenTypeCompiler (GDEF/GSUB/GPOS/vhea/vmtx + .fea)
│       ├── shaper/               # ScriptShaper (LTR/RTL/TTB, negative advance, kern)
│       └── validation/           # PreflightValidator
├── app/                          # Android app (Compose + Material 3 Expressive)
│   └── src/main/
│       ├── assets/font-flux-js.js
│       └── kotlin/com/glyphrstudio/mobile/
│           ├── data/             # .gs2 file storage
│           ├── feature/          # Home, Glyphs, Draw, Rules, Type Lab, Settings
│           ├── fontio/           # FontFluxEngine & Gs2ToFontFlux
│           └── ui/               # Components, icons, themes, path cache
├── docs/m3e-api.md               # Material 3 Expressive notes
└── scripts/dev.sh                # Quick test/build/run script
```

## Setup & build

You'll need **JDK 21**, **Android SDK 36** (`minSdk 26`, `targetSdk 36`, `arm64-v8a`), and a device or emulator with `androidx.javascriptengine` for font import/export.

```bash
git clone https://github.com/12B3-E730/glyphr-mobile.git
cd glyphr-mobile
```

Create `local.properties` (gitignored) with your SDK path:

```properties
sdk.dir=/path/to/android-sdk
```

> `gradle.properties` currently has two Termux-specific paths (`android.aapt2.override` and `org.gradle.java.installations.paths`). If you're building on Linux, macOS, or Windows, edit or remove those lines locally.

Run tests and build:

```bash
./gradlew :core:test
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease   # non-debuggable, debug-signed by default
```

Or use the helper script:

```bash
./scripts/dev.sh test
./scripts/dev.sh build
./scripts/dev.sh run [route] [fixture]
./scripts/dev.sh crash
./scripts/dev.sh stop
```

## Class syntax

| Write | What it does | Example |
| :--- | :--- | :--- |
| `@c&@v` | Union (`A ∪ B`) | Both consonants and vowels |
| `@a!@c` | Difference (`A \ B`) / `!@a` negation | Everything in `@a` not in `@c` |
| `@a^@b` | Intersection (`A ∩ B`) | Only glyphs in both |
| `@c.init` | Add suffix | Maps `g` → `g.init` (existing glyphs only) |
| `@c@v` | Sequence / combinations | Sequence in rules; expanded longest-first in ligatures & classes |
| `( ... )` | Group | `(@c&@v)!@x` |

`|` isn't supported anymore. In exception fields, separate items with commas (`,`).

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Bugs and feature ideas go in [GitHub Issues](https://github.com/12B3-E730/glyphr-mobile/issues).

## Credits & license

- Bundles **Font Flux JS v2.9.1** (`app/src/main/assets/font-flux-js.js`), Copyright (c) 2026 Matt LaGrandeur, under `GPL-3.0-only`.
- Compatible with **Glyphr Studio 2** (`.gs2`) projects.
- Licensed under **`GPL-3.0-only`** — see [LICENSE](LICENSE).
