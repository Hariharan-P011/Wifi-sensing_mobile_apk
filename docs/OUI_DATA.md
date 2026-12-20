# Vendor list (OUI) data

`app/src/main/assets/oui.tsv.gz` maps the first 3 bytes of a BSSID to a short organisation name, so the Networks tab can say who made an access point.

- **Source:** the IEEE Registration Authority's MA-L (large block) registry, `https://standards-oui.ieee.org/oui/oui.csv`.
- **Downloaded:** 2026-12-21 (40,644 usable prefixes; entries whose organisation is withheld as "Private" are dropped).
- **What is kept:** the 6-hex-digit prefix and a shortened organisation name (corporate suffixes removed, at most 28 characters). Addresses, dates and everything else in the CSV are not kept.
- **Rebuild:** download the CSV, then `python tools/make_oui.py oui.csv`. The file is read once at start-up (about 350 KB compressed).
- **Terms:** the registry is public data published by the IEEE; the IEEE site states its own terms of use (https://standards.ieee.org/terms-of-use/). This app only uses prefix + organisation name, locally on the phone, and does not redistribute the full registry text. Check those terms before shipping a store release if the owner wants certainty; this is not legal advice.
- **Limits:** MA-M / MA-S (smaller blocks) are not included, so some devices show "Unknown vendor". Randomised (locally administered) addresses are shown as "Private address" because they carry no vendor.
