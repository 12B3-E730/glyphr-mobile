#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

case "${1:-help}" in
  test)
    ./gradlew :core:test
    ;;
  build)
    ./gradlew :app:assembleDebug
    ;;
  stop)
    ./gradlew --stop
    ;;
  run)
    ROUTE="${2:-home}"
    FIXTURE="${3:-}"
    ./gradlew :app:assembleDebug
    if command -v adb >/dev/null 2>&1; then
      adb install -r app/build/outputs/apk/debug/app-debug.apk
      EXTRA=(--es startRoute "$ROUTE")
      if [[ -n "$FIXTURE" ]]; then
        EXTRA+=(--es fixture "$FIXTURE")
      fi
      adb shell am start -n com.glyphrstudio.mobile.native/com.glyphrstudio.mobile.MainActivity "${EXTRA[@]}"
    else
      echo "adb not found. APK ready at: $ROOT/app/build/outputs/apk/debug/app-debug.apk"
    fi
    ;;
  crash)
    if command -v adb >/dev/null 2>&1; then
      adb logcat -d -s AndroidRuntime:E | tail -n 60
    else
      echo "adb not available in PATH."
    fi
    ;;
  *)
    echo "Usage: ./scripts/dev.sh {test|build|stop|run [route] [fixture]|crash}"
    ;;
esac
