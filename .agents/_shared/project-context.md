# Project context
Updated: 2026-12-28
## What and why
- Name: Wi-Fi Sense (Wi-Fi Sense Mobile; folder Wifi-sensing_mobile_apk, older name HariHaran-Wifi-App)
- Hierarchy: miniproject · parent: ⚠ (ask) · children: none
- Purpose (one line): Android app that diagnoses home/office Wi-Fi: advice, coverage heatmap, channel congestion, drone watch.
- Users: public release (others install it)
- Goals (verifiable): a non-technical user gets a verdict and one action; engineering detail stays behind Advanced/Expert modes
- Constraints: Android only (iOS has no Wi-Fi scan API); offline-first, cloud opt-in; real phone needed for real scans
## Approach
- Stack: Kotlin, Jetpack Compose, Room, Gradle (Kotlin DSL); minSdk 26, compile/target 36; flavours offline (default) and cloud (Firebase)
- How we solve it: `README.md` (congestion, heatmap, drone models), `docs/V2_1_PLAN.md` (current design)
- Future: AI advisor behind the `Advisor` seam in :core; offline-first; only summarised facts leave the phone
## Commands (Mac/Linux `./gradlew`, Windows `./gradlew.bat`)
| Do | Command |
|-|-|
| setup | JDK 21 (CI: 17), Android SDK 36, `local.properties` sdk.dir; see `docs/NEW_MACHINE.md` |
| run | build, then install on a real phone through the device wrapper in tools (emulator has no real scans) |
| test (full) | `./gradlew testOfflineDebugUnitTest :core:test verifyRoborazziOfflineDebug` |
| build APK | `./gradlew assembleOfflineDebug` |
| lint | `./gradlew lintDebug` (no formatter) |
## Project rules
- Ownership: a friend's project. Change only what is asked; no unprompted refactors or fixes; keep diffs small.
- `README.md`: keep the original, merge-conflict markers included; never edit unless the user says so.
- Work on a feature branch (`feature/redesign`); never commit, merge or push to main.
- Android devices: only through the wrapper script in tools (run it with no arguments for usage); never the debug bridge directly, never Gradle install/connected tasks.
- Do: keep :core pure Kotlin (no Android imports); update docs when scoring or thresholds change
- Don't: change a Room entity without a version bump and migration; commit `local.properties`, keys or device serials
- Every version bump ends with `docs/releases/<versionName>.md`: changes (user-visible first), defaults applied, tests and checks run (emulator / real phone / not checked), known issues, pending. Tell the user where it is.
- Done means (beyond tests passing): offline debug build succeeds; UI change checked on screen (real phone for scan features)
- After a long job: none
## Environment
- Linux since 2026-12 (before: Windows 11, tools in C:/dev; those paths in older docs are historical). Keep scripts portable.
- Screenshot goldens were recorded on Windows; font-only differences elsewhere → re-record in a separate commit.
## More
- Design detail: `.agents/docs/`, `docs/`; structure: `.agents/_shared/architecture.md`
- Decisions: `.agents/state/decisions.md`
