# Tasks
<!-- [ ] todo · [~] working · [x] done · [!] failed (+why) -->
## Current status
- Where we are: 2.1.0-alpha01 (versionCode 4) released on `feature/redesign`, 2026-12-21; see `docs/releases/2.1.0-alpha01.md`
- Next: real-phone checks (`docs/DEVICE_CHECKS.md`), owner decisions (`docs/HANDOVER.md`), re-run user reviews (needs user go-ahead)
- Blockers: none known
## Open
- [ ] T2 Set parent of this miniproject in project-context.md
- [ ] T5 (friend's project: only if user asks) Public release readiness: applicationId com.example.* is not publishable; allowBackup=true; no minify/signing config; no privacy note for location permission — done when: user decides scope
- [ ] T7 Add tests for SignalAnalyzer and WifiScanner.frequencyToChannel (untested) — done when: tests pass
- [ ] T8 WifiScanner uses deprecated startScan/connectionInfo; targetSdk 35 vs compileSdk 36; manifest declares CHANGE_WIFI_STATE — review needed
Next ID: T9
