# Progress — Orbit

Last updated: 2026-12-09 18:15 (Organized `Orbit` folders into `docs/`, `releases/`, `WatchRemote/`, and `Orbit-backups/`, cleaned stray Playwright npm files and `Orbit.pdb`, and configured `Orbit.exe` in Windows Startup Apps, Start Menu / Search, and Desktop).

## Workspace Cleanup & Windows Installation (2026-12-09 18:15)
- **Organized Folder Layout (`README.md`, `AGENTS.md`, `docs/`, `releases/`, `Orbit-backups/`)**:
  - Consolidated `PROJECT_CONTEXT.md`, `HANDOFF.md`, `PROGRESS.md`, `TEST_REPORT.md`, `RECOVERY.md`, and `SKILLS.md` into `Orbit\docs\` and updated `AGENTS.md` links.
  - Created `Orbit\releases\` containing `Orbit.exe`, `Orbit-Watch.apk`, `Orbit-Phone.apk`, and `Orbit-TV.apk`; updated `WatchRemote\pcApp\build-pc.ps1` to sync `Orbit.exe` to both `releases\` and `%LocalAppData%\Programs\Orbit\`.
  - Archived `WatchRemote\.superpowers` into `Orbit-backups\superpowers-sdd`, removed `pcApp\dist\Orbit.pdb`, and removed unused Nov 30 `node_modules/` + `package.json`/`package-lock.json` leftovers (`18.16 MB`).
- **Windows Startup, Start Menu / Search & Desktop (`%LocalAppData%\Programs\Orbit\Orbit.exe`)**:
  - Installed `Orbit.exe` (`187,286,931` B) locally outside OneDrive sync.
  - Created `Orbit.lnk` shortcuts in Start Menu (`%APPDATA%\Microsoft\Windows\Start Menu\Programs\Orbit.lnk`) and Desktop (`C:\Users\Teseract\OneDrive\Desktop\Orbit.lnk`).
  - Configured `HKCU:\Software\Microsoft\Windows\CurrentVersion\Run\Orbit` (`"...Orbit.exe" --tray`) and `StartupApproved\Run\Orbit` (`Enabled`).

## Current state
All unit test and release build gates passed: `:shared` (**7**), `:wearApp` (**85**), `:phoneApp` (**28**), and `OrbitPC.Tests` (**33**) = **153 tests passed, 0 failed, 0 skipped**. Live deployments verified: **Watch** (`wearApp-release.apk` 3,110,941 B) installed on `10.0.0.4:46349`, and **PC** (`Orbit.exe` 187,286,931 B) verified starting cleanly (`--tray`). Pending ADB installs when devices are connected: **Phone** (`phoneApp-release.apk` 1,434,828 B, **0 `INTERNET`**) and **TV** (`tvApp-release.apk` 867,820 B) via `.\connect-tv.ps1 -SkipBuild`.

## Click-Leak Hardening, Watch Battery Optimization & Unified Orbital Icon (2026-12-09 18:04)
- **Click & Tunnel Fixes (`AirMouseScreen.kt`, `AirMouse.kt`, `WristPointer.kt`, `BleServer.kt`, `BleClient.cs`)**: Stopped `AirMouse` cleanly on `ON_PAUSE`/`ON_STOP`, added `450 ms` startup/resume click grace, tightened `WristTwistRightDetector` (`speedThreshold = 4.0f`, `minAngle = 0.34f`, `dominanceRatio = 2.1f`, `cooldownMs = 900L`), filtered consumed/sub-`25 ms` touch spikes, drained queued BLE packets on disconnect, and gated `BleClient.Handle()` mouse/click/text/command opcodes behind `LinkState.Connected`.
- **Watch Battery (`TvScreen.kt`, `WindowsScreen.kt`, `HubScreen.kt`, `WifiTvClient.kt`, `BleServer.kt`, `OrbitApp.kt`, `AirMouse.kt`)**: Removed idle `view.keepScreenOn` locks outside active pairing/Air Mouse, restricted `WifiTvClient.startDiscovery` (`MulticastLock` + Wi-Fi callback) to `!tv.paired`, bumped BLE heartbeat to `4 s` (`20 s` PC timeout), matched Air Mouse IMU period to `15_000 us` (`16 ms` send), and scoped `25 s` phone status polling to `Hub`/`Android`.
- **Unified Orbital Icon (`wearApp`, `phoneApp`, `OrbitPC`)**: Ported `tv_icon.xml` (`#080B12` + `#64D2FF` ring & upper-right satellite dot) to `wearApp/ic_launcher.xml`, `phoneApp/ic_launcher.xml` & `ic_orbit.xml`, generated `pcApp/OrbitPC/Assets/orbit.ico` (`ApplicationIcon` + window icon), and updated `MainWindow.xaml` + `TrayIcon.cs`.

