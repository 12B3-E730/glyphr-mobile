# Glyphr Mobile

A native Android, neography-first font studio built with **Kotlin**, **Jetpack Compose**, and **Material 3 Expressive**. Designed for creating custom scripts, conlangs, abjads, abugidas, syllabaries, and OpenType fonts on mobile—while staying compatible with **Glyphr Studio 2** (`.gs2`) projects.

## Highlights

- **Vector Studio & Components**
  - Touch-friendly Move, Node, Pen, calligraphic Nib (configurable width, angle, pressure), Rectangle, Oval, and **Anchor Drop** tools.
  - Hold-and-drag marquee selection for both shapes and nodes, touch magnifier loupe with live coordinates, grid/guide snapping, symmetry guides, and ghost base-glyph overlays.
  - Reusable linked components (live updates across dependents), separate X/Y scaling with **Keep Stroke Width** topological offset + Bézier refitting, rotation, path direction chevrons (`CW` / `CCW`), and flip-winding controls.
  - **Negative advance width** supported end-to-end (canvas guides, inspector stepper/slider/dialog, shaper cursor math, and OpenType export via `hmtx = 0` + `GPOS` Type 1 `dist` adjustment).
- **Searchable Unicode Blocks**
  - Pick from 350+ Unicode blocks (including BMP and Supplementary PUA) or define custom hex ranges instead of being locked to a single preset.
- **Automated OpenType Compiler (`:core`)**
  - Intent-driven compiler emitting `GDEF` (`GlyphClassDef`, `LigCaretList`, `MarkAttachClassDef`, `MarkGlyphSetsDef` v1.2), `GSUB` (Types 1, 2, 3, 4, 5/6, 8), `GPOS` (Types 1–8), and vertical layout tables (`vhea`/`vmtx`, `vert`/`vrt2`).
  - Auto-detects positional suffixes (`.init`, `.medi`, `.fina`, `.isol`, `.med2`, `.fin2`, `.fin3`) — routing Latin/PUA forms into `calt`/`rclt` with `IgnoreMarks` — plus `.alt`, `.ss01`–`.ss20`, `.cv01`–`.cv99`, `.loclXXX`, and `a_b_c` ligatures.
  - Canonical lookup ordering: `ccmp` → `locl` → `rvrn` → positional/`calt`/`rclt` → `liga`/`rlig`/`clig`/`dlig` → `ss01`–`ss20`/`cv01`–`cv99` → `vert`/`vrt2` → `curs` → `mark` → `mkmk` → `kern`/`vkrn`/`dist`.
  - Optional raw `.fea` editor (append after generated rules or full override) with live diagnostics.
- **Class Algebra DSL**
  - Operators: `&` (union), `!` (difference / unary negation), `^` (intersection), `.suffix` transform (e.g. `@c.init`, filtered to existing glyphs), parentheses grouping, and context-sensitive adjacency (`@c@v` sequence in rules; Cartesian product unrolled longest-first in ligatures/classes).
  - The legacy `|` operator is removed and rejected.
  - Topological cycle detection and empty-set guards surface non-fatal warnings without emitting broken classes.
- **4 Minimal Visual Builders (`Rules` Tab & Canvas)**
  1. **Sequence → Glyph** (`liga`, `rlig`, `dlig`, `clig`, `ccmp`; GSUB Types 2/4)
  2. **Context Swap** (`calt`, `rclt`, positional forms, backtrack/lookahead + exceptions; GSUB Types 5/6/8)
  3. **Anchor Drop** (`top`, `bottom`, `_top`, `_bottom`, `entry`, `exit`; `GDEF` + `curs`/`mark`/`mkmk`/Mark-to-Ligature)
  4. **Spacing & Shift** (pair & multi-glyph/contextual kerning + `Δx`, `Δy`, `Δadv`; `kern`/`vkrn`/`dist`, GPOS Types 1/2/7/8)
- **Font Import, Export & Live Type Lab**
  - Imports and exports `.ttf`, `.otf`, and `.woff` on demand via Android's headless V8 isolate (`androidx.javascriptengine`) running [Font Flux JS](app/src/main/assets/font-flux-js.js), holding 0 MB of JS VM memory while editing.
  - Normalizes contour winding per format (CW outer / CCW hole for TTF/WOFF; CCW outer / CW hole for OTF/CFF), flattens components, guarantees `.notdef` at index `0`, preserves unencoded glyphs, and validates exported TTF/OTF binaries with `Typeface.createFromFile`.
  - Interactive **Type Lab** supports LTR, RTL, and TTB layout, stage-by-stage shaping traces, and HarfBuzz TTF preview.
