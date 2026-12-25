# Continue on a new machine

State on 2026-12-25: branch `feature/redesign`, tag `v2.1.0-alpha01`, all pushed. `main` is untouched (work stays on the feature branch). Last release report: [releases/2.1.0-alpha01.md](releases/2.1.0-alpha01.md). Product overview: [HANDOVER.md](HANDOVER.md).

## 1. Tools (old machine had them in `C:/dev`)
- JDK 21 (CI uses 17; both build the Java 17 target)
- Android SDK: platform `android-36`, build-tools `36.0.0`, platform-tools, emulator
- Emulator (optional; it can't scan Wi-Fi): system image `system-images;android-35;google_apis_playstore;x86_64`, AVD named `wifisense35`
- Git Bash on Windows (the scripts in `tools/` are bash)
- Keep the Gradle cache outside Desktop/OneDrive folders (`GRADLE_USER_HOME`): on the old PC a cache inside Desktop failed with file-move errors.

Env and commands: [DEVELOPING.md](DEVELOPING.md).

## 2. Clone
```
git clone https://github.com/Hariharan-P011/Wifi-sensing_mobile_apk.git
cd Wifi-sensing_mobile_apk
git checkout feature/redesign
```
One folder is enough. The old PC used two (main checkout + a worktree for the branch), which you don't need.

## 3. Local files that git doesn't carry
These come from a separate copy (they're gitignored on purpose):
- `local.properties`: `sdk.dir=<your SDK path>`
- `tools/devices.local`: device serials for `tools/phone.sh` (`emu=`, `a11=`, `s21=`); run `tools/phone.sh` with no args for the format
- `app/src/cloud/google-services.json`: only for the cloud build, once the Firebase project exists ([CLOUD_SETUP.md](CLOUD_SETUP.md))
- Release keystore: none made yet

## 4. Check the setup
```
./gradlew testOfflineDebugUnitTest :core:test verifyRoborazziOfflineDebug assembleOfflineDebug
```
Expected (at 2.1.0-alpha01): 158 app tests, 249 core tests, 0 failures; goldens match.

Screenshot goldens are rendered on Windows. If they fail on Mac/Linux only by font or anti-aliasing, re-record them (`recordRoborazziOfflineDebug`) in a separate commit. Don't mix that commit with code changes.

## 5. What's next
- Real-phone checks: [DEVICE_CHECKS.md](DEVICE_CHECKS.md) rows 61–70, plus earlier open rows (AR, step walk, two phones, photo gestures, cloud, Google sign-in, PDF, Android 12+)
- Re-run the user-persona reviews on 2.1.0-alpha01 (waiting for Jack's go-ahead)
- Owner decisions: [HANDOVER.md](HANDOVER.md) "Your decisions", plus the "Review later" list in [V2_1_PLAN.md](V2_1_PLAN.md)
- Firebase project (cloud build only)