## Single Dynamic Orbit Shortcut Tile (`OrbitTileService`) (2026-12-09 17:52)
- **`OrbitTileService.kt` + `OrbitTiles.kt` + `AndroidManifest.xml`**: Replaced separate PC/Android/TV tiles with one `Orbit Shortcuts` tile styled with True Black `#000000` + selected `OrbitAccent`. Filters live connections (`OrbitTileTargets.visibleTargets`) so only connected devices among TV, Phone, and PC appear (max 3; tapping opens directly into `OrbitScreen.Tv`, `OrbitScreen.Android`, or `OrbitScreen.Windows`).
- **`QuickRoute.kt` + `MainActivity.kt` + `QuickRouteTest.kt`**: Added `orbit://windows`, `orbit://android`, and `orbit://tv` direct screen launch routes and unit tests (`85/85` passing).

## Watch Android TV Shortcut Tile (`TvTileService`) (2026-12-09 17:22)
- **`TvTileService.kt` + `OrbitTiles.kt` + `AndroidManifest.xml`**: Added `Orbit TV Shortcuts` tile synced to True Black + selected `OrbitAccent`, showing live TV link status, **TV Air Mouse** primary button, **Back / Play / Mute**, and up to 2 **Pinned TV App Shortcuts** (`TvWatchStore.loadShortcuts()`, auto-refreshed on pin/connect/accent change).
- **`QuickRoute.kt` + `TileActionActivity.kt` + `MainActivity.kt` + `QuickRouteTest.kt`**: Added `orbit://tv`, `orbit://tv/airmouse`, `orbit://tv/nav/<KEY>`, and `orbit://tv/app/<PACKAGE>` routes and tile execution.

## Apple HIG Accessibility, Typography & Native Chrome Polish (2026-12-09 17:10)
- **Contrast & Reduce Motion (`OrbitThemeTokens.kt`, `Theme.xaml`, `TvHomeScreen.kt`, `OrbitTheme.kt`, `PhoneUi.kt`)**: Fixed `BLUE` (`#5B97FF` on `#040B1A` = `6.85:1`) and `TEXT_MUTED` (`#8890A0` = `5.78:1` on cards, `6.13:1` on panels); wired `OrbitMotion.isReduced(context)` across TV, Watch, and Phone animations.
- **Typography, Restraint & Casing (`TvScreen.kt`, `OrbitSettingsScreen.kt`, `OrbitTheme.kt`, `PhoneUi.kt`, `MainActivity.kt`)**: Bumped all Watch `< 11.sp` text to `>= 11.sp`, Phone body/muted to `15.5f`/`13f`, removed decorative section dots and duplicate slogans, and limited solid prominent buttons on Watch `TvScreen` to `OK`.
- **Resizable Windows 11 Native Chrome (`MainWindow.xaml`, `MainWindow.xaml.cs`, `Theme.xaml`)**: Switched `OrbitPC` from fixed borderless `470x750` to resizable `SingleBorderWindow` (`CanResizeWithGrip`, `MinWidth=430`, `MinHeight=640`, immersive DWM dark title bar) and lifted `< 10 pt` desktop text to `11–13.5 pt`.

## Click/Bezel Fix, TV Auto-Start & True Black + 4-Accent Revamp (2026-12-09 16:50)
- **Click & Bezel Fixes (`TvAccessibilityService.kt`, `Wear TvScreen.kt`, `WifiTvClient.kt`)**: Added top-down interactive window node hit-testing (`ACTION_CLICK`/`ACTION_LONG_CLICK`) + WebView/TV-aware scrolling (`ACTION_SCROLL_FORWARD`/`BACKWARD` + gesture/DPAD fallback), fixed `DPAD_CENTER` across API < 33 & visible cursor, disabled Watch `ScalingLazyColumn` rotary hijack in Remote mode (`rotaryScrollableBehavior = null` + `onPreRotaryScrollEvent`), and bound Watch UDP sockets to `wifiNetwork`.
- **TV Boot Auto-Start & Setup Script (`TvKeepAliveService.kt`, `TvBootReceiver.kt`, `connect-tv.ps1`)**: Added foreground service + boot receiver (`BOOT_COMPLETED`, `LOCKED_BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`) and automated wireless/LAN ADB TV installer script `connect-tv.ps1`.
- **Unified True Black (`#000000`) + 4 Accents (`Blue`, `Pink`, `Purple`, `Teal`)**: Overhauled `OrbitThemeTokens.kt`, `TvHomeScreen.kt`, Watch `OrbitTheme.kt`/`HubScreen.kt`/`OrbitSettingsScreen.kt`, Phone `themes.xml`/`PhoneUi.kt`/`MainActivity.kt`, and Windows PC `ConfigStore.cs`/`Theme.xaml`/`MainWindow.xaml`/`MainWindow.xaml.cs` so accent choices dynamically recolor borders, active controls, pills, status indicators, cursor rings, and switches across every app.

