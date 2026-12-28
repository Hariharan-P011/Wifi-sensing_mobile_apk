# Functional review: Wi-Fi Sense 2.0.0-alpha01 (persona: Priya, 34, non-technical)

## 0. Evidence status (revised after on-screen pass)
First pass was code-only (emulator blocked by the launch permission dialog, which the wrapper cannot dismiss). Second pass was done on the emulator with permissions pre-granted: Networks, Diagnose, full Map flow (plan, router, 3 Taps readings, Results), export PDF, Settings. Screenshots: <session scratchpad>/review_func/ (s01..s33.png). Limits: emulator has 1 fake network at a perfect -50 dBm, so no real problem findings, no real signal differences, no AR; Steps mode, multi-phone, share link, photo backdrop and cloud not exercised. The first-run permission dialog was NOT seen (code-only). I did not open the Android share sheet.
Tags used below: [seen] on emulator, [confirmed] code and screen agree, [not reproduced], [code-only].

## 0.1 Status of first-pass findings
- Starts on Networks, not Diagnose: [seen] (s01). Networks copy "Nearby hotspots..." and "RECOMMENDED CHANNEL FOR YOUR HOTSPOT" with "Ch 1" shown immediately: [seen].
- "Hotspot" means router, confusing: [confirmed] (s16 "TAP WHERE THE HOTSPOT STANDS", "WHICH NETWORK IS THE HOTSPOT?"; s30 "This is my hotspot").
- Diagnose is one button, plain result: [seen] (s06/s07); works on first try. Fix text "move closer" and no-extender advice: [code-only] (emulator link was perfect so no problem finding appeared).
- "Serious" false alarm for router not answering: [code-only] (ICMP ping worked on emulator: "Router ICMP ping: 10 tries").
- Diagnose history/compare: [seen] only a one-line list (s07); no compare: [confirmed].
- Plan drawing needs manual walls/materials: [seen] (s08-s14). Works, but see on-screen bugs below.
- Only 3 readings unlock results: [seen] ("Readings: 0 / 3", "coverage map ready" s21).
- Results verdict over the whole plan, not office: [confirmed] (s27 "Overall: Excellent", "The whole room").
- Recommendations = move AP only; no extender advice: [seen] (s23) and worse than thought, see bug 2.
- Settings heavy cloud block: WRONG for this build. [seen] Settings is short and tidy; cloud shows "Cloud not available in this build" (s28). Remains true only for the cloud build [code-only]. Drone watch row is visible but low-key.
- "Join a session" on step 1: [seen] (s11), clutter confirmed; plus "Host a session" on every measuring screen (s22).
- Export: [seen] works, PDF created in ~6 s with a Share button (s33). "Hide network addresses" is ON by default and also drops the network name.
- First-run permission dialog w/o rationale: [code-only] plus the wrapper deadlock (seen in pass 1, not in pass 2).

