# Wi-Fi Sense 2.0.0-alpha01: UI/UX review (persona: Arjun, 27)

Method: I viewed about 40 of the 69 screenshots in `app/screenshots/` (S/ below; the dark and light twins of each screen are near-identical, so I sampled one or both), 6 of the 28 emulator shots (E/NN = `emuchecks/NN.png`), `vivo_map.png` and `vivo_settings.png`. I also read the `ui/` source (paths relative to `HariHaran-Wifi-App-redesign/app/src/main/java/com/example/wifisensemobile/ui/`). No device used. I did not view: cloud-delete, cloud-signed-in, mesh-host-calibration-dark, mesh-join-form, positioning-ar-light, plan-backdrop-aligned, export-panel-dark, most dark variants, and 22 emulator shots. TalkBack and large-font behaviour are inferred from code, marked "(inferred)". Contrast ratios are my eyeball estimates, not measured.

Severity: **M** major, **m** minor, **p** polish.

## 1. Verdict
- First impression: clean, calm, modern Material 3. Diagnose and the survey heatmap look like a real product. But the app opens on a data-heavy Networks tab, and the Map tab is a CAD-style wizard with about 10 panels and jargon (P0, RMSE, leave-one-out).
- Diagnose ("Why is my Wi-Fi slow here?") is the one screen a normal user wants, and it is good. The rest feels like an engineer's tool.
- Would Arjun recommend it? To a tinkerer friend, yes. To a normal friend, not yet: the map flow has no quick start or onboarding, results are a very long scroll, and Settings/Drone/Cloud/Share are muddled. Alpha polish, strong core idea.

## 2. Screen-by-screen critique

### Diagnose (S/diagnose-light, diagnose-dark; DiagnoseScreen.kt)
- Good: one primary button, findings ranked "worst first", each with cause and "What to do". Best copy in the app.
- **M** It is the 1st tab but the app starts on Networks (`WifiSenseApp.kt`, `NavHost(nav, startDestination = Destination.Networks.route)`). The headline feature is not the landing screen, and tab order contradicts the start tab.
- **m** The two-line headline plus subtitle uses about 20% of the first screen, and the optional "Where are you?" field sits above the action button. Put the button first or collapse the field.
- **m** Severity labels "SERIOUS" and "FIX THIS" (`severityWord`, DiagnoseScreen.kt:32) are odd as a scale: "fix this" sounds as urgent as "serious". They are 12sp caps, colour plus word only, no icon.
- **p** "What to do:" is repeated per card in teal, the same colour as the primary button, so it reads like a link.
- **m** "Earlier checks" Delete (`:57`+) has no confirm or undo.
- The running state (progress bar, `:50`) appears in none of the screenshots I saw; check it is visible near the thumb.

### Networks (S/networks-light/dark, networks-details-light, E/01; NetworksScreen.kt)
- **M** Too much stacked before the list the user came for: scan card, band chips, recommendation, chart, "Security and oddities", then networks. The list starts about 2 screens down (S/networks-details-light is 3000px tall).
- **m** The Recommended card repeats itself: "Ch 11 / Low congestion / 16/100 • 1 overlapping AP(s)" and then "Set your hotspot to channel 11 (low congestion, 1 overlapping AP)."
- **M** "Recommended channel for YOUR HOTSPOT" and the "This is my hotspot" button are ambiguous: Android users read "hotspot" as phone tethering. The user wants "best channel for my router".
- **m** The auto-scan row is cramped (description wraps against the switch: "...4 scans per 2 / minutes.") and the same switch exists in Settings under a different name.
- **m** The chart has no y-axis, no values and no legend when data exists. The "Green = quiet" explanation only shows in the empty state (S/networks-details-light). Green/amber only.
- **p** The selected-channel marker is a 6x3dp underline (`NetworksScreen.kt:177`).
- **m** Cards show BSSID and raw capability flags `[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS]` at the same weight as the name. Two networks called "HomeNet" are distinguishable only by dBm/vendor, and the open one is flagged only by a small red hint at the card bottom.
- **p** Sloppy plurals: "1 access points" (E/01), "AP(s)", "network(s)", "look-alike(s)", "reading(s)".