## TV APK Sideload + Remote Shortcuts/Bezel Scroll + Unified Obsidian Accent UI (2026-12-09 16:16)
- **Unified Obsidian + Accent Palette (`OrbitThemeTokens.kt`)**: Added shared `#0A0B0F`–`#202430` obsidian surfaces + selectable `Blue`, `Pink`, `Purple`, and `Black` accent tokens (`OrbitAccent` + `OrbitThemeStore`), applied across Watch (`OrbitTheme.kt`, `OrbitSettingsScreen.kt`, `HubScreen.kt`, `TvScreen.kt`, `AirMouseScreen.kt`), Phone (`PhoneUi.kt`, `MainActivity.kt`), and TV (`TvHomeScreen.kt`, `TvServer.kt` live `SET_ACCENT` sync).
- **TV APK Downloader (`ApkDownloadManager.kt`, `TvServer.kt`, `AndroidManifest.xml`, `tv_file_paths.xml`)**: Added `https://`-only APK sideloading (300 MB limit, `PK` ZIP header & redirect validation, progress streamed back to Watch & displayed on TV, launching system PackageInstaller via scoped `FileProvider`).
- **TV App Shortcuts, Remote & Bezel Scroll (`TvAppRegistry.kt`, `TvAccessibilityService.kt`, `WifiTvClient.kt`, `TvScreen.kt`)**: Added installed TV app discovery, Watch-side pinned app shortcuts (`TvWatchStore`), clean D-pad + `Mute`/`Play` remote card, Gboard `Type` + `Get APK` overlays, and always-on Watch6 Classic bezel scroll wheel (`onRotaryScrollEvent` -> `WifiTvClient.sendScroll`) right inside normal TV remote mode.

## Android TV Wi-Fi + Apple/Samsung Spatial UI + Sound Overhaul (2026-12-09 11:01)
- **Skill**: Installed official `android/skills@leanback-to-compose-tv-migration` (`.agents/skills`, 38 project skills total). Backup created at `Orbit-backups\orbit-tv-redesign-20261209-1045`.
- **Shared TV Protocol & Audio (`TvProtocol.kt`, `OrbitSoundEngine.kt`)**: Added private-LAN RFC1918 guard, ECDH P-256 + 6-digit SAS verification, HMAC-SHA256 TCP/UDP motion (`0x10`) & bezel scroll (`0x14`) framing, NSD + `ORBITTV1` pairing beacon, `TvTextAssembler`, and synthesized `SoundPool` cues (`CONNECTING`, `CONNECTED`, `DISCONNECTED`, `DISCOVERED`, `TAP`).
- **Companion TV App (`:tvApp`)**: `TvAccessibilityService` floating spatial pointer overlay, `dispatchGesture` click/long-press/drag/web-scroll, `ACTION_SET_TEXT` keyboard insertion, `TvServer` LAN TCP/UDP/NSD service, and `TvHomeScreen` (`androidx.tv:tv-material:1.1.0`) with ambient aura, frosted glass cards, 6-digit code display, and Pair New Device control.
- **Watch 3-Slice Hub, Discovery Popup & Spatial Mode (`:wearApp`)**: Adaptive `HubScreen` / `HubHitTest` (2-slice when unpaired; Left=PC / Right=Phone / Lower=TV / Center=Settings once TV paired), Home-screen discovery popup on TV pair beacon, Settings TV pairing + `Glass UI` vs `Classic` secondary mode + sound mute toggles in `OrbitTheme.kt`/`OrbitSettingsScreen.kt`, and `AirMouseScreen` TV Wi-Fi streaming + physical bezel web scrolling (`WifiTvClient.sendScroll`).
- **Phone Frosted Spatial Overhaul (`:phoneApp`)**: Updated `PhoneUi.kt`, `themes.xml`, `MainActivity.kt`, and `PhoneWearListenerService.kt` with spatial obsidian gradients, specular borders, pointer-down spring press feedback, technical sound toggle, and routine trigger audio cue.

## Air Mouse Root-Cause Fix + Windows App Launcher (2026-12-09 10:00)
- **BLE stability (`BleServer.kt`)**: Added `onNotificationSent` `notifyAck` pacing (`120 ms` timeout + 8 ms retry) and conflated both `MOUSE` and `MOUSE_ABS` inside `flushMouse()`, preventing `reliableChannel` flooding and 16 s heartbeat timeouts.
- **Touch/HUD isolation (`AirMouseScreen.kt`)**: Separated the touch gesture `Box` behind the control `Column` so tapping `Center`, `Calibrate`, sensitivity chips, `TYPE`, or `Back` cannot freeze or send stray clicks, and removed the `25° resumeGate` trap.
- **Wrist-ergonomic pointing & DPI scaling (`MotionMath.kt`, `WristPointer.kt`, `MouseMapper.kt`, `AirMouse.kt`, `InputController.cs`)**: Horizon-projected + calibrated wrist-hinge quaternion delta motion (`TYPE_GAME_ROTATION_VECTOR`), 3-step `WristCalibrationWizard` + 3-slot `WristCalibrationStore`, retuned `OneEuroFilter`, `Center` cursor recentering (`32768, 32768`), and `primaryScreenHeight / 1080` relative scaling on Windows.
- **Open PC app (`PcAppRegistry.cs`, `BleProtocol.cs`, `CommandRouter.cs`, `MainWindow.xaml.cs`, `PcProtocol.kt`, `BleServer.kt`, `OrbitApp.kt`, `WindowsScreen.kt`)**: Allowlist-only `shell:AppsFolder` + Start Menu app discovery on PC, chunked BLE JSON push (`0x44`), `GET_PC_APPS` / `OPEN_PC_APP:<id>` routing, and searchable `PcAppPickerScreen` (`pc://apps`) on the watch.

