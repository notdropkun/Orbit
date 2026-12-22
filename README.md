<p align="center">
  <img src="banner.svg" alt="Orbit — One watch. Every screen." width="100%">
</p>

<p align="center">
  <b>Turn one Wear OS watch into a fast, local controller for your Windows PC, Android phone and Android TV.</b><br>
  No accounts. No cloud. No internet permission on the phone app.
</p>

<p align="center">
  <a href="https://github.com/notdropkun/Orbit/releases/tag/v1.0.0"><img src="https://img.shields.io/badge/Download-v1.0.0-3DDC97?style=for-the-badge&labelColor=0A1224" alt="Download v1.0.0"></a>
  <img src="https://img.shields.io/badge/Wear%20OS-3%2B-64D2FF?style=for-the-badge&labelColor=0A1224" alt="Wear OS 3+">
  <img src="https://img.shields.io/badge/Windows-10%20%7C%2011-3DDC97?style=for-the-badge&labelColor=0A1224" alt="Windows 10 / 11">
  <img src="https://img.shields.io/badge/Android-TV-B388FF?style=for-the-badge&labelColor=0A1224" alt="Android TV">
  <img src="https://img.shields.io/badge/License-MIT-8FA8FF?style=for-the-badge&labelColor=0A1224" alt="MIT License">
  <img src="https://img.shields.io/badge/Tests-268%20passing-3DDC97?style=for-the-badge&labelColor=0A1224" alt="268 unit tests passing">
  <img src="https://img.shields.io/badge/Cloud-Zero-64D2FF?style=for-the-badge&labelColor=0A1224" alt="Zero cloud">
</p>

<p align="center">
  <a href="#-visual-tour">Visual tour</a> ·
  <a href="#-how-it-works">How it works</a> ·
  <a href="#-quick-start">Quick start</a> ·
  <a href="#-features">Features</a> ·
  <a href="#-customize-with-ai">Customize with AI</a> ·
  <a href="#-build-from-source">Build</a> ·
  <a href="#-security--privacy">Security</a>
</p>

---

## ✨ Why Orbit

