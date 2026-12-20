# Wi-Fi Sense — Redesign Plan (v2: Wi-Fi diagnosis tool)

Supersedes the phase list in `REDESIGN_PLAN.pdf` (kept as the first draft).
Goal: answer *"why is my Wi-Fi bad here, and what do I change?"* Android only.

## Decisions
| # | Decision |
|-|-|
| Platform | Android phones only (iOS has no Wi-Fi scan API; no ESP32/laptop nodes) |
| UI | Material 3 with dynamic colour, light + dark. Bottom nav: **Diagnose · Map · Networks · Settings** |
| Positioning | AR (ARCore) main · phone step-counting + waypoints as fallback · manual taps last resort |
| Mesh | Offline first: Nearby Connections, Bluetooth only (no Wi-Fi upgrade, so phones stay on the measured AP) |
| Cloud | Opt-in Firebase. Builds and runs without `google-services.json` |
| Drone watch | Kept, moved into Settings as "Drone watch (experimental)" until the owner decides its future |
| App ID | Unchanged (`com.example.wifisensemobile`) with one TODO until the owner picks the real ID |

## Phases (each ends with "Done when")

### P0 — Foundations and security
- Room: real migrations (no destructive fallback), `exportSchema = true`, migration tests. New columns ready: device id, session id, per-point bssid/band, source (connected/scan), sample stats, z/floor.
- Release: signing config read from env / gradle properties (no key in repo), R8, `allowBackup=false` or backup rules excluding the DB, privacy policy draft (`docs/PRIVACY.md`).
- Modern APIs: NetworkCallback + `getTransportInfo` for connected RSSI (API 31+), `NEARBY_WIFI_DEVICES` (33+); kapt → KSP; target/compile SDK aligned.
- Structure: pure-Kotlin `:core` module (analysis code; build enforces no Android imports); one ViewModel per feature; Navigation Compose; Material 3 theme.
- CI: lint + unit tests + assemble; Dependabot.
- **Done when:** debug + release (unsigned OK) build, tests pass, a v2 survey survives the migration test.

### P1 — Measurement quality and wall model
- A reading = several samples; median, outliers rejected (> 2 MAD), standard deviation shown as confidence.
- Model: `RSSI = P0 − 10·n·log10(d) − Σ wall losses`, least squares; walls counted where the AP→point line crosses them; loss bounded 0–25 dB, material prior when a wall lacks readings on both sides.
- Map = model + interpolated residuals. Report RMSE and leave-one-out error at measured points.
- Every AP from one walk: per-AP and per-band (2.4/5/6 GHz) maps, best-AP map.
- **Done when:** unit tests recover known wall losses from synthetic data; on a real survey the losses look plausible.

**Status: done** (real-survey plausibility is a pending device check, see `DEVICE_CHECKS.md` 12-15). Defaults chosen:
- Samples: 6 per connected-link reading. A scan reading is 1 sample (Android throttles scans), so it has no spread. Only stats are stored (median, count, stdDev), not raw samples.
- Outliers: more than 2 x MAD from the median, with MAD floored at 1 dB (RSSI is integer-valued), keeping at least 3. Spread above 4 dB draws the point faded.
- Wall priors (dB): drywall 3, wood/door 4, glass 2, brick 8, concrete 12, metal 20 (`Walls.kt`). Fit: exponent pulled toward 3.0, each loss toward its prior; exponent clamped 1.6-5 and losses 0-25 dB, then refit with clamped values fixed.
- "Data on both sides" for a wall means at least one reading whose line to the AP crosses it and at least one that does not; otherwise it stays at its prior and is labelled "prior".
- RMSE is the model's error at the readings (before residual interpolation). Leave-one-out refits without each reading and predicts it with model + residual interpolation (needs 3+ readings). "Weak fit" warning above 6 dB.
- With no walls the map is identical to the old model.
- Other APs: inverse-distance interpolation of their own readings only (needs 2+ points; the 8 most-seen are offered), no wall model, labelled indicative. Best AP: strongest per cell, colour per AP (brightness = strength), optional band filter.
- Wall editing is minimal (add two taps + material, delete last). The full plan editor is P3.

### P2 — Positioning (AR main, steps fallback)
- ARCore pose → position; auto reading when standing still; AR measures room and gives height.
- Fallback: step detector + game rotation vector; tapped waypoints; step length rescaled per segment; error spread along segment (shift first, then stretch + rotate); raw vs corrected path shown.
- Permissions: CAMERA, ACTIVITY_RECOGNITION, asked when first used. Camera frames never stored.
- Ask the user to hold the phone the same way (body loss 3–5 dB).
- **Done when:** path-correction maths unit-tested; real-phone check of AR placement (~0.5 m target) pending on device.

### P3 — Plan editor and UX
- Rectangles, polygons, obstacles, wall materials; photo backdrop with scale; undo; saved plans; guided survey flow ("stand here next").
- Floor plans and photos are private: no backup, stripped from shared exports.
- **Done when:** a 2-room plan can be drawn and surveyed end to end in the emulator.

### P4 — Multi-phone mapping (mesh)
- Host owns room, clock, final map. Helpers: anchors (fixed, continuous) and roamers.
- QR join, host approval, both compare Nearby auth code; per-session keys.
- Calibration: phones side by side 30 s → per-device dB offset.
- Shared frame: AR marker (Augmented Images) or shared start waypoint.
- Versioned, validated messages (range, size, rate, sequence); append-only samples with unique IDs.
- Foreground service (location|connectedDevice) for long sessions.
- **Done when:** merge/calibration/validation unit-tested with a fake transport; two-phone test pending on devices.

### P5 — Detailed maps and diagnosis
- Layers: per AP, best AP, channel overlap/interference, link speed, ping. Several heights as stacked slices.
- Kriging / barrier-aware interpolation with an uncertainty map → "measure here next".
- Recommendations: AP placement (simulated with fitted walls), channel, band.
- Diagnose screen: signal, band, channel load, link speed, gateway ping/jitter/loss, internet validated (Android's own check, no extra traffic), sticky-roaming check.
- Networks: vendor lookup (IEEE list), moving/temporary AP flag (reuses drone signal-swing logic), passive security check (open/WEP/WPS, look-alike networks).
- Report export (PDF/PNG/CSV), BSSIDs hashable.
- **Done when:** report on a synthetic survey names the weak area and cause; unit tests on recommendations.

### P6 — Optional cloud (Firebase)
- Off by default; sign-in; backup/sync/share; data encrypted on phone before upload; per-user security rules (`firestore.rules`); account deletion.
- **Done when:** builds without `google-services.json`; encryption round-trip tested; rules file present.

## Security summary
| Threat | Fix |
|-|-|
| Stranger joins session | QR join, host approval, auth-code compare, per-session keys |
| Bad helper data | Untrusted input: versioned schema, range checks, size/rate caps, sequence numbers |
| Home location leak | BSSIDs + floor plans are location data: no backup, hashed in exports, encrypted before cloud |
| Tampered builds | Release signing, R8, keys only in CI secrets, dependency verification |
| Permission creep | Ask on first use with a reason |
| Misuse | Drone/audit features are passive only |

## Honest limits
- Phone RSSI: 1 dB steps, ±3–5 dB noise. Mesh gains speed and time coverage, not lab precision.
- Many phones lack ARCore → the steps fallback must be solid.
- Wall fit needs readings on both sides of each wall.
- Emulators can't scan real Wi-Fi or run mesh: device checks are listed as pending in `docs/DEVICE_CHECKS.md`.
