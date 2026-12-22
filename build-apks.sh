#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
SDK_DIR="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"

if [[ -z "$SDK_DIR" ]]; then
  echo "Android SDK is missing. Set ANDROID_SDK_ROOT to an installed SDK." >&2
  exit 2
fi

if [[ ! -f "$SDK_DIR/platforms/android-34/android.jar" ]]; then
  echo "Android SDK Platform 34 is missing: $SDK_DIR/platforms/android-34/android.jar" >&2
  exit 2
fi

if [[ ! -f "$ROOT_DIR/child/google-services.json" || ! -f "$ROOT_DIR/parent/google-services.json" ]]; then
  echo "Warning: Firebase configs are missing. APKs can compile, but cloud sign-in/sync will remain unconfigured." >&2
fi

cd "$ROOT_DIR"
./gradlew --no-daemon :child:assembleDebug :parent:assembleDebug

for apk in \
  "$ROOT_DIR/child/build/outputs/apk/debug/child-debug.apk" \
  "$ROOT_DIR/parent/build/outputs/apk/debug/parent-debug.apk"; do
  if [[ ! -f "$apk" ]]; then
    echo "Expected APK was not produced: $apk" >&2
    exit 1
  fi
  printf 'APK: %s\n' "$apk"
done
