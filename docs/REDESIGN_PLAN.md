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
- Samples: 5 per connected-link reading, 1.1 s apart (Android refreshes the connected RSSI about once a second; closer samples are duplicates and showed a false +-0.0). A scan reading is 1 sample (Android throttles scans), so it has no spread. Only stats are stored (median, count, stdDev), not raw samples.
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

**Status: done** (real-phone checks pending, see `DEVICE_CHECKS.md` 16-24). Defaults chosen:
- Mode (AR / Steps / Taps) is app-wide, stored in SharedPreferences, not per survey (per survey would need a Room migration). Default AR when ARCore reports supported, else Steps. The "hold the phone the same way" tip shows once.
- Positioning maths is in `:core` (`positioning/`): `PathCorrection` (integrate, shift, similarity, place by time), `StepWalk` (walk state machine), `ArAlignment`, `StillnessTracker`, `PeakStepDetector`. Heading is in the plan frame (0 = +x, y down); the sensor's zero is arbitrary and the similarity fit removes it.
- Steps: step length starts at 0.7 m; each corrected segment rescales it for the next (clamped 0.3-1.2 m). Similarity when a segment has 3+ steps, shift below that. Step detector, else accelerometer peak detection. Heading from the game rotation vector (rotation vector if absent); a flat phone uses the top edge, an upright one the camera direction. Still = no step for 1 s and accelerometer variance under 0.15 for 1.5 s; one reading per stop. "Stop" drops readings after the last waypoint (nothing to correct them with).
- AR: plain ARCore 1.58 plus a ~150-line GL camera preview (not SceneView: Filament and its scene graph are tens of MB and churn often, and only a pose is needed). Plane finding and light estimation off. Optional via `com.google.ar.core=optional` meta-data; `camera` and `camera.ar` features not required. Camera frames go only to the preview texture.
- AR alignment: rigid map (rotation and translation, scale 1) from the pose at the hotspot and a second tapped plan point at least 1 m away; translation matches midpoints. Warns if the walked distance differs from the plan by more than 15%. AR (x, z) has the same handedness as the plan, so no mirroring. Reading taken when pose speed stays under 0.1 m/s for 1.5 s; height (AR y minus y at the hotspot) goes to `survey_points.z`; readings more than 0.5 m outside the plan are skipped, others clamped to the plan. Tracking lost: message with the reason, readings pause, "Switch to Steps" offered.
- ARCore availability is checked once at start-up; a transient "checking" answer counts as unavailable until the app restarts.

### P3 — Plan editor and UX
- Rectangles, polygons, obstacles, wall materials; photo backdrop with scale; undo; saved plans; guided survey flow ("stand here next").
- Floor plans and photos are private: no backup, stripped from shared exports.
- **Done when:** a 2-room plan can be drawn and surveyed end to end in the emulator.

