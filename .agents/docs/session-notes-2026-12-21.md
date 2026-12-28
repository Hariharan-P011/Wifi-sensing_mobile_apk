# Decided by user 2026-12-21 09:20 (supersedes defaults below)
- Sign-in: email+password AND Google sign-in.
- Firebase: separate builds (offline default flavour, no INTERNET; "cloud" flavour has Firebase).
- Share links: keep wifisense://.
- Typed join code: 6 words (was 11).
- Plan photo: add move/scale/rotate.
- Diagnose: keep the scan.
- Plan editor chips row: make it scroll.
- Obstacles: length-based loss (surface loss + dB/m inside, default priors, fitted only with enough points).
- Tool fixes approved (show each change first): wrapper tap band 94%→97%, away-mode clear ignores agent reports, guard false positive (rm/cp next to wrapper path).
- APK for friend: send app-debug.apk (release is unsigned, won't install).
- Offline build keeps INTERNET (router test works). Done 10:20, commit 91d617a.
- All 6 changes done (3ea59ee e2a8002 05751f2 2d5081e 22b6325; chips already wrapped). Tool fixes installed by user 09:32, wrapper committed 56a54c8.

# Morning summary (2026-12-21 05:50)
**All 6 phases done** on `feature/redesign` (worktree `Desktop/HariHaran-Wifi-App-redesign`), each verified by me, all pushed. `main` untouched (still 8cd25bb), README untouched, no secrets committed.
- Tests: 300 pass, 0 fail · screenshot goldens verified · debug + release builds OK
- Real-phone checks done on vivo (Android 11): survey, plan editor, Join screen, Diagnose. P6 not checked on vivo: it became "unauthorized" around 05:47 (re-allow USB debugging on the phone); checked on emulator instead (cloud shows "not set up", no crash).
- Still to do by you: real-phone test session (docs/DEVICE_CHECKS.md, 54 items), S21 for AR + Android 12+ + 2-phone mesh, Firebase project (docs/CLOUD_SETUP.md), app ID with your friend.
## P6 decisions (defaults applied)
- Sign-in is email + password (needs least Firebase setup). Google sign-in possible later.
- Firebase libraries are in every build (bigger APK, adds INTERNET permission). Alternative: a separate "cloud" build flavour.
- Share links use a custom scheme `wifisense://` (no website needed); some chat apps won't make them tappable. Alternative: an https domain.
## Cleanup question (global rule)
- Delete the emulator + Android 15 image (~2+ GB in C:/dev/android-sdk + C:/dev/android-avd) when done? Kept for now.

# For the user in the morning (2026-12-21)
## Fix needed
- Away mode: agent reports trigger the same UserPromptSubmit hook as user messages and remove the away flag. Coordinator re-sets it after each report. Real fix: make the clear-hook skip non-user prompts (needs user approval: settings.local.json is guard-protected).
## Decisions (defaults already applied; change if you disagree)
- P3: floor-plan photo is placed at the plan's top-left with no offset/rotation.
- P3: a line through an obstacle counts its two edges as two wall losses.
## Real-phone checks pending
- P3 checked on vivo 01:56: Networks + new plan editor render, no crash. Phone stays awake (Stay awake on).
- Everything in docs/DEVICE_CHECKS.md (worktree) marked pending.
## Polish noted for P5
- Plan editor: material chips row is cut off at the right edge (needs horizontal scroll).
- P4 (multi-phone) checked: 206 tests pass, release build OK, Join screen opens on vivo, no crash. Real pairing needs 2 phones (S21 + vivo): DEVICE_CHECKS 32-38.
## More decisions (defaults applied)
- P4: typed join fallback is 11 short words (keeps the full 128-bit secret). QR scan is the normal path. Shorter = weaker. Keep?
- P4 simulation: 3-phone calibrated map error 0.79 dB vs 0.65 dB single phone (slightly worse, far better than uncalibrated 2.58 dB).
## Wrapper tweak to consider (needs your approval; wrapper is protected)
- Its bottom "safe band" (94%) refuses taps on the emulator's bottom nav bar; agents worked around it with TAB/ENTER. Could lower to ~96%.
- P5 (maps + diagnosis) checked: 258 tests pass, screenshots verified; Diagnose ran on the vivo with real readings, no crash.
## P5 decisions / checks
- IEEE vendor (OUI) list is bundled in the app: confirm IEEE redistribution terms before a store release (docs/OUI_DATA.md).
- Diagnose button also starts a Wi-Fi scan each time (to trigger permission asks on first use). Keep?
- Diagnose on vivo showed "Rx 6 Mbps" while Android status said 390: likely idle-link reporting; verify during phone tests.
- Exported PDF content not yet seen on a real device (DEVICE_CHECKS 47).
