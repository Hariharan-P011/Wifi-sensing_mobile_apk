# Requirements
<!-- Append when the user requests or changes a feature. Never delete: mark changed/dropped with a date. Priority: Must/Should/Could/Won't. -->
<!-- - R1 · YYYY-MM-DD HH:MM · Must · <requirement> · status: open|done|changed→R5|dropped (why) -->
- R1 · 2026-12-20 22:06 · Must · .claude/ and CLAUDE.md are listed in .gitignore (local-only) · status: changed 2026-12-28 → D17
- R2 · 2026-12-20 22:06 · Should · Public release of the Android app · status: open
Inferred from README/code on 2026-12-20 (confirm with user):
- R3 · 2026-12-20 22:30 · Must · Networks tab: list nearby APs with channel/band/width; per-channel congestion for 2.4 and 5 GHz; recommend quietest channel for my hotspot; rank best networks · status: done
- R4 · 2026-12-20 22:30 · Must · Heatmap tab: room size → hotspot position → tap-to-measure; ≥3 readings colour the room; coverage stats; save/load/rename/delete surveys · status: done
- R5 · 2026-12-20 22:30 · Should · Drone watch tab: flag drone-like APs with score, distance guess, trend · status: done → changed 2026-12-20 23:24: fold into diagnostics (D8), plan only
- R6 · 2026-12-20 22:30 · Could · ESP32 sniffer upgrade for drone detection · status: open (see review-later)
Redesign direction (user answers, 2026-12-20 22:37):
- R7 · 2026-12-20 22:37 · Should · Full Wi-Fi toolkit: heatmap, congestion, drone all grow · status: open (plan only)
- R8 · 2026-12-20 22:37 · Should · Mesh mapping: several Android phones build one room map; offline phone-to-phone first, optional cloud later · status: open (plan only)
- R9 · 2026-12-20 22:37 · Should · Positioning: manual taps kept, ARCore auto-tracking as an option · status: open (plan only)
