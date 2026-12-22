# Modifying Orbit with AI Coding Assistants

This package includes everything needed for an AI coding assistant (**Claude**, **Codex**, **Gemini**, **Cursor**, **Antigravity**, **OpenCode**) to understand, modify, test, and rebuild Orbit safely.

`AGENTS.md` is placed at the root of `open-source/` so most AI tools auto-load project rules and constraints automatically.

---

## Starter Prompt Template for Any AI

Paste this when starting a fresh AI session inside `open-source/`:

> Read `AGENTS.md`, `AI_GUIDE.md`, and `docs/ARCHITECTURE.md`.
> I want to make the following change in `src/`: **[describe your feature or tweak]**.
> Follow all invariants in `AGENTS.md`, update or add unit tests, run all Android + .NET tests and release builds, and refresh `binaries/` when done.

---

## Codebase Map (Where Everything Lives)

| Area | Key Files Inside `src/` | Purpose |
| --- | --- | --- |
| **Shared Protocol & Theme** | `shared/src/main/java/.../shared/Protocol.kt` | Wear OS paths, JSON command schemas (`StepType`, `Routine`, `InstalledApp`) |
| | `shared/src/main/java/.../shared/TvProtocol.kt` | TV Wi-Fi opcodes, ECDH/HMAC crypto frames, LAN RFC 1918 guard (`LanSecurity`) |
| | `shared/src/main/java/.../shared/OrbitThemeTokens.kt` | True Black surface tokens & 4 accent palettes (`BLUE`, `PINK`, `PURPLE`, `TEAL`) |
| | `shared/src/main/java/.../shared/OrbitSoundEngine.kt` | Shared `SoundPool` synthesized audio cues |
| **Watch App (`wearApp`)** | `wearApp/.../wear/MainActivity.kt` & `OrbitApp.kt` | App shell, lifecycle (`startBle`/`stopBle`), navigation across Hub/PC/Phone/TV/AirMouse/Settings |
| | `wearApp/.../wear/HubScreen.kt` & `HubHitTest.kt` | Adaptive two-wedge / four-wedge hub, centre settings circle, TV-found Pair/Later and Confirm overlays |
| | `wearApp/.../wear/AirMouse.kt` & `WristPointer.kt` | Rotation-vector sensor pipeline, 1 Euro filter, calibration wizard; dwell and twist clicks removed |
| | `wearApp/.../wear/AirMouseScreen.kt` | Round-safe scrollable layout, single/two-finger clicks, drag, bezel left/right click, calibration UI, keyboard overlay |
| | `wearApp/.../wear/WatchActionController.kt` & `WatchMemoryCleaner.kt` | Approved watch actions, grants, CLEAN_RAM, mute, status |
| | `wearApp/.../wear/BleServer.kt` & `PcProtocol.kt` | Watch BLE GATT peripheral server, pairing state machine, mouse coalescing, packet framing |
| | `wearApp/.../wear/WifiTvClient.kt` | LAN UDP beacon/NSD discovery, ECDH pairing, TCP+UDP remote/cursor streaming |
| | `wearApp/.../wear/OrbitTileService.kt` & `OrbitTiles.kt` | Unified `Orbit Shortcuts` Watch Tile (auto-shows connected TV / Phone / PC) |
| **Phone App (`phoneApp`)** | `phoneApp/.../PhoneWearListenerService.kt` | Receives Wear Data Layer messages and runs actions/routines |
| | `phoneApp/.../RemoteAccessibilityService.kt` | Replays taps/scrolls/text & lock/unlock; records custom UI routines |
| | `phoneApp/.../PhoneCommandExecutor.kt` & `InstalledApps.kt` | Volume, ringer, flashlight, media session, close/minimize all, installed app list |
| | `phoneApp/.../MainActivity.kt`, `PhoneUi.kt`, `WatchActionSender.kt` | Dashboard, Send tab, Settings, battery/status, watch actions (CLEAN_RAM, ring, mute, status) |
| **TV App (`tvApp`)** | `tvApp/.../tv/TvServer.kt` | TCP/UDP LAN server, NSD/beacon broadcaster, app list push, incoming input dispatcher |
| | `tvApp/.../tv/TvAccessibilityService.kt` | Floating Air Mouse cursor overlay, node hit-testing click/scroll, D-pad & text injection |
| | `tvApp/.../tv/TvHomeScreen.kt` | Compose TV UI: pairing code card, connected device card, accent selector |
| | `tvApp/.../tv/TvKeepAliveService.kt` & `TvBootReceiver.kt` | Keeps LAN receiver alive across TV boot and sleep |
| **Windows App (`pcApp`)** | `pcApp/OrbitPC/Ble/BleClient.cs` & `BleProtocol.cs` | Windows WinRT BLE GATT client, reconnect loop, packet parsing |
| | `pcApp/OrbitPC/Input/InputController.cs` | Win32 `SendInput` cursor movement, clicks, drag, Unicode text typing, media keys |
| | `pcApp/OrbitPC/Windows/CommandRouter.cs` & `PcAppRegistry.cs` | Window close/minimize/lock and Start Menu app discovery/launching |
| | `pcApp/OrbitPC/MainWindow.xaml` & `TrayIcon.cs` | Dark WPF dashboard, theme switching, and Windows system tray menu |
| | `pcApp/OrbitInstaller/` | Source project for `OrbitSetup.exe` standalone desktop/ADB installer |

