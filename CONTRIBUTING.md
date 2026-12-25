# Contributing to Glyphr Mobile

Thanks for contributing!

## Principles

- Keep the `:core` module **pure JVM Kotlin** (no Android imports) so geometry, DSL, shaping, OpenType compilation, and JSON import logic stay fast to test anywhere.
- Preserve **Glyphr Studio 2 (`.gs2`) backwards compatibility**: any new serialized model field must provide a safe default value.
- Avoid introducing unnecessary third-party dependencies or heavy annotation processors (no Hilt/KAPT/KSP).
- Keep the brand name **Glyphr Mobile** consistent across UI strings and docs.
- Keep canvas UI icon-first and concise for small mobile screens.

## Local Setup

1. Ensure JDK 21 and Android SDK 36 are installed and configured in `local.properties` (see [README.md](README.md)).
2. Create a focused branch from `main`.
3. Run the checks before opening a pull request:
   ```bash
   ./gradlew :core:test
   ./gradlew :app:assembleDebug
   ```

## Pull Requests

- Clearly state what changed and why.
- Add or update unit tests in `core/src/test/` for any `:core` logic changes.
- Note explicitly what was **not** verified (for example, on-device HarfBuzz rendering if you did not test on Android hardware or an emulator).
- Include screenshots or screen recordings for UI changes when practical.

## Code Style

- Follow standard Kotlin formatting and existing package structure.
- Prefer pure, immutable data transforms for geometry and project state updates.
- Do not modify `local.properties` or commit APKs, keystores, or build outputs.
