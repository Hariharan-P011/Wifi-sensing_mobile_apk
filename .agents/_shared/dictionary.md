# Dictionary: this project's terms
<!-- Never guess a term: ask, then write the user's meaning. -->
Taken from README/code (not user-confirmed):
- AP = access point (one BSSID); network = a scanned AP (WifiNetwork)
- my hotspot = the AP the user marks in Networks; excluded from congestion maths
- survey = one saved room walk (room size, hotspot position, hotspot AP, points)
- hotspot (heatmap) = the AP being surveyed, placed on the room canvas
- congestion score = 0-100; Low <25, Moderate <50, High <75, Severe
- coverage verdict / % area above -67/-70/-80 dBm = heatmap summary
- drone likelihood = Possible ≥25, Likely ≥50, Strong ≥80
- OUI = first 3 bytes of a BSSID (vendor); randomised MACs give none
- fresh scan = Android returned new results (EXTRA_RESULTS_UPDATED) vs cached/throttled