## Major Refinement Update (2026-12-09 09:34)
- **Air Mouse P0/P1**: resolved duplicate `resumeAfterClick()` in `AirMouseScreen.kt`; verified exact corner-map calibration, rest latch, 1€ filter, and touch-first gestures (tap left, 2-finger tap right, 2-finger hold drag, bezel nudge).
- **Gboard text transfer**: backed up and removed `Voice/`, `Audio/`, `WatchVoiceRecorder.kt`, `Adpcm.kt`, `RECORD_AUDIO`, and API key config. Added `TYPE` + `TypingOverlay` in `AirMouseScreen.kt`, chunked UTF-8 `TEXT_CHUNK` (`0x53`) + `TEXT_STATUS` (`0x42`) in `PcProtocol.kt`/`BleProtocol.cs`, and `TextAssembler`/`TextTransferService`/`InputController.TypeText` (`VK_RETURN` + `KEYEVENTF_UNICODE`) + `TextInputCard` on PC.
- **Installed-app picker & editable routines**: added `Paths.APPS` / `InstalledApp` / `RoutineValidator` in `shared/Protocol.kt`; added `InstalledApps.kt` (PackageManager `<queries>` + package-change `BroadcastReceiver`), searchable app picker with icons, and full step parameter/wait editing in `RoutineEditorActivity.kt`; added on-watch phone app launcher & routine editor in `AndroidScreen.kt`.
- **Connectivity**: added `BluetoothAdapter.ACTION_STATE_CHANGED` handling in `BleServer.kt` + BT-required Air Mouse notice, `Radio.StateChanged` + full exception logging in `BleClient.cs`, nearby-first Data Layer routing with cloud/mobile-data fallback in `WatchRemoteClient.kt`/`WearSync.kt`, and documented LAN-only Wi-Fi architecture (blocked only by `AGENTS.md` `no INTERNET` rule pending user approval).
- **Watch UI revamp & perf**: redesigned `OrbitTheme.kt`, `HubScreen.kt`, `WindowsScreen.kt`, `AndroidScreen.kt`, `AirMouseScreen.kt`, `OrbitSettingsScreen.kt`, `QuickActionScreen.kt`, and Tiles (`OrbitTiles.kt`, `WindowsTileService.kt`, `AndroidTileService.kt`) with dark Linux-inspired boxy cards/buttons, `OrbitGlyph` icons, selective monospace, press scale + haptics; scoped state collection inside `OrbitApp` screens and moved startup phone query off main thread.

## Recovered feature state (from `.superpowers/sdd/*/progress.md`)
The `2026-12-02-orbit` plan is implemented through Task 18, with Task 20 docs and
a partial Task 19 hardware spike. Highlights:
- Orbit naming, app labels, and release APKs.
- Shared Android app actions (`CLOSE_ALL_APPS`, `MINIMIZE_ALL_APPS`).
- Phone close-all/minimize, Orbit phone UI, permissions, routines, recording,
  templates, lock/unlock, battery.
- Watch protocol/pairing/sensitivity logic, stores/link state, BLE GATT server.
- Watch hub/theme/settings/shell, Windows screen, Android screen, air mouse.
- PC config/log/autostart, input/window helpers, BLE client/pairing/router,
  WPF shell, tray, single-file packaging.
- Watch tile and quick actions (`orbit://open`, `orbit://airmouse`).

The `2026-11-30-recording-templates-battery-lock` plan was completed earlier and
is reflected in the phone and watch features above.

### Pairing root cause (2026-12-05)
The PC's Realtek Bluetooth adapter had been left disabled by a failed
`Disable-PnpDevice`. After a reboot and `pnputil /enable-device`, a 20 s scan saw
the watch advertising the Orbit service at ~-69 dBm. Orbit was restarted against
the working radio; watch-side approval was not completed.

## Recovery work (2026-12-06)
- Repointed `WatchRemote/local.properties` to the current SDK.
- Installed .NET 8 SDK 8.0.428.
- Installed 10 official Android skills; created 3 project skills.
- Created `AGENTS.md`, `PROJECT_CONTEXT.md`, `SKILLS.md`, `TEST_REPORT.md`,
  `RECOVERY.md`, and this file.
- Corrected two install-script output strings from "Watch Remote" to "Orbit".
- Upgraded `connect-both.ps1`: reuses already-connected devices, pre-fills mDNS
  endpoints, supports `-Phone`/`-Watch`/`-PairPhone`/`-PairWatch`/`-SkipBuild`,
  and reports adb failures instead of aborting.
- Re-ran baseline Android unit tests/builds and PC tests (see `TEST_REPORT.md`).

## BLE stability + air mouse (2026-12-06)
Backup before changes:
`C:\Users\Teseract\OneDrive\Documents\Orbit-backups\orbit-20261206-202025`.

### BLE root cause and fix
- `BleClient.RunAsync` disposed the live `GattLink` in a `finally` immediately
  after `ApproveAsync`, then entered the connected loop on a disposed link. The
  watch re-advertised, so the PC reconnected every 11–13 s.
