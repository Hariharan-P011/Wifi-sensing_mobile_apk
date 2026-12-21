# Wi-Fi Sense 2.1.0-alpha01 plan ("answer first, depth on demand")

Built on `feature/redesign` after tag `v2.0.0-alpha01`. Source: two user reviews (a non-technical user with a real
problem; an everyday-user UI/UX critique). Release report at the end: `docs/releases/2.1.0-alpha01.md`.

## Principle: the 3D-slicer model
One app for beginners and pros on the same data (like PrusaSlicer / Cura): what changes per mode is **visibility**,
never the data. Switching mode loses nothing. The result (verdict + map) is always on screen.

| Mode | Shows |
|-|-|
| **Simple** (default for new installs) | Verdict, one action, bars + Excellent/Good/OK/Weak/Bad, 3 map layers, presets |
| **Advanced** | + dBm values, all map layers, channel table, router list with BSSIDs, accuracy slider detail |
| **Expert** | + model card (RMSE, P0, n, leave-one-out), editable wall losses, raw readings + CSV export, multi-phone session, drone watch |

Mode lives in Settings (and a quick switch in the Map overflow), is **remembered across launches** (DataStore/prefs).

## User decisions (2026-12-21)
- Scope: all of A, B, C, D, E below + the slicer ideas (3 modes, survey presets + accuracy slider, "?" explainer on every term, changed-from-default dots + settings search).
- Surveyed device is called **"router"** in user text (code names unchanged; Advanced/Expert also say "access point").
- Real Room migration **v9 -> v10** (room names, room "important" flag, Diagnose signal as a number).
- Extender advice: **extender + wired mesh + move router**; ask once "Can your router move?" / "Can you run a cable?".
- AI: **provision only**: an `Advisor` seam in `:core` that the action ladder uses (default = rule-based); documented in future scope. No AI, no network.
- Version **2.1.0-alpha01**, versionCode 4.
- Choices nobody asked about: take the sensible default, add it to "Review later" at the end of this file.

## Stages (one Sonnet agent each, in order; each stage: tests + goldens + emulator check + commit/push per item)

### S1 Bugs + quick wins + mode foundation
- A1 Placement advice: recommend a move only if good-area share rises >= 5 points (or weak area shrinks); otherwise "No change needed" (`core/.../recommend/Recommendations.kt`, `moved` currently true on +1 dB mean). Test.
- A2 Start tab Diagnose; Back on another tab -> Diagnose; Back on Diagnose exits.
- A3 Plan canvas: page scroll not hijacked (canvas consumes gestures only for active draw tools / multi-touch); discard walls < 0.2 m.
- A4 Broken glyph in the uncertainty legend. A5 colour-blind-safe ramps (viridis-like) for interference / link speed; values next to dots in shared view. A6 contentDescriptions on icon buttons/chips/charts. A7 plurals, selected state on "This is my router", each step opens at top, "Create account" contrast, confirm "Stop session".
- Mode foundation: `UiMode {SIMPLE, ADVANCED, EXPERT}` persisted; `LocalUiMode` composition local; helper to show/hide by level; Settings: mode picker, search box, changed-from-default dot + "Reset" per setting; reusable `Explain("term")` "?" component with a glossary map (one plain sentence per term) in `:core` (pure, testable).

### S2 Advice engine (`:core`, unit-tested) + Advisor seam
- `Advisor` interface: input = facts (survey fit, per-room coverage, diagnose results, user answers: router movable?, cable possible?, important rooms); output = ranked `Action`s with plain verdict, why, and expected effect. Default `RuleAdvisor`. Document how an AI advisor would plug in.
- Action ladder: 1 setting (channel/band; "check your internet plan" when link good but internet slow) -> 2 move router (only if movable) -> 3 add extender (spot must get >= -65 dBm from the router; coverage = max(router, extender) via `WallFit.predict`) or wired mesh node (no backhaul constraint) -> 4 internet line/ISP -> "No change needed".
- Score = weak-area reduction, important rooms weighted x3. Honest note: extenders on the same band roughly halve throughput; wired mesh does not.
- Tests: synthetic flat, extender lands between router and dead room (never in it); wired mesh can go in the dead room; no action when all Good.