### Map, Plan step (S/step-plan-light, plan-editor-*, plan-backdrop-*, E/05, E/10, E/15, E/20, vivo_map; HeatmapScreen.kt:155, PlanEditorUi.kt)
- **M** Empty state is a blank dark grid with no hint (E/05, vivo_map). The user must pick one of 6 tools and 6 materials and draw. Instructions only appear after choosing a tool (`PlanEditorUi.kt:241`). There is no "enter width x length" shortcut, so a simple room costs many taps.
- **M** The primary button "Next: place the hotspot" is below the fold: 3 rows of tool chips, an icon row, a 340dp canvas (`PlanEditorUi.kt:141`) and 2 rows of materials come first (E/10 shows the button only after scrolling). Make it a sticky bottom bar.
- **M** The canvas is dark in light theme (S/step-plan-light): a heavy black slab in a pale UI. It looks like a different app.
- **m** Chip rows wrap differently per device (S/step-plan-light 2+2+2, vivo 3+3 with a lone "Door"), so they look ragged.
- **m** The unlabeled icon toolbar (undo, redo, delete, zoom in/out, fit): disabled icons are very faint grey, and delete is styled like the neutral actions.
- **M** "Material for new shapes" vs "Material of the selected shape" (S/step-plan-light vs plan-editor-light) swap meaning with selection, and the highlighted chip changes (Brick vs Metal). Confusing.
- **m** Hint "Drag a corner to move it, or press Delete." (S/plan-editor-light): there is no Delete key on a phone.
- **m** The photo-backdrop card (5 buttons: Choose photo, Set scale, Align photo, Reset position, Remove; `HeatmapScreen.kt:204-212`) and "Join a session" (E/15) sit between the plan and the saved surveys. Both are rare actions and neither belongs in "plan your room".
- **m** Saved surveys are at the very bottom (E/15), named by timestamp ("Room 5.9 x 4.3 m, 21 Dec 03:40"), not renamable. "Delete" is a TextButton next to Open with no confirm (`:187`).

### Map, Hotspot step (S/step-hotspot-light; HeatmapScreen.kt:240-270)
- **m** Sub-steps "1. TAP WHERE..." and "2. WHICH NETWORK..." sit inside step "2" of the stepper.
- **M** "Hotspot" means the router here, a mobile hotspot to Android users, and "my hotspot" in Networks. The text itself says "Pick the router you want to map."
- **p** AP radio rows: radio and text are not baseline-aligned (S/step-hotspot-light), and "Scan again" is a full-width outline button above the list.
- **p** The stepper's done (check) and upcoming (number) circles are both outlined and similar at a glance; only the current step is filled (`HeatmapScreen.kt:140-155`).

### Map, Measure step (S/step-measure-light, positioning-modes-light, positioning-steps-light, positioning-ar-dark; HeatmapScreen.kt:295-333, PositioningPanel.kt)
- **M** The most complex screen: mode card, tip card, live map, legend, next-spot hint, an instruction paragraph, then 7 equally weighted actions (Delete last, Reset walk, Move hotspot, Edit plan, Done, Host a session, New survey).
- **M** "AR (unavailable)" is a disabled chip with no reason (S/step-measure-light).
- **m** The instructions are one run-on paragraph with inline "1. ... 2." (cut off at the screen bottom in S/step-measure-light).
- **M** The Steps panel (S/positioning-steps-light) shows developer telemetry: "Steps 6 • step length 0.60 m • 0 reading(s) waiting for the next waypoint. Dashed line: raw steps. Solid line: corrected."
- **m** AR panel (S/positioning-ar-dark): a 140dp camera strip, then amber "You walked 5.4 m but the plan says 6.7 m..." plus red "Tracking lost: too dark. Add light.", a disabled "I'm here", Stop AR, and "Switch to Steps" wrapped onto a second row. Two stacked warnings and three buttons.
- **m** Map labels collide: "-39 ±1.5" labels, dashed lines to every reading, "Hotspot" overlapping the wall, white text on yellow (S/map-light). A faded "-51 ±6.0" point is almost unreadable and unexplained.
- **p** "Got it" TextButton is indented relative to the text (S/step-measure-light).