- The link now stays alive for the whole session. `ValueChanged` is attached
  before CCCD subscription; disconnect waits on `ConnectionStatusChanged` and
  `GattSession.SessionStatusChanged` with a 500 ms poll as a safety net.
- The PC now sends `HeartbeatAck` (`0x41`) through the serialized write gate.
- Watch auth timer moved to CCCD enable (15 s) with a 30 s connection guard.
  Mouse deltas are accumulated and coalesced into one packet by a single
  serialized writer; clicks, commands, and heartbeats use a reliable channel
  polled first. Connection, MTU, CCCD, auth timeout, and notify
  failures log under tag `OrbitBle`.
- `BleClient` approval timeout is 15 s because it only runs with a stored token;
  first-time pairing keeps the 60 s window.

### Air mouse
- `AirMouse` uses `TYPE_GAME_ROTATION_VECTOR` (fallback rotation vector, then
  gyro), 100 Hz sampling, quaternion-delta angular velocity, 20 ms sends.
- `MouseMapper` uses a 1 euro filter, radial dead zone, speed-dependent gain,
  and sub-pixel remainder decay.
- `ClickDetector` implements wrist twist: positive Z = left, negative Z = right,
  2.2 rad/s + 0.12 rad threshold, 400 ms cooldown, re-arm below 0.5 rad/s.
- The full-screen tap/long-press click layer was removed. Back and sensitivity
  chips remain.
- Single-pinch is not implemented: no public Wear OS/Samsung API exposes it on
  this watch. Wear OS 7 one-handed gestures are double-pinch/wrist-turn only,
  Pixel Watch-first, and live in Compose M3.

### Skills
- Added `orbit-ble-connectivity` and `orbit-air-mouse` under `.agents/skills`;
  OpenCode discovery was confirmed by the harness.

### Gates
- Phone 26 tests, wear 40 tests (added `ClickDetectorTest`, `MotionMathTest`,
  expanded `MouseMapperTest`), PC 21 tests: 0 failures.
- `phoneApp`/`wearApp` release APKs and the self-contained `Orbit.exe` rebuilt.
- Hardware gates are **unverified**: `adb devices` was empty. This includes the
  10-minute one-connect test, genuine drop/reconnect, latency/drift, and click
  accuracy.

## Tiles, Windows UI, performance, reconnect (2026-12-07)
Backup before the tile split:
`C:\Users\Teseract\OneDrive\Documents\Orbit-backups\orbit-tiles-pre-split-20261207-221819`.

### Windows companion redesign
- Rebuilt the paired/unpaired layout: status dot, watch card with battery bar and
  live "last seen", control grid, read-only sensitivity pills, settings card,
  auto-hiding notices, styled scrollbar, and a proper scan placeholder.
- The pairing card sits directly under the watch card when unpaired, because
  pairing is the primary first-run action.
- Verified with `PrintWindow(..., 2)` captures: the paired window (470×750)
  shows the full `Galaxy Watch6 Classic (17JW)` name, controls, sensitivity, and
  settings/footer without clipping; the unpaired view opens on the pairing card
  with the scan/list placeholder.
- Control remains one-way; the sensitivity display says to adjust on the watch.

### Tiles
- Replaced the single combined tile with `WindowsTileService` (PC status dot,
  direct Air Mouse, prev/play/next, Lock PC) and `AndroidTileService` (phone
  status/battery, media, Find phone, Flashlight).
- Shared `OrbitTiles.requestUpdate` refreshes both tiles safely; `BleServer`
  only triggers it when `(link, paired)` changes, and updater failures are
  swallowed per tile.
- Android route allowlist extended with `FIND_PHONE_START` and
  `FLASHLIGHT_TOGGLE`; `QuickRouteTest` covers both.
- Both services are registered with labels `Orbit Windows`/`Orbit Android` and
  appear in `dumpsys package` after install.
- **Unverified:** adding the tiles to the carousel, their circular layouts, and
  every tile action. This requires the watch UI.

### Navigation performance
- Panel confirmed at 60 Hz (only mode `480×480 @ 60.000004`).
- Baseline loop of 15 screen switches: 419 frames, 52 janky (12.41%), 50th 22 ms,
  90th 57 ms, 95th 101 ms, 99th 150 ms, 8 missed vsync, 47 slow UI frames.
- Changes: screen fades no longer animate layout size
  (`ContentTransform.using(null)`); the hub background, slash, and gear are
  cached with `drawWithCache` instead of rebuilding brushes/offsets per frame.
- Post-change run: 345 frames, 45 janky (13.04%), 50th 26 ms, 90th 69 ms, 42 slow
  UI frames. Four further 3-switch rounds measured ~8.5–8.9% janky frames.
- Memory/threads across 12 navigation cycles: PSS flat near 43 MB, 31 threads —
  **no cumulative leak** from repeated navigation or reinstall.
- Honest result: the two edits produced no repeatable win; jank is dominated by
  first composition of each destination screen. A Perfetto/simpleperf trace is
  the next step if navigation jank still needs to come down.
