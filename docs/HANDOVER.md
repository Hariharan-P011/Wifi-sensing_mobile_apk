# Handover: Wi-Fi Sense 2.0 redesign (now at 2.1.0-alpha01)

Branch `feature/redesign` (94 commits ahead of `main`; `main` is unchanged; tags `v2.0.0-alpha01`, `v2.1.0-alpha01`; release reports in `releases/`). Nothing is merged: review it, then merge if you want it.

## What the app is now
A Wi-Fi **diagnosis** tool, not just a heatmap. Four tabs (opens on Diagnose):

| Tab | Does |
|-|-|
| Diagnose | "Why is my Wi-Fi slow here?": measures signal, link speed, router round trip, channel load; explains the likely cause and the fix |
| Map | Floor-plan editor (walls, obstacles, doors, photo backdrop) → walk survey → heatmap with an uncertainty layer, best-AP map, PDF export |
| Networks | Nearby APs, channel congestion, recommended channel (the original app's job) |
| Settings | Mode (Simple / Advanced / Expert), search, auto scan, Drone watch (Expert), optional cloud backup, About |

## What's new in 2.1.0-alpha01 ("answer first, depth on demand")
- **Three modes** (Settings, remembered): Simple (verdict, one action, plain words), Advanced (+ dBm, all layers, channel table), Expert (+ model card, editable walls, sessions, Drone watch). Same data in every mode; "?" explains terms.
- **Survey presets and accuracy:** Quick check, Whole home, Pro survey; accuracy slider (quick, normal, thorough).
- **Quick rooms:** type a room's name and size instead of drawing; rooms line up, press and hold (or the Move buttons) to rearrange; star the important ones.
- **Advice ladder:** change a setting, move the router, add an extender or a wired mesh unit, or check the internet line. The recommended spot is marked on the map. Asks "Can your router move?" and "Can you run a cable?" once.
- **Plain answers:** a room-aware headline ("Coverage: Good except Office"), per-room Weak/Good, a "Rough estimate" flag until there are enough readings, and a room comparison on Diagnose.
- **Accessibility:** large-text layouts, 48 dp touch targets, TalkBack reading order and map summary, non-gesture room moving.
- Database v10 (room names, important rooms, Diagnose numbers); migration tested.

## What changed, by phase (details: `REDESIGN_PLAN.md`)
- **P0 Foundations:** split into a pure-Kotlin `:core` module (all maths, JVM-tested) and `:app`; real Room migrations (v2 → v9, schemas exported, migration tests); R8; screenshot tests.
- **P1 Measurement:** median of 5 readings per point; wall-aware path-loss fit with material priors; kriging with uncertainty; leave-one-out error shown to the user.
- **P2 Positioning:** ARCore when available; otherwise step counter + compass with tap waypoints to correct drift; manual taps always possible.
- **P3 Plan editor:** rectangles, polygons, walls, obstacles, doors with materials; undo/redo; photo backdrop (drag/pinch/twist to align).
- **P4 Multi-phone:** several phones survey one room together over Nearby Connections (no internet). Join by QR or 6 typed words; every message is HMAC-signed; per-phone calibration offsets.
- **P5 Maps + diagnosis:** Diagnose tab; vendor lookup (bundled IEEE OUI list); PDF report export.
- **P6 Cloud (optional):** Firebase backup/sync, end-to-end encrypted (AES-256-GCM, key wrapped with your passphrase via PBKDF2). Only in the `cloud` build.

## Build and install
JDK 17+ and Android SDK 36. Commands are in `DEVELOPING.md`; short version:
- `./gradlew assembleOfflineDebug`: default build, no Firebase (~22 MB debug).
- `./gradlew assembleCloudDebug`: with Firebase (~29 MB). Needs `app/src/cloud/google-services.json` to actually sign in (setup in `CLOUD_SETUP.md`).
- Tests: `./gradlew testOfflineDebugUnitTest testCloudDebugUnitTest :core:test verifyRoborazziOfflineDebug`.
- Wi-Fi scanning needs a real phone; the emulator only shows the UI.

## Your decisions (nothing here blocks testing)
1. **applicationId:** still `com.example.wifisensemobile`; Play won't accept `com.example`. Pick yours before any release (`app/build.gradle.kts`).
2. **Drone watch:** keep, drop, or separate app? It's buried in Settings for now (`DRONE_DETECTION.md`).
3. **Privacy policy:** `PRIVACY.md` needs your name/contact as publisher.
4. **Release signing:** create your own keystore; none is in the repo, on purpose.
5. **OUI vendor list:** confirm IEEE's redistribution terms before a store release (`OUI_DATA.md`).
6. **Firebase project:** only if you want cloud backup (`CLOUD_SETUP.md`).

7. **2.1 open decisions:** keep Simple as the default for existing alpha users; whether Whole home or Quick check should be the default preset; whether the AI advice seam (`recommend/Advisor.kt`, see `V2_1_PLAN.md`) is ever built; the list under "Review later" in `V2_1_PLAN.md`.

## Not yet tested on real hardware
Checked on a vivo (Android 11): survey, plan editor, Diagnose (real readings, router test), DB upgrade from the old version.
The 2.1 features (modes, quick rooms, advice, large text, TalkBack) are checked only on the emulator and in screenshot tests: rows 61-70 in `DEVICE_CHECKS.md` need a phone. Still open (list in `DEVICE_CHECKS.md`): ARCore positioning, step-walk accuracy, a real two-phone session, photo-alignment gestures, cloud sign-in/sync, Google sign-in, PDF export on a phone, Android 12+ behaviour.

## Honest limits
Phones report signal in coarse 1 dB steps and throttle scans (about 4 per 2 minutes), so maps are estimates; the app shows its own error figure. Congestion is a model, not airtime measurement. More in `REDESIGN_PLAN.md` → "Honest limits".
