# Building & installing HandMotion AI as a real APK

This project produces a genuine, installable native Android APK. It is not a website, PWA or WebView. The build must happen on a machine with the Android toolchain — it will not work in restricted sandboxes without the SDK.

## 1. Prerequisites (on your machine)

| Tool | Version | Check |
|---|---|---|
| JDK | 17 or 21 | `java -version` |
| Android SDK | platforms;android-34, build-tools 34.0.0 | Android Studio → SDK Manager |
| Android Studio | Hedgehog (2023.1.1) or newer | — |
| adb | Platform Tools | `adb version` |

If `ANDROID_HOME` is set, Gradle finds the SDK automatically. Otherwise create `HandMotionAI/local.properties`:

```properties
sdk.dir=/home/you/Android/Sdk        # Linux
# sdk.dir=C:\\Users\\you\\AppData\\Local\\Android\\Sdk   (Windows)
# sdk.dir=/Users/you/Library/Android/sdk                 (macOS)
```

## 2. Fetch the offline hand model

Gesture recognition runs **fully on-device** and needs MediaPipe’s hand landmarker model (~8 MB):

```bash
bash tools/fetch_models.sh
```

This places `app/src/main/assets/hand_landmarker.task` in the project. Verify it exists and is larger than 1 MB. If the download URL moved, download `hand_landmarker.task` (float16) from the MediaPipe Hand Landmarker page and drop it there manually.

> The app deliberately fails loudly (banner on the home screen) if this file is missing, rather than silently falling back to the network.

## 3. Debug build (fastest path to a phone)

```bash
bash build.sh
# APK → app/build/outputs/apk/debug/app-debug.apk
```

Install:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Or copy the APK to the phone, tap it and allow “install unknown apps”.

## 4. Release build (signed)

1. Create a keystore once:

```bash
mkdir -p keystores
keytool -genkeypair -v -keystore keystores/handmotion-release.jks \
  -alias handmotion -keyalg RSA -keysize 2048 -validity 10000
```

2. Export credentials as environment variables (do **not** commit them):

```bash
export HM_KEYSTORE=keystores/handmotion-release.jks
export HM_KEYSTORE_PASSWORD='••••••'
export HM_KEY_ALIAS=handmotion
export HM_KEY_PASSWORD='••••••'
```

3. Enable the `signingConfigs.release` block in `app/build.gradle` (it reads exactly those env vars), uncomment `signingConfig signingConfigs.release` inside `buildTypes.release`, then:

```bash
./gradlew assembleRelease
# APK → app/build/outputs/apk/release/app-release.apk
adb install -r app/build/outputs/apk/release/app-release.apk
```

Without enabling the block, `assembleRelease` produces an **unsigned** APK (rejected by adb for normal installs and by the Play Store).

## 5. Permissions the app declares (and why)

| Permission | Why | How granted |
|---|---|---|
| `CAMERA` | see your hand | runtime prompt on first use |
| `FOREGROUND_SERVICE` (+`_CAMERA`) | keep recognising while you use the phone | enabled via the “Enable detection” button; persistent notification |
| `POST_NOTIFICATIONS` (13+) | the persistent detection notification | runtime prompt |
| `INTERNET` | *optional*, only to fetch the model on first run if not bundled; recognition itself is offline | — |
| `WRITE_SETTINGS` | adjust screen brightness for gesture actions | special access, opened from the app |
| `BIND_ACCESSIBILITY_SERVICE` | system actions bound to gestures: back, home, scroll, screenshot, lock, notifications | you enable **HandMotion AI** under Settings → Accessibility |

## 6. Verifying on a physical device (required by the spec)

Follow `docs/DEVICE_TESTING.md` — a 15-minute protocol that tests: install, permissions, recording, recognition rates on *your* hand, action execution, sequences, export/import persistence across restarts and an app update, and the accessibility path.

Two things to check on the first run:

- **Skeleton overlay alignment** — the overlay draws landmarks over the camera preview. Center-crop mapping is implemented, but on some devices the preview buffer and display aspect differ; the dots may sit a few pixels off. Adjust `FILL_CENTER` in the Studio/TestingLab preview or switch to `FIT_CENTER` if you see a consistent offset.
- **Front-camera mirroring** — the overlay is mirrored to match the selfie preview; handedness labels (LEFT/RIGHT) can be swapped on mirrored front cameras. Use “Either hand” if that confuses the recognizer.