- **Adaptive Material 3 Expressive UI**
  - Dynamic Material You theming plus Cobalt, Paper, and OLED palettes, portrait/landscape layouts, separate App vs. Font settings, and `.gs2` project import/export.

## Repository Structure

```text
.
├── core/                         # Pure-JVM Kotlin engine (no Android dependency)
│   └── src/main/kotlin/com/glyphrstudio/mobile/core/
│       ├── fontio/               # FontFluxJsonImporter (contours, GSUB/GPOS, anchors, unencoded glyphs)
│       ├── geometry/             # Bézier math, snapping, history, shape ops, winding normalization
│       │   └── clipper/          # Topological polygon offset & Bézier refitting (keep stroke width)
│       ├── model/                # .gs2 data model, RulePattern DSL, Unicode block catalog
│       ├── opentype/             # Automated OpenTypeCompiler (GDEF/GSUB/GPOS/vhea/vmtx + .fea)
│       ├── shaper/               # ScriptShaper (LTR/RTL/TTB, negative advance, sequence kerning)
│       └── validation/           # PreflightValidator
├── app/                          # Android app (Jetpack Compose + Material 3 Expressive)
│   └── src/main/
│       ├── assets/font-flux-js.js
│       └── kotlin/com/glyphrstudio/mobile/
│           ├── data/             # Atomic .gs2 project repository
│           ├── feature/          # Home, Glyphs, Draw, Rules, Type Lab, Settings
│           ├── fontio/           # FontFluxEngine (JavaScriptEngine bridge) & Gs2ToFontFlux
│           └── ui/               # Material 3 Expressive components, icons, themes, path cache
├── docs/m3e-api.md               # Material 3 Expressive API reference notes
└── scripts/dev.sh                # Local test/build/run/crash helper
```

## Requirements

- **JDK 21**
- **Android SDK** with `compileSdk 36` (`minSdk 26`, `targetSdk 36`, `arm64-v8a` ABI filter)
- **Android device / emulator** supporting `androidx.javascriptengine` for on-device `.ttf` / `.otf` / `.woff` import/export

## Getting Started

1. Clone the repository:
   ```bash
   git clone https://github.com/12B3-E730/glyphr-mobile.git
   cd glyphr-mobile
   ```
2. Create a gitignored `local.properties` pointing to your Android SDK:
   ```properties
   sdk.dir=/path/to/android-sdk
   ```
   > **Note (Termux / desktop):** The checked-in `gradle.properties` includes Termux-specific `android.aapt2.override` and `org.gradle.java.installations.paths` paths. On Linux, macOS, or Windows, update or remove those two lines locally (or override them via CLI) to match your environment.
3. Run unit tests:
   ```bash
   ./gradlew :core:test
   ```
4. Build APKs:
   ```bash
   ./gradlew :app:assembleDebug     # Debug APK
   ./gradlew :app:assembleRelease   # Non-debuggable release APK (debug-signed by default)
   ```

You can also use the helper script:

```bash
./scripts/dev.sh test
./scripts/dev.sh build
./scripts/dev.sh run [route] [fixture]
./scripts/dev.sh crash
./scripts/dev.sh stop
```

## Class Algebra DSL Quick Reference

| Syntax | Meaning | Example |
| :--- | :--- | :--- |
| `@c&@v` | Union (`A ∪ B`) | Consonants and vowels |
| `@a!@c` | Difference (`A \ B`) / unary `!@a` | Everything in `@a` not in `@c` |
| `@a^@b` | Intersection (`A ∩ B`) | Glyphs present in both sets |
| `@c.init` | Suffix transform | Maps `g` → `g.init` (existing glyphs only) |
| `@c@v` | Sequence / Cartesian product | Sequence in rule left-hand side; unrolled longest-first in ligatures & class defs |
| `( ... )` | Grouping | `(@c&@v)!@x` |

The `|` operator has been removed and is rejected by the parser and UI. Multiple exclusion branches in rule exception fields are separated by commas (`,`).

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) for development guidelines, testing expectations, and PR instructions. Report bugs or request features through [GitHub Issues](https://github.com/12B3-E730/glyphr-mobile/issues).

## Third-Party Notices & License

- Bundles **Font Flux JS v2.9.1** (`app/src/main/assets/font-flux-js.js`), Copyright (c) 2026 Matt LaGrandeur, licensed under **`GPL-3.0-only`**.
- Supports importing/exporting the **Glyphr Studio 2** (`.gs2`) project format.
- Licensed under **`GPL-3.0-only`** — see [LICENSE](LICENSE) for full terms.