### Map, Results (S/map-*, map-best-*, layer-*-*, recommendations-light, model-light, export-panel-light; E/20)
- Good: the heatmap is attractive, and the purple-to-yellow ramp is colour-blind-safe with labelled ends. "Overall: Excellent" is a clear verdict.
- **M** Layer selector is a chip soup. S/layer-interference-light has 4 height chips, 4 AP chips, Best AP / Uncertainty / Interference / Link speed, and with Link speed on, 6 more chips (Wi-Fi 4/5/6, 20/40/80 MHz): 15-18 chips in about 7 rows, and the map starts about 40% down. Three different kinds of choice (height filter, AP, analysis layer) share one list.
- **M** Interference and link-speed layers use red-green ramps (S/layer-interference-light, layer-speed-mid-height-light), the classic colour-blind failure. The interference map is mostly muddy olive with weak contrast.
- **m** Uncertainty legend shows broken glyphs "�3" and "�6+ dB (guess)" (S/layer-uncertainty-dark). That is a visible defect.
- **m** Uncertainty map is flat green with no visible red areas although the legend promises a range.
- **M** Page order buries the answer: map, coverage, Model, Recommendations, Export, Share. Recommendations are the thing the user wants and come 3rd/4th, after the jargon-only Model card.
- **M** Model card (S/model-light): "Signal at 1 m (P0)", "Path-loss exponent (n)", "Error at your readings (RMSE)", "Leave-one-out error". Pure jargon at full prominence.
- **m** Contradictory output: "Overall: Excellent" next to "The model fits weakly here" (S/model-light); "predicted 100% ... up from 100%" (E/20, a no-op recommendation); "Move your hotspot from channel 6 to channel 1" then "Set your hotspot to channel 48" (S/recommendations-light, two bands, unlabeled).
- **p** Recommendation hierarchy is inverted: small caps title, small subtitle, body text larger than the heading (S/recommendations-light). No icons, no actions.
- **m** Best-AP legend: 12dp swatches, "HomeNet  (surveyed)" has a double space and wraps one word to a new line (S/map-best-light).
- **m** Export (S/export-panel-light): long paragraph, toggle, text field, a rule hidden in a label ("Maps to include (PDF); the PNG uses the first ticked one"), 4 very tall checkboxes, 3 filled buttons wrapping 2+1, then file rows with timestamp filenames. Should be one Export button and a sheet.

### Settings (S/settings-light, vivo_settings, E/05; SettingsScreen.kt)
- **M** Four unrelated cards, no grouping. "Drone watch (experimental)" is a feature, not a setting, and is undiscoverable here (comment at `WifiSenseApp.kt` confirms it is "reached from Settings").
- **m** "Auto scan" duplicates Networks' "Auto-scan every 30 s". The two screenshots (vivo off, emulator on) suggest state is not obviously shared.
- **m** Missing: theme, privacy/clear data, permissions help, licences/feedback. "About" is just a dialog (`SettingsScreen.kt:55`).
- **p** Cloud card says "Cloud not set up in this build" (S/settings-light) and "Cloud not available in this build" (E/05). Dev language, and inconsistent. Hide it when not configured.

### Cloud (S/cloud-signed-out-light, cloud-passphrase-dark; CloudSection.kt)
- **M** "Create account" is almost invisible (pale text on pale, ~1.3:1) while the fields are empty; "Sign in" looks disabled too. "Sign in with Google" is the weakest style (outlined) but the easiest path.
- **M** An account password and a separate recovery passphrase (min 12 chars): two secrets to explain. The warning is about 70 words entirely in error red.
- **m** "Delete cloud data and account" sits under "Set passphrase" with a small gap, in the setup flow. The "Use at least 12 characters" error appears below the buttons, after the problem.
- **p** Placeholder-only fields (Email, "Account password (6+ characters)").

### Share (S/cloud-share-light, cloud-shared-view-light; ShareUi.kt)
- **M** The link is `wifisense://s/...#k=...`, shown as raw text broken across 4 lines mid-token. A custom scheme is not tappable in most chat apps and only works if the recipient has the app. Functionally weak for sharing.
- **M** The shared view (S/cloud-shared-view-light) is much poorer than the owner's: 4 red/amber/green dots on a pale rectangle, no heat colours, no values, no summary. The recipient's first impression looks broken, and the red/green dots are colour-blind unsafe.
- **m** No expiry or revoke visible next to the link.

