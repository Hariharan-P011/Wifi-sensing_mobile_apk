# Device checks (real phone only)

Emulators cannot scan real Wi-Fi, so these can only be confirmed on hardware. Tick when done, with the phone model, Android version and date.

| # | Check | Status |
|-|-|-|
| 1 | Scan results appear on Networks after granting permissions (a fresh scan returns real access points) | pending (emulator shows only its fake AP, needs real APs) |
| 2 | Connected RSSI via `NetworkCallback` + `WifiInfo` (API 31+): joined to a hotspot, a survey reading says "live link" and the BSSID is not `02:00:00:00:00:00` | emu-pass (API 35 emulator, AndroidWifi: "live link", BSSID 02:15:b2:00:00:01) |
| 3 | Connected RSSI on API 26-30 (old `connectionInfo` path) still works | pending |
| 4 | Permission flow on Android 12 (API 31/32): precise vs approximate location choice; approximate-only shows the "permission required" message, no crash | pending |
| 5 | Permission flow on Android 13+ (API 33+): Location and Nearby devices both requested; scan works after granting; denying Nearby shows the message | pending |
| 6 | Permission flow on Android 11 or older: only Location requested | pending |
| 7 | Release build installs and runs: `assembleRelease` signed with a real key, R8 did not break Room (surveys save and reload) or Compose screens | pending |
| 8 | Upgrade from the old v1.1 build keeps saved surveys (install v1.1, make a survey, install this build over it) | pending |
| 9 | Dynamic colour follows the wallpaper on Android 12+; light and dark both readable | pending |
| 10 | Auto scan toggle in Settings starts and stops scanning; Drone watch opens from Settings and Back returns to Settings | emu-pass (API 35 emulator) |
| 11 | Android backup is off: `adb shell bmgr backupnow com.example.wifisensemobile` (or a device transfer) does not copy the database | pending |
| 12 | P1: connected-link reading takes 5 samples about 1.1 s apart (about 5 s); the point shows a +- spread and a noisy spot (stdDev > 4 dB) is drawn faded | pending (partly emu-ok: live link, 5 of 5 samples, ±0.0; timing and noisy fade need phone) |
| 13 | P1: a reading taken from a scan (phone not joined to the hotspot) saves every AP seen; reopening the survey shows the AP chips and Best AP layer | pending |
| 14 | P1: survey a real room with 1-2 walls, readings on both sides: fitted losses look plausible (about 3-12 dB), leave-one-out error is under about 6 dB; walls without readings on both sides show "prior" | pending |
| 15 | P1: upgrade from the P0 build (Room v3) to this build (v5) keeps saved surveys and their readings | pending |
| 16 | P2 AR: ARCore phone, AR is the default mode; Start AR asks for Camera with the reason shown; denying it shows the message, no crash | pending |
| 17 | P2 AR alignment accuracy: align at the hotspot and a tape-measured second point, walk to 5+ tape-marked spots, readings land within about 0.5 m of the marks | pending |
| 18 | P2 AR: standing still about 1.5 s takes a reading by itself; walking does not; the live dot follows you; the plan-distance warning appears if the second tapped point is wrong | pending |
| 19 | P2 AR: cover the camera or go into the dark: "Tracking lost" shows the reason, readings pause, Switch to Steps works; a phone without ARCore shows the AR chip disabled, no crash | pending (partly emu-ok: AR chip disabled without ARCore, no crash; tracking needs phone) |
| 20 | P2 AR: ARCore supported but not installed: Start AR sends you to Play to install and returns | pending |
| 21 | P2 Steps: walk a 10 m straight line between two marked waypoints: corrected path ends on the second waypoint; learnt step length is plausible (0.5-0.9 m); raw path (dashed) visibly drifts | pending |
| 22 | P2 Steps: path error at 3+ intermediate tape marks after a walk with a turn, target under about 1 m; compare with and without a waypoint in the middle | pending |
| 23 | P2 Steps: stopping for about 1.5 s takes one reading automatically; it lands on the corrected path when the next waypoint is confirmed; no repeat while still | pending |
| 24 | P2 Steps: Activity recognition requested on first I'm here (Android 10+), reason shown; denying keeps Taps working; a phone without a step detector falls back to accelerometer peaks | pending |
| 25 | P3 editor: pinch-zoom and two-finger pan feel smooth on a phone; a corner can be grabbed and dragged accurately at several zoom levels; zoom buttons and Fit work | pending (partly emu-ok: zoom buttons and Fit; pinch/pan/corner drag need phone) |
| 26 | P3 photo picker: Choose photo opens the system picker without any storage permission prompt; the photo appears under the plan; rotated phone photos come out upright | pending |
| 27 | P3 backdrop scale: photograph a floor plan or a tape-measured room, set the scale with two taps and the real distance, then check a third known distance on the plan is within about 3% | pending |
| 28 | P3 backdrop privacy: after picking a photo, files are only under the app's private folder (`run-as` is blocked, so check that the photo is absent from a backup/transfer and from the gallery); Remove deletes it | pending |
| 29 | P3 flow on a real phone: draw 2 rooms, a door and a cabinet, survey with Steps or AR, see Results; "Stand here next" and the one-sided wall prompt make sense on a real walk | pending |
| 30 | P3 saved plans: New survey on this plan copies the rooms, door and photo; deleting the old survey keeps the new one's photo | pending (partly emu-ok: rooms copied; door and photo not verified) |
| 31 | P3 theme: no white flash starting the app in dark mode; adaptive icon looks right in the launcher (round, squircle, themed) | pending |
| 32 | P4 pairing: two phones (host + helper): scan the QR, both show the same 4 digits, host Approve, helper joins; a wrong code or wrong secret never joins; typing the code + 6 words works without a camera | pending |
| 33 | P4 BLE only: during a session both phones stay on the measured AP (check SSID/BSSID in Diagnose before and after joining); no Wi-Fi Direct or hotspot switch happens (confirms NON_DISRUPTIVE + low power works with P2P_STAR) | pending |
| 34 | P4 calibration: put two different phone models side by side for 30 s; offsets look plausible (a few dB, same sign when swapped) and the merged map has no step between the phones' areas | pending |
| 35 | P4 session stability: 30 min with 2-3 helpers (one anchor, roamers), screen off on a helper part of the time; no disconnects that are not recovered, sample counts match on host and helper | pending |
| 36 | P4 foreground service: notification appears while hosting/joined, tapping opens the app, Stop ends the session on every phone; Android 13+ notification permission denied still works; Android 14 location-type service starts only with location permission | pending |
| 37 | P4 Android versions: join flow on API 30 or older (location instead of Bluetooth permissions) and on 31+ (Nearby devices prompt with the reason) | pending |
| 38 | P4 roamer: GoHere target appears as the green ring and changes after a reading near it; AR, Steps and Taps all send readings to the host | pending |
| 39 | P5 Diagnose on a real phone: connected on 5 GHz and on 2.4 GHz; findings match what you know; "What ran" says ICMP ping or TCP connect; with mobile data on too, the router test still goes over Wi-Fi | pending |
| 40 | P5 Diagnose sticky roaming and band: with a 2-AP same-SSID network, standing next to AP B while joined to far AP A shows the sticky-roaming finding; on 2.4 GHz with strong 5 GHz it says so | pending |
| 41 | P5 gateway ping: on phones where `/system/bin/ping` is blocked or `-i 0.2` is refused, the TCP fallback produces numbers; loss and jitter are plausible next to a laptop ping | pending |
| 42 | P5 uncertainty: a real survey's "stand here next" ring goes to unmeasured areas, and the Uncertainty layer is about 0 at readings and grows away from them | pending |
| 43 | P5 interference and link speed: scan-based survey near a neighbour on the same channel shows a hotter Interference layer there; Link speed layer is in the right range (compare with Settings > Wi-Fi link speed at 3 spots) | pending |
| 44 | P5 heights (ARCore phone): readings at about 0.3, 1.0 and 1.7 m show the height selector and the three maps differ plausibly | pending |
| 45 | P5 recommendations: the suggested AP position and channel are sensible for a real flat; moving the AP there and surveying again improves the -67 dBm share | pending |
| 46 | P5 Networks: vendor names on known routers; a phone hotspot or your own phone's hotspot shows "Private address"; a moving hotspot gets the moving flag after a few scans; security hints on an open network and a WPS router | pending |
| 47 | P5 export: PDF opens in a viewer, maps and text readable, hidden addresses really absent (search the PDF for the router's MAC and name); with the switch off they are present; PNG and CSV open; Share sends only the chosen file; files are gone after 24 h | pending |
| 48 | P5 upgrade: install the previous build (Room v6) with saved surveys and over it this build (v7): surveys and readings survive, interference layer says nothing for old readings until re-surveyed | pending |
| 49 | P6 cloud live sign-in (blocked on the user's Firebase project, `CLOUD_SETUP.md`): with `app/google-services.json` in place, create an account, set the recovery passphrase, sign out and in again; wrong password and wrong passphrase give clear errors | pending |
| 50 | P6 two-phone sync: phone A saves a survey and taps Sync now; phone B signs in, enters the passphrase, Sync now: the survey (and with the switch on, its photo and the Diagnose history) appears; edit on B, sync both, newest edit wins; delete on A, sync both, it is gone on B; the Firebase console shows only ids, times and sizes and unreadable Storage objects | pending |
| 51 | P6 share link: Results > Share link, copy the link and open it on a phone with the app (chat apps may not make the custom-scheme link tappable; then open it from a notes app or a QR code); read-only view shows the plan and dots; a link with the part after # removed or changed says it cannot unlock | pending |
| 52 | P6 account deletion: Delete cloud data and account with the right password removes users/<uid> documents, Storage objects, shared copies and the auth user in the console; a wrong password changes nothing; surveys on the phone stay | pending |
| 53 | P6 background sync: turn on Sync automatically; with the phone on an unmetered network and charging the job runs (`Last sync` updates within about a day); off mobile data and when not charging it does not | pending |
| 54 | P6 upgrade: install the previous build (Room v7) with saved surveys, then this build (v8): surveys survive and sync (each gets a random id on upgrade) | pending |
| 55 | Photo align (Room v9): Plan step > Photo backdrop > Align photo: one finger drags the photo, a pinch scales it, a two-finger twist rotates it, the rooms never move; Done aligning, save the survey, reopen it: the photo sits where you left it; Reset position puts it back top-left unrotated | pending |
| 56 | Photo align upgrade: install the previous build (Room v8) with a survey that has a photo over this build (v9): the survey and photo survive, unmoved | pending |
| 57 | Flavours: install the offline APK on a phone: Settings says "Cloud not available in this build"; Diagnose runs and its router test produces numbers (offline keeps INTERNET for it). Install the cloud APK (with a google-services.json): same router test, plus cloud sign-in | emu-pass for the offline half (Settings says "Cloud not available in this build"; Diagnose router test gave 3 ms avg, ICMP ping, 0% loss); cloud APK half pending |
| 58 | Google sign-in (cloud APK, needs the Firebase project with Google enabled, this build's SHA-1 registered and a fresh google-services.json, `CLOUD_SETUP.md` 2b): Settings > Cloud > Sign in with Google shows the Google account sheet; choosing an account signs in and then asks for the recovery passphrase like an email account; cancelling the sheet says "Google sign-in cancelled" | pending |
| 59 | Google sign-in not configured: with a cloud APK built before the Google provider/SHA-1 steps, the button gives "Google sign-in is not set up in this build ..." and nothing else; a phone with no Google account says to add one; wrong SHA-1 (sheet closes with an error) gives "Google sign-in failed" | pending |
| 60 | Google account deletion: signed in with Google, Delete cloud data and account asks for the Google sheet (no password field), then removes users/<uid> data and the auth user in the console; the same email with email + password sign-in still asks for the password | pending |
