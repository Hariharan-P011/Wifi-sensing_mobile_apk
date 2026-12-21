# Privacy policy (draft)

Draft for review by the app owner before any store release. Not legal advice.

**Wi-Fi Sense** helps you understand the Wi-Fi around you. It is built to work entirely on your phone.

## What the app reads
- Nearby Wi-Fi networks: name (SSID), hardware address (BSSID), signal strength, channel, security type.
- The network your phone is connected to (signal strength and BSSID).
- Room sizes and the points you tap while surveying, which you enter yourself.

## Why it needs permissions
- **Location** and, on Android 13+, **Nearby devices**: Android only gives apps Wi-Fi scan results when they hold these. The app does not read your GPS position.

## Where the data goes
- Everything stays **on your device** (local database). Nothing is uploaded, sold or shared.
- The app has **no analytics, no advertising and no crash reporting** that sends data off the phone.
- Android backup and device-to-device transfer are **turned off** for this app, so surveys are not copied to Google's cloud backup.

## Location-sensitive data
BSSIDs and floor plans can reveal where you live or work. We treat them as location data:
- they are never put in backups;
- any export you create (a report, an image or a file) is your choice to share, and later versions will offer to hide BSSIDs in exports.

## Optional cloud (off by default)
Cloud backup, sync between your own phones and share links exist only in builds that include a Firebase configuration; other builds say "Cloud not set up in this build" and never connect anywhere. Where it is built in, it stays **off until you sign in** in Settings.
- **Encrypted on your phone first.** Surveys (plan, walls, points, readings, and only if you switch it on the plan photo and Diagnose history) are encrypted with AES-256-GCM before upload. The key is random and is protected by your recovery passphrase (PBKDF2-HMAC-SHA256, 600 000 rounds) and, on your phone, by the Android Keystore. The server cannot read your data, and neither can we. **If you lose the passphrase the data cannot be recovered.**
- **What the server can see:** your account email, the time of each change, the size of each object, an opaque random id per survey, and when you share a link. It cannot see survey names, network names (SSIDs), hardware addresses (BSSIDs), plans or photos.
- **Share links** upload one extra encrypted copy. The key to open it is in the link after the `#`, which is not sent to the server. Anyone who has the whole link can open that one survey read-only; deleting your cloud data deletes these copies.
- **Deletion:** Settings -> "Delete cloud data and account" removes every stored object, the key record, shared copies and the account. Surveys on your phone are kept.
- The app still has no analytics, no advertising and no crash reporting.

## Your control
You can delete any survey in the app, and clear all data by clearing the app's storage in Android settings or uninstalling it.

## Contact
TODO(owner): add a contact address and the legal name of the publisher.