### Multi-phone (S/mesh-host-lobby-light, mesh-host-live-dark, mesh-join-digits-light, mesh-helper-light; MeshScreens.kt)
- **M** Host lobby has four verification devices: QR, a 4-letter code "K7QM", a word phrase, and per-phone 4 digits. The path "Helpers: Map > Multi-phone session > Join, then scan this QR code." is a menu-path sentence.
- **m** Each waiting phone gets "Digits match: Approve" and "Reject" buttons; the digits sit inline in amber body text (S/mesh-host-lobby-light).
- **m** Live phone rows (S/mesh-host-live-dark) show "Seen 6s ago • 3 reading(s) • offset +3.0 dB (measured)", "Roamer/Anchor" and raw coordinates: telemetry with unexplained terms.
- **m** The anchor-swing warning is amber text below the map; map labels overlap ("-61 ±6.4" under "Pixel").
- **M** "Stop session" is a big solid red button directly beside "Back to survey", ending the session "for every phone"; no confirm visible. In dark it is salmon with white text (low contrast, my estimate about 2.5:1).
- **p** Helper view (S/mesh-helper-light): "Host asks you to go to (6.0, 4.5) m" with a faint dashed ring; no arrow or distance.
- **m** The join screen shows only the digit check (S/mesh-join-digits-light) plus a small "Back to the map" link. I could not verify the scan or type-the-code path.
- **p** The "next" ring at the canvas edge is clipped (S/next-spot-at-edge-light).

## 3. Flow and navigation
- **Start tab mismatch**: launches on Networks, headline feature is Diagnose.
- **Taps to outcomes** (permissions granted):
  - Diagnose result: 2 taps and about 8 s. Good.
  - Best channel: 0 taps to the screen, 1 to scan. Good.
  - First coverage map: Map tab, Rectangle, draw room, scroll, Next, tap router spot, pick network, Next, choose mode, then repeated "I'm here" plus walking, then Done. Roughly 15-25 actions and several minutes. No quick start.
  - Export a PDF: scroll about 3 screens, PDF report, Share, pick app: about 3 taps plus scroll.
  - Re-open an old survey: Map tab, scroll past the editor, Open: 2 taps plus a long scroll.
  - Share link: needs cloud (not in this build), passphrase, Create, Share: 6+ taps.
- **Back behaviour**: grep finds no `BackHandler` in `ui/`. System back on a later survey step likely leaves the tab rather than stepping back (inferred; not tested). In-page Back buttons sit at the bottom of long pages, and the stepper is not tappable (`HeatmapScreen.kt:140`). On Results the filled primary is "New survey" (`:376`), which discards context; no confirm seen.
- **Dead ends**: "AR (unavailable)"; cloud card with nothing to do; the Plan step text says "To host your own, finish the plan and hotspot first" (`HeatmapScreen.kt:174`) but the host button only exists in Measure.
- **Empty states**: Networks "No results yet. Enable Wi-Fi and Location, grant permission, then scan." (3 prerequisites, no link to settings); chart "No data yet."; blank plan grid; no sample Diagnose result.
- **Loading**: Diagnose and Measure have a LinearProgressIndicator; scan state is only text ("Showing the latest results Android has cached. Tap Scan for a fresh one.", E/01).
- **Errors**: only two AlertDialogs (About, photo scale) and no Snackbar pattern in `ui/`; errors are inline text.
- **Onboarding**: none found. No tab tour or permission rationale; the one "Got it" tip in Measure is the only coach mark.
- **IA**: the Map tab holds wizard, saved surveys, photo import, join, export and share. It needs a landing list with the wizard as a pushed flow.
- **Positive**: tab state saved/restored (`saveState`/`restoreState`), and Plan, Hotspot, Measure, Results is a logical spine.