- `adb install -r` of the rebuilt release APK (same debug cert) preserved pairing
  and app data.

### Reconnect bug and watchdog
- Reproduced: after a watch-app restart, Windows kept the old GATT link marked
  connected, so the PC waited for a disconnect that never arrived while the
  watch expired its 30 s guard and showed "Connecting".
- Fixed in `BleClient`: a 15 s heartbeat-staleness watchdog ends the stale
  session (the watch sends a heartbeat every 2 s), and the disconnect watcher
  gets a linked `CancellationTokenSource` so it stops immediately.
- Hardware evidence: watch app killed ~22:49:39 → PC logged
  `BLE heartbeat missing for 16 s; reconnecting` at 22:49:55, ended session 1,
  re-authenticated as session 2 at 22:50:05; watch logged
  `notifications enabled` at 22:50:04. Both UIs then showed Connected.

### Screen-off and reopen behavior
- `MainActivity.onStop` already stops the BLE server, so Orbit is foreground-only by
  design. Screen-off at 22:54:37 ended heartbeats; the PC watchdog ended session 2
  at 22:54:53 (16 s), and reopening Orbit authenticated session 3 at 22:56:25.
- This is correct, not a regression: the PC no longer shows a stale "Connected"
  while Orbit is closed, and it reconnects within seconds of reopening.
- The 10-minute idle gate therefore needs Orbit in the foreground with the screen
  kept awake; otherwise the watch deliberately ends the session.

### Pairing re-verified
- Full flow on hardware: watch showed code `617815`, the PC pairing card showed
  the same code, Approve on the watch succeeded, and the PC token was refreshed.
- Watch hub: `TESERACT · Connected`; PC: Connected, battery 59%, live last-seen.

### Air mouse layout and stationary drift
- The instruction/hint line no longer overlaps the crosshair; it sits above it
  (`%TEMP%\watch-airmouse2.png`).
- With Air Mouse open and the watch untouched on a desk, the PC cursor moved
  **0 px over 10 s**. This is consistent with working bias calibration, but a
  real motion test is still required: a silent notification path would also show
  0 px, so this does not prove cursor injection end to end.
- A "closed" comparison moved 89.5 px; that sample was contaminated (the physical
  mouse was in use) and is not counted.

### Gates
- Wear 44 tests (9 suites), phone 26 tests (8 suites), PC 25 tests: 0 failures.
- `wearApp-release.apk` rebuilt (2,615,193 bytes, 2026-12-07 22:46) and installed
  with `adb install -r`.
- `pcApp\dist\Orbit.exe` rebuilt (187,213,203 bytes, 22:50).
- Hardware verified: pair/approve, restart recovery, screen-off/reopen recovery,
  PC/watch state agreement, one watch→PC command (`Minimized all windows`,
  2026-12-07 23:02:21).
- Hardware unverified: cursor feel/drift/latency, twist clicks, tile add/render,
  phone install, battery drain, 10-minute idle stability.

## Absolute air mouse + voice typing (2026-12-08)
Backup before changes:
`C:\Users\Teseract\OneDrive\Documents\Orbit\Orbit-backups\orbit-airmouse-voice-pre-20261208-191729`.

### Gestures (fixed by the user)
- Bezel clockwise: left click; counter-clockwise: right click; one detent = one
  click. 120 Compose px per detent is an estimate and needs a hardware spike.
- Two-finger press-and-hold on the background: left button down; 100 ms hold
  gate and 120 ms settle, then the pointer follows the wrist; release sends the
  button up. Cancel, disconnect, app stop and PC shutdown all release buttons.
- Wrist-twist click is removed from the default path. `ClickDetector` and
  `MouseMapper` remain in the tree so the old relative path can be restored.
- `Precision` is gone from the watch UI. Slow/Normal/Fast now scale the angular
  range (1.3x / 1.0x / 0.75x), not a global gain.

### Pointing
- `AbsolutePointer` derives yaw/pitch from the device +Y column of the game
  rotation vector, so roll does not move the cursor. Forearm ray, cubic response
  (`0.2|t| + 0.8|t|^3`), 1 euro filter (1.5 Hz / 0.02), 55 Hz output cap.
- On screen open the current pose is the neutral pose and the cursor is sent to
  the screen centre. `Center` re-anchors. Freeze/resume after voice uses a 25°
  re-acquire gate; drag resumes without the gate.
- Five-pose calibration (centre, right, left, top, bottom) averages 700 ms per
  pose, requires 1.5° stability, uses the smaller side range, and clamps to
  3–60°. Calibration is persisted; the neutral pose is always re-captured at
  runtime.
- PC injection uses `SendInput` absolute + `MOUSEEVENTF_VIRTUALDESK`; one display
  is present (1366×768).

### Voice
- Watch: centre mic, press-and-hold, 16 kHz mono `VOICE_RECOGNITION` capture,
  IMA ADPCM 4-bit, 500-byte chunks (~62.5 ms) with predictor/step index per
  packet, 60 s cap enforced on the final read, no file written. `RECORD_AUDIO`
  is declared with `microphone required=false`; no INTERNET permission.
