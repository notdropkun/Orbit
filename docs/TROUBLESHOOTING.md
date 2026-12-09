# Troubleshooting

## Windows PC & Bluetooth LE
- **"Bluetooth MTU is too small. Move the watch and PC closer and retry."**
  Windows BLE negotiated an MTU below `40` bytes during pairing. Move the watch within 1 meter of the PC Bluetooth antenna, keep the watch screen awake, and click **Pair watch** again.
- **Watch shows Connected, PC won't move cursor after PC sleep**
  `BleClient` automatically reconnects after `20 s` of missing heartbeats. If Windows BLE driver hangs after hibernation, right-click the **Orbit** tray icon -> **Quit**, toggle Windows Bluetooth off/on, and reopen Orbit.
- **Multiple "Orbit is already running" dialogs on boot**
  Ensure you don't have both a shortcut inside `shell:Startup` and the `HKCU\...\Run\Orbit` registry entry. `OrbitSetup.exe` removes duplicate `Startup\Orbit.lnk` shortcuts automatically.

## Watch (Wear OS)
- **Watch Air Mouse feels sluggish or laggy**
  Never deploy `wearApp` debug builds (`assembleDebug`) for daily use. Always install the minified **release** APK (`Orbit-Watch.apk` / `:wearApp:assembleRelease`).
- **Accidental clicks when putting wrist down**
  Orbit pauses `AirMouse` sensors on `ON_PAUSE` / `ON_STOP` and uses a `450 ms` startup grace period. If you still prefer touch-only clicks, toggle **Dwell click** off right inside the Air Mouse screen.

## Android Phone
- **Watch says "Phone not reachable" after phone reboot**
  Open **Orbit** on your phone -> enable **Start with phone**, set Android **Battery usage = Unrestricted**, and allow foreground notifications.
- **Media controls don't affect Spotify/YouTube**
  Grant **Notification access** to Orbit in Android Settings so it can bind directly to active `MediaSession` controllers.

## Android TV
- **Watch cannot find the TV on Wi-Fi**
  - Ensure both Watch and TV are on the **same subnet / SSID** (guest Wi-Fi with client/AP isolation blocks UDP beacons and mDNS).
  - Open Orbit on the TV once and ensure **Orbit Accessibility** is enabled.
- **Air Mouse moves on TV, but taps don't click certain buttons**
  Verify **Accessibility → Orbit** is enabled in TV Settings. For full-screen games or DRM overlays that ignore virtual input, use the **D-pad Remote** buttons on the TV screen instead.
