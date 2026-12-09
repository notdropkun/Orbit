<div align="center">

<img src="banner.svg" alt="Orbit: one Wear OS watch controlling your PC, phone and TV" width="100%"/>

### Turn one Wear OS smartwatch into a fast, local wireless controller for your **Windows PC**, **Android Phone** and **Android TV / Google TV**. No cloud accounts.

![Wear OS](https://img.shields.io/badge/Wear_OS_3%2B-64D2FF?style=for-the-badge&logo=wearos&logoColor=080B12)
![Windows](https://img.shields.io/badge/Windows_10_%2F_11-5B8CFF?style=for-the-badge&logo=windows&logoColor=white)
![Android](https://img.shields.io/badge/Android_Phone-34C759?style=for-the-badge&logo=android&logoColor=white)
![Android TV](https://img.shields.io/badge/Android_TV_%2F_Google_TV-9B6BFF?style=for-the-badge&logo=googletv&logoColor=white)
![Zero Cloud](https://img.shields.io/badge/Zero_Cloud-080B12?style=for-the-badge&labelColor=64D2FF&label=)
![License: MIT](https://img.shields.io/badge/License-MIT-C78BFF?style=for-the-badge)

</div>

![Orbit Multi-Device Ecosystem & Icons](icons/orbit-ecosystem-map.png)

---

## Why Orbit?

You already wear a computer on your wrist. Orbit makes it the remote for everything else you own.

| | |
| --- | --- |
| **The problem** | Your PC, phone and TV each need their own remote, mouse or app. You get up, reach, or hunt for the right device. |
| **What Orbit does** | Your watch becomes one controller hub. Point with your wrist to move a cursor, tap to click, type by voice or keyboard, and run media, volume and app shortcuts. |
| **How it connects** | PC over Bluetooth LE. Phone over the Wear OS Data Layer (the phone app has `0 INTERNET` permissions). TV over your local Wi-Fi with ECDH P-256 and HMAC-SHA256. No cloud, no account, no sign-up. |
| **Why you can trust it** | Every link is paired with a 6-digit code you approve on the watch. Control is one-way: the watch commands your devices, never the reverse. |

### What you can do with it

- **Air Mouse on PC and TV.** Move the cursor by pointing your wrist, tap to click, two-finger tap to right-click, hold to drag, rotate the bezel to scroll.
- **Type from your wrist** straight into the focused input on your PC or TV.
- **Run your PC.** Media keys, minimize or close all windows, lock the PC, launch any Start Menu app.
- **Run your phone.** Media, volume, ringer, flashlight, find my phone, lock or unlock, app launcher, and recorded UI routines (SOS, Hide, Find Phone templates included).
- **Remote your TV.** D-pad, OK, Back, Home, mute, bezel scrolling and pinned app shortcuts.
- **One tile.** The `Orbit Shortcuts` tile gives quick-launch buttons for whichever devices are connected right now.

### Potential

Orbit is built around one idea: the watch sits in the center and any target device is a module around it. Four devices work today (watch, PC, phone, TV), they share one protocol and one theme, and the whole project is open source and written to be changed, including with AI coding assistants (see [section 8](#8-modifying-orbit-with-ai-or-building-from-source) and [`AI_GUIDE.md`](AI_GUIDE.md)).

---

## Table of Contents

1. [Who Is Around (Ecosystem & Architecture)](#1-who-is-around-ecosystem--architecture)
2. [Icons Showcase & Visual Identity (`icons/`)](#2-icons-showcase--visual-identity-icons)
3. [Folder Layout](#3-folder-layout)
4. [Quick Installation (No Coding Tools Required)](#4-quick-installation-no-coding-tools-required)
5. [Device-by-Device Pairing & Permissions Setup](#5-device-by-device-pairing--permissions-setup)
6. [Complete Feature & Usage Guide](#6-complete-feature--usage-guide)
7. [Security & Engineering Invariants](#7-security--engineering-invariants)
8. [Modifying Orbit with AI or Building from Source](#8-modifying-orbit-with-ai-or-building-from-source)
9. [Troubleshooting](#9-troubleshooting)

---

## 1. Who Is Around (Ecosystem & Architecture)

Orbit follows a strict **Watch-at-the-Center, One-Way Controller** architecture. Your smartwatch initiates actions toward target devices; target PCs, phones, and TVs never control your watch (they only return pairing status, app lists, text-entry results, battery state, and acknowledgements).

| Device | Module | Binary | Link to Watch | Primary Capabilities |
| --- | --- | --- | --- | --- |
| **Galaxy Watch / Wear OS 3+** | `src/wearApp` | `binaries/watch/Orbit-Watch.apk` | Controller Hub | Adaptive split/tri dial, Air Mouse sensor pipeline, keyboard typing, `Orbit Shortcuts` Tile |
| **Windows 10 / 11 PC** | `src/pcApp/OrbitPC` | `Orbit.exe` ([Releases](https://github.com/notdropkun/Orbit/releases/latest)) | **Direct Bluetooth LE (GATT)** | Win32 cursor/clicks/drag, Unicode typing, media keys, Close/Minimize/Lock, Start Menu app launcher |
| **Android Phone** | `src/phoneApp` | `binaries/phone/Orbit-Phone.apk` | **Wear OS Data Layer** (`0 INTERNET`) | Media, volume/ringer/DND, flashlight, find phone, lock/unlock, installed app launcher, UI routines |
| **Android TV / Google TV** | `src/tvApp` | `binaries/tv/Orbit-TV.apk` | **Local Wi-Fi** (`ECDH P-256 + HMAC-SHA256`) | Floating spatial Air Mouse cursor, node + gesture clicks, bezel scroll, D-pad, keyboard & TV app shortcuts |

Shared protocol codecs, theme tokens, and synthesized `SoundPool` audio cues live in `src/shared`.

---

## 2. Icons Showcase & Visual Identity (`icons/`)

Every app launcher icon, banner, Windows `.ico`, and Android action vector used across all four devices lives inside [`icons/`](icons/).

| App Launcher Icon (`256px` PNG / SVG) | Windows Tray & EXE Icon (`orbit-pc.ico`) | Android TV Leanback Banner (`480x270`) |
| :---: | :---: | :---: |
| ![Orbit App Icon](icons/orbit-app-icon.png) | ![Orbit Tray Icon](icons/orbit-tray-icon.png) | ![Orbit TV Banner](icons/orbit-tv-banner.png) |
| Used on Watch, Phone, TV launcher & PC titlebar | Used on `Orbit.exe`, `OrbitSetup.exe`, Shortcuts & System Tray | Used on Android TV / Google TV Home Screen |

### Visual System & Colors
- **Surface Palette**: Obsidian / True Black (`#080B12` / `#000000`) for battery-friendly OLED readability.
- **Icon Mark**: `#64D2FF` orbital ring with upper-right satellite node.
- **User-Selectable Accents** (synced across Watch, Phone, TV, and PC): `Blue`, `Pink`, `Purple`, and `Teal`.
- **Exported SVG Library (`icons/svg/`)**: Contains **24 standard `.svg` vector icons** (`wear_ic_launcher.svg`, `tv_icon.svg`, `tv_banner.svg`, `phone_ic_launcher.svg`, `phone_ic_orbit.svg`, media controls, volume, ringer, flashlight, lock/unlock, recording, and settings glyphs). Wear OS canvas glyphs (`OrbitGlyph`) are rendered natively in `src/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/OrbitTheme.kt`.

---

## 3. Folder Layout

```text
Orbit/
├── README.md                  # You are here — complete setup, usage, icons & AI dev guide
├── AI_GUIDE.md                # Quick-start AI prompt playbook & safe modification recipes
├── AGENTS.md                  # Engineering invariants & build/test gates for AI agents
├── .gitignore                 # Clean Git ignore for Android/Gradle/.NET/IDE/local config
├── installer/
│   ├── OrbitSetup.exe         # Standalone Windows GUI installer: download from Releases (too large for git)
│   └── Install-All.ps1        # Interactive CLI setup script for PC + Watch + Phone + TV
├── binaries/                  # Ready-to-run builds (no compiler or SDK needed)
│   ├── windows/Orbit.exe      # Download from Releases (too large for git)
│   ├── watch/Orbit-Watch.apk
│   ├── phone/Orbit-Phone.apk
│   └── tv/Orbit-TV.apk
├── icons/                     # PNGs, SVG vectors (icons/svg/), Windows .ico, & ecosystem diagram
├── docs/                      # Detailed deep-dive guides & changelog
└── src/                       # Full clean source code (shared, wearApp, phoneApp, tvApp, pcApp, connect-*.ps1)
```

---

## 4. Quick Installation (No Coding Tools Required)

### Option A — Windows Desktop GUI Installer (`OrbitSetup.exe`)
Download **`OrbitSetup.exe`** (and `Orbit.exe`) from the [latest release](https://github.com/notdropkun/Orbit/releases/latest), put them in the `installer\` and `binaries\windows\` folders of the downloaded repo (or run `OrbitSetup.exe` on its own), then double-click **`OrbitSetup.exe`**:
1. Installs `Orbit.exe` locally into `%LocalAppData%\Programs\Orbit\Orbit.exe`.
2. Creates a **Start Menu** shortcut (`Orbit`) so Windows Search immediately finds and opens it.
3. Optionally creates a **Desktop** shortcut (`Orbit`).
4. Optionally enables **Start with Windows** (`HKCU:\...\Run\Orbit` running with `--tray`).
5. Registers **Orbit** in Windows *Installed Apps* for clean one-click uninstallation (`Uninstall.ps1` / `OrbitSetup.exe --uninstall`).
6. **Optional Android Sideloading**: Detects `adb.exe` + `binaries/` automatically so you can also connect USB/Wireless ADB devices and install the Watch, Phone, and TV APKs right inside the setup window.

Silent CLI mode:
```powershell
.\installer\OrbitSetup.exe --silent
```

### Option B — All-Device Interactive Script (`PC + Watch + Phone + TV`)
```powershell
powershell -ExecutionPolicy Bypass -File .\installer\Install-All.ps1
```

### Option C — Manual APK Installation via ADB
Requires [Android Platform Tools (`adb`)](https://developer.android.com/tools/releases/platform-tools):
```powershell
adb devices -l
# Connect wirelessly if not on USB:
adb connect <DEVICE_IP>:<PORT>

adb -s <WATCH_SERIAL> install -r .\binaries\watch\Orbit-Watch.apk
adb -s <PHONE_SERIAL> install -r .\binaries\phone\Orbit-Phone.apk
adb -s <TV_SERIAL>    install -r .\binaries\tv\Orbit-TV.apk
```
> **Important**: Always use the **release** Watch APK (`Orbit-Watch.apk`). Debug Compose builds drop frames significantly on Wear OS hardware.

---

## 5. Device-by-Device Pairing & Permissions Setup

### A. Windows PC ↔ Watch (Bluetooth LE)
Requires **Windows 10 (build 19041+) or Windows 11** with Bluetooth LE enabled.
1. Launch **Orbit** on Windows (from Start Menu, Desktop, or the system tray icon).
2. On your Watch, open **Orbit**, grant Bluetooth permissions, and tap **Windows → Pair PC**. A **6-digit code** appears.
3. On Windows, click **Pair watch** (or right-click tray icon → **Pair watch**).
4. Select your watch from the list and click **Pair selected watch**.
5. Confirm the **6-digit code** matches on both devices, then tap **Approve** on the Watch.
- Pairing requires `MTU >= 40` (keep watch and PC close during initial setup).
- Once paired, future launches reconnect automatically whenever the watch app is open.
- **Unpairing**: Tap **Forget PC** on Watch or **Forget watch** on PC.

### B. Android Phone ↔ Watch (Wear OS Data Layer)
Ensure your Watch and Phone are already linked via Galaxy Wearable / Wear OS companion app.
1. Open **Orbit** on your Phone and grant permissions:
   - **Camera** — Flashlight control
   - **Notification access** — Read & control active media players (`MediaSession`)
   - **Do Not Disturb access** — Silent mode & DND routine steps
   - **Modify system settings** — Screen brightness routine steps
   - **Accessibility → Orbit** — Record/replay UI touch routines & lock/unlock screen
   - **Notifications** — Foreground keepalive notification
   - **Battery → Unrestricted** (Samsung: *Settings → Apps → Orbit → Battery → Unrestricted*) so the phone responds even when screen is off or after reboot
2. Toggle **Start with phone** ON inside the Orbit phone app.
3. On your Watch, open **Orbit → Phone** and tap **Pair Phone** (or confirm the connected phone node).

### C. Android TV / Google TV ↔ Watch (Wi-Fi LAN)
1. Install and open **Orbit** (`Orbit-TV.apk`) on your Android TV.
2. In TV Settings, enable **Accessibility → Orbit** so the spatial cursor overlay, clicks, scrolls, and key events work across apps (allow *Display over other apps* if prompted).
3. Ensure both your **Watch** and **TV** are connected to the **same local Wi-Fi network** (AP/client isolation must be off).
4. Select **Pair New Device** on the TV app — a **6-digit code** appears and the TV broadcasts an encrypted LAN beacon (`ORBITTV1` / mDNS `_orbittv._tcp`).
5. On the Watch **Hub**, tap the discovered TV banner (or go to **Settings → Android TV**), verify the 6-digit code matches, and tap **Approve**.

---

## 6. Complete Feature & Usage Guide

### Watch Hub & Quick Tile
- **Hub Screen**: Opens with a crisp diagonal split (**Windows** / **Phone**, plus **Settings** gear). Once an Android TV is paired, it automatically switches to a tri-target dial (**PC**, **Phone**, **TV**, with **Settings** centered).
- **`Orbit Shortcuts` Tile**: Add Orbit from your watch's tile carousel. It dynamically displays up to **3 quick-launch buttons (`TV`, `Phone`, `PC`)** strictly for devices currently connected.

### Windows PC Control
- **Actions**: Media (`Previous`, `Play/Pause`, `Next`), `Minimize All Windows`, `Close All Windows` (skips Orbit and File Explorer/Shell safely), `Lock PC`, **PC App Launcher** (`Open PC App` picks installed Start Menu apps), and cursor sensitivity (`Slow`, `Normal`, `Fast`).
- **System Tray Menu**: Closing the Windows Orbit window minimizes it to the tray so Bluetooth stays active. Right-click the tray icon for **Open**, **Pair watch**, **Start with Windows**, **Open log** (`%LOCALAPPDATA%\Orbit\orbit.log`), or **Quit**.

### Air Mouse (PC & Android TV)
Tap **Air Mouse** inside either the **Windows** or **Android TV** screen:
- **Move Cursor**: Point naturally with your wrist (`GAME_ROTATION_VECTOR` horizon-stabilized mapping).
- **Left Click**: Single-tap the watch touchpad — or enable **Dwell click** to hover steady for ~1s.
- **Right Click**: Quick **two-finger tap** on the watch screen — or perform a crisp forearm roll when **Dwell click** is enabled.
- **Drag / Highlight Text**: **Two-finger press and hold** (~220 ms), drag with your wrist, then release.
- **Center Cursor**: Tap **Center** to snap cursor back to screen center (`32768, 32768`).
- **Rotary Bezel**: Rotate the watch bezel for **fine cursor nudging** on PC or **smooth vertical scrolling** on TV.
- **Type Text (`Type`)**: Opens the watch keyboard (Gboard / voice dictation) and streams UTF-8 text chunks straight into the focused input box on PC or TV.
- **Calibration**: Tap **Calibrate** for **Quick** or **Full (Top / Right / Center)** posture calibration stored across **3 slots**.
- **Auto-Pause Protection**: Lowering your wrist / screen dim (`ON_PAUSE` / `ON_STOP`), `450 ms` startup grace, and strict `LinkState.Connected` link gating prevent unintended clicks on PC or TV.

### Android Phone Control
- **Hardware & System Controls**: Media transport, Volume `+/-`, Ringer mode (`Normal` / `Vibrate` / `Silent`), Flashlight, Find Phone ring alert, Lock/Unlock screen, Close/Minimize apps, and Installed App Launcher.
- **Routines & Templates**: Includes one-tap templates (**SOS**, **Hide**, **Find Phone**) plus a full UI **Routine Recorder & Editor** (`AccessibilityService`) supporting recorded taps, long-presses, typing, waits, brightness, and DND steps.

### Android TV Control
- **D-Pad Remote**: Full D-pad navigation, `OK`, `Back`, `Home`, `Play/Pause`, `Mute`, and always-on physical **bezel scrolling** right on the remote screen.
- **TV App Shortcuts**: Browse installed TV apps and pin favorites for quick launching.
- **TV Air Mouse**: Uses top-down accessibility node hit-testing (`ACTION_CLICK`, `ACTION_SCROLL_FORWARD/BACKWARD`) with touch-gesture fallback for web browsers and non-Leanback apps.

### Themes & Audio Feedback
In Watch **Settings**:
- Switch between **Spatial Glass** and **Classic** UI modes.
- Change accent colors (`Blue`, `Pink`, `Purple`, `Teal`) — syncs dynamically across Watch, Phone, TV, and PC.
- Toggle synthesized audio cues (`CONNECTING`, `CONNECTED`, `DISCONNECTED`, `DISCOVERED`, `TAP`) on or off.

---

## 7. Security & Engineering Invariants

1. **Zero Cloud Dependency**: Watch ↔ PC runs directly over Bluetooth LE; Watch ↔ Phone runs over Wear OS Data Layer (`phoneApp` declares **0 `INTERNET` permissions**); Watch ↔ TV runs strictly on private RFC 1918 LAN IPs (`LanSecurity.isPrivateLanAddress`) with `usesCleartextTraffic="false"`.
2. **Authenticated Connections**:
   - **BLE**: 6-digit visual code, Watch-side explicit `Approve`, 256-bit random session token, `MTU >= 40` gate, 3-strike bad token rejection, and `LinkState.Connected` packet gating.
   - **Wi-Fi TV**: ECDH P-256 ephemeral key agreement + 6-digit SAS verification + HMAC-SHA256 authenticated frames.
3. **One-Way Control**: Watch issues commands; target devices cannot execute remote actions back onto the Watch.
4. **Shared Android Package Rule**: `wearApp` and `phoneApp` MUST both keep `applicationId "com.pieceofsheit.watchremote"` so Wear OS Data Layer message routing functions properly.

---

## 8. Modifying Orbit with AI or Building from Source

Whether you customize Orbit yourself or hand this repository to an AI coding assistant (**Claude**, **Codex**, **Gemini**, **Cursor**, **Antigravity**, **OpenCode**), everything needed is inside this repository.

### Source Prerequisites
- **Windows (`src/pcApp`)**: Windows 10/11 SDK + [.NET 8 SDK](https://dotnet.microsoft.com/download/dotnet/8.0)
- **Android (`src/shared`, `wearApp`, `phoneApp`, `tvApp`)**: JDK 17+ (e.g. Android Studio's `jbr`) + Android SDK (`compileSdk 37`) + `ANDROID_HOME` (or `src/local.properties` containing `sdk.dir=...`)

### Starter Prompt for Any AI Assistant
> Read `AGENTS.md`, `AI_GUIDE.md`, and `README.md`.
> Make the following change inside `src/`: **[describe your feature or customization]**.
> Keep all invariants (`com.pieceofsheit.watchremote`, Phone `0 INTERNET`, one-way control), add/update unit tests, run the full Android + .NET test and release build gates, and refresh `binaries/` + `installer/OrbitSetup.exe`.

### Codebase Quick Map (`src/`)
| Component | Key Source Paths |
| --- | --- |
| **Shared Protocol, Crypto & Theme** | `src/shared/.../shared/Protocol.kt`, `TvProtocol.kt`, `OrbitThemeTokens.kt`, `OrbitSoundEngine.kt` |
| **Watch Hub, Air Mouse & BLE** | `src/wearApp/.../wear/OrbitApp.kt`, `HubScreen.kt`, `AirMouse.kt`, `WristPointer.kt`, `AirMouseScreen.kt`, `BleServer.kt`, `WifiTvClient.kt`, `OrbitTileService.kt` |
| **Phone Actions & Accessibility** | `src/phoneApp/.../PhoneWearListenerService.kt`, `PhoneController.kt`, `RoutineAccessibilityService.kt`, `InstalledApps.kt`, `PhoneUi.kt` |
| **Android TV Server & Cursor** | `src/tvApp/.../tv/TvServer.kt`, `TvAccessibilityService.kt`, `TvHomeScreen.kt`, `TvKeepAliveService.kt` |
| **Windows PC App & Installer** | `src/pcApp/OrbitPC/Ble/BleClient.cs`, `Input/InputController.cs`, `Windows/CommandRouter.cs`, `MainWindow.xaml`, `Tray/TrayIcon.cs`, `src/pcApp/OrbitInstaller/` |

### Build & Test Commands (Run from `src/`)
```powershell
# 1. Android unit tests & release APKs
.\gradlew.bat :shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest :tvApp:testDebugUnitTest --console=plain
.\gradlew.bat :phoneApp:assembleRelease :wearApp:assembleRelease :tvApp:assembleRelease --console=plain

# 2. Windows PC unit tests, Orbit.exe & OrbitSetup.exe
dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj -c Release --verbosity minimal
powershell -ExecutionPolicy Bypass -File .\pcApp\build-pc.ps1

# 3. Wireless ADB device deploy helpers (from src/)
.\connect-both.ps1   # Phone + Watch
.\connect-tv.ps1     # Android TV
```

---

## 9. Troubleshooting

| Issue | Fix |
| --- | --- |
| **"Bluetooth MTU is too small"** during PC pairing | Move Watch within 1 m of the PC Bluetooth radio, keep the Watch screen awake, and click **Pair watch** again (`MTU >= 40` required). |
| **Watch Connected, PC cursor not moving after sleep** | Wait up to `20 s` for `BleClient` heartbeat recovery, or right-click Tray → **Quit**, toggle Windows Bluetooth off/on, and reopen **Orbit**. |
| **Watch Air Mouse lags / drops frames** | Never run debug APKs on Wear OS; install `binaries/watch/Orbit-Watch.apk` (`assembleRelease`). |
| **"Phone not reachable" after phone reboot** | In Phone **Orbit**, turn ON **Start with phone**, grant Notifications, and set **Battery usage = Unrestricted**. |
| **Watch cannot discover Android TV** | Confirm both Watch & TV are on the same Wi-Fi subnet with AP/client isolation turned off, and open Orbit once on the TV with **Accessibility → Orbit** enabled. |
| **Duplicate "Orbit is already running" on Windows login** | Ensure only `HKCU\...\Run\Orbit` exists (`OrbitSetup.exe` removes duplicate `shell:Startup` shortcuts automatically). |
