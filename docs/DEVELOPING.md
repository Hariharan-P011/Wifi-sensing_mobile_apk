# Developing

## Build environment (Windows, Git Bash)
```
export JAVA_HOME=C:/dev/jdk-21 GRADLE_USER_HOME=C:/dev/gradle-home ANDROID_HOME=C:/dev/android-sdk
```
`local.properties` needs `sdk.dir=C:/dev/android-sdk` (gitignored, never commit it). CI uses JDK 17; both build the same Java 17 target. Use `./gradlew.bat` on Windows, `./gradlew` on Mac/Linux.

## Everyday commands
| Do | Command |
|-|-|
| Unit tests (app + core) | `./gradlew.bat testDebugUnitTest :core:test` |
| Debug APK | `./gradlew.bat assembleDebug` |
| Release APK (unsigned unless signing is set) | `./gradlew.bat assembleRelease` |
| Lint | `./gradlew.bat lintDebug` |

## Modules
- `:core` is pure Kotlin (no Android): model, congestion, heatmap, drone, signal, positioning, plan (floor plan, editor state machine, guidance). It cannot import Android, so it stays JVM-testable.
- `:app` is Android: scanner, Room database, repositories (`data/`), one ViewModel per feature (`viewmodel/`), Compose UI (`ui/`). Dependencies are wired by hand in `data/AppContainer.kt`.

## Screenshot tests (Roborazzi)
`ScreenshotTest`, `PositioningScreenshotTest` and `PlanScreenshotTest` (in `app/src/test/.../ui/`) render Diagnose, Networks, Settings, Drone watch, the guided survey steps (plan, hotspot, measure, results), the plan editor and the photo backdrop, light and dark, from fake state. Images live in `app/screenshots/` and are committed so UI changes show up in review.
| Do | Command |
|-|-|
| Re-record the images (after an intended UI change) | `./gradlew.bat recordRoborazziDebug` |
| Check the UI still matches the images | `./gradlew.bat verifyRoborazziDebug` |

Images were recorded on Windows. Rendering can differ by a few pixels on another OS, so CI does not run verify (see the workflow); run it locally.

## Database
Room schemas are exported to `app/schemas/` and committed. When you change an entity: bump `version`, add a `Migration`, build once so the new `N.json` appears, commit it, and extend `MigrationTest`. There is no destructive fallback: users keep their surveys.

## Release signing
Set `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` as environment variables or gradle properties (for example in `~/.gradle/gradle.properties`). Without all four, `assembleRelease` produces an unsigned APK. Never put the keystore or passwords in the repo.
