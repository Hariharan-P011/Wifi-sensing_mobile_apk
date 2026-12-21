# Developing

## Build environment (Windows, Git Bash)
```
export JAVA_HOME=C:/dev/jdk-21 GRADLE_USER_HOME=C:/dev/gradle-home ANDROID_HOME=C:/dev/android-sdk
```
`local.properties` needs `sdk.dir=C:/dev/android-sdk` (gitignored, never commit it). CI uses JDK 17; both build the same Java 17 target. Use `./gradlew.bat` on Windows, `./gradlew` on Mac/Linux.

## Everyday commands
| Do | Command |
|-|-|
| Unit tests (app, both flavours, + core) | `./gradlew.bat testOfflineDebugUnitTest testCloudDebugUnitTest :core:test` |
| Offline debug APK (default; no Firebase) | `./gradlew.bat assembleOfflineDebug` |
| Cloud debug APK (Firebase; see `CLOUD_SETUP.md`) | `./gradlew.bat assembleCloudDebug` |
| Release APKs (unsigned unless signing is set) | `./gradlew.bat assembleOfflineRelease` / `assembleCloudRelease` |
| Both flavours at once | `./gradlew.bat assembleDebug` (and `testDebugUnitTest`, `lintDebug`) |

## Build flavours
Dimension `distribution`: **offline** (default) and **cloud**, same application id.
- `offline`: no Firebase libraries and no cloud code. It keeps the `INTERNET` permission (user decision 2026-12-21) so Diagnose can run its router round-trip test (local router only); the app sends nothing online, and ML Kit's usage logging (Google datatransport service/receiver) is removed from this flavour by `app/src/offline/AndroidManifest.xml`. Settings shows "Cloud not available in this build".
- `cloud`: adds Firebase (BoM, Auth, Firestore, Storage), the `INTERNET` permission and `FirebaseCloud.kt`. Without `app/src/cloud/google-services.json` it still builds and Settings says "Cloud not set up in this build".
- Code split: `app/src/cloud/` and `app/src/offline/` each hold a `cloud/CloudFactory.kt` (the only place that knows which backend exists); `app/src/cloud/.../FirebaseCloud.kt` is the one file that imports Firebase. Everything else uses the `CloudBackend` interface.

## Modules
- `:core` is pure Kotlin (no Android): model, congestion, heatmap, drone, signal, positioning, plan (floor plan, editor state machine, guidance). It cannot import Android, so it stays JVM-testable.
- `:app` is Android: scanner, Room database, repositories (`data/`), one ViewModel per feature (`viewmodel/`), Compose UI (`ui/`). Dependencies are wired by hand in `data/AppContainer.kt`.

## Screenshot tests (Roborazzi)
`ScreenshotTest`, `PositioningScreenshotTest` and `PlanScreenshotTest` (in `app/src/test/.../ui/`) render Diagnose, Networks, Settings, Drone watch, the guided survey steps (plan, hotspot, measure, results), the plan editor and the photo backdrop, light and dark, from fake state. Images live in `app/screenshots/` and are committed so UI changes show up in review.
| Do | Command |
|-|-|
| Re-record the images (after an intended UI change) | `./gradlew.bat recordRoborazziOfflineDebug` |
| Check the UI still matches the images | `./gradlew.bat verifyRoborazziOfflineDebug` |

`QuickMapScreenshotTest` (S4 results, presets, quick rooms) and `AccessibilityTest` (S5) add more: `a11y-*-x1.5.png` / `x2.0.png` render Diagnose, Results, the quick-rooms editor, the sticky bar and Settings at font scale 1.5 and 2.0. `AccessibilityTest` also audits touch targets (every clickable node must be at least 48 dp, counting the padding Material adds): add the new screen there when you add interactive controls. Canvas text is capped at 1.3x font scale (`measureCapped` in `RoomCanvas.kt`), the text around it scales fully.
Images were recorded on Windows. Rendering can differ by a few pixels on another OS, so CI does not run verify (see the workflow); run it locally.

## Database
Room schemas are exported to `app/schemas/` and committed. When you change an entity: bump `version`, add a `Migration`, build once so the new `N.json` appears, commit it, and extend `MigrationTest`. There is no destructive fallback: users keep their surveys.

## Release signing
Set `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` as environment variables or gradle properties (for example in `~/.gradle/gradle.properties`). Without all four, `assembleRelease` produces an unsigned APK. Never put the keystore or passwords in the repo.