- BLE: `AUDIO_START 0x50`, `AUDIO_DATA 0x51`, `AUDIO_END 0x52`,
  `VOICE_STATUS 0x42` (PC→watch status only). Voice needs MTU ≥ 517 (509-byte
  notification). The writer prioritizes reliable control > audio > relative
  mouse; audio uses a 120-packet drop-oldest queue so clicks/heartbeats cannot
  stall.
- PC: `AudioAssembler` decodes each packet independently and builds a 16 kHz
  mono WAV in memory; `TranscriptionClient` posts it once to
  `https://api.openai.com/v1/audio/transcriptions` with model `gpt-transcribe`.
  The key is DPAPI-protected (`CryptProtectData`) in config.json; consent and
  key are separate. Audio is never written to disk or logged.
- Insertion: UIA classifies the focused element. Password fields are refused.
  Editable fields get Unicode `SendInput`; no editable focus copies to the
  clipboard instead. Read-only `ValuePattern` fields are not treated as editable.
- Watch status codes: 0 ready, 1 disabled, 2 transcribing, 3 inserted,
  4 copied, 5 no speech, 6 password field, 7 error, 8 too long, 9 provider
  unsupported.

### Gates (2026-12-08)
- Wear 63 tests, 0 failures (13 suites): new `AbsolutePointerTest`,
  `RotaryClicksTest`, `AdpcmTest`, `PointerCalibrationWizardTest`;
  `PcProtocolTest` extended.
- PC 32 tests, 0 failures: new `AudioTests` (ADPCM decode, WAV assembly, gap
  counting, truncation); `BleProtocolTests` extended for absolute/button/audio.
- `wearApp-release.apk` (2,631,641 bytes, 2026-12-08 19:57:16) and
  `pcApp\dist\Orbit.exe` (187,245,971 bytes, 19:54) rebuilt; the phone APK is
  unchanged. APK permissions: `VIBRATE`, `RECORD_AUDIO`, Bluetooth; **no
  INTERNET**. ApplicationId is still `com.pieceofsheit.watchremote`; signer is
  still `ce39fa49…`, so `adb install -r` preserves pairing/data.
- The release PC exe starts in `--tray` mode and logs startup without an
  exception; the window layout was **not** visually inspected.
- ADB unavailable (`adb devices` empty). Nothing installed, nothing exercised on
  hardware.

### Hardware unverified
- Bezel detent size and clockwise/ccw direction; false/missed clicks.
- Two-finger detection on the real panel; drag start/settle; button release on
  app stop and disconnect.
- Absolute pointing: reach, corners, small targets, drift with the hand still,
  slow/fast response, posture changes, calibration wizard.
- Voice: permission prompt, capture level, MTU/throughput, packet gaps,
  transcription accuracy (English/Hindi/mixed), insertion, password refusal,
  clipboard fallback, 60 s cap.
- The watch screen timeout is still 600000 ms from benchmarking; **restore it to
  ~15 s** after the hardware session. Auto-rotate must stay off and was not
  written by this work.

### Air-mouse accuracy rework (2026-12-08, later)
- **Mapping:** replaced the cubic response (`0.2|t| + 0.8|t|³`, 2.6× slope at the
  edge, 0.2× at the centre) with a gentler quadratic
  (`0.45|t| + 0.55|t|²`). Edge slope drops to ~1.55×, so edge targets are less
  twitchy while the centre still gets precision.
- **Asymmetric ranges:** calibration now stores positive and negative yaw/pitch
  ranges separately. The old single symmetric range made the shorter wrist
  direction clip before the screen edge.
- **Filter:** 1 euro `beta` raised from `0.02` to `2.2` (radians/rad/s), minimum
  cutoff `1.8 Hz`, derivative cutoff `1.2 Hz`. A 16° step now reaches ~90% in
  about 100 ms instead of ~300 ms; rest is still smoothed heavily.
- **Deadband:** calibration measures still-pose standard deviation for yaw and
  pitch and applies 2.5σ hysteresis (enter at σ·2.5, leave at 0.55× the band).
  Plain sensor noise no longer makes the cursor shimmer.
- **Sampling:** sensor period 20 ms → 10 ms, send interval 18 ms → 15 ms.
- **Calibration flow:** Full setup captures centre, right, left, top, bottom,
  then a 1.6 s drift measurement; Quick tune re-centres and re-measures noise
  while keeping saved ranges. A live preview dot with Slow/Normal/Fast runs
  before Save/Retry/Cancel.
- **Tests:** `AbsolutePointerTest` now covers edge reach, centre precision,
  noise deadband, asymmetric ranges, range scaling, roll invariance and invalid
  poses. `PointerCalibrationWizardTest` covers per-side ranges and quick tune.

### Multi-provider voice (2026-12-08, later)
- Provider registry: OpenAI, Google Gemini, Anthropic Claude, DeepSeek,
  OpenRouter, and a custom OpenAI-compatible endpoint. The PC Voice card selects
  the provider and model, saves a per-provider DPAPI key, and has a connection
  test.
- Request shapes: OpenAI/custom use multipart `/audio/transcriptions`;
  DeepSeek uses multipart `/v1/tools/asr` with no model; OpenRouter uses JSON
  `input_audio` base64; Gemini uses `generateContent` with `inline_data`.
