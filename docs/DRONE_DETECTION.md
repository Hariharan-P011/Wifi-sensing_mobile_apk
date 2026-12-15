# Drone detection: what works and what doesn't

## What the app does
Many consumer and toy drones use Wi-Fi for the control/video link. The drone (or its controller)
broadcasts an access point and the phone/controller joins it. A phone scan can see that access point, so
`DroneDetector` scores every visible AP on:

| Signal | Points |
|---|---|
| SSID matches a brand pattern (Tello, DJI, Mavic, Parrot, Anafi, Autel, Skydio, toy/FPV brands) | +50..55 |
| SSID contains a generic word (drone, UAV, FPV, quadcopter) | +30 |
| BSSID prefix (OUI) registered to a drone maker (non-randomised MACs only) | +40 |
| Open network (only counted if something else matched) | +10 |
| RSSI standard deviation >= 6 dB over the last scans (moving transmitter) | +10 |

80+ = strong match, 50+ = likely, 25+ = possible. The card also shows a rough distance (log-distance
guess, can be off by 2x or more) and an approaching / receding trend from the RSSI history.

## What a phone cannot do
* See which device is associated with which AP. The drone-to-controller link is not observable from
  Android's Wi-Fi scan API.
* See drones that use proprietary links (DJI OcuSync/O3, Crossfire, ELRS, analog FPV).
* Trust names/MACs: both can be changed.

## Upgrade path: ESP32 sniffer
The screenshot you shared used an ESP32. An ESP32 in promiscuous mode (`esp_wifi_set_promiscuous`)
*can* see management/data frames, so it can:
1. channel-hop 1-13 and log every transmitter MAC, including **stations** (the controller),
2. flag an AP + client pair where the AP matches a drone OUI/SSID and the client is exchanging
   constant-rate data frames,
3. send the findings to the phone over Wi-Fi/BLE.
Add the resulting MACs to `DroneDetector.droneOuis` or feed the sniffer events to the same scoring.

## Keeping the OUI list current
`DroneDetector.droneOuis` is a starter list. Check it against https://standards-oui.ieee.org/oui/oui.csv
and add any vendors you care about.
