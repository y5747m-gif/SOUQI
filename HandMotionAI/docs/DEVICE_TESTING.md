# Physical-device test protocol (spec §6: “Test the APK on a physical Android device”)

Run this on your phone after `adb install -r app-debug.apk`. It takes ~15 minutes and exercises every core feature.

## 0. Smoke
- [ ] App launches; home shows the logo, philosophy line, four cards, detection toggle, permissions status.
- [ ] “Hand model: bundled (offline)” shows in PERMISSIONS & STATUS (if not: run `tools/fetch_models.sh` and rebuild).

## 1. Camera & skeleton
- [ ] Open **Gesture Studio** → camera permission prompt → allow.
- [ ] Live skeleton (purple dots + bone lines) tracks your hand; it follows your fingers when you flex them.
- [ ] Dots roughly sit on your fingers (small vertical offset acceptable — see INSTALL.md §6).

## 2. Record your own gesture (prove there is no predefined set)
- [ ] Name it something absurd (e.g. “banana twist”).
- [ ] Required hand: Either (or Left/Right to test the filter).
- [ ] Record **3** repetitions (Perform: open hand → closed fist → open hand, slowly, then naturally).
- [ ] After each sample the analysis line shows frames & duration; after the 3rd, samples shows `● ● ●` and stats appear.
- [ ] Assign an action: **Volume up**. Re-assign to **Play/pause music** to test re-binding.

## 3. Testing Lab (honest metrics)
- [ ] Tap **Start testing** and perform the gesture 10 times, ~1 s apart.
- [ ] Stats show expected vs detected, per-attempt hits/false/rejected, latency, and an explicit “not a 100% guarantee” note.
- [ ] Perform a *different* movement — it should **not** fire your gesture (false-detection count stays 0; if it fires, raise the confidence or re-record with crisper samples).

## 4. Save & library
- [ ] Save; open **My Gesture Library** — your gesture is listed with sample count, threshold, hand, creation date, assigned action.
- [ ] Toggle it **disabled**, leave the app, perform the gesture → nothing happens. Re-enable.
- [ ] **Duplicate** → “(copy)” appears and also works.
- [ ] **Re-assign action** to Launch an app (e.g. `com.android.settings`) → works after save.

## 5. Actions that need special access
- [ ] Volume up / down via gesture (music playing → media key icon moves).
- [ ] Play/pause via gesture.
- [ ] Brightness: first attempt opens the “Allow modify system settings” screen; grant it; next attempt changes brightness.
- [ ] **Back navigation / Home / Scroll**: enable HandMotion AI in Settings → Accessibility, then bind to a gesture and verify.

## 6. Sequences
- [ ] Open **Gesture Sequences**. Chain your gesture twice (select it twice) or use two different gestures (e.g. “peace” then “circle”).
- [ ] Settings: max gap 1.2 s, repetition 1, confidence 60 %, cancellation gesture = none for now.
- [ ] Assign action **Open Android Settings**; save.
- [ ] Perform the chain in order → Settings opens. Chain out of order → nothing. Gap > 1.2 s → nothing.
- [ ] Add the cancellation gesture; mid-chain, perform it → chain resets.

## 7. Persistence (spec: profiles survive restarts & updates)
- [ ] Force-stop the app, reopen → gestures and sequences are intact.
- [ ] Export library JSON; uninstall; reinstall; import the JSON → library restored, both gestures and sequences work.
- [ ] (Optional) Install a newer build over the old one with the same applicationId — Room DB migrates/preserved.

## 8. Always-on detection
- [ ] Tap **Enable detection** on the home screen → persistent notification “Watching for your gestures”.
- [ ] Background the app, open a browser, perform your gesture → action fires (and stays capped at one fire / 2.5 s per gesture).
- [ ] Notification **Stop** button ends detection; or toggle off in-app.

## 9. Known rough edges to note in your report
- Overlay dot alignment (± a few px; fix with FIT_CENTER if visible).
- Handedness label under mirrored front cameras — prefer Either.
- Snap/spin-style gestures have the widest same-class variance; add a 5th sample.
- Very fast flicks (< 8 frames) are rejected as “too short” by design.

If any step fails, capture the exact message from the Testing Lab or the logcat tag `HandMotionAI` / `GestureDetectionSvc` and attach it to the issue.