### S3 Answer-first UI + migration v10
- Wording "hotspot" -> "router" in all user text. Signal as bars + words in Simple; numbers in Advanced+.
- Result cards (Diagnose and Map results): verdict line -> top action -> "why" (existing `WeakAreaCause`) -> Details (Advanced+).
- Room migration v9 -> v10: room name, room important flag, Diagnose RSSI as number. Export schema, migration test.
- Diagnose room comparison grouped by place label ("Office: Weak (2 checks), Living room: Good").
- First-run card on Diagnose (what the app does, why location is needed, nothing leaves the phone) before the permission prompt.
- Host/Join session -> Expert mode, in the Map overflow menu.

### S4 Quick map + presets
- Survey presets: Quick check (1 room, 5 readings), Whole home (typed rooms, ~1 reading per 4 m2), Pro survey (drawn plan, walls, all layers, Steps/AR). Accuracy slider quick/normal/thorough (reading count + samples per reading); changed-from-default dot.
- Quick rooms: "Add room: name + width x length", auto-placed side by side, draggable; drawing tools remain (Advanced+ or Pro preset).
- Sticky bottom bar Back/Next with the step hint; tappable stepper; system Back = previous step. Taps default without AR; Steps = "Walk mode (beta)".
- Results: 3 main layers (Signal, Best router, Problem spots) + "More layers" (Advanced+); model card Expert.
- Confidence gate: "Rough estimate" until >= 8 readings over >= 60% of rooms; warn on near-identical readings; unlearned walls say "not learned yet" (not "0 dB").
- Per-room verdict on the map and in results; "important room" star per room (feeds S2 weighting).

### S5 Accessibility + polish + release
- Font scale 1.5x/2x screenshot tests without clipping; touch targets >= 48 dp; TalkBack order on results; heat-label contrast in dark mode.
- Version 2.1.0-alpha01 / versionCode 4; docs (HANDOVER, DEVELOPING, DEVICE_CHECKS new rows, PRIVACY unchanged unless needed).

## Future scope: AI integration (provision only, not built)
`Advisor` seam (S2) takes plain facts and returns ranked actions + explanations. A later `AiAdvisor` could: explain results conversationally, answer "why is my office slow?", or tailor advice to the router model. Constraints to keep: opt-in, Expert/Settings switch, works offline without it, only summarised facts leave the phone (no SSIDs/BSSIDs/locations unless the user agrees), on-device model preferred. Not in any build yet.

How it plugs in (code seam: `core/.../recommend/Advisor.kt`): an `AiAdvisor : Advisor` receives the same `AdviceFacts` (plan, router position, fitted model, per-room coverage, diagnose facts, user answers, room names/important rooms) and returns the same ranked `List<Action>` (kind, title, why, effect, position, note). `MapViewModel` takes an `advisor: Advisor` constructor argument (default `RuleAdvisor`), so switching is one line plus a Settings toggle. Suggested wiring: run `RuleAdvisor` first (always available, offline), then, only if the user opted in and a network/on-device model is present, ask the AI advisor to re-rank or rephrase those actions; on any failure show the rule result. Send only a summary of the facts (rounded coverage percentages per room, wall materials and losses, router/extender candidate coordinates relative to the plan) and never SSIDs, BSSIDs or addresses unless the user agrees.

