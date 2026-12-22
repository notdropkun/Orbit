# Orbit Architecture & Security Design

## Transport Layers

| Link | Protocol | Security Model |
| --- | --- | --- |
| **Watch ↔ PC** | Bluetooth LE GATT (Watch = GATT Peripheral/Server, PC = GATT Central/Client) | 6-digit visual code + explicit Watch **Approve**, shared random secret token persisted locally, `MTU >= 40` gate, 3-strike token rejection, strict `LinkState.Connected` gate on PC before accepting cursor/click packets |
| **Watch ↔ Phone** | Wear OS `MessageClient` & `DataClient` | Bound strictly to Android apps sharing `com.pieceofsheit.watchremote` signed & paired via Wear OS Companion app; Phone declares **0 `INTERNET` permissions** |
| **Watch ↔ TV** | Local Wi-Fi TCP + UDP (`ORBITTV1` beacon + NSD) | Restricted strictly to private RFC 1918 LAN IPs (`LanSecurity.isPrivateLanAddress`), `usesCleartextTraffic="false"`, ECDH P-256 ephemeral key agreement, 6-digit SAS confirmation, HMAC-SHA256 authenticated frames |
| **Watch ↔ PC (LAN, optional)** | Encrypted local TCP/UDP (`ORBITPC1`) | Same ECDH P-256 pairing and HMAC/AES frames; used for typing, files, music, watch actions and relay |

---

## Module Architecture (`src/`)

- **`shared` (Kotlin JVM)**
  - `Protocol.kt`: Wear OS Data Layer paths, `StepType`, `Routine` JSON serialization & validation.
  - `TvProtocol.kt`: Binary & HMAC-SHA256 TV frame codecs, TV app chunk assembler, private LAN address validator.
  - `PcLanProtocol.kt`: PC LAN opcodes, ECDH pairing frames, file and watch-action contracts.
  - `EcosystemProtocol.kt`: `NowPlaying`, `DeviceInfo`, `EcosystemSnapshot`, `WatchActionType` / `WatchActionRules` / rate limiter, relay allowlists.
  - `OrbitThemeTokens.kt` & `OrbitSoundEngine.kt`: unified True Black palette, 4 accents, synthesized cues.
- **`wearApp` (Wear OS / Compose Material 2)**
  - `HubScreen.kt` + `HubHitTest.kt`: adaptive hub. Two diagonal wedges with a centre settings circle when no TV is paired/found; four wedges (PC top, Android right, TV bottom, Settings left) when a TV is paired or found. TV discovery runs in `OrbitApp` while resumed; a found TV shows Pair/Later, then Confirm code overlays.
  - `AirMouse.kt` + `AbsolutePointer.kt` + `PointerCalibrationWizard.kt` + `WristPointer.kt` + `MotionMath.kt`: sensor pipeline, 1 Euro filter, relative wrist pointing for PC and absolute normalized pointing for TV; 3-slot calibration stores split per device (`orbit_calibration_pc`, `orbit_calibration_tv`). **Dwell and wrist-twist clicks are removed permanently.** `ClickDetector` remains only as a legacy relative-path helper.
  - `AirMouseScreen.kt`: round-safe scrollable layout with top/bottom padding; single-tap left click, two-finger tap right click, two-finger hold drag, bezel left turn = left click, right turn = right click; calibration overlays; PC/TV typing overlay. PC typing uses the LAN client when connected, else BLE.
  - `BleServer.kt`: single serialized BLE notification writer, latest-wins mouse coalescing, 4 s heartbeat with device name; PC BLE callbacks dispatch to the WPF UI thread.
  - `WifiTvClient.kt` / `WifiPcClient.kt`: private-LAN discovery/pairing/transport with reconnect backoff; TV text chunks and PC LAN text chunks.
  - `WatchActionController.kt` + `WatchMuteController.kt` + `WatchMemoryCleaner.kt`: approved watch action executor with explicit controller grants, rate limit, mute session restore, and `CLEAN_RAM` (kills background processes of user-installed apps, clears Orbit temp cache, runs GC, reports free RAM).
  - `OrbitSettingsScreen.kt` / `ActionsScreen.kt` / `OrbitApp.kt`: settings, controller approvals, action list, navigation, lifecycle.
  - `OrbitTileService.kt` + `OrbitTiles.kt`: `Orbit Shortcuts` tile and quick actions.
- **`phoneApp` (Android / Kotlin)**
  - Zero `INTERNET` access; executes commands via `PhoneCommandExecutor`, `RemoteAccessibilityService`, media session, ringer/DND, flashlight, find phone, battery and installed app list.
  - Home dashboard, Send tab (files/music/APK/apps/note), Settings (phone name, permissions), routines view/run-only.
  - `WatchActionSender.kt` sends approved watch actions over the Data Layer; Home has the Watch actions card (Ring, Watch status, Mute, Open music, Clean watch RAM, Stop ring).
- **`tvApp` (Android TV / Kotlin + Compose TV)**
  - `TvServer.kt` + `TvAccessibilityService.kt`: persistent LAN receiver, floating spatial cursor overlay with absolute moves, clicks, drag, scroll, D-pad and main-thread text injection.
  - `TvHomeScreen.kt`: pairing code card, remote card, installed apps, TV name and accent sync.
- **`pcApp` (.NET 8 / C# WPF + WinForms Tray)**
  - `OrbitPC`: WinRT BLE GATT client (`BleClient`), Win32 `SendInput` cursor/click/Unicode keyboard controller (`InputController`), window management (`WindowController`), DPI-aware WPF UI (`MainWindow`), tray controller (`TrayIcon`), LAN server (`LanServer`), relay and voice transcription.
  - `Watch Actions` card uses `LanWatchActions` including `CLEAN_RAM`; watch status shows free RAM.
  - `OrbitInstaller`: self-contained `OrbitSetup.exe` with compressed `Orbit.exe` + optional ADB APK installer.

---

## Round-screen UI rules (Wear OS)

- Material 2 only; release build on device.
- Air Mouse and its overlays (Calibration chooser, calibration/test, Fix step, typing) scroll vertically with 44–48 dp top and bottom padding so corner buttons can move to the centre of the circle.
- Other scrolling screens use `ScalingLazyColumn` with `contentPadding` top 34 dp and bottom 32–34 dp.
- File detail chips use 42 dp top/bottom padding with 16 dp side padding.
- Do not place full-width rows near the top/bottom edge in a non-scrollable column.