---

## Safe Modification Recipes

### 1. Add a New Windows PC Command
1. Add the command string in `wearApp/.../PcProtocol.kt` (`PcCommand`) and wire a button in `WindowsScreen.kt`.
2. Add the matching handler in `pcApp/OrbitPC/Windows/CommandRouter.cs` (using `PcCommands`).
3. Add a unit test in `pcApp/OrbitPC.Tests/` and run `dotnet test` + `:wearApp:testDebugUnitTest`.

### 2. Tune Air Mouse Sensitivity or Bezel Clicks
- Sensitivity levels live in `Sensitivity.kt`; bezel click mapping lives in `RotaryClicks.kt` (`clickRightForSteps`: left turn = left click, right turn = right click). Dwell and twist clicks are removed permanently; do not re-add them.
- Round-screen spacing lives in `AirMouseScreen.kt`: the main column and overlays scroll with `verticalScroll` and top/bottom padding so corner buttons can reach the centre.
- Verify changes with `.\gradlew.bat :wearApp:testDebugUnitTest` (check `RotaryClicksTest.kt`, `WristPointerTest.kt`).

### 2b. Add or Change an Approved Watch Action
1. Add the action constant to `WatchActionType.ALL` and validate it in `WatchActionRules.validationError` in `src/shared/.../EcosystemProtocol.kt` (add shared tests).
2. Handle it in `src/wearApp/.../WatchActionController.kt` (see `WatchMemoryCleaner.kt` for `CLEAN_RAM`), and add the matching constant/validation in `src/pcApp/OrbitPC/Lan/LanProtocol.cs` (`LanWatchActions`).
3. Add buttons on the PC Watch Actions card (`MainWindow.xaml` / `.xaml.cs`) and/or the phone Watch actions card (`MainActivity.kt` `watchActionsCard`).
4. Run all Gradle and dotnet tests. Never let a controller run an action outside the allowlist.

### 3. Add a New Theme Accent or Customize the App Icon
- Colors live in `src/shared/.../OrbitThemeTokens.kt` (`OrbitAccent`) and `src/pcApp/OrbitPC/MainWindow.xaml.cs` (`AccentThemes`).
- App icons are vector XMLs in `wearApp/src/main/res/drawable/ic_launcher.xml`, `phoneApp/src/main/res/drawable/ic_launcher.xml`, `tvApp/src/main/res/drawable/tv_icon.xml`, plus `pcApp/OrbitPC/Assets/orbit.ico`.

### 4. Rebuilding & Refreshing Prebuilt Outputs
From `src/`:
```powershell
# Rebuild Windows Orbit.exe + OrbitSetup.exe (also copies into ..\binaries\windows and ..\installer)
powershell -ExecutionPolicy Bypass -File .\pcApp\build-pc.ps1

# Rebuild all 3 Android release APKs (requires ANDROID_HOME or src/local.properties)
.\gradlew.bat :wearApp:assembleRelease :phoneApp:assembleRelease :tvApp:assembleRelease --console=plain
```
Copy the updated APKs into `..\binaries\watch\Orbit-Watch.apk`, `..\binaries\phone\Orbit-Phone.apk` and `..\binaries\tv\Orbit-TV.apk` to keep the distribution synced.

### 5. UI Rules for the Round Watch Screen
- Keep Wear UI on Material 2 and the release build.
- Do not place full-width rows in a non-scrollable column near the top/bottom edge. Use `verticalScroll` with `vertical = 48.dp` (or at least 44.dp) top/bottom padding, or a `ScalingLazyColumn` with `contentPadding` top 34.dp and bottom 32–34.dp so corner buttons can scroll into the centre of the circle.
- Test on the real round device; emulator/preview output is not enough.
