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
| | `wearApp/.../wear/HubScreen.kt` | Adaptive 2-split / 3-slice spatial dial + Settings center + TV discovery toast |
| | `wearApp/.../wear/AirMouse.kt` & `WristPointer.kt` | Rotation-vector sensor pipeline, 1 Euro filter, calibration wizard, dwell & twist detectors |
| | `wearApp/.../wear/AirMouseScreen.kt` | Cursor pad, single/two-finger clicks, drag, bezel nudge/scroll, calibration UI, keyboard overlay |
| | `wearApp/.../wear/BleServer.kt` & `PcProtocol.kt` | Watch BLE GATT peripheral server, pairing state machine, mouse coalescing, packet framing |
| | `wearApp/.../wear/WifiTvClient.kt` | LAN UDP beacon/NSD discovery, ECDH pairing, TCP+UDP remote/cursor streaming |
| | `wearApp/.../wear/OrbitTileService.kt` & `OrbitTiles.kt` | Unified `Orbit Shortcuts` Watch Tile (auto-shows connected TV / Phone / PC) |
| **Phone App (`phoneApp`)** | `phoneApp/.../PhoneWearListenerService.kt` | Receives Wear Data Layer messages and runs actions/routines |
| | `phoneApp/.../RoutineAccessibilityService.kt` | Replays taps/scrolls/text & lock/unlock; records custom UI routines |
| | `phoneApp/.../PhoneController.kt` & `InstalledApps.kt` | Volume, ringer, flashlight, media session, close/minimize all, installed app list |
| | `phoneApp/.../MainActivity.kt` & `PhoneUi.kt` | Permissions dashboard, routine templates/editor, battery/status UI |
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

### 2. Tune Air Mouse Sensitivity, Dwell, or Twist Sensitivity
- Edit `MouseMapper`, `DwellDetector`, and `WristTwistRightDetector` in `src/wearApp/.../WristPointer.kt`, or sensor intervals/grace windows in `src/wearApp/.../AirMouse.kt`.
- Verify changes with `.\gradlew.bat :wearApp:testDebugUnitTest` (check `WristPointerTest.kt`).

### 3. Add a New Theme Accent or Customize the App Icon
- Colors live in `src/shared/.../OrbitThemeTokens.kt` (`OrbitAccent`) and `src/pcApp/OrbitPC/MainWindow.xaml.cs` (`AccentThemes`).
- App icons are vector XMLs in `wearApp/src/main/res/drawable/ic_launcher.xml`, `phoneApp/src/main/res/drawable/ic_launcher.xml`, `tvApp/src/main/res/drawable/tv_icon.xml`, plus `pcApp/OrbitPC/Assets/orbit.ico`.

### 4. Rebuilding & Refreshing Prebuilt Outputs
From `src/`:
```powershell
# Rebuild Windows Orbit.exe + OrbitSetup.exe
powershell -ExecutionPolicy Bypass -File .\pcApp\build-pc.ps1

# Rebuild all 3 Android release APKs (requires ANDROID_HOME or src/local.properties)
.\gradlew.bat :wearApp:assembleRelease :phoneApp:assembleRelease :tvApp:assembleRelease --console=plain
```
Copy the updated outputs into `..\binaries\` and `..\installer\OrbitSetup.exe` to keep the distribution synced.
