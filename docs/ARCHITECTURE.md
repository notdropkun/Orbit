# Orbit Architecture & Security Design

## Transport Layers

| Link | Protocol | Security Model |
| --- | --- | --- |
| **Watch ↔ PC** | Bluetooth LE GATT (Watch = GATT Peripheral/Server, PC = GATT Central/Client) | 6-digit visual code + explicit Watch **Approve**, shared random secret token persisted locally, `MTU >= 40` gate, 3-strike token rejection, strict `LinkState.Connected` gate on PC before accepting cursor/click packets |
| **Watch ↔ Phone** | Wear OS `MessageClient` & `DataClient` | Bound strictly to Android apps sharing `com.pieceofsheit.watchremote` signed & paired via Wear OS Companion app; Phone declares **0 `INTERNET` permissions** |
| **Watch ↔ TV** | Local Wi-Fi TCP + UDP (`ORBITTV1` beacon + NSD) | Restricted strictly to private RFC 1918 LAN IPs (`LanSecurity.isPrivateLanAddress`), `usesCleartextTraffic="false"`, ECDH P-256 ephemeral key agreement, 6-digit SAS confirmation, HMAC-SHA256 authenticated frames |

---

## Module Architecture (`src/`)

- **`shared` (Kotlin JVM)**
  - `Protocol.kt`: Wear OS Data Layer paths (`/orbit/command`, `/orbit/status`, `/orbit/routines`, `/orbit/apps`), `StepType`, `Routine` JSON serialization & validation.
  - `TvProtocol.kt`: Binary & HMAC-SHA256 TV frame codecs, `TvAppInfo` chunk assembler, LAN address validator.
  - `OrbitThemeTokens.kt` & `OrbitSoundEngine.kt`: Unified True Black palette + 4 accent palettes + synthesized PCM chimes.
- **`wearApp` (Wear OS / Compose M2)**
  - `AirMouse.kt` + `WristPointer.kt` + `MotionMath.kt`: 66 Hz `GAME_ROTATION_VECTOR` quaternion -> horizon-stabilized relative cursor mapper (`OneEuroFilter`), 3-slot calibration wizard, dwell & twist click detectors with startup grace and lifecycle teardown.
  - `BleServer.kt`: Single serialized BLE notification writer with `notifyAck` pacing, latest-wins mouse coalescing (`MOUSE` / `MOUSE_ABS`), and 4 s heartbeat loop.
  - `WifiTvClient.kt`: Conditional NSD/UDP discovery (runs only while unpaired on Hub), socket-bound `wifiNetwork`, TCP/UDP TV streaming.
  - `OrbitTileService.kt`: Dynamic Wear OS Tile showing up to 3 currently connected device shortcuts.
- **`phoneApp` (Android / Kotlin)**
  - Zero internet access; executes commands via `PhoneController`, `RoutineAccessibilityService`, and `InstalledApps`.
- **`tvApp` (Android TV / Compose TV)**
  - `TvServer.kt` + `TvAccessibilityService.kt`: Persistent LAN receiver + boot/keepalive service + floating spatial cursor overlay with top-down interactive window node hit-testing (`ACTION_CLICK`, `ACTION_SCROLL_FORWARD/BACKWARD`) and WebView gesture fallback.
- **`pcApp` (.NET 8 / C# WPF + WinForms Tray)**
  - `OrbitPC`: WinRT BLE GATT client (`BleClient`), Win32 `SendInput` cursor/click/Unicode keyboard controller (`InputController`), window management (`WindowController`), DPI-aware WPF UI (`MainWindow`), and system tray controller (`TrayIcon`).
  - `OrbitInstaller`: Self-contained `OrbitSetup.exe` wizard embedding compressed `Orbit.exe` + optional ADB APK installer + Windows Search/Startup/Uninstaller registration.