## 0.2 New on-screen bugs and layout issues
1. [seen] **Scroll trap on the plan canvas.** A swipe that starts on the floor-plan canvas pans the plan instead of scrolling the page (s12: my page-scroll swipe moved the drawing down). In Wall mode the first tap even dropped a stray end-point outside the room (yellow dot, s12/s13) and the finished wall then overshot the room's top edge (s14). A user cannot scroll past the canvas except by starting the swipe on the chips below it.
2. [seen] **Nonsense recommendation:** "Move the access point to about (2.3, 2.3) m: predicted 100% of the area at -67 dBm or better, up from 100%." (s23). It recommends a move that gains nothing. Should say "no change needed" when gain is ~0.
3. [seen] **Results rating inflated by 3 identical readings:** all readings -50 +/-0.0 at three different spots (emulator doesn't move) -> "Overall: Excellent", "Strongest -35 dBm" (stronger than any reading), map shows a yellow hot-spot around the router and weaker far corner (s26/s27). With Taps mode the app has no way to notice the user didn't actually move, and it shows model extrapolation as if measured.
4. [seen] **Wall label "0 dB"** on a brick wall in orange on red (s21/s26): reads as "this wall blocks nothing". No legend for wall colour/material; no plan dimensions in the plan editor (room size 5.6 x 4.8 m appears only on step 2, s16) and the wall overshoot enlarged the plan bounds (dark band above the room in every later map).
5. [seen] **Instruction text is far from the canvas.** On the Plan step the hint "Tap one end of the wall." and the Next button sit below the 900 px canvas and the material chips, off screen while drawing (s11/s15). The hint stays "Tap one end of the wall." after a wall is finished.
6. [seen] **Stage change keeps the old scroll position.** Tapping "Done: see results" lands in the middle of the Results page (Coverage summary/Model), not at the map; the Hotspot and Measure pages also open scrolled so the numbered stepper is half off screen (s16, s18). Results hides the verdict below a 1000 px map.
7. [seen] **Measure step is overloaded:** mode chips (AR unavailable / Steps / Taps), an amber tip + "Got it", 3-step instructions, map, "Show values", four buttons, Host a session, New survey. Default mode on a phone without ARCore is Steps (the harder one); Taps is the easy one and is the 3rd chip (s18).
8. [seen] **Minor visual:** label/value rows in "What was measured" and "Model" are baseline-misaligned (small grey label sits higher than the bold value, s07/s27). "1 access points", "1 networks", "1 open network(s)" plural slips (s01, s07, s30). "Start survey" is greyed with no reason shown until both a spot and a network are chosen (s16). In Networks the "This is my hotspot" button looks the same filled, with a tick, whether selected or not, so the state is unclear (s30). The channel chart is a large empty box when congestion is 0 (s30). Auto-scan is duplicated in Networks and Settings.
9. [seen] **BACK key quirk:** pressing Back on the Diagnose tab goes to Networks (the start tab) instead of leaving the app; my first run of Diagnose was lost this way (s04).
10. [seen, positive] Diagnose result, severity colours, step-by-step Map stepper, the "least certain spot" next-reading suggestion (green ring), heat-map legend, "Hide addresses" default, and the PDF flow all work and are readable. Text sizes and contrast are fine; touch targets are large.

## 1. Verdict
- (Revised) After the on-screen pass this still holds.
- Priya would **not** get a clear answer to "why do my calls freeze in the office and what do I buy/move?". The app can say "weak signal, move closer" but never "put an extender at X" or "your router is the problem".
- She would reach a Diagnose result in about 1 minute if she finds the tab, but the Map survey (draw flat, walls, place router, walk) is far over her 30 min / low-tech budget, and its output is dBm and coordinates.
- She would probably keep the app for one more try, then uninstall. Value is high for a hobbyist, low for her.

## 2. Journey log (first pass, code-inferred; see 0.1 for what the screen confirmed)
| # | Step | Expected | What happens (code) | Friction | Evidence |
|-|-|-|-|-|-|
| 1 | Launch | Welcome / what do I tap | Permission dialog straight away, no explanation of why Location is needed (app asks for ~15 manifest permissions incl. Bluetooth, camera, activity recognition, notifications; runtime ask is Wi-Fi/location set) | major | MainActivity.kt:38, WifiScanner.kt:187 |
| 2 | First screen | The "fix my Wi-Fi" screen | App **starts on Networks** (a list of neighbours' APs), not Diagnose. Title/blurb says "Nearby hotspots, channel congestion..." | major | WifiSenseApp.kt:75 (`startDestination = Networks`) |
| 3 | Find where to start | Obvious primary action | Four tabs with no onboarding. "Diagnose" icon is a heart-monitor; nothing says "start here" | major | WifiSenseApp.kt:44-47 |
| 4 | Diagnose in the office | Press one button, get plain answer | Good: one button, "takes about 8 seconds", findings ranked worst first with "What to do". But results lead with "Weak signal (-72 dBm)" and the fix is "Move closer, open a door, or add an access point nearer this spot" - she can't move her router or her desk | major | DiagnoseScreen.kt:44-50, Diagnosis.kt (WEAK_DBM -70) |
| 5 | Compare rooms | See living room vs office | Only a flat "Earlier checks" list of one-line summaries; no side-by-side, no "office is 25 dB worse than next to the router" | major | DiagnoseScreen.kt:57-71 |
| 6 | Map: draw the flat | Photo/quick room | Must draw rectangles/polygons, then walls with material, obstacles, doors by hand; default wall materials unknown to her ("brick" is a chip but she must draw each wall). Cannot proceed without a >= 1x1 m shape | blocker for non-technical | PlanEditorUi.kt:120-125, MapViewModel.kt:277 |
| 7 | Place "the hotspot" | Place my router | Step is called **Hotspot**. To her a hotspot is phone tethering. She must pick the router from a list of BSSIDs with dBm; "Tip: the network you are connected to gives most reliable readings" | major | HeatmapScreen.kt:256, 280-282 |
| 8 | Take readings | Walk and tap | Three modes (AR / Steps / Taps) with chips; steps need "I'm here" at known spots; AR needs alignment at two points. Only 3 readings needed to unlock results (low for a 9x7 m flat, 2 brick walls) | major | PositioningPanel.kt, HeatmapScreen.kt:317, HeatmapModel.kt:85 |
| 9 | Read results | "Office: bad, because..., do X" | "Overall: Patchy", % of area above -67/-70/-80 dBm, "Weakest spot -78 dBm at (6.2, 5.1) m", layers: Uncertainty, Interference, Link speed, Best AP. Verdict is for the whole drawn plan, not her office | major | HeatmapScreen.kt:386-398, HeatmapModel.kt:150-166 |
| 10 | "What should I do?" | Move router / buy extender, where | Recommendations: "Move the access point to about (x, y) m" (assumes she can move an ISP router; cabled at the door) and channel/band notes. **No "put an extender at (x, y)" and no cost/benefit**. Coverage "POOR" advice says "add an access point / repeater" with no location | blocker for her goal | Recommendations.kt:22-23, HeatmapModel.kt:164 |
| 11 | Networks | Understand neighbours | Channel recommendation "Ch 6, Low congestion 18/100" is clear. "This is my hotspot" again means the router. Security hints (WPS, WEP, look-alikes) are scary and generic. "Possibly a moving or temporary access point" is odd for a flat | minor/major | NetworksScreen.kt:83-128, 152 |
| 12 | Settings | Few switches | Auto scan, Drone watch (experimental), cloud sign-in/backup/encryption passphrase, About. Drone watch is irrelevant and off-putting; cloud block is heavy (passphrase, Google sign-in) | minor | SettingsScreen.kt:44-53 |
| 13 | Export/share | Send to ISP / partner | PDF/PNG/CSV via ExportPanel with "Hide network addresses" and BSSID warnings; share link only if cloud set up. Sensible but PDF is full of dBm/RMSE. Cloud link feature invisible unless cloud build | minor | ExportPanel.kt:38-60, ShareUi.kt:40 |
| 14 | Multi-phone | Would she? | No. Needs a second phone, Bluetooth permissions, QR/6 words. Panel is on step 1 of every survey ("Join a session"), adding noise for single-phone users | minor | HeatmapScreen.kt:171-175, 321-329 |

## 3. Feature-by-feature critique
**Diagnose (best feature).** Single button, plain-language findings, severity word (Serious / Fix this / Note / OK), measures link speed, router round trip, packet loss, jitter, channel load, sticky roaming, band choice. Rules look sensible. Weaknesses:
- Advice defaults to "move closer", which is the user's problem, not the fix. Missing: "your router is in the far corner of the flat; moving it to X or adding an extender at Y would help" and a Wi-Fi vs ISP distinction beyond the last "probably beyond your router" line.
- Measures only the router hop (local), never real internet throughput or video-call quality. Priya's complaint is calls freezing; the app can't say "your upload is bad" and doesn't claim to except in one sentence at the end.
- "Router test did not run" and "The router does not answer" (Serious) can be false alarms where ICMP/TCP is blocked (code admits it). A scary red "Serious" for a false alarm erodes trust.
- Thresholds (-67 fair, -70 weak, -80 very weak) are fine, but shown as bare dBm; no "bars".
- Single spot, 8 s: results will vary run to run; no "run 3 times" guidance. History not comparable.
**Map survey.** Technically strong (wall-aware model, uncertainty, leave-one-out error) but built for a surveyor. For Priya the effort-to-answer ratio is poor; accuracy claims ("Error at readings RMSE 3.2 dB", "Leave-one-out") aren't comprehensible, and 3 readings is a thin basis for the shown precision. The heatmap is of the whole plan; no "my office" region/pin. Positioning accuracy untested on real hardware (HANDOVER.md "Not yet tested": AR, step-walk, two-phone, photo align).
**Recommendations.** Only "move the existing AP" is simulated. There is no "where would an extender or mesh node help" which is exactly her question. Placement output is raw metres (x, y), not "toward the living-room/office wall".
**Networks.** Useful for a tinkerer; the channel score is explained as "estimate, not airtime" (honest). For Priya the actionable bit (change channel) needs router admin access she won't have on an ISP router.
**Trust.** Positive: estimates labelled as estimates, uncertainty layer, "Hints only". Negative: the app asserts coverage percentages and "Overall: Good/Patchy" off ~3-10 readings and typed wall materials; "Excellent" for p70>=90% is generous; she can't tell whether to believe -67 vs -70 gate.
**Missing features she'd expect:** a guided first-run ("Where is the problem? Where is your router?"); a plain summary sentence with a recommendation tier (change nothing / move router / add extender / call ISP); a room-to-room comparison; a speed/latency-to-internet test; bars instead of dBm; extender placement; "copy this to send to my ISP" in plain words.

## 4. Jargon she would not understand
dBm; RSSI (not shown but "Signal"); hotspot (means router here); AP / access point; BSSID / "network addresses"; band / 2.4 GHz / 5 GHz / 6 GHz; channel, channel width (MHz), "overlapping APs", congestion score /100; link speed, Tx/Rx, PHY; Wi-Fi 5/6 and spatial streams, "short guard interval"; round trip, packet loss, jitter, ICMP, TCP connect, captive portal, "Android's check"; sticky roaming; 802.11k/v/r; band steering; path-loss exponent (n), P0, RMSE, leave-one-out, uncertainty ("one standard deviation"), kriging; prior (walls "prior"); drone watch; OUI/vendor; "model fits weakly"; mesh/Nearby Connections; AR "tracking"; PBKDF2/passphrase (cloud); WPS, WEP, TKIP, look-alike.

## 5. Bugs found in the first (code) pass; on-screen bugs are in 0.2
1. **First-run deadlock for automation / possibly users on slow dialogs:** app launches the permission request immediately at start (MainActivity.kt:38) with no rationale screen; with the cleared app, tools/phone.sh refused all actions for 8+ attempts. Repro: `phone.sh emu clear`, `start`, `screenshot`.
2. **Start destination is Networks**, while the redesign plan/HANDOVER names Diagnose first and Diagnose is the headline feature (WifiSenseApp.kt:75). Probably intentional carry-over; still contradicts "Diagnose" as the entry.
3. Diagnose can show "Serious" for gateway no-reply that the code itself says may be a false alarm (Diagnosis.kt, gateway.received == 0 branch).
4. Coverage "advice" for POOR/PATCHY refers to "the hotspot" and room coordinates; says "Move the hotspot toward the centre" even when the AP is an ISP router she cannot reposition.
5. Results verdict is computed over the whole plan bounds (HeatmapModel.summarize) including hallway/bathroom, so the office's problem can be diluted into "Good".
6. "Join a session" shown on the very first survey step for single-phone users (clutter, not a crash).
(No crash recorded in logcat access; `crash` returned a stale AndroidRuntime trace from 03:31 which I did not investigate.)

## 6. Top 10 recommendations (impact vs effort)
1. Open on Diagnose (or a first-run card: "Check Wi-Fi where I am") - high impact, trivial effort.
2. Add a plain verdict banner at top of Diagnose and Results: one sentence + one action tier (move router / add extender here / change setting / call ISP). High / medium.
3. Replace "hotspot" with "router" everywhere (Networks, Map step 2, hints). High / low.
4. Show "bars/Good/Weak" with dBm in small print; hide RMSE/LOO/P0/n behind an "Advanced" toggle. High / low.
5. Add extender/mesh placement recommendation (reuse the existing AP-move simulation to test a second AP). High / medium-high.
6. Permission rationale screen before the system dialogs; ask only Location+Nearby up front, camera/activity when needed. Medium / low.
7. "Quick survey" path: type room sizes (or skip walls), 3-reading guided taps, label the office; compare per-room results. High / medium.
8. Compare Diagnose checks (living room vs office) in one view with a delta. Medium / low-medium.
9. Soften false-alarm findings ("router does not answer" -> "could not test; some routers ignore ping") and reduce severity. Medium / low.
10. Hide drone watch, cloud, multi-phone behind an "Advanced/Experimental" area; remove "Join a session" from step 1. Low-medium / low.

### Added after on-screen pass
11. Fix the plan canvas scroll trap (pan only with two fingers or in Select mode) and keep the hint + Next button visible. High / low-medium.
12. Say "no change needed" instead of a move with 0% gain; flag identical readings ("all readings equal, did you move?"). Medium / low.
13. Scroll to top on each stage change; make Taps the default when AR is unavailable. Medium / trivial.
