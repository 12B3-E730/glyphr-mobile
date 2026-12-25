# Contributing

## Before opening a PR

1. Set up JDK 21, Android SDK 36, and `local.properties` (see [README.md](README.md)).
2. Keep `:core` free of Android dependencies, and give new `.gs2` fields default values so older projects still open.
3. Run:
   ```bash
   ./gradlew :core:test
   ./gradlew :app:assembleDebug
   ```
4. Add tests in `core/src/test/` for changes in `:core`.
5. Keep PRs focused and include screenshots for UI changes.
