# Improvement plan from the two reviews (2026-12-21, plan only: nothing built)

Sources: `functional-review-2.0.md` (Priya: calls freeze in her office), `ux-review-2.0.md` (Arjun: everyday user).
Core idea: **answer first, engineering second.** Nothing is removed: today's tools move behind "Advanced";
the default path gives a normal person a verdict and one action.

What already exists and makes this cheaper (checked in code):
- `WallFit.predict(ap, at)` predicts dBm anywhere for an AP at any spot: the base for extender simulation (D).
- `Recommendations.placement` already simulates moving the router on a 1 m grid; `channels` and `bandAdvice` exist.
- `WeakAreaCause.explain` already says *why* a spot is weak (distance vs which walls).
- Diagnose already stores a place label per check ("Where are you?") and keeps history.
- Plan rooms are rectangles/polygons (`PlanRoom`), so typed room sizes can create them directly.

---

## A. Bugs and quick wins (small; no design change; ~1 agent run)
| # | Problem (who saw it) | Fix | Where |
|-|-|-|-|
| A1 | "Move router ... up from 100%" (both) | Root cause: `moved` is true when only *mean* dBm rises by 1 dB. Recommend a move only if covered area rises >= 5 points, or weak area shrinks; else "No change needed". Test. | `core/.../recommend/Recommendations.kt:70` |
| A2 | Opens on Networks (both) | `startDestination = Diagnose`; Back on any other tab goes to Diagnose, Back on Diagnose exits. | `ui/WifiSenseApp.kt:88` |
| A3 | Canvas swallows page scroll; stray wall points (Priya) | Canvas consumes gestures only while a draw tool is active and the touch starts on it; one-finger drag on canvas in Select mode = page scroll; discard walls < 0.2 m. | `ui/PlanEditorUi.kt`, `RoomCanvas.kt` |
| A4 | "?" glyphs in uncertainty legend (Arjun) | Replace the unsupported character (likely "±"/"σ" in a font without it) with plain text. | legend composable |
| A5 | Red-green ramps; dots without values (Arjun) | Viridis-style ramp for interference/link speed; numbers next to dots in the shared view. | `core/.../heatmap/HeatColors.kt`, share view |
| A6 | Missing screen-reader labels (Arjun) | contentDescription on every icon button, chips, chart summary text. | `ui/` |
| A7 | Small slips (both) | Plurals ("1 access point"); selected state on "This is my router"; each step opens scrolled to top; "Create account" contrast; confirm before "Stop session". | `ui/` |
Done when: tests + goldens updated, emulator check of each screen, A1 regression test.

## B. Answer-first layer (medium)
- **B1 Words.** "hotspot" -> "router" in all user text (104 occurrences in `ui/`; code names stay). "Access point" -> "router or extender" where it means the user's own.
- **B2 Signal in plain terms.** Bars + Excellent/Good/OK/Weak/Bad everywhere by default (thresholds already exist: -67/-70/-80). dBm, RMSE, P0, n, leave-one-out, BSSID, channel numbers under **Advanced** (switch in Settings, plus a "Details" expander per card).
- **B3 Action ladder.** One top action per result, chosen in this order:
  1. *Setting*: channel/band change (existing `channels`, `bandAdvice`), "check speed of your plan" if link is good but internet slow.
  2. *Move router* (only if user said the router can move; ask once).
  3. *Add extender/mesh node here* (from D).
  4. *Internet line / ISP* (Diagnose: router answers fast, internet check fails or slow).
  5. "No change needed" is a valid answer.
  Shown as: verdict line, the action, "why" (from `WeakAreaCause`), then Details.
- **B4 Diagnose room comparison.** Group history by place label: "Office: Weak (2 checks), Living room: Good". Needs the RSSI stored as a number per check (today it is in summary text) -> small Room migration v9 -> v10.
- **B5 First-run card.** On Diagnose: one screen "what this app does, why it needs location (Android rule for Wi-Fi scans), nothing leaves your phone", then the permission prompt. Also fixes the reviewer's blocked first run.
- **B6 Declutter.** Host/Join session move to the Map overflow menu ("Survey with several phones").
Done when: goldens for the new cards; Priya's journey on the emulator ends in one sentence + one action.

## C. Quick map (medium-large)
- **C1 Quick rooms.** "Add room: name + width x length" list; the app places rooms side by side (user can drag them). Drawing tools stay for detail. Rooms get a **name** (new column -> part of the v10 migration).
- **C2 Navigation.** Sticky bottom bar (Back / Next with the step's hint); tappable stepper; system Back = previous step.
- **C3 Measure.** Taps is the default when AR is unavailable; Steps shown as "Walk mode (beta)".
- **C4 Results.** 3 main layers (Signal, Best router, Problem spots) + "More layers" sheet; Model card under Advanced.
- **C5 Confidence gate.** "Rough estimate" until >= 8 readings covering >= 60% of rooms; warn when readings are near-identical (user probably didn't move); walls with too little data show "not learned yet" instead of "0 dB".
- **C6 Per-room verdict.** Each named room gets Good/Weak and its worst spot: "Office: Weak in the far corner".
Done when: Priya can map her flat by typing 4 rooms and tapping ~10 readings; per-room verdict names her office.

## D. Extender / mesh advice (medium; mostly `:core`, fully unit-testable)
- Simulate a second AP at candidate spots (same 1 m grid as `placement`). Coverage at each cell = max(router, extender) prediction via `WallFit.predict`.
- **Backhaul constraint:** the extender spot must itself get >= -65 dBm from the router (an extender in a dead zone repeats a bad signal). For mesh with wired backhaul: constraint off (ask "Can you run a cable?").
- Score = weak-area reduction, weighted x3 for rooms the user marks "important" (Priya's office).
- Output: "Put an extender in the hallway near the office door: Office goes Weak -> Good; whole flat 62% -> 95% good." Spot shown on the map.
- Honest limit shown: extenders roughly halve throughput on the same band; mesh with dedicated backhaul does better.
Done when: unit tests (synthetic flat: extender chosen between router and dead room, never in the dead room); emulator shows the advice card.

## E. Accessibility and polish (small-medium)
- Font scale 1.5x/2x screenshot tests, no clipping; touch targets >= 48 dp; TalkBack reading order on Results; dark-mode label contrast on heat colours (outline or chip behind labels).

---

## Decisions needed from you (before building)
1. **Advanced switch default**: off for everyone (recommended) or on for existing users?
2. **Words**: "router" for the surveyed AP even when it's a mesh node or phone hotspot? (Recommended: "router" + "(or access point)" in Advanced.)
3. **Room migration v10** (room names, numeric Diagnose RSSI): fine now that there are no real users yet? (Recommended: yes, real migration as before.)
4. **Extender advice scope**: extender only, or extender + mesh (wired) + "move router"? (Recommended: all three, as the ladder above.)
5. **Your friend**: B and C change the app's character (heatmap tool -> diagnosis assistant). Worth showing them this plan first?

## Order, size, risk
| Step | Size | Risk |
|-|-|-|
| A | ~1 agent run | low |
| B | ~2 runs | medium: many strings + goldens |
| C | ~2-3 runs | medium: plan editor gestures need a real phone check |
| D | ~1-2 runs | low code risk; accuracy depends on the fit (needs real surveys to validate) |
| E | ~1 run | low |
Suggested: A -> D (core, high value for Priya) -> B -> C -> E. Each with its own commits, goldens, emulator check, and new DEVICE_CHECKS rows.