## 4. Visual system
- **Typography**: M3 scale, bold 32sp+ page titles, 12sp letter-spaced caps for card titles (muted grey on tint, borderline contrast and small), 16sp body. Two-line titles (Diagnose, "Drone watch (experimental)") cost space.
- **Colour**: fixed teal brand (`Theme.kt:69`, #0F766E / #2DD4BF) plus dynamic colour (`:78-81`). The same build shows a navy primary on the emulator (E/01, E/05, E/20) and teal in the committed screenshots. Hand-set teal "What to do", amber, green verdicts and lavender default chips (S/networks-light) clash with a dynamic primary. Three accents on one screen.
- **Spacing/shape**: consistent 16dp padding and large radii; wrapped chip rows look ragged; some cards inside cards.
- **Iconography**: bottom bar icons are outlined; plan-tool icons are tinted filled shapes; findings, recommendations and files have no icons.
- **Light vs dark**: dark is well tuned (S/diagnose-dark, networks-dark). Asymmetries: the plan canvas is dark in both, the "Stop session" red changes to salmon.
- **Heatmap legibility**: the ramp is good; white reading labels on yellow are poor (under about 2:1, my estimate), dashed lines crowd the map, "Show values" sits below the legend, and the legend has only 3 ticks.
- **Other charts**: channel bars green/amber only; shared-view dots red/amber/green only.

## 5. Accessibility
1. **TalkBack**: only about 8 `contentDescription`s in `ui/` (grep). Nav icons are null but labelled (fine). The signal-map canvas, channel bars (`NetworksScreen.kt:163-177`), shared survey and mesh live map have no description; only the plan editor has a summary (`PlanEditorUi.kt:142`). Coverage text exists, which helps.
2. **Stepper**: one description "Step 2 of 4: Hotspot" (`HeatmapScreen.kt:140`) is good, but children are probably still read separately (inferred).
3. **Colour-only meaning**: channel bars, red-green interference and speed ramps, shared-view dots, phone colour dots (12dp, `MeshScreens.kt:153`; names are on the live map, which helps).
4. **Contrast**: "Create account"; disabled toolbar icons; "AR (unavailable)"; disabled "Calibrate (30 s)" and "Set passphrase"; white labels on yellow heat; dark "Stop session". Amber hint text on pale tint is about 4.5:1 (borderline).
5. **Touch targets**: rows and radios use `heightIn(min = 48.dp)` (`HeatmapScreen.kt:274`, `SettingsScreen.kt:65`). Chips draw about 32dp high (about 64px at 2x) with M3's 48dp minimum area, but 8dp gaps mean overlapping hit areas. Plan corner handles and 12dp phone dots are small, and room size can only be set by drawing (no numeric entry).
6. **Font scale** (inferred, not tested): 4-column stepper with 28dp circles and labels like "Measure", 4 equal bottom-bar labels, the already-wrapping Networks toggle row, and a fixed 150dp chart.
7. **Switches**: export and cloud switches have contentDescriptions (`ExportPanel.kt:41`, `CloudSection.kt:110`); Settings and Networks switches rely on adjacent text (inferred).
8. **Positive**: headings are marked (`Theme.kt:125,133`); "Taps" mode is a no-walking alternative to AR/Steps.
9. Strings look hard-coded English (inferred, not verified).

## 6. Copy and microcopy
| Where | Current | Proposed |
|-|-|-|
| Networks | "1 access points", "overlapping AP(s)", "network(s)" | "1 access point", "2 networks overlap" |
| Networks | "RECOMMENDED CHANNEL FOR YOUR HOTSPOT" | "Best channel for your Wi-Fi" |
| Networks | "This is my hotspot" | "This is my network" |
| Networks | "Tip: ...left out of the congestion maths..." | "Mark your own network so we ignore it when picking a channel." |
| Networks | "Set your hotspot to channel 11 (low congestion, 1 overlapping AP)." (duplicate) | "Switch your router to channel 11." |
| Networks | "Fresh scan results received." / "Showing the latest results Android has cached..." | "Updated just now" / "Older results. Scan for fresh ones." |
| Networks | "1 look-alike(s) of the network you are connected to." | "1 network has the same name as yours (possible fake)." |
| Diagnose | "SERIOUS" / "FIX THIS" | "PROBLEM" / "WARNING" / "TIP" |
| Diagnose | "Only your router is contacted; nothing is sent out of your network." | "About 8 seconds. Only talks to your router." |
| Map | "Signal survey" | "Coverage map" |
| Map | "Next: place the hotspot" | "Next: where is your router?" |
| Map | "HOW SHOULD READINGS BE PLACED?" | "How will you walk the room?" with a one-line hint per mode |
| Map | "AR (unavailable)" | hide, or add the reason |
| Map | "...or press Delete." | "...or tap the bin to delete." |
| Map | "Steps 6 • step length 0.60 m • 0 reading(s) waiting for the next waypoint. Dashed line: raw steps..." | "Walk to a known spot, tap it on the plan, press I'm here." |
| Map | "Stand here next: (1.8, 0.3) m, where the map is least certain" | "Next: stand at the green ring." |
| Map | "New survey (different room)" / "New survey" / "New survey on this plan" | "New room" / "Re-survey this room" |
| Results | "Signal at 1 m (P0)", "Path-loss exponent (n)", "RMSE", "Leave-one-out error" | "Accuracy: fair (about 4 dB off)"; raw numbers under "Technical details" |
| Results | "predicted 100% ... up from 100%" | do not show when the gain is negligible |
| Results | "Move your hotspot from channel 6 ... to channel 1" then "Set your hotspot to channel 48" | "2.4 GHz: use channel 1. 5 GHz: use channel 48." |
| Results | "�3" / "�6+ dB (guess)" | "±3" / "6+ dB (guess)" |
| Export | "Maps to include (PDF); the PNG uses the first ticked one" | helper text under the list |
| Export | "Addresses (BSSIDs) are hashed with a one-time salt..." | "Router IDs are scrambled so they cannot be looked up." |
| Cloud | "Cloud not set up / not available in this build" | hide the card |
| Cloud | all-red passphrase warning | warning card with icon; red only for the key sentence |
| Multi | "Helpers: Map > Multi-phone session > Join, then scan this QR code." | "On the other phone: Map tab, Join a session, scan this code." |
| Multi | "Roamer" / "Anchor" | "Walks around" / "Stays put (reference)" |
| Settings | "Auto scan" vs "Auto-scan every 30 s" | one name, one place |

## 7. Top 10 recommendations (impact vs effort)
1. **Start on Diagnose** (high, trivial): set `startDestination = Destination.Diagnose.route` in `WifiSenseApp.kt`.
2. **Quick-room start on the Plan step** (high, small): above the empty canvas add "Width [5] x Length [4] m: Create room". Show the tool instruction before a tool is picked. Removes the blank-canvas dead end.
3. **Sticky bottom action bar on survey steps** (high, medium): pin "Next: where is your router?" / "Done: see results" above the nav bar; move Delete last, Reset walk, Move hotspot, Edit plan into a "⋮" menu.
4. **Replace the chip soup in Results** (high, medium): one "Layer" segmented row (Signal / Best AP / Uncertainty / Interference / Speed) and a "Filters" bottom sheet for height, AP and Wi-Fi standard. Map first.
5. **Reorder Results and hide the maths** (high, small): verdict, Recommendations, map, coverage table, then collapsed "How accurate is this?" holding the Model card. Suppress no-op recommendations and label advice per band.
6. **Fix colour and legibility defects** (medium-high, small): swap the red-green ramps for the viridis-style ramp, fix the "�" glyphs, give reading labels a dark chip so they work on yellow, add values or patterns to the Networks bars and shared-view dots.
7. **Back handling and a tappable stepper** (medium-high, small): add `BackHandler` stepping Results to Measure to Hotspot to Plan; make completed steps clickable; make "New survey" a tonal button with a confirm; confirm "Stop session" and survey Delete.
8. **Rename hotspot to router/network** (medium, small): Networks and Map copy per section 6; fix plurals.
9. **One colour identity** (medium, small-medium): set `dynamic = false` (or derive every accent from `colorScheme`), set chip selected colours to the primary container, and use a light plan canvas in light mode.
10. **Restructure Map and Settings IA, cloud and share** (medium-high, larger): Map landing = "My surveys" (renamable) plus "New survey" with Join and photo import in an overflow; move Drone watch beside Networks; remove the duplicate Auto-scan; hide the cloud card when unconfigured; Google sign-in first; shareable https link with Share as primary; Danger zone for delete.

## What works well
- Diagnose findings: cause plus action, ranked, plain English.
- The 4-step survey spine and the clear "Overall: Excellent" verdict.
- A colour-blind-safe signal ramp with labelled ends, and a colour-blind-safe orange/cyan best-AP map.
- Honest uncertainty (±dB, "least certain" next-spot ring) and privacy-first defaults (addresses hidden, photo stays local, "nothing is sent out of your network").
- Dark mode is carefully tuned; cards, spacing and radii are consistent; headings are marked for TalkBack; most rows meet 48dp.
