---
name: orbit-device-testing
description: Hardware and device test procedures for Orbit (Galaxy Watch, Android phone, Windows PC BLE). Use when installing APKs, pairing over wireless ADB, validating BLE/data-layer links, running the manual checklist, or reporting which features remain unverified.
---

# Orbit device testing

Compilation and JVM/xUnit tests never prove BLE, sensor, accessibility, tile, or
OEM behavior. Treat every item below as unverified until it is run on real
hardware, and record the result honestly.

## Environment
- SDK: `C:\Users\Teseract\AppData\Local\Android\Sdk`
- ADB: `.../platform-tools/adb.exe`; Android CLI `android` 1.1.x.
- Phone and watch pair over **wireless ADB**; PC and watch pair over **BLE** in-app.
- Requires: Galaxy Watch running Wear OS 3+, Android phone, Windows 10 19041+ with
  a BLE adapter, and the .NET 8 SDK only on the build machine.

## Install
From `open-source/src`:
```powershell
powershell -ExecutionPolicy Bypass -File .\connect-both.ps1
# reruns reuse connected devices; for scripted/non-interactive runs:
#   .\connect-both.ps1 -Phone <ip:port> -Watch <ip:port>
#   .\connect-both.ps1 -SkipBuild            (reinstall existing APKs)
# or one device at a time
powershell -ExecutionPolicy Bypass -File .\connect-phone.ps1
powershell -ExecutionPolicy Bypass -File .\connect-watch.ps1
```
Use the **release** APKs (`phoneApp-release.apk`, `wearApp-release.apk`). Debug
Compose is too janky on the watch. PC: `.\pcApp\build-pc.ps1` then run
`.\pcApp\dist\Orbit.exe` (or `--tray`).

Before trusting a clean run, check:
```powershell
adb devices -l
adb mdns services
```

## BLE spike (do this before deep BLE work)
Prove GATT discovery → connect → notify between the watch and this PC; measure
notification rate and cursor feel; confirm the watch advertises with the Windows
screen open. Pairing needs MTU ≥ 40. If the mouse is unusable, stop and revisit
the design (Windows-hosted BLE or RFCOMM) instead of layering fixes.

## Manual checklist
- Hub halves/slash/gear on the round screen; tap near slash, gear, and edge.
- Pair with watch Approve and with Cancel; code matches both screens.
- Reconnect without code; Forget from watch and from PC; wrong-token rejection
  after three attempts; 60 s pairing timeout.
- Phone-only and PC-only operation; disconnect states on hub and device screens;
  lifecycle stop does not falsely show device loss.
- Every Windows command (media, close all, minimize all, lock) and Android command
  (media, close apps, minimize, lock/unlock, volume, ringer, flashlight, find,
  record, routines, refresh).
- USB-less reboot: phone app answers after reboot with battery optimization
  unrestricted and Start with phone enabled.
- Autostart, tray-only boot, single-instance guard, log location.
- Air mouse: bezel left/right clicks (`RotaryClicks.clickRightForSteps`), two-finger hold drag and release,
  Full setup + Quick tune + recenter, sensitivity range, stationary drift, cursor
  clamp; watch battery drain over 10 minutes of use.
- Voice: consent, provider/model/key, Test connection (silent WAV), English/Hindi/
  mixed speech, no-field clipboard copy, password refusal, 60 s cap, restart
  persistence, Anthropic “unsupported”. Confirm no audio file is written.
- Tile: add/remove, phone immediate actions, Windows quick command + air-mouse
  deep links, not-connected fallback.
- Permissions: camera, notification access, DND access, modify system settings,
  accessibility, notifications, battery unrestricted. Confirm secure lock is
  never bypassed (Unlock says "Unlock on phone").

## Reporting
For each run record: date, device models/OS, build hashes or APK timestamps,
command used, observed result, and pass/fail. Keep gaps explicit in
`TEST_REPORT.md`. Never mark a hardware item verified because the build passed.
