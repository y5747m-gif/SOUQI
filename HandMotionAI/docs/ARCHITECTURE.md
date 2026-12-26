# HandMotion AI — architecture

## Design rules

1. **No predefined gestures.** There is no "known pinch" or "known wave" class anywhere. The engine learns whatever movement the user records.
2. **Fully offline.** MediaPipe HandLandmarker (tasks-vision) runs on-device. No frames leave the phone, no video is stored.
3. **Honest evaluation.** Training accuracy is never shown as a product promise; the Testing Lab reports accuracy on *fresh live attempts* and says out loud that it is not a guarantee.

## Pipeline

```
CameraX frame (RGBA_8888)
   │  frame-to-frame, ~15 fps after throttle
   ▼
HandLandmarkerHelper ──► 21 NormalizedLandmark + handedness (LEFT/RIGHT)
   │
   ▼
HandFeatureExtractor.buildSequence(frames)
   │  1. EMA smoothing of landmark coordinates (α = 0.55) — kills jitter that would
   │     otherwise dominate frame-to-frame velocity features
   │  2. translate: subtract wrist; scale-normalise: divide by |wrist → middle_MCP|
   │  3. per frame emit a 22-float vector:
   │     [0..4]   finger extensions (tip→MCP / ref)
   │     [5..14]  joint angles (thumb CMC/IP, PIP ×4, MCP ×4), radians
   │     [15..16] palm direction (cos, sin)      — angle pair, wraparound-safe
   │     [17..18] wrist velocity direction (cos, sin)
   │     [19]     wrist speed (displacement/dt, capped at 3 ref-units/frame)
   │     [20]     pinch distance (thumb tip → index tip / ref)
   │     [21]     finger spread (mean adjacent fingertip distance / ref)
   ▼
DtwClassifier.distance(live, sample)
   │  Sakoe-Chiba band (25%), per-dimension weights
   │  (joint angles weighted 0.35 — acos explodes near 0/π; velocity & pinch weighted up)
   │  normalised by warp-path length
   ▼
Recognizer.recognize(seq)
   │  multi-template: each recorded repetition is a template; distance = min over templates
   │  confidence = 1 / (1 + distance)
   │  accepted only if ≥ per-gesture confidenceThreshold; requiredHand filter applied
   ▼
ActionDispatcher.execute(type, configJson)
   or sequence matcher (ordered chain within maxGapMs, repetitionCount, cancellation gesture)
```

## Why DTW (vs a learned classifier)

| Property | DTW multi-template | e.g. CNN/MLP on poses |
|---|---|---|
| Training data | 3–5 reps, works immediately | needs many samples or transfer learning |
| Defining gestures | user invents on the spot | same, but generalisation needs data |
| Compute | microseconds per match | trivial after training, but training itself is the problem |
| Inspectability | you can see the matched template & distance | opaque |
| Personal drift | re-record one gesture, done | retrain everything |

DTW is deliberately chosen so that "teach it my gesture" works with almost no data. Nothing prevents adding a learned head later; the `StoredTemplate` format is versioned and the library exports cleanly.

## Measured behaviour (synthetic harness)

`tools/engine-test/run-tests.mjs` generates synthetic 21-landmark trajectories for six invented gesture classes (swipe right/left, snap, circle, palm spin, fist circle), trains on 4 noisy samples each and tests on **15 unseen samples per class**:

- realistic jitter (σ ≈ 4% of hand scale): **90/90 = 100%** live-attempt accuracy;
- harsh jitter (σ ≈ 14%): **60/60 = 100%** after adding the EMA smoother (it was 0/90 before smoothing — the smoother is why it exists);
- same-class DTW distance ≈ 0.22–0.75 vs cross-class ≈ 0.89–1.41 — the classifier has real margin, especially on the direction-dependent velocity features.

These numbers prove the algorithm discriminates motions on *synthetic* hands. They say nothing about MediaPipe tracking quality on your specific phone, in your lighting, with your hand. Only a physical-device pass (see `docs/DEVICE_TESTING.md`) tells you the real success rate — record samples carefully, check the Testing Lab numbers, and prefer distinct, deliberate movements.

## Honest limitations

- **Pose + direction + speed, not absolute trajectory shape.** A "draw a figure 8 in the air" and a "draw a circle" produce similar velocity signatures rotated over time; DTW over 30–45 frames disambiguates them better than static features do, but you should verify exotic path gestures in the Testing Lab.
- **Handedness from the front camera may be mirrored.** Use “Either hand” unless you verify the label on your device.
- **The accessibility service can act, never read.** `canRetrieveWindowContent=false` — it performs global actions (back/home/scroll/screenshot…) and nothing else.
- **Persistent notification is mandatory** for foreground camera recognition (Android 10+). There is no silent background mode on stock Android; this is deliberate.
- **Rate limiting.** Gestures fire at most once per 2.5 s per gesture and sequences once completed; one pass through a movement cannot spam actions.
- **In-app training data never leaves the device** except when *you* export the library yourself (your JSON file, your choice of destination).
