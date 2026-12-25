# Contributing

## Ground rules

- Keep `:core` pure Kotlin (no Android imports) so geometry, shaping, OpenType compiling, and tests stay fast and easy to run.
- Don't break old `.gs2` files — give any new serialized fields default values.
- Skip heavy dependencies and annotation processors (no Hilt/KAPT/KSP).
- Keep the app name **Glyphr Mobile** and keep canvas controls icon-first so they fit on small screens.

## Before you open a PR

1. Set up JDK 21, Android SDK 36, and `local.properties` (see [README.md](README.md)).
2. Branch off `main`.
3. Run:
   ```bash
   ./gradlew :core:test
   ./gradlew :app:assembleDebug
   ```
4. Add tests in `core/src/test/` for any `:core` changes.
5. Say briefly what changed, attach screenshots if it's a UI change, and mention anything you didn't get to test (like on-device HarfBuzz rendering).
6. Don't commit `local.properties`, APKs, keystores, or build folders.