## Review later (defaults taken during the build)
(agents append here)
- S1 A1: "move the router" is advised only when the good-area (-67 dBm) share rises by >= 5 points (`Recommendations.MIN_GAIN_PCT`); the "or weak area shrinks" alternative was not added (it would need a weak-area measure and the good-share rule already covers it).
- S1 A2: Back from any tab returns to Diagnose (the start tab); Back on Diagnose exits. Nested screens (Drone watch, session screens) still go back one level first.
- S1 A3: a one-finger drag on the plan canvas that no draw tool claims now scrolls the page (it no longer pans the plan); panning/zooming the plan needs two fingers or the zoom buttons. Wall slivers under 0.2 m (left beside a door cut) are dropped in `Plan.derivedWalls`.
- S1 A5: all heat layers use one viridis-like ramp, bright = good (signal, interference clear, fast link, low uncertainty); shared-view dots use the signal ramp plus the dBm value.
- S1 A7: "Create account" is a filled tonal button (it was an outlined button that looked disabled); "Stop session" asks to confirm; every survey step opens scrolled to the top.
- S1 modes: Mode is shown in Settings only (the quick switch in the Map overflow comes with S3/S4); existing alpha users also start in Simple because nothing is stored yet. Drone watch is hidden below Expert (it is still reachable by Settings search once in Expert). Settings search covers the settings visible in the current mode. Reset exists on Mode (default Simple) and Auto scan (default off); Cloud settings have no changed-dot yet.
- S1 "?" explainers: placed on BSSID, channel congestion and the model card rows (P0, path-loss exponent, RMSE, leave-one-out); the rest of the UI is for S3/S4. Glossary term check lives in `app/src/test/.../GlossaryUsageTest.kt` (scans `Explain("..")`, `LabelWithExplain(.., "..")` and `term = ".."`).
- S1 visibility already applied: model card (Results) = Expert; vendor, BSSID and capabilities lines in the Networks list = Advanced+.
- S2 ladder: ISP_LINE (Wi-Fi fine, internet check failing) is ranked first, not 4th: when it applies, moving or adding devices cannot help. "Internet slow" is not detected (Diagnose has no throughput number), only "no internet".
- S2 channel SETTING is offered only when the router's current channel is known and a quieter one is >= 10 congestion points better (same rule as Diagnose); band advice reuses `Recommendations.bandAdvice`. Their `why` text still says "hotspot" (comes from `CongestionAnalyzer`/`Recommendations`; S3 wording sweep).
- S2 MOVE_ROUTER reuses `Recommendations.placement` unchanged, so its pick is not weighted by important rooms (the extender/mesh picks are). Extender/mesh are computed against the router's current position, not the moved one, and are skipped when the move alone leaves <= 5% weak area.
- S2 thresholds: weak = below -67 dBm; "Good" overall when <= 5% (weighted) weak; an extender/mesh spot must remove >= 5% of the weighted weak area; room verdict Good >= 90% good cells, Partly weak >= 60%, else Weak (`RoomVerdict`). Extender and mesh are assumed to radiate like the router.
- S2 wiring: Results "Recommendations" panel shows the top action (title, why, note) first; the old channel/band text stays below (duplicates a channel top action until S3 restyles). Without advice (no model yet) the old position text shows. Diagnose facts and user answers are not passed yet (unknown).
- S3 signal words: Excellent >= -50, Good >= -67, OK -68..-69 (a narrow band, because the app's "weak" line is -70), Weak > -80, Bad <= -80 (`SignalQuality`, 1-5 bars). Core texts (placement, band, weak-area, Diagnose titles) no longer contain dBm numbers; Diagnose titles also dropped ms and the channel score. Numbers appear in Advanced+ (Details, map labels, lists).
- S3 wording: "hotspot" -> "router" everywhere visible; other networks are "networks"; Sticky roaming says "another router or mesh unit". Drone watch text and the export report line "Access point:" (BSSID) keep "access point".
- S3 Results: Simple = result card (verdict, top action, per-room before/after, weakest-spot why) + map + two questions; Advanced adds layers, height chips, "Show values", wall dB labels and the Details expander (coverage numbers, other options, channel and band without repeating the top action); Expert adds the model card. Export and Share panels stay visible in every mode (not specified).
- S3 ask-once answers are stored per survey (surveys.routerMovable / cablePossible, nullable) and are not synced to the cloud (a synced update keeps this phone's answers). A question appears only when the advice depends on it and stays visible after answering (tap the chosen chip again to clear).
- S3 room names / important flag live on `PlanRoom` (plan_shapes.name, plan_shapes.important) and are not in the cloud bundle, so a cloud update of a survey drops them. `MapViewModel.renameRoom(index, name)` / `setRoomImportant(index, flag)` exist; there is no UI yet (S4).
- S3 Diagnose numbers (rssi, band, link, router ms, loss, internet) are stored per run; the advice uses the newest run on the same SSID (runs keep no BSSID). Old runs have no numbers, so they never trigger the ISP advice. Place comparison: group by label (case/space-insensitive, blank = "No place named"); a group's verdict is its newest check (signal word, or worst finding for old runs).
- S3 first-run card: shown on Diagnose until its button is pressed (also for existing installs, even if the permission is already granted); the launch-time permission request now waits for it. Flag: `UiSettings.introSeen`.
- S3 Map overflow menu: mode quick switch for everyone; "Survey with several phones" (Host/Join) only in Expert, plus "Open the session" in any mode while a session runs. The Join/Host panels were removed from the plan and measure steps.
- S4 presets: default preset is Whole home (not Quick check); presets and the accuracy slider live in memory per survey (not saved, not remembered across surveys), so no DB change. Pro survey switches to AR when the phone supports it, otherwise leaves the positioning mode alone (Taps is the default without AR; Steps is labelled "Walk mode (beta)"). Accuracy sets the target reading count (x0.6 / x1 / x1.6, never below 5; Quick check 5, Whole home area/4 m2 within 8..30, Pro area/3 m2 within 12..40) and the samples per reading (3 / 5 / 8; only the connected-link reading averages samples, a scan reading is always one).
- S4 quick check results are "Rough estimate" by design at the normal accuracy (5 readings < the gate's 8). Gate: rough until >= 8 readings and readings in >= 60% of rooms; near-identical = spread < 2 dB over >= 5 readings.
- S4 quick rooms: rows with a name field, star and delete replace the "tap a room -> sheet" idea (more reachable, testable); pressing and holding a room on the small canvas, then dragging, moves it (a plain swipe over it still scrolls the page; found on the emulator: a plain drag moved rooms while scrolling), snaps to neighbours' edges within 0.4 m and refuses moves onto another room. Rooms wrap to a new row past 12 m. Shared edges are drywall; a neighbour's corner on an edge becomes an extra vertex of that room so a wall between rooms of different size is counted once (not twice). Drawn rooms get the same name/star via Results (star toggle per room). Names are not renamed after Results except by the plan step.
- S4 "More layers" is an inline expandable row of chips (Advanced+), not a bottom sheet (a sheet cannot be checked with the golden tests or the wrapper); it opens by default for the Pro preset. Results layers for everyone: Signal, Best router (only when other routers were heard), Problem spots (below -67 dBm amber, below -80 red, new). Interference, link speed, uncertainty and other routers are in More layers.
- S4 Back/Next: Back and Next buttons moved from the step bodies into one sticky bar; at the first step Back is disabled (system Back leaves the Map tab); at Results the buttons are "Add readings" and "New survey". Going Back then Next keeps the readings when the router spot and network are unchanged; changing them clears the readings (the bar says so first).
- S4 "not learned yet" labels only walls with plan on both sides (rooms' shared walls, free walls) and no readings on both sides; outer walls stay unlabelled. Labels are clamped inside the map.
- S4 cloud: room names, stars and the ask-once answers now travel in the bundle (optional fields, old bundles decode, names over 80 characters are rejected); an incoming bundle without answers keeps this phone's answers. This replaces the S3 note that answers are not synced.
- S4 Results shows "Coverage: Good" from the dBm share while an important room can still be Weak (the room list and the action say so); the headline is not yet room-aware (S5 or later).
- S5 headline: "Coverage: Good except Office" (amber) when the share-of-area verdict is Excellent/Good but a room is Weak or Partly weak (`recommend/Headline.kt`, tested); Patchy/Poor and single-room plans keep the plain headline. This replaces the S4 note about the headline not being room-aware. The bar hint names Weak, Partly weak or "No room needs attention" to match.
- S5 plain wording: action titles are "Add an extender in the Office, at the marked spot" (no coordinates; "near the door to ..." was not built); coordinates move to Advanced+ ("Spot on the plan: (x, y) m") and the weakest-spot line is plain in Simple ("Weakest spot, in the Office: mostly distance, plus a brick wall.") with the numbers version from Advanced. Export report text keeps the numbers.
- S5 recommended spot: pink diamond with label (Extender, Mesh unit, Router here) plus a legend line, on every Results layer and mode, for the top action only.
- S5 map labels: chips with a dark background on every label (readings, Router, next, walls), wall labels centred on the wall and skipped when they would overlap another label or a room chip. "not learned yet" is therefore sometimes hidden on crowded plans.
- S5 large text: Back/Next stack full width and the stepper shows "Step n of 4: name" instead of four labels from font scale 1.3; the add-room fields go one per line; canvas text follows the font size only up to 1.3x so the fixed-size map keeps its labels.
- S5 non-gesture room moving: a "Move <room> with buttons" row (Left/Right/Up/Down, 0.5 m steps, same snapping and refusal rules as dragging, a blocked move does nothing and says nothing) plus TalkBack custom actions on each room's name field. The Results map is not draggable, so it has no move actions; its description lists the room verdicts and the recommended spot.
- S5 touch targets: the "?" explainer is now a 48 dp button (icon still 18 dp). `AccessibilityTest` audits every clickable node (Results in all modes, quick rooms, Diagnose, Settings, step bar).
- S5 disabled Back on the first step is hidden instead of greyed (the bar shows only Next). TalkBack order on the result card: headline (traversal index first), then action, why, rooms, questions; "Your result" is one traversal group.
- S5 small copy changes for large text: Diagnose label "Where are you?" with "Optional, e.g. kitchen" under it; Settings search label "Search"; quick-room size moved under the name field.