- Anthropic is shown but marked unsupported: Claude has no audio input or
  speech-to-text API. The PC reports status 9 and the watch shows
  "Provider has no speech-to-text" instead of pretending to transcribe.
- Keys are stored per provider in `VoiceKeys` (DPAPI-protected). The old
  `VoiceKeyProtected`/`TranscriptionModel` fields migrate into the OpenAI slot
  on load. Keys are never logged or sent anywhere except the selected provider.
- The connection test uploads a 0.35 s silent WAV, not microphone audio.

### Gates (2026-12-08, accuracy + providers)
- Wear: 68 tests, 0 failures (13 suites), including the rewritten pointer and
  calibration suites.
- Phone: 26 tests, 0 failures (8 suites).
- `:phoneApp:assembleRelease` and `:wearApp:assembleRelease` green; APK still
  `com.pieceofsheit.watchremote` with no `INTERNET` permission.
- PC: 46 tests, 0 failures (`OrbitPC.Tests`), including provider registry,
  local-validation, config-migration, key-redaction and request-ToString tests.
- `powershell -File .\pcApp\build-pc.ps1` rebuilt `pcApp\dist\Orbit.exe`
  (187,274,643 bytes, 2026-12-09 07:46); `wearApp-release.apk` is 2,648,025 bytes
  (07:50). The release exe started in tray mode (`Orbit started. Paired=True,
  Tray=True.`) with no exception. The window layout was **not** visually
  inspected.
- The watch and phone release APKs are installed and hash-matched. The watch
  build completed one authenticated link/command smoke test, but the new Air
  Mouse, calibration and voice paths are not exercised.

### Install evidence (2026-12-09 07:57)
- Watch (SM-R965F, Android 16, 480×480): `lastUpdateTime=2026-12-09 07:57:56`.
  Installed `base.apk` SHA-256 `bedbc5b2…7b2baf` equals
  `wearApp-release.apk` (2,648,025 bytes, 07:50:25).
- Phone (TECNO LH8n, Android 14): `firstInstallTime=2026-12-09 07:57:51`.
  Installed `base.apk` SHA-256 `e94d1919…e091` equals `phoneApp-release.apk`
  (1,421,368 bytes, 2026-12-06 18:24).
- Both devices were online at 08:18 as `10.0.0.3:39497` (watch) and
  `10.0.0.4:39319` (phone). Watch `screen_off_timeout=600000`,
  `accelerometer_rotation=0`.
- New-build smoke: PC connected at 07:59:48, MTU 517, session 1 authenticated;
  `Minimize all` executed at 08:01:04. No Orbit process was running at 08:18 and
  the Windows Application log had no crash event; the cause was not determined
  (likely a user quit).
- No `INTERNET` permission is present in the installed watch package.

### Live provider evidence (user-run, 2026-12-08 21:00–21:07)
- The watch (previous installed APK) connected to the new PC build at MTU 517;
  Minimize all and Close all both executed.
- The new Voice card reached live services: the log records a Gemini-style
  `HTTP 503: This model is currently experiencing high demand` and a
  DeepSeek-style `HTTP 402: Insufficient Balance (request_id: …)`. Both messages
  were parsed and displayed, not crashes.
- Those are model-availability/account failures, so no transcript was produced.
  They do confirm the provider selection, per-provider key storage and the
  connection-test path end to end. Key redaction was added afterwards and is
  unit-tested; OpenAI, OpenRouter and custom endpoints were not exercised.


## Next queue
1. **Watch hardware session.** The new build is already installed; reinstall only
   if the APK hash changes. Keep the watch awake and run the bezel spike first. If
   rotary or two-finger delivery is unreliable, **stop and ask for a fallback**;
   do not silently change the mappings.
2. **Pointing gate.** Run full setup and quick tune; check screen corners, small
   targets, stationary drift, slow/fast motion, and recovery after voice/drag.
   Confirm the preview dot matches the saved result. Tune only from measurements.
3. **Voice gate.** Enable consent, pick a provider, save its key, run the
   connection test, then test English, Hindi, mixed speech, no-field copy,
   password refusal, and the 60 s cap. Confirm audio is not retained and each
   provider's key survives a restart. Anthropic should report "unsupported".
4. **Restore and confirm settings.** Set the watch screen timeout back to ~15 s;
   confirm auto-rotate is still off (do not write it).
5. **Tiles on the watch** (unchanged): add both tiles, check circular layouts,
   exercise every action (Air Mouse, media, Lock PC, Find phone, Flashlight).
6. **Phone checks.** The phone APK is installed (hash-matched); verify pairing and
   the data layer, phone tile, battery, notifications, and quick actions.
7. **BLE idle gate** (unchanged): 10 minutes with Orbit foregrounded and the
   screen awake — one session, zero reconnects; then one genuine radio drop with
   exactly one reconnect.
8. **Battery, performance, manual checklist** (unchanged): 10-minute air-mouse
   drain, a Perfetto trace only if jank is still noticeable, and the full
   `orbit-device-testing` checklist.

