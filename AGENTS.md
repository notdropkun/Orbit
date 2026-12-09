# AGENTS.md: Orbit engineering rules for AI agents

Read this file, `AI_GUIDE.md` and `README.md` before you change anything. All code changes go inside `src/`.

## What Orbit is
A Wear OS watch that controls a Windows PC, an Android phone and an Android TV / Google TV. The watch is the center. It sends commands. Target devices never control the watch. They only return pairing status, app lists, text-entry results, battery state and acknowledgements.

| Module | Path | Link to watch |
| --- | --- | --- |
| Watch | `src/wearApp` | Hub |
| Windows PC | `src/pcApp/OrbitPC` | Bluetooth LE (GATT) |
| Android phone | `src/phoneApp` | Wear OS Data Layer |
| Android TV | `src/tvApp` | Local Wi-Fi, ECDH P-256 + HMAC-SHA256 |
| Shared | `src/shared` | Protocol codecs, theme tokens, `SoundPool` audio cues |

## Invariants. Never break these
1. **Package rule.** `wearApp` and `phoneApp` must both keep `applicationId "com.pieceofsheit.watchremote"`. Wear OS Data Layer routing depends on it.
2. **Phone has 0 `INTERNET` permissions.** Do not add networking to `phoneApp`.
3. **Zero cloud.** No cloud services, accounts or telemetry. TV traffic stays on private RFC 1918 LAN addresses (`LanSecurity.isPrivateLanAddress`) and `usesCleartextTraffic="false"` stays.
4. **One-way control.** The watch issues commands. Targets cannot execute actions on the watch.
5. **Authenticated links only.**
   - BLE: 6-digit visual code, explicit `Approve` on the watch, 256-bit random session token, `MTU >= 40` gate, 3-strike bad token rejection, `LinkState.Connected` packet gating.
   - Wi-Fi TV: ECDH P-256 ephemeral key agreement, 6-digit SAS check, HMAC-SHA256 authenticated frames.
6. **Air Mouse safety.** Keep auto-pause on `ON_PAUSE` / `ON_STOP`, the `450 ms` startup grace and `LinkState.Connected` gating so the watch never sends stray clicks.
7. **Release Watch builds.** Ship and test the release Watch APK. Debug Compose builds drop frames on Wear OS hardware.
8. **Shared protocol stays in sync.** A change to `Protocol.kt` or `TvProtocol.kt` must be matched in the watch, phone, TV and PC code.

## Prerequisites
- Windows (`src/pcApp`): Windows 10/11 SDK and .NET 8 SDK.
- Android (`src/shared`, `wearApp`, `phoneApp`, `tvApp`): JDK 17+ and Android SDK (`compileSdk 37`). Set `ANDROID_HOME` or put `sdk.dir=...` in `src/local.properties`.

## Build and test gates. Run from `src/`, all must pass
```powershell
# Android unit tests and release APKs
.\gradlew.bat :shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest :tvApp:testDebugUnitTest --console=plain
.\gradlew.bat :phoneApp:assembleRelease :wearApp:assembleRelease :tvApp:assembleRelease --console=plain

# Windows unit tests, Orbit.exe and OrbitSetup.exe
dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj -c Release --verbosity minimal
powershell -ExecutionPolicy Bypass -File .\pcApp\build-pc.ps1
```
After a passing build, refresh `binaries/` and `installer/OrbitSetup.exe`.

## Working rules
- Add or update unit tests with every behavior change.
- Keep changes small and scoped to what was asked.
- Do not edit the icons in `icons/` unless asked. Keep palette: Obsidian `#080B12` / `#000000`, Orbit Cyan `#64D2FF`, accents Blue, Pink, Purple, Teal.
- Update `README.md` and `docs/` when behavior or setup changes.
- If a request would break an invariant, stop and say so instead of working around it.
