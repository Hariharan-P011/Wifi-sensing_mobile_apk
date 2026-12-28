# Decisions
<!-- Append-only. Add a one-liner to project-context. Superseded → new D, mark old "superseded by Dn". -->
<!-- - D1 · YYYY-MM-DD HH:MM · <decision> · why: · rejected: · by: user | agent (user OK) -->
Inferred from the existing code/README on 2026-12-20, not decided in a session: user to confirm or correct.
- D1 · 2026-12-20 22:30 · Use only Android's passive Wi-Fi scan API (no root, no external hardware) · why: runs on any phone · rejected: ESP32 sniffer (kept as upgrade path, docs/DRONE_DETECTION.md) · by: inferred, unconfirmed
- D2 · 2026-12-20 22:30 · Heatmap = log-distance path-loss fit + inverse-distance-weighted residual correction · why: map passes through real readings, falls back to model far away (README) · by: inferred, unconfirmed
- D3 · 2026-12-20 22:30 · Congestion is an overlap estimate, not measured airtime · why: phone can't see airtime · by: inferred, unconfirmed
- D4 · 2026-12-20 22:30 · Room database uses fallbackToDestructiveMigration · why: unknown · risk: saved surveys are wiped on any schema bump; reconsider before public release · by: inferred, unconfirmed
- D5 · 2026-12-20 22:30 · minSdk 26, compile 36, target 35, Java/Kotlin target 17, Kotlin 2.2.21, AGP 8.13.2, Gradle 8.13 · by: inferred, unconfirmed
- D6 · 2026-12-20 22:37 · Redesign targets Android only (iOS has no Wi-Fi scan API) · by: user
- D7 · 2026-12-20 22:37 · Mesh is offline-first (phone-to-phone); cloud is opt-in later · by: user
- D8 · 2026-12-20 23:24 · Product = Wi-Fi diagnosis tool; drone watch folds into diagnostics as "moving/temporary AP" + vendor lookup (no drone tab) · by: user (plan only)
- D9 · 2026-12-20 23:24 · Positioning: AR main, phone step-counting + waypoints as fallback, manual taps last resort · by: user
- D10 · 2026-12-20 23:24 · Measuring devices: Android phones only (no ESP32/laptop nodes); confirms D6 · by: user
- D11 · 2026-12-20 23:41 · App ID stays com.example.* with one TODO until friend chooses · by: user
- D12 · 2026-12-20 23:41 · UI: Material 3 dynamic colour, light+dark; bottom nav Diagnose · Map · Networks · Settings · by: user
- D13 · 2026-12-20 23:41 · Drone watch: NOT removed; moved into Settings ("Drone watch (experimental)") until friend discussion; supersedes D8 timing · by: user
- D14 · 2026-12-20 23:41 · Cloud P6 is built (Firebase, opt-in); user creates the Firebase project + google-services.json; build must work without it · by: user
- D15 · 2026-12-20 23:41 · Work autonomous on branch feature/redesign in worktree ../HariHaran-Wifi-App-redesign; Sonnet subagents code, one per phase; commit+push each step; emulator installed in C:/dev for UI checks · by: user
- D16 · 2026-12-21 00:58 · Devices only via tools/phone.sh (guarded wrapper) + adb_guard.py hook; subagents emu only; s21 = personal phone, connected by user later for test sessions · by: user
- D17 · 2026-12-28 · Agent files (.agents/, AGENTS.md, CLAUDE.md, GEMINI.md) are committed; prompt log, preferences, inbox, machine-specific Claude config and CLAUDE.local.md stay local · why: user choice, public repo · supersedes R1 · by: user (machine config local: agent, unconfirmed)
