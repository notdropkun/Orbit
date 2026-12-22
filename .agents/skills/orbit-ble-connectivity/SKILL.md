---
name: orbit-ble-connectivity
description: Diagnose or change Orbit's watch-PC Bluetooth LE link (GATT server, Windows WinRT client, pairing, heartbeat, reconnects, packet priority, MTU). Use when the watch disconnects, reconnects repeatedly, stops receiving clicks or commands, or when editing BleClient, GattLink, BleServer, PcProtocol, or the BLE protocol.
---

# Orbit BLE connectivity

The watch is the GATT server and the only controller. The Windows app is the
GATT client and may send only pairing handshake packets and heartbeat
acknowledgements. Never add PC-to-watch control.

## Files
| Side | File |
| --- | --- |
| PC | `src/pcApp/OrbitPC/Ble/BleClient.cs` — scan, connect loop, approval, heartbeat ack |
| PC | `src/pcApp/OrbitPC/Ble/GattLink.cs` — device/service/session, CCCD subscribe, disconnect wait |
| PC | `src/pcApp/OrbitPC/Ble/PairingService.cs` — first-time pairing UI flow |
| PC | `src/pcApp/OrbitPC/Ble/BleProtocol.cs` — opcodes and packet formats |
| Watch | `src/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/BleServer.kt` — GATT server, advertising, auth, notify queues |
| Watch | `.../PcProtocol.kt` — mirror of the packet formats |

## Lifecycle invariants
1. `GattLink.ConnectAsync` opens device/service/session and sets
   `GattSession.MaintainConnection = true`. It does **not** enable CCCD.
2. Attach `Characteristic.ValueChanged` **before** `GattLink.SubscribeAsync()`.
   Otherwise the first pair code or heartbeat can be lost.
3. Keep the link and the handler alive through approval **and** the connected
   session. Dispose only when the session ends, the loop stops, or the link is
   genuinely dead. (The old bug disposed the link in a `finally` immediately
   after `ApproveAsync`, which caused the 11–13 s reconnect loop.)
4. Detect disconnect with `ConnectionStatusChanged` **and**
   `GattSession.SessionStatusChanged`, plus a 500 ms poll as a safety net. Ignore
   the initial `Closed -> Active` transition; only treat `Closed` as a drop after
   the session has been active.
5. `BleClient` uses a stored token, so the watch auto-approves; its approval
   timeout is 15 s. First-time pairing uses `PairingService` and a 60 s window.

## Watch-side rules
- Mouse movement is coalesced: accumulate the dx/dy of every `0x10` packet into
  `pendingMouseX/Y` and use a `Channel<Unit>(CONFLATED)` as a wake-up signal.
  The single writer coroutine drains the accumulated delta into one packet, so
  relative movement is never dropped. Clicks, commands, and heartbeats use a
  separate reliable channel polled first. Never put clicks in the coalesced
  path, and keep exactly one coroutine calling GATT notify.
- Priority is reliable control > audio > relative mouse. Audio uses a 120-packet
  drop-oldest queue so a slow link cannot stall clicks or heartbeats. Absolute
  mouse packets (`0x12`) also go through the reliable path.
- Start the 15 s authentication timer when the PC enables CCCD, not on
  `onConnected`; slow Windows service discovery otherwise races it.
- Keep a 30 s connection guard for a central that connects but never subscribes.
- Send a heartbeat every 2 s while connected. The PC must answer
  `HeartbeatAck` (`0x41`) through the same serialized write gate.
- Log with tag `OrbitBle`: connection address/status, MTU, CCCD, auth timeout,
  notify failures.

## Protocol
`0x30` pair code, `0x31` pair request, `0x32` PC cancel, `0x33` token rejected,
`0x34` unpair, `0x35` approved, `0x36` watch cancel, `0x40` heartbeat,
`0x41` heartbeat ack. `0x10` relative mouse, `0x11` click, `0x12` absolute mouse,
`0x13` mouse button, `0x20` command, `0x42` voice status (PC→watch),
`0x50`/`0x51`/`0x52` audio start/data/end.
Pairing requires MTU ≥ 40; voice requires MTU ≥ 517 (509-byte notifications). The
PC rejects a too-small link with `BleClient.MtuError`.

## Diagnose
```powershell
Get-Content "$env:LOCALAPPDATA\Orbit\orbit.log" -Tail 80
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" logcat -s OrbitBle
```
Healthy log shape: one `BLE connected ... (session N)`, one `authenticated`,
then no further connect lines until a real drop. A connect line every 10–15 s
means the link is being torn down, not that the adapter is weak.

## Gates
- `dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo`
- `.\gradlew.bat :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest --console=plain`
- Hardware: 10 minutes idle = 1 connect, 0 reconnects, heartbeat every 2 s,
  MTU ≥ 40 (≥ 517 for voice). Then one genuine drop and exactly one reconnect.
  Mark unverified until it is run on the watch and PC.
- A healthy voice run has no packet gaps that break the ADPCM stream; check
  `AudioAssembler` gap/truncation tests and the watch `OrbitBle` log.

## Sources
- Android BLE GATT server: https://developer.android.com/develop/connectivity/bluetooth/ble/connect-gatt-server
- Android BLE notifications: https://developer.android.com/develop/connectivity/bluetooth/ble/transfer-ble-data
- `GattSession.SessionStatusChanged`: https://learn.microsoft.com/uwp/api/windows.devices.bluetooth.genericattributeprofile.gattsession.sessionstatuschanged
- `BluetoothLEDevice.ConnectionStatusChanged`: https://learn.microsoft.com/uwp/api/windows.devices.bluetooth.bluetoothledevice.connectionstatuschanged
- Optional latency tuning (measure first): https://learn.microsoft.com/uwp/api/windows.devices.bluetooth.bluetoothledevice.requestpreferredconnectionparameters
- Project contract: `docs/superpowers/specs/2026-12-02-computer-control-design.md`
