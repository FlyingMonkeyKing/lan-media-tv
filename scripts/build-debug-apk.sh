#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/.android-sdk}"
cd "$ROOT/android"
./gradlew :app:assembleDebug --no-daemon
OUT="$ROOT/android/app/build/outputs/apk/debug/app-debug.apk"
VER="$(grep versionName "$ROOT/android/app/build.gradle.kts" | head -1 | sed -E 's/.*"([^"]+)".*/\1/')"
ARCHIVE_ROOT="$HOME/Projects/项目和证件-百度云/打包留存/lan-media-tv/android"
mkdir -p "$ARCHIVE_ROOT" "$ROOT/dist"
cp "$OUT" "$ARCHIVE_ROOT/lan-media-tv-${VER}-debug.apk"
cp "$OUT" "$ROOT/dist/lan-media-tv-${VER}-debug.apk"
cp "$OUT" "$ROOT/dist/lan-media-tv.apk"
echo "APK: $ARCHIVE_ROOT/lan-media-tv-${VER}-debug.apk"
echo "APK (install name): $ROOT/dist/lan-media-tv.apk"