# Orbit — AI Agent Engineering Rules

Orbit is an open-source multi-device controller suite built for Wear OS 3+ watches (`wearApp`) to control a **Windows PC** (direct BLE GATT), an **Android Phone** (Wear OS Data Layer), and an **Android TV / Google TV** (encrypted Wi-Fi LAN).

Read `README.md`, `AI_GUIDE.md`, and `docs/ARCHITECTURE.md` before making changes.

## Core Invariants (Do Not Break)
1. **One-way controller boundary**: Commands flow strictly from Watch -> PC / Phone / TV. Target devices only reply with state, app lists, pairing approvals, text insertion status, or heartbeats.
2. **Matching Android package IDs**: `wearApp` and `phoneApp` must keep `applicationId "com.pieceofsheit.watchremote"` so Wear OS `MessageClient` / `DataClient` communication works. (`tvApp` uses `com.pieceofsheit.watchremote.tv`.)
3. **Strict permission & network boundaries**:
   - `phoneApp` MUST have **0 `INTERNET` permissions**.
   - `wearApp` and `tvApp` network calls must keep `usesCleartextTraffic="false"` and stay restricted to private RFC 1918 LAN addresses (`LanSecurity.isPrivateLanAddress`).
4. **Explicit pairing & security**:
   - PC BLE pairing requires a matching 6-digit visual check, `MTU >= 40`, and explicit watch-side approval. Three rejected tokens clear pairing.
   - TV Wi-Fi pairing uses ECDH P-256 key exchange + SAS verification + HMAC-SHA256 authenticated frames.
5. **Wear OS performance**: Always deploy `wearApp` as a **release** APK to real watches (`assembleRelease`); Compose debug builds jank on wearable hardware. Keep Wear UI on Wear Compose Material 2 unless explicitly migrating screens cleanly.
6. **Never hardcode secrets or personal paths**: Never store API keys, pairing tokens, or machine-specific paths inside `src/`.

## Build & Verification Commands (Run inside `src/`)

```powershell
# Android tests & release builds
.\gradlew.bat :shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest :tvApp:testDebugUnitTest --console=plain
.\gradlew.bat :phoneApp:assembleRelease :wearApp:assembleRelease :tvApp:assembleRelease --console=plain

# Windows PC tests & release executables
dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj -c Release --verbosity minimal
powershell -ExecutionPolicy Bypass -File .\pcApp\build-pc.ps1
```

Before wrapping up any change, verify all unit test suites pass, check that `phoneApp` merged manifest still declares 0 `INTERNET` permissions, and update `binaries/` + `installer/OrbitSetup.exe` if shipping new builds.