**Status: done** (real-phone checks pending, see `DEVICE_CHECKS.md` 25-31). Defaults chosen:
- Plan model in `:core` (`plan/`): rooms (rectangle or polygon), free walls (stay in `survey_walls`, so old surveys keep their walls), obstacles, openings. `Plan.derivedWalls()` = room edges + free walls + obstacle edges (the obstacle edges are for drawing; the model uses `modelWalls()` + `volumes()`, see User decisions 2026-12-21), openings cut out (an opening only cuts an edge when both its ends are within 5 cm of that edge's line), identical segments merged. The wall model uses that list. Partially overlapping collinear edges of two rooms are not merged (only identical ones), so draw shared walls with snapped corners.
- Obstacles are length-based volumes (since 2026-12-21, see below), not two walls. Default obstacle material: wood.
- Coordinates are metres from the top-left origin, never negative; the survey area is the box from the origin to the far corner of all rooms. Cells outside every room are left empty on the map and left out of the coverage summary.
- Room v6: table `plan_shapes` (ROOM, OBSTACLE, OPENING with `x,y;x,y` text) plus backdrop columns on `surveys` (`backdropFile`, `backdropMPerPx`, `backdropAlpha`), added together so there is one bump. Migration 5 to 6 turns each old survey into one rectangle room from its width and length. `MigrationTest` covers a v2 and a v5 survey with a wall.
- Editor is an immutable state machine in `:core` (`EditorState`, unit-tested): tools Select, Rectangle (drag or two taps), Polygon (tap corners, tap the first corner or press Close shape), Wall, Obstacle, Door (both ends snap onto a wall). Snap to an existing vertex within 24 dp, else the 0.1 m grid. History is whole-plan snapshots (100 deep); a vertex drag is one undo step. Moving a room corner does not move doors on its edges (a door no longer on an edge just stops cutting).
- Gestures: one finger uses the tool, or pans when nothing is grabbed; two fingers pan and pinch-zoom; zoom buttons and Fit as the no-pinch route. Dimensions show for the drawing in progress and the selected shape.
- "New survey on this plan" is on each saved survey; it copies rooms, walls, obstacles, doors and a separate copy of the photo.
- Photo backdrop: Photo Picker (no storage permission); the photo is re-encoded as a JPEG (longest side at most 2048 px, EXIF rotation applied, metadata dropped) into `filesDir/plans/`, which both backup rule files exclude (the `file` domain; `allowBackup` is off too; a unit test checks the rules). Photo top-left sits at the plan origin; no offset or rotation (limit). Scale: tap two points, type the real distance; metres-per-pixel is corrected from the current value. Until set, 1 px = 1 cm. Rooms are drawn with a see-through fill over the photo. The photo is shown in the editor only, not under the heat map. Replacing or removing a photo deletes the old file at once; a photo picked in a survey that is never saved is deleted by New survey (not on a crash).
- Guided flow Plan, Hotspot, Measure, Results (step header; Results is a stage of its own). "Stand here next" = the standing cell (0.5 m grid, inside a room, outside obstacles) farthest from every reading (with no readings: farthest from the hotspot). Wall prompt: after 3 readings, a room edge or free wall at least 1 m long with no reading beyond it (or none on the near side) and a standing cell on the missing side; outer walls never qualify. Phase 5 replaces the first with model uncertainty.
- Old add-wall mode on the Measure step is gone; walls are drawn in the editor ("Edit plan" on Measure keeps the readings).
- Icons: `material-icons-extended` (one consistent family; R8 strips unused ones in release) rather than hand-drawn vectors. App icon: adaptive vector (Wi-Fi arcs in heat colours) plus a monochrome layer. Window background follows light/dark so there is no white flash.

### P4 — Multi-phone mapping (mesh)
- Host owns room, clock, final map. Helpers: anchors (fixed, continuous) and roamers.
- QR join, host approval, both compare Nearby auth code; per-session keys.
- Calibration: phones side by side 30 s → per-device dB offset.
- Shared frame: AR marker (Augmented Images) or shared start waypoint.
- Versioned, validated messages (range, size, rate, sequence); append-only samples with unique IDs.
- Foreground service (location|connectedDevice) for long sessions.
- **Done when:** merge/calibration/validation unit-tested with a fake transport; two-phone test pending on devices.

**Status: done** (two-phone checks pending, see `DEVICE_CHECKS.md` 32-38). Defaults chosen:
- Protocol (`:core` `mesh/`): wire = version byte, type byte, HMAC-SHA256 (32 bytes) over both and the body, JSON body (kotlinx.serialization). Order of checks: size, version, per-peer rate (20 msgs/s), type, MAC, parse, ranges, per-device sequence. Anything refused is dropped and counted by reason. Caps 64 KB, MapPreview 256 KB. A re-sent sample takes a new sequence number (the host de-duplicates by sample id) so one dropped as out of order is not refused again.
- Secret: a 72-bit random seed; the 128-bit HMAC key is PBKDF2-HMAC-SHA256(seed, salt = "wsm2:" + code, 100 000 iterations) (see "User decisions 2026-12-21"). QR text `wsm2:<4-char code>:<base64url seed>`. Typed fallback is 6 pronounceable four-letter words (12 bits each = the 72-bit seed), plus the code. Seed and words are never sent over the air; secrets live only in the running session objects.
- Transport: Nearby Connections `Strategy.P2P_STAR`; `ConnectionType.NON_DISRUPTIVE` (successor of `setDisruptiveUpgrade(false)`) and `setLowPower(true)` (BLE only) on advertising, discovery and the connection request. Host advertises `WSM-<code>`; the helper requests the connection itself. Both phones show Nearby's authentication digits; the host taps Approve before `acceptConnection`, the helper confirms the match before accepting. Byte payloads are split into chunks under the 32 KB Nearby limit.
- Permissions: BLUETOOTH_SCAN (flagged `neverForLocation`: the app asks for location itself), BLUETOOTH_ADVERTISE, BLUETOOTH_CONNECT (31+), NEARBY_WIFI_DEVICES and POST_NOTIFICATIONS (33+; notifications optional), location and legacy Bluetooth up to 30. Asked on first Host/Join with the reason. Foreground service `connectedDevice|location` with a Stop action.
- Shared frame: every phone works in plan coordinates (the host's plan travels in JoinAccepted; roamers align with the P2 AR/Steps/Taps methods), so no AR marker. Helper phones reuse the Measure step; nothing a helper measures is saved on the helper.
- Clock: NTP-style, offset from the minimum-RTT of at least 5 ping/pong pairs; re-synced every 30 s. Calibration: 30 s side by side, 1 s windows, per-device offset = median(device - host) needing 5 or more common windows; remembered per model in SharedPreferences and used as a prior ("from an earlier session"). Redo recalibrates all raw samples (merge is recomputed from raw samples).
- Merge: de-duplicate by id, subtract offset, roamer readings within 0.5 m combine weighted by 1/(stdDev^2+1); anchors give per-spot min/median/max, "fluctuating" above 6 dB spread. GoHere: farthest standing cell from all readings and other roamers' targets; new target when a sample lands within 1 m. Limits: 6 helpers, 8 pending requests.
- Simulation (4 seeds, 30 readings, phone offsets +6/-5/+3.5 dB, 1.5 dB noise): RMSE at held-out points single phone 0.65 dB, calibrated 3-phone mesh 0.79 dB, uncalibrated 2.58 dB. 24 readings take 240 s with one roamer and 80 s with three.
- Host survey: merged points replace that session's earlier points (by sessionId) and are saved with deviceId/sessionId. Deleting a merged point on the host is undone by the next update (limit).
- Not checked here: Nearby on real hardware (the emulator has no second phone); Host screen on the emulator (needs a hotspot network chosen first).

### P5 — Detailed maps and diagnosis
- Layers: per AP, best AP, channel overlap/interference, link speed, ping. Several heights as stacked slices.
- Kriging / barrier-aware interpolation with an uncertainty map → "measure here next".
- Recommendations: AP placement (simulated with fitted walls), channel, band.
- Diagnose screen: signal, band, channel load, link speed, gateway ping/jitter/loss, internet validated (Android's own check, no extra traffic), sticky-roaming check.
- Networks: vendor lookup (IEEE list), moving/temporary AP flag (reuses drone signal-swing logic), passive security check (open/WEP/WPS, look-alike networks).
- Report export (PDF/PNG/CSV), BSSIDs hashable.
- **Done when:** report on a synthetic survey names the weak area and cause; unit tests on recommendations.

**Status: done** (real-phone checks pending, see `DEVICE_CHECKS.md` 39-48; the emulator ran Diagnose, a tap survey, Results and PDF/PNG/CSV export with no crash). Defaults chosen:
- Estimation (`heatmap/Kriging.kt`): ordinary kriging of the residuals of the wall-aware trend; exponential or spherical variogram fitted to binned empirical semivariances (grid search over range, sill, nugget; below 6 readings a default: sill max(variance, 4 dB^2), range 3 m). Points within 5 cm are merged. The map, its uncertainty (standard deviation per cell) and leave-one-out all use it (the old inverse-distance estimate stays only as `WallModel.estimate`). Leave-one-out holds out at most 40 spread-out readings.
- "Stand here next" = standing cell with the highest kriging sd (needs 3 readings; before that the farthest-cell rule). Mesh GoHere uses it too, with the other phones' targets and the host's own spots counted as known locations.
- Layers: Signal (surveyed AP), per-AP, Best AP, Uncertainty, Interference, Link speed. Interference per cell = the Networks-tab score (overlap x signal weight, squashed to 0-100) of the neighbours' interpolated maps against the hotspot's primary 20 MHz channel; needs AP channel data, so Room v7 stores frequency and width on `point_readings` (old readings: layer hidden). Link speed: Wi-Fi 4/5/6 x 20/40/80 MHz, 2 streams, short guard interval, thresholds from the 802.11 20 MHz sensitivity table plus 3 dB per width doubling; real throughput shown as about 60% of PHY.
- Heights: bands low (<0.7 m), middle (0.7-1.4 m), high (>1.4 m) on the stored z (relative to the start spot); the selector appears with 2+ bands and rebuilds the map from that band's readings (3 needed). Shown one at a time, not drawn as a literal stacked picture.
- Recommendations (`recommend/`): placement on a 1 m candidate grid scored on a 0.5 m evaluation grid (% >= -67 dBm, mean RSSI as tie-break), model against model; channel and band advice from the APs seen in the survey; band advice needs both bands heard and a 15-point gap in coverage at -70 dBm.
- Diagnose: 5-sample median RSSI, link speed/Tx/Rx from WifiInfo, congestion from the latest scan (own AP excluded), gateway test = `ping -c 10 -i 0.2 -W 1` then TCP connects to port 53, 80 (a refused connection counts as an answer); the method is shown. Internet = `NET_CAPABILITY_VALIDATED`. Sticky roaming = same-SSID BSSID at least 10 dB stronger (not reported when the band finding already names it). History in Room, no BSSID kept.
- Room v7 (one bump): AP frequency/width on readings plus the `diagnoses` table (planned for step 4 but needed by step 2).
- Vendors: IEEE MA-L list, 40,644 prefixes, 346 KB gzip in assets (`docs/OUI_DATA.md`, `tools/make_oui.py`). Locally administered addresses read "Private address". Moving AP = signal swing (shared `SignalSwing` rule with the drone watch) or appearing/disappearing across recent scans. Security hints are passive and labelled hints.
- Export: PDF (A4, `PdfDocument`), PNG (1080 px), CSV (x, y, z, rssi, stdDev, samples, source, device, band: no BSSID/SSID columns). Hide addresses is ON by default: salted SHA-256 (new random salt per export, first 6 hex digits), SSIDs replaced by the user's label, device ids hashed. Files in `cache/exports`, deleted after 24 h (checked at app start and on every export), shared only through the Share button (FileProvider, read grant). Best-AP layer is not exported.

### P6 — Optional cloud (Firebase)
- Off by default; sign-in; backup/sync/share; data encrypted on phone before upload; per-user security rules (`firestore.rules`); account deletion.
- **Done when:** builds without `google-services.json`; encryption round-trip tested; rules file present.

**Status: done** (live Firebase checks pending, see `DEVICE_CHECKS.md` 49-54; blocked on the user creating the Firebase project, steps in `CLOUD_SETUP.md`). Defaults chosen:
- Crypto in `:core` (`cloud/`): AES-256-GCM per object, random 96-bit nonce, AAD = object id + version, format `[version][nonce][ciphertext+tag]`. Data key random 256-bit; wrapped by PBKDF2-HMAC-SHA256 (600 000 iterations, stored in the record, records below 310 000 refused) because Argon2id needs a new dependency; also kept on the phone under an Android Keystore AES key (`KeystoreKeyVault`), per account, cleared on sign-out.
- Sign-in: email + password (Firebase Auth); it needs only "enable Email/Password", whereas Google sign-in needs an SHA-1 and web client id, and email link needs a Hosting domain. Account deletion re-checks the password.
- Firestore holds only `users/{uid}/surveys/{syncId}` {updatedAt, deleted, size} and `users/{uid}/shares/{id}` {size}; ciphertext lives in Storage (`users/{uid}/surveys|misc`, `shared/{id}`). Rules in `firestore.rules` / `storage.rules`, 6 MiB per object.
- Firebase is always compiled in; the google-services plugin applies only if `app/google-services.json` exists, and `FirebaseCloud.createOrNull` returns null without it (the UI then shows "Cloud not set up in this build"). BoM 34.19.0 (35.x ships Kotlin 2.4 metadata, which Kotlin 2.2 cannot read).
- Sync: Room v8 adds `surveys.syncId` (random, assigned in the migration) and `updatedAt`, plus `sync_tombstones`. Last write wins per survey; a deletion beats an older edit, an edit after a deletion beats it. Backup = upload toggle, Sync = download toggle. Diagnose history is one merged object (set union). Photos are off by default and dropped if the object would exceed 6 MiB. A photo removed on one phone is not removed on the others (noted shortcut).
- Background sync: WorkManager, about every 24 h, unmetered + charging, opt-in.
- Share link: `wifisense://s/<objectId>#k=<key>` (custom scheme, since there is no domain for verified app links; chat apps may not make it tappable); per-link random key; opens a read-only plan view, nothing saved; the shared object stays until the cloud data is deleted.
- UI: Settings cloud section (inline panels, no dialogs, so screenshots capture them); Results -> Share link only when signed in and unlocked.

## User decisions 2026-12-21
1. Plan editor material chips: already a wrapping `FlowRow` since P5 (an older build cut them off at the right edge); no change needed.
2. Mesh typed join code: 6 words (72-bit seed) instead of 11. The 128-bit HMAC key is PBKDF2-HMAC-SHA256(seed, salt = "wsm2:" + session code, 100 000 iterations); the QR (`wsm2:<code>:<base64url seed>`) carries the same seed, so QR and typed joins end with the same key. 72 bits plus stretching is enough for a short-lived local session that also needs host approval and the 4-digit match. Key derivation took about 150 ms on a desktop JVM (cold).

3. Heatmap obstacles are length-based (`heatmap/Walls.kt` `Volume`, `WallModel`): loss of one line = 0.5 dB per obstacle edge crossed + dB/m x metres of the line inside. A corner clip costs about 1 dB, a lengthwise pass the most. Per-material dB/m priors (`WallMaterial.obstacleDbPerM`): drywall 20, wood 8, glass 10, brick 40, concrete 50, metal 40 (a 0.5 m wood cupboard crossed across costs about 5 dB; it was 8). In the wall-aware least squares each obstacle's dB/m is a free unknown (ridge towards its prior, clamp 0-120) only with at least 10 readings and some lines passing through it and some not; otherwise it stays at the prior. Obstacle edges no longer count as walls in the fit (`Plan.modelWalls()`); they are still drawn. Shortcut: no per-pass cap (the map's floor clamp bounds it).

4. Photo alignment: Plan step > Photo backdrop > Align photo. In align mode one finger drags the photo, a pinch scales it, two fingers twisting rotate it (about the fingers' centre), the plan stays still and in metres; "Done aligning" returns to drawing; "Reset position" restores offset 0 and rotation 0 (scale kept). Pose = top-left corner offset in metres + clockwise degrees + m/px (`BackdropPose` in `:core`, unit-tested). Room v9 adds `surveys.backdropOffsetX/Y` and `backdropRotationDeg` (NOT NULL DEFAULT 0, so old photos stay where they were), migration 8 to 9 with a test; the three values also travel in the cloud bundle. Pinching on a photo whose scale was never set sets it to the pinched size.
5. Firebase is a separate build flavour (dimension `distribution`): `offline` (default; no Firebase libraries, no cloud code, no INTERNET permission, checked in the merged manifest; ML Kit adds INTERNET through the QR scanner, so `src/offline/AndroidManifest.xml` removes it) and `cloud` (Firebase + INTERNET + `FirebaseCloud.kt`). `CloudBackend` stays the seam; each flavour has a `cloud/CloudFactory.kt`. Offline shows "Cloud not available in this build". `google-services.json` now goes in `app/src/cloud/` (plugin applied only if it exists; offline variants ignore the missing file). Price of no INTERNET: Android refuses sockets and the ping process, so the Diagnose router test says "could not run" in the offline build (skipped explicitly via `BuildConfig.CLOUD`). Same application id for both, so they replace each other when installed. Commands in `DEVELOPING.md`.
6. Google sign-in, cloud flavour only, next to email + password (Credential Manager "Sign in with Google" -> Firebase credential; libraries `androidx.credentials` 1.5.0, `googleid` 1.1.1, in `cloudImplementation` only). The web client id is read at run time from the generated `default_web_client_id` string, so the build compiles without `google-services.json`; tapping the button without that id shows a clear "not set up" message. `CloudBackend` gains `googleSupported`, `signInWithGoogle(activity)` and `reauthenticateWithGoogle(activity)` (defaults throw, so offline and fakes need nothing). A Google user has no password: account deletion confirms with the Google sheet instead. Setup steps (SHA-1, provider, fresh json) in `CLOUD_SETUP.md` 2b; device checks 58-60 (not testable on the emulator or without the user's Firebase project).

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
