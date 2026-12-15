<<<<<<< HEAD
# Wi-Fi Sense Mobile

Android app (Kotlin, Jetpack Compose, Room) with three tools:

1. **Networks**: lists nearby hotspots with their channel, band and width; computes congestion for every
   2.4 GHz and 5 GHz channel; recommends the quietest channel for *your* hotspot and ranks the best
   networks to join.
2. **Heatmap**: asks for room width and length, then the hotspot position, then you tap where you stand.
   After three readings the whole room is coloured by estimated signal strength, with coverage statistics.
3. **Drone watch**: flags Wi-Fi access points that look like a drone / controller link.

## Quick start
1. Android Studio (Ladybug or newer), JDK 17, Android SDK 36.
2. **File > Open** the folder containing `settings.gradle.kts`, let Gradle sync.
3. Run on a **real phone** (emulators have no Wi-Fi scanning). Grant Location permission and turn Location on.
4. Command line: `./gradlew testDebugUnitTest assembleDebug` -> `app/build/outputs/apk/debug/app-debug.apk`.

## How each feature works

### Channel congestion (`congestion/CongestionAnalyzer.kt`)
Each AP occupies a slice of spectrum (centre +/- width/2). A candidate 20 MHz channel is loaded by an AP in
proportion to the overlap, scaled by AP strength (-40 dBm = 1.0, -95 dBm = 0.05). The sum is squashed to
0-100: `score = 100 * (1 - exp(-load / 2.5))`; Low < 25 <= Moderate < 50 <= High < 75 <= Severe.
Recommendations pick from channels 1/6/11 (2.4 GHz) or non-DFS channels (5 GHz). Mark one network as
"my hotspot" and it is excluded from the maths. This is an overlap estimate, not measured airtime.

### Heatmap (`heatmap/HeatmapModel.kt`)
1. Fit `RSSI(d) = P0 - 10 n log10(d)` to your readings (least squares; n clamped to 1.6-5, default 3.0 when
   readings are all at similar distances).
2. Add an inverse-distance-weighted correction of each reading's residual, so the map passes through your
   real measurements (walls, furniture) and fades back to the model far from any reading.
3. Render 64-cell grid, colour ramp -90 (purple) to -40 dBm (yellow), report % area above -67/-70/-80 dBm,
   weakest spot and an overall verdict.

**Readings:** if the phone is *connected* to the hotspot being surveyed, 6 live RSSI samples are averaged
(not throttled). Otherwise a scan is requested; Android allows about 4 scans per 2 minutes, so it may reuse
cached results and the app tells you when it does. For best results join the hotspot with the phone.
A phone cannot scan its own hotspot, so use a second device or an ESP32 AP as the hotspot.

### Drone watch
See [docs/DRONE_DETECTION.md](docs/DRONE_DETECTION.md) for the scoring and its limits.

## Layout
```
app/src/main/java/com/example/wifisensemobile/
  model/ scanner/ congestion/ heatmap/ drone/ signal/   <- pure logic (unit-tested) + Wi-Fi access
  database/                                               <- Room: scan history, surveys
  viewmodel/WifiSenseViewModel.kt                         <- state + survey flow
  ui/                                                     <- Compose screens
app/src/test/                                             <- JUnit tests for congestion, heatmap, drone
```
=======
# Wifi-sensing_mobile_apk
>>>>>>> 4284af175b03342f1b796b29f6bc64f7bfdb9c27
