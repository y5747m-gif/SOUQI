# HandMotion AI

**“Users don’t learn how to control HandMotion AI. HandMotion AI learns how users want to control their phones.”**

HandMotion AI is a native Android application for **custom gesture programming**. There is no predefined gesture vocabulary. You invent a hand movement, record it a few times with the front camera, bind it to any action the phone can take, and the on-device classifier learns to recognise *your* movement — fully offline.

This directory (`HandMotionAI/`) is a complete Android Studio project, not a website, PWA or WebView.

---

## What’s implemented

| # | Spec section | Where | Status |
|---|---|---|---|
| 1 | Gesture Recording Studio | `studio/GestureStudioActivity.kt` — camera, live 21-landmark skeleton, Start Recording, 3–5 samples, feature analysis (angles, distances, direction, speed, duration) | ✅ |
| 2 | Gesture-to-Action Programming | `action/ActionType.kt` + `ActionDispatcher.kt` — launch apps, play/pause, next/prev, volume, brightness, photo, system navigation (back/home/recents/notifications/quick settings/lock/screenshot), scrolling, settings, accessibility, user-defined action sequences | ✅ |
| 5 | Gesture Testing Lab | `studio/TestingLabActivity.kt` + inside Studio — expected vs detected, live accuracy on **fresh attempts**, false detections, rejected attempts, latency, success/failure — never a fake 100% | ✅ |
| 3 | Gesture Sequences | `sequence/SequenceEditorActivity.kt` + sequence matcher in `service/GestureDetectionService.kt` — order, max gap between gestures, required hand, confidence, repetition count, cancellation gesture | ✅ |
| 4 | Personal Gesture Library | `data/` (Room) + `library/GestureLibraryActivity.kt` — name, samples, trained template, action, sample count, confidence threshold, creation date, enabled state; edit / duplicate / export / import / delete | ✅ |
| 6 | APK build & delivery | This project. Build steps below. | ⚠️ See “Honest build status” |

## Honest build status

This project was authored in a sandbox where the Android SDK is **not installed and cannot be downloaded** (no access to `dl.google.com` / `maven.google.com`, and no JDK). Therefore:

- the project **has been fully written, statically reviewed, and structurally validated** (balanced sources, all resources cross-referenced, `AndroidManifest.xml` consistent with declared classes);
- the **recognition engine has been executed and measured** via a faithful Node.js port (`tools/engine-test/`), including on synthetic gestures and an honest stress case;
- the **APK itself has NOT been compiled in this environment** and cannot be until someone runs `./build.sh` on a machine with the Android toolchain (JDK 17 + Android SDK).

Everything you need is here: run `bash build.sh` on your laptop/CI and you get the APK. Steps and device-testing protocol: `docs/INSTALL.md` and `docs/DEVICE_TESTING.md`.

## Why DTW?

Custom gestures are variable-length time series of poses. Multi-template Dynamic Time Warping (DTW) with a Sakoe-Chiba band is:

- **trained** purely by recording 3–5 repetitions — no predefined class set;
- **offline & cheap** (O(n·band·17-ish floats) per comparison);
- **robust** to performing the movement at different speeds;
- **honest**: it reports the confidence of every decision, and the Testing Lab proves it on live attempts.

Full math: `docs/ARCHITECTURE.md`.

## Quick start

```bash
# On a machine with JDK 17 + Android SDK:
cd HandMotionAI
bash build.sh                 # fetches model + builds a debug APK
./gradlew assembleRelease     # release build (after creating a keystore)
```

Then install on a phone:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
# or scan/copy the APK and open it on the device (install unknown apps allowed)
```

See `docs/INSTALL.md` for keystore/release signing and `docs/DEVICE_TESTING.md` for the physical-device test protocol (the spec requires testing on a real phone).

## Repository map

```
HandMotionAI/
├── app/src/main/java/com/handmotion/ai/
│   ├── MainActivity.kt            Home — cards, detection toggle, permissions & status
│   ├── HandMotionApplication.kt   App-wide recognizer + repository, notification channel
│   ├── gesture/                   The engine (no Android deps except MediaPipe glue)
│   │   ├── GestureModels.kt       RawFrame, FrameFeature (22 floats), StoredTemplate…
│   │   ├── HandFeatureExtractor.kt  landmarks → invariant feature sequence (+EMA smoothing)
│   │   ├── DtwClassifier.kt       banded DTW + confidence transform
│   │   ├── Recognizer.kt          multi-template match over the whole library
│   │   ├── RecordingSession.kt    3–5 sample capture + analysis
│   │   └── HandLandmarkerHelper.kt MediaPipe tasks-vision, offline
│   ├── data/                      Room: Gesture, GestureSequence, DAOs, DB, export/import
│   ├── action/                    ActionType, ActionDispatcher, MediaKey/Volume/Brightness,
│   │                              AccessibilityActionService (system nav, scroll)
│   ├── service/                   GestureDetectionService (foreground camera service)
│   ├── studio/                    GestureStudioActivity, TestingLabActivity, TestingLab
│   ├── library/                   GestureLibraryActivity (edit/duplicate/export/import/delete)
│   ├── sequence/                  SequenceEditorActivity (gesture1→2→3→action)
│   └── ui/                        CameraGesturePipeline, SkeletonOverlayView, ActionPicker, UiKit
├── app/src/main/assets/           hand_landmarker.task (fetched by tools/fetch_models.sh)
├── tools/engine-test/             Node.js + Python ports of the engine & synthetic tests
│   ├── run-tests.mjs              JS engine verification (this repo's proof run → RESULTS.txt)
│   ├── python_check.py            independent numpy re-implementation, same result
│   └── RESULTS.txt                captured numbers from the actual run
├── docs/                          ARCHITECTURE, INSTALL, DEVICE_TESTING, GESTURE_FORMAT
├── build.sh                       one-command debug APK build
└── fastlane/metadata/             Play Store listing text
```

## The one rule

There is no menu of "built-in gestures" anywhere in the app. Every gesture in the library was recorded by the owner of the device. That’s the product.
