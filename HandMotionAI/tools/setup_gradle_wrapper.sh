#!/usr/bin/env bash
# Downloads the official Gradle wrapper jar (requires internet, e.g. in your
# Android Studio / build machine). Run once before using ./gradlew.
set -e
cd "$(dirname "$0")/.."
VER=8.9
URL="https://services.gradle.org/distributions/gradle-${VER}-wrapper.jar"
echo "Fetching gradle-wrapper.jar from $URL"
mkdir -p gradle/wrapper
curl -fSL "$URL" -o gradle/wrapper/gradle-wrapper.jar
echo "Saved gradle/wrapper/gradle-wrapper.jar"
echo "You can now run:  ./gradlew assembleRelease"
