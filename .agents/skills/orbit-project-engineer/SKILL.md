---
name: orbit-project-engineer
description: Engineering guide for the Orbit project (watch controls Windows PC, Android phone and Android TV). Use when changing Orbit code, protocol, build files, pairing/security, watch actions, or Windows companion behavior; covers module layout, invariants, build and test gates, and where the authoritative docs live.
---

# Orbit project engineer

Orbit is a Wear OS app that controls a Windows PC over BLE/LAN, an Android phone over
the Wear OS data layer, and an Android TV over encrypted local Wi-Fi. One direction
only: the watch sends control. PC/phone/TV reply only with status/pairing/heartbeat/
text-insertion acknowledgements, plus the approved watch-action allowlist with explicit
watch-side approval.

## Read first
- `docs/PROJECT_CONTEXT.md` — current behavior, decisions, constraints.
- `docs/HANDOFF.md` — current state, recent changes, exact gates, unverified items.
- `src/README.md` — install, pairing, permission and troubleshooting reference.
- `docs/superpowers/specs/2026-12-02-computer-control-design.md` — approved BLE
  protocol, security, UI and testing requirements.
- `docs/PROGRESS.md`, `docs/TEST_REPORT.md`, `docs/ARCHITECTURE.md`, `docs/SKILLS.md`.

## Modules
| Path | Stack | Notes |
| --- | --- | --- |
| `src/wearApp` | Kotlin, Wear Compose **Material 2** (`compose-material` 1.7.2), Tiles | Hub, PC/Phone/TV screens, air mouse, tile, watch actions |
| `src/phoneApp` | Kotlin, programmatic Views + Material Components | Commands, routines, battery, watch actions, file send |
| `src/tvApp` | Kotlin, Compose TV Material | TV pairing/remote UI, LAN server, accessibility cursor/input |
| `src/pcApp/OrbitPC` | C# WPF, .NET 8, `net8.0-windows10.0.19041.0` | BLE GATT client, LAN server, `SendInput`, window control, tray, voice |
| `src/pcApp/OrbitPC.Tests` | xUnit | Protocol, mouse, window filter, config, autostart, LAN, voice |
| `src/shared` | Kotlin/`org.json` | Protocol, watch-action rules, theme tokens, sound |

Both Android apps keep `applicationId com.pieceofsheit.watchremote` (Wear data layer
requirement); TV uses `com.pieceofsheit.watchremote.tv`. Never change app IDs without
explicit approval.

## Hard invariants
- Keep control one-way: only the fixed watch-action allowlist (`WatchActionRules` /
  `LanWatchActions`: RING, SEND_TEXT, SET_TIMER, OPEN_SCREEN, MUTE_CUES, MEDIA_CONTROL,
  GET_STATUS, WATCH_MUTE, INSTALL_APK, CLEAN_RAM) after explicit watch-side approval
  under Settings → Controller access; revocable, rate-limited.
- Preserve explicit pairing: watch-side Approve is the authorization; the 6-digit code
  is a visual check. Three bad tokens clear pairing. TV pairing uses ECDH P-256 + SAS
  + HMAC-SHA256.
- Never store or bypass a PIN/pattern/password/biometric; unlock only works when the
  lock is swipe-only or already unlocked.
- Do not add `INTERNET` permission to the phone Android app.
- Keep signing config, minSdk (phone 26, wear 30), compile/target SDK 37, AGP 9.5.3,
  Gradle 9.6.0, Kotlin 2.3.20 unless the task explicitly upgrades them.
- Wear UI stays Material 2 and release builds on device. Do not migrate to Wear M3
  without approval.
- No dwell click or wrist-twist click. Bezel left turn = left click, right turn =
  right click on Air Mouse; bezel scrolls on the TV remote.
- Hub is two wedges (PC upper-left, Phone lower-right, centre settings circle) with no
  TV; four wedges (PC top, Android right, TV bottom, Settings left) when TV is
  paired/found. TV discovery runs in `OrbitApp` while resumed.
- Air Mouse and overlays scroll with vertical top/bottom padding (44–48 dp); other
  watch lists keep round safe content padding. Never put full-width rows at the circle
  edge in a non-scrollable column.
- TV Air Mouse uses absolute `MOUSE_ABS` over authenticated UDP/TCP as its default.
- Never print, log, paste or commit API keys, pairing tokens or DPAPI blobs.
- Watch `CLEAN_RAM` may kill background processes of user-installed apps only; wear
  manifest keeps `KILL_BACKGROUND_PROCESSES` for that action only.

## Build and test gates
Gradle (from `src/`, JAVA_HOME = Android Studio JBR):
```powershell
.\gradlew.bat :shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest --console=plain
.\gradlew.bat :phoneApp:assembleRelease :wearApp:assembleRelease :tvApp:assembleRelease --console=plain
```
PC (from `src/`):
```powershell
& 'C:\Program Files\dotnet\dotnet.exe' test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo
powershell -ExecutionPolicy Bypass -File .\pcApp\build-pc.ps1
```
Copy new release APKs into `binaries/watch/Orbit-Watch.apk`, `binaries/phone/Orbit-Phone.apk`,
`binaries/tv/Orbit-TV.apk`. `build-pc.ps1` copies `Orbit.exe` into `binaries/windows/` and
`OrbitSetup.exe` into `installer/`. `src/local.properties` must point `sdk.dir` at the SDK.

## Working rules
- No Git repository or history is required. Do not run `git init`, `git push` or history
  commands unless the user asks.
- Every source change needs a build/test gate; record results in `docs/PROGRESS.md`,
  `docs/TEST_REPORT.md` and update `docs/HANDOFF.md`/`docs/PROJECT_CONTEXT.md`.
- Protocol changes touch `shared/` and the PC parser together; add tests on both sides.
- A passing compile is not hardware verification. BLE, sensors, accessibility, TV
  overlay, keyboard insertion, tiles and OEM behavior require a device run — record as
  unverified.
- Prefer the smallest change that preserves architecture and UI.
- Do not kill `Orbit.exe` by name; ask before stopping or rebuilding it.
