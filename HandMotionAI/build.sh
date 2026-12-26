#!/usr/bin/env bash
# ============================================================================
#  HandMotion AI — one-command build script
#
#  Builds the real native Android APK. Requires (on THIS machine):
#    - JDK 17 (or newer LTS)
#    - Android SDK (auto-located via local.properties or ANDROID_HOME)
#    - Internet access to Google Maven / Maven Central / services.gradle.org
#
#  Output:
#    app/build/outputs/apk/release/app-release.apk   (unsigned unless keystore set)
#    app/build/outputs/apk/debug/app-debug.apk       (always installable)
#
#  NOTE: The build machine is NOT this sandbox. This script exists so you can
#  reproduce the APK on any machine with the Android toolchain.
# ============================================================================
set -euo pipefail
cd "$(dirname "$0")"

echo "▸ Step 1/4: Gradle wrapper"
if [ ! -f gradle/wrapper/gradle-wrapper.jar ]; then
  bash tools/setup_gradle_wrapper.sh
fi

echo "▸ Step 2/4: Hand landmark model (offline recognition)"
if [ ! -f app/src/main/assets/hand_landmarker.task ]; then
  bash tools/fetch_models.sh || {
    echo "Model missing. Place hand_landmarker.task in app/src/main/assets." >&2
    exit 1
  }
else
  echo "  ✓ model present"
fi

echo "▸ Step 3/4: local.properties (SDK path)"
if [ -z "${ANDROID_HOME:-}" ] && [ ! -f local.properties ]; then
  echo "local.properties not found and ANDROID_HOME not set." >&2
  echo "Create it with:  echo \"sdk.dir=/path/to/Android/Sdk\" > local.properties" >&2
  exit 1
fi

echo "▸ Step 4/4: assemble"
chmod +x gradlew
./gradlew --no-daemon assembleDebug
echo ""
echo "✅ Debug APK ready:"
echo "   app/build/outputs/apk/debug/app-debug.apk"
echo ""
echo "For a release APK (requires a keystore, see docs/INSTALL.md):"
echo "   ./gradlew assembleRelease"