- **One controller, four devices.** Your watch drives a Windows PC over Bluetooth LE, an Android phone over the Wear OS Data Layer, and an Android TV over your local Wi-Fi.
- **Private by design.** The phone app has **0 `INTERNET` permissions**. PC links use Bluetooth LE only. TV links stay on private local network addresses with ECDH + HMAC encryption.
- **Built for the wrist.** Round-screen layouts, adaptive hub, air mouse with wrist pointing, bezel clicks and a `Orbit Shortcuts` tile.
- **Open to changes.** Full source, build scripts and project skills are in the repo. Give it to any AI coding assistant and ask for the feature you want — see [Customize with AI](#-customize-with-ai).

---

## 📸 Visual tour

<p align="center">
  <img src="mockups/orbit-hero.png" alt="Orbit hero — watch with PC, phone and TV" width="92%">
</p>

| Watch → Windows PC | Watch → Android Phone |
| :---: | :---: |
| ![Watch to Windows PC](mockups/mockup-watch-pc.png) | ![Watch to Android Phone](mockups/mockup-watch-phone.png) |
| **Bluetooth LE GATT**<br>Air Mouse · typing · media · window controls · app launcher | **Wear OS Data Layer · 0 INTERNET**<br>Media · volume · ringer · flashlight · routines |

| Watch → Android TV | Watch hub & Shortcuts tile |
| :---: | :---: |
| ![Watch to Android TV](mockups/mockup-watch-tv.png) | ![Watch hub and Orbit Shortcuts tile](mockups/mockup-watch-experience.png) |
| **Private Wi-Fi LAN · ECDH + HMAC**<br>Absolute Air Mouse · D-pad · bezel scroll · keyboard | **Adaptive hub · Orbit Shortcuts tile**<br>Shows only devices you can use |

---

## 🧭 How it works

<p align="center">
  <img src="icons/orbit-ecosystem-map.png" alt="Orbit architecture map" width="100%">
</p>

```mermaid
flowchart LR
    W["⌚ Wear OS watch<br/>Controller hub"]
    PC["🖥️ Windows PC<br/>Orbit.exe"]
    PH["📱 Android phone<br/>Orbit app"]
    TV["📺 Android TV<br/>Orbit app"]

    W -->|"Bluetooth LE GATT<br/>pair code + token"| PC
    W -->|"Wear OS Data Layer<br/>0 INTERNET on phone"| PH
    W -->|"Private Wi-Fi LAN<br/>ECDH P-256 + HMAC"| TV
```

Orbit follows a strict **watch-at-the-center** design. The watch sends commands to the PC, phone and TV. Target devices reply only with pairing, status, battery, app lists, text-entry results and acknowledgements. The single exception is the fixed **watch-action allowlist**, which each controller can use only after you approve it on the watch under **Settings → Controller access**.

| Device | Module | Build | Link | Main use |
| --- | --- | --- | --- | --- |
| **Samsung Galaxy Watch / Wear OS 3+** | `src/wearApp` | `binaries/watch/Orbit-Watch.apk` | Controller hub | Adaptive hub, Air Mouse, typing, tile, watch actions |
| **Windows 10 / 11 PC** | `src/pcApp/OrbitPC` | built by `src/pcApp/build-pc.ps1` | Bluetooth LE GATT | Cursor, clicks, typing, media, window controls, app launcher, voice |
| **Android 8+ phone** | `src/phoneApp` | `binaries/phone/Orbit-Phone.apk` | Wear OS Data Layer | Media, volume, ringer, flashlight, find phone, lock, routines |
| **Android TV / Google TV** | `src/tvApp` | `binaries/tv/Orbit-TV.apk` | Local Wi-Fi LAN | Air Mouse, D-pad, bezel scroll, keyboard, app shortcuts |

Shared protocol codecs, theme tokens and synthesized sound cues live in `src/shared`.

---

## 🚀 Quick start

### Download Orbit for Windows

Download `OrbitSetup.exe` (installer) and `Orbit.exe` (standalone) from the [v1.0.0 release](https://github.com/notdropkun/Orbit/releases/tag/v1.0.0).

### What is in the repo

| File | In repo? | Notes |
| --- | --- | --- |
| `binaries/watch/Orbit-Watch.apk` | ✅ | Release APK for the watch |
| `binaries/phone/Orbit-Phone.apk` | ✅ | Release APK for the phone |
| `binaries/tv/Orbit-TV.apk` | ✅ | Release APK for Android TV |
| `installer/Install-All.ps1` | ✅ | Interactive PC + ADB install helper |
| `installer/OrbitSetup.exe` | Release asset | Over 100 MB, so it is on the [v1.0.0 release](https://github.com/notdropkun/Orbit/releases/tag/v1.0.0). You can also build it with `src/pcApp/build-pc.ps1`. |
| `binaries/windows/Orbit.exe` | Release asset | Same 100 MB limit. Get it from the [v1.0.0 release](https://github.com/notdropkun/Orbit/releases/tag/v1.0.0), or build it from source. |

> **Tip:** Use the **release** watch APK. Debug Compose builds drop frames on real watch hardware.

### Install the Android apps (ADB)

```powershell
adb devices -l
# Wireless example:
adb connect <DEVICE_IP>:<PORT>

adb -s <WATCH_SERIAL> install -r .\binaries\watch\Orbit-Watch.apk
adb -s <PHONE_SERIAL> install -r .\binaries\phone\Orbit-Phone.apk
adb -s <TV_SERIAL>    install -r .\binaries\tv\Orbit-TV.apk
```

Or run `installer\Install-All.ps1` to install on several devices in one go. You need [Android Platform Tools](https://developer.android.com/tools/releases/platform-tools) for ADB.

### Build and install Orbit for Windows

Requires Windows 10 (build 19041+) or Windows 11, with the [.NET 8 SDK](https://dotnet.microsoft.com/download/dotnet/8.0):

```powershell
cd src
powershell -ExecutionPolicy Bypass -File .\pcApp\build-pc.ps1
```

This builds `Orbit.exe` and the `OrbitSetup.exe` installer. The installer adds Start Menu and Desktop shortcuts, can start Orbit with Windows, registers an uninstall entry, and can push the Android APKs over ADB. Silent mode: `OrbitSetup.exe --silent`. Uninstall: `OrbitSetup.exe --uninstall`.

### Pair your devices

1. **PC (Bluetooth LE):** Open Orbit on both devices → tap **Windows → Pair PC** on the watch → **Pair watch** on the PC → check the 6-digit code matches → tap **Approve** on the watch.
2. **Phone (Wear OS Data Layer):** Link watch and phone in Galaxy Wearable / Wear OS first → open Orbit on the phone and grant permissions → turn on **Start with phone** → on the watch open **Phone → Pair Phone**.
3. **Android TV (Wi-Fi):** Connect watch and TV to the same Wi-Fi network → turn on **Accessibility → Orbit** on the TV → tap **Pair New Device** on the TV → approve the matching 6-digit code on the watch.

Full steps and every permission: [`docs/PAIRING_AND_SETUP.md`](docs/PAIRING_AND_SETUP.md) and [`docs/HOW_TO_USE.md`](docs/HOW_TO_USE.md).

---

## 🎛 Features

<details open>
<summary><b>⌚ Watch — controller hub</b></summary>

- **Adaptive hub:** two wedges (PC upper-left, Phone lower-right) with a centre Settings circle when no TV is present. When a TV is paired or found, the hub becomes four wedges (PC top, Android right, TV bottom, Settings left). A found TV shows a Pair/Later prompt and a 6-digit confirm card.
- **Air Mouse (PC and TV):** point with your wrist, single-tap or bezel-left for left click, two-finger tap or bezel-right for right click, two-finger hold to drag, **Center** to snap the cursor back. Round-screen layouts scroll with safe top/bottom padding.
- **No accidental clicks:** dwell and wrist-twist clicks are removed. The pointer pauses when the watch screen dims or your wrist drops.
- **Typing:** opens the watch keyboard (or voice dictation) and sends text to the PC (Wi-Fi when connected, else Bluetooth LE) or the TV.
- **Bezel:** left click / right click on Air Mouse; scroll on the TV remote.
- **`Orbit Shortcuts` tile:** shows up to three quick-launch buttons for connected devices.
- **Settings:** themes, accents (Blue, Pink, Purple, Teal), sound cues, controller access. PC and TV calibrations are stored separately with three slots each.
</details>

<details>
<summary><b>🖥️ Windows PC</b></summary>

- Air Mouse cursor, clicks, drag and scroll through Windows input.
- Unicode typing and media keys (previous, play/pause, next).
- Window controls: minimize all, close all (safely skips Orbit and Explorer), lock PC.
- PC app launcher for installed Start Menu apps.
- Voice transcription card (optional, user-supplied provider key stored locally with Windows DPAPI).
- File and music transfer with the watch over LAN.
- System tray: close hides to tray; right-click for Open, Pair watch, Start with Windows, Open log, Quit.
</details>

<details>
<summary><b>📱 Android phone</b></summary>

- Media transport, volume, ringer mode (Normal / Vibrate / Silent), flashlight, find phone, lock/unlock, close apps, installed app launcher.
- UI routines with one-tap templates (SOS, Hide, Find Phone) plus a recorder/editor.
- File beam to the watch, music playback, battery and status.
- Watch actions: ring, stop ring, mute, status (with free RAM), open music, timer, media, send text, clean watch RAM.
</details>

<details>
<summary><b>📺 Android TV / Google TV</b></summary>

- Absolute Air Mouse cursor overlay (`MOUSE_ABS` over encrypted local Wi-Fi).
- D-pad remote, OK, Back, Home, play/pause, mute.
- Bezel scrolling, keyboard text input and installed TV app shortcuts.
- Pairing code card with ECDH P-256 key agreement, 6-digit SAS check and HMAC-SHA256 frames.
</details>

<details>
<summary><b>🔐 Watch actions from PC and phone</b></summary>

Approve a controller once on the watch under **Settings → Controller access**. Approved controllers can then send only these actions: ring watch, stop ring, mute/unmute, watch status, open music, timer 5 minutes, media play/pause, media next, send text, clean watch RAM. Each action is revocable and rate-limited.

**Clean watch RAM** kills background processes of user-installed apps (not system apps), clears Orbit's temporary cache, runs garbage collection and reports free RAM.
</details>

---

## 🤖 Customize with AI

This repo carries its own rules and skills for AI coding assistants. Any capable assistant (Claude, Codex, Gemini, Cursor, Antigravity, OpenCode, and others) can read them and add features that respect the project's safety rules.

| File | What it gives the AI |
| --- | --- |
| [`AGENTS.md`](AGENTS.md) | Project rules, architecture, build and test gates |
| [`AI_GUIDE.md`](AI_GUIDE.md) | Codebase map and safe modification recipes |
| [`GEMINI.md`](GEMINI.md) | Pointer for Gemini CLI to `AGENTS.md` |
| [`.agents/skills/`](.agents/skills/) | 38 project and Android skill guides |
| [`docs/`](docs/) | Architecture, pairing, usage, test report, troubleshooting |

**Starter prompt:**

> Read `AGENTS.md`, `AI_GUIDE.md` and `docs/ARCHITECTURE.md`.
> I want this change in `src/`: **[describe your feature or change]**.
> Keep all invariants: app ID `com.pieceofsheit.watchremote`, phone app has `0 INTERNET`, one-way control with the approved watch-action allowlist, Wear Material 2 and release builds.
> Add or update unit tests, run all Android and .NET tests plus release builds, and refresh the binaries.

---

## 🛠 Build from source

### Prerequisites

- **Android:** JDK 17+ (Android Studio's `jbr` works) and Android SDK with `compileSdk 37`. Set `ANDROID_HOME`, or create `src/local.properties` with `sdk.dir=C\:\\path\\to\\Android\\Sdk`.
- **Windows PC:** Windows 10/11 SDK and [.NET 8 SDK](https://dotnet.microsoft.com/download/dotnet/8.0).

### Commands (run inside `src/`)

```powershell
# Android unit tests
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest --console=plain

# Release APKs
.\gradlew.bat :phoneApp:assembleRelease :wearApp:assembleRelease :tvApp:assembleRelease --console=plain

# Windows unit tests and build
dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo
powershell -ExecutionPolicy Bypass -File .\pcApp\build-pc.ps1
```

Expected unit test counts: **shared 55, phone 47, wear 107, PC 59 = 268**. Unit tests passing is not hardware proof — see [`docs/TEST_REPORT.md`](docs/TEST_REPORT.md) for what still needs a real device run.

### Source map

| App | Path | Stack |
| --- | --- | --- |
| Shared protocol, crypto, theme, sounds | `src/shared` | Kotlin / `org.json` |
| Watch | `src/wearApp` | Kotlin, Wear Compose Material 2, Tiles |
| Phone | `src/phoneApp` | Kotlin, Android Views + Material |
| Android TV | `src/tvApp` | Kotlin, Compose TV Material |
| Windows PC | `src/pcApp/OrbitPC` | C# WPF, .NET 8 |
| Installer | `src/pcApp/OrbitInstaller` | C# WPF |
| Unit tests | `src/*/src/test`, `src/pcApp/OrbitPC.Tests` | JUnit / xUnit |

---

## 🔒 Security & privacy

- **No cloud accounts or telemetry.** Nothing is sent to the internet by Orbit. The optional voice card calls only the provider you configure, with your own key.
- **No internet on the phone app.** `phoneApp` declares 0 `INTERNET` permissions. Keep it that way.
- **Pairing is explicit.** Watch-side approve is the authorisation; the 6-digit code is a visual check. Three bad tokens clear the pairing. TV links use ECDH P-256 with a 6-digit SAS and HMAC-SHA256 frames.
- **Private network only for TV.** `usesCleartextTraffic="false"` and RFC 1918 address checks.
- **One-way control.** No PC or phone message can act on the watch outside the fixed watch-action allowlist.
- **Secrets stay local.** API keys are entered only on the PC Voice card and stored with Windows DPAPI. Never commit keys, pairing tokens or logs.

Found a security problem? Please report it privately — see [`SECURITY.md`](SECURITY.md).

---

## 📁 Project structure

```text
.
├── README.md                  # You are here
├── AI_GUIDE.md                # Guide for AI coding assistants
├── AGENTS.md                  # Engineering rules and build/test gates
├── GEMINI.md                  # Pointer to AGENTS.md for Gemini CLI
├── CONTRIBUTING.md            # How to contribute
├── SECURITY.md                # How to report a vulnerability
├── LICENSE                    # MIT
├── .agents/skills/            # 38 project + Android skill guides
├── .github/                   # Issue/PR templates and social preview
├── binaries/                  # Prebuilt APKs (watch, phone, tv)
├── installer/
│   └── Install-All.ps1        # PC + ADB install helper
├── icons/                     # App icons, TV banner, SVG icon set, architecture map
├── mockups/                   # Product hero and device showcase images
├── docs/                      # Architecture, usage, pairing, tests, troubleshooting
└── src/                       # Full source tree (Gradle root + PC .NET solution)
    ├── shared/                # Protocol, crypto, theme, sound
    ├── wearApp/               # Wear OS app
    ├── phoneApp/              # Android phone app
    ├── tvApp/                 # Android TV app
    ├── pcApp/                 # Windows PC app, installer, tests
    └── connect-*.ps1          # Wireless ADB helpers
```

### Documentation

| Document | What is inside |
| --- | --- |
| [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) | System design, protocols and modules |
| [`docs/HOW_TO_USE.md`](docs/HOW_TO_USE.md) | Day-to-day control guide |
| [`docs/PAIRING_AND_SETUP.md`](docs/PAIRING_AND_SETUP.md) | Pairing, permissions and setup |
| [`docs/TROUBLESHOOTING.md`](docs/TROUBLESHOOTING.md) | Common fixes |
| [`docs/TEST_REPORT.md`](docs/TEST_REPORT.md) | Automated evidence and unverified items |
| [`docs/PROJECT_CONTEXT.md`](docs/PROJECT_CONTEXT.md) | Engineering context and constraints |
| [`docs/SKILLS.md`](docs/SKILLS.md) | Skill inventory |
| [`docs/CHANGELOG.md`](docs/CHANGELOG.md) | Release history |
| [`docs/HANDOFF.md`](docs/HANDOFF.md) | Latest state and changes |

---

## 🩺 Quick troubleshooting

| Problem | Try this |
| --- | --- |
| "Bluetooth MTU is too small" | Move the watch within 1 m of the PC, keep the watch screen awake, pair again (MTU ≥ 40 is required). |
| Watch connected but PC cursor stops | Wait up to 20 s for heartbeat recovery, or use Tray → Quit, toggle Bluetooth, then reopen Orbit. |
| Air Mouse feels slow | Install the release watch APK (`binaries/watch/Orbit-Watch.apk`), not a debug build. |
| Phone not reachable after reboot | Turn on **Start with phone**, allow notifications, set battery usage to **Unrestricted**. |
| Watch cannot find the TV | Check both are on the same Wi-Fi subnet, AP isolation is off, and TV Accessibility is enabled. |
| Duplicate Orbit at Windows login | Run `OrbitSetup.exe` again; it removes duplicate startup shortcuts. |

More in [`docs/TROUBLESHOOTING.md`](docs/TROUBLESHOOTING.md).

---

## 🤝 Contributing

Ideas, bug reports and pull requests are welcome. Read [`CONTRIBUTING.md`](CONTRIBUTING.md) first. The short version: keep the invariants, add or update unit tests, run the build gates, and mark hardware claims as unverified until tested on a real device.

## 📄 License

[MIT](LICENSE) © 2026 Advaay Pandita

<p align="center">
  <sub>Built for people who want their watch to do more — without handing their data to a cloud.</sub>
</p>
