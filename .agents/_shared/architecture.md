# Architecture
<!-- Read when a change crosses components; update when structure changes. -->
Updated: 2026-12-28
## Map
`.agents/_shared/map.md` (generated); impact of a change: `python3 .agents/_tools/graph.py impact <part>`

## Current (2.1.0-alpha01)
- `:core`: pure Kotlin: model, congestion, heatmap, drone, signal, positioning, plan (floor plan, editor state machine, guidance), `Advisor` seam
- `:app`: MainActivity, scanner, database (Room v10, migrations, schemas in `app/schemas/`), data (repositories, `AppContainer.kt` wires dependencies by hand), viewmodel (one per feature), ui (Compose), diagnose, positioning (AR, steps), mesh (multi-phone), export, cloud
- Flavours: `app/src/offline/` and `app/src/cloud/` each hold `cloud/CloudFactory.kt`; only `FirebaseCloud.kt` imports Firebase
- Detail: `docs/DEVELOPING.md`, `docs/HANDOVER.md`

## Data flow
- scan: startScan → SCAN_RESULTS broadcast → UI state → analyzers in :core → screens; scans saved to Room
- survey: room/plan → router position and AP → readings (live RSSI if connected, else scan) → heatmap model → saved surveys
## External services
- Android WifiManager; scan throttle about 4 scans per 2 minutes in foreground
- Cloud flavour only: Firebase Auth, Firestore, Storage (opt-in). CI: `.github/workflows/android.yml`
## Interfaces and data formats
- Room schema (versioned, migrate only), share links `wifisense://`, typed join code, Firestore documents and rules

## Original component notes (2026-12-20, v1.1; historical, from before the redesign)
| Component | Where | Responsibility | When you change it, also… |
|-|-|-|-|
| WifiNetwork/Band | model/WifiNetwork.kt | AP data: ssid, bssid, rssi, freq, channel, width, centre; derived band/isOpen | update scanner mapping, analyzers, tests |
| WifiScanner | scanner/WifiScanner.kt | startScan, broadcast Flow (ScanUpdate.fresh), connectedAp() live RSSI, frequencyToChannel | manifest permissions |
| CongestionAnalyzer | congestion/ | per-channel load 0-100 from spectral overlap × RSSI weight; recommend (2.4: 1/6/11, 5: non-DFS); rank | CongestionAnalyzerTest, README "Channel congestion" |
| HeatmapModel | heatmap/ | log-distance fit (n clamped 1.6-5, default 3), IDW residual correction, ≤64-cell grid, coverage verdict | HeatmapModelTest, README "Heatmap" |
| HeatColors/SignalBand | heatmap/ | colour ramp -90..-40 dBm; signal labels | |
| DroneDetector | drone/ | SSID/OUI/open/RSSI-variance score, distance guess, trend | DroneDetectorTest, `docs/DRONE_DETECTION.md` |
| SignalAnalyzer | signal/ | rolling avg (5), baseline, change flag after 3 hits ≥5 dB | had no test |
- Survey reading = 6 live RSSI samples if connected to that AP, else a scan (cache reused if throttled; waits ≤8 s).
- Auto-scan every 30 s (AUTO_SCAN_MS).
## Principles
- Dependencies point one way (core never imports UI/infra). Extend, don't change, persisted or published data. Tunable numbers live in config (thresholds/OUI list are still constants in code). One source of truth per fact.
