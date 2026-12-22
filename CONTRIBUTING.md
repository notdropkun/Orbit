# Contributing to Orbit

Thanks for helping. Orbit controls real devices, so changes must stay small, safe and tested.

## Before you start

- Read `AGENTS.md` and `docs/ARCHITECTURE.md`.
- For larger changes, open an issue first and describe the change and which devices it touches.
- Do not commit API keys, pairing tokens, logs, local config (`src/local.properties`) or personal paths.

## Hard rules (do not break)

- Keep `applicationId com.pieceofsheit.watchremote` for `wearApp` and `phoneApp` (`tvApp` uses `com.pieceofsheit.watchremote.tv`).
- `phoneApp` must keep **0 `INTERNET` permissions**.
- Control stays one-way from the watch, with only the fixed watch-action allowlist (`WatchActionRules` / `LanWatchActions`).
- TV traffic stays on private RFC 1918 addresses. No cleartext HTTP.
- Wear UI stays on Wear Compose Material 2. Keep release builds for devices.
- Do not re-add dwell or wrist-twist clicks. Bezel left = left click, right = right click on Air Mouse.
- Never log or store secrets. Never bypass a phone lock screen.

## Making a change

1. Keep the existing architecture and UI style. Prefer the smallest change that solves the problem.
2. Add or update unit tests for logic you change.
3. Run the checks that cover your change (from `src/`):

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'

# Android unit tests
.\gradlew.bat :shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest --console=plain

# Android release builds (if Android code changed)
.\gradlew.bat :phoneApp:assembleRelease :wearApp:assembleRelease :tvApp:assembleRelease --console=plain

# Windows PC tests and build (if PC code changed)
dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo
powershell -ExecutionPolicy Bypass -File .\pcApp\build-pc.ps1
```

4. Update the matching docs: `docs/TEST_REPORT.md`, `docs/HANDOFF.md`, `docs/PROJECT_CONTEXT.md` and `docs/CHANGELOG.md` when behavior or test counts change. Keep links working.
5. If you rebuild APKs or the PC app, copy them into `binaries/` and `installer/` only if the file is under GitHub's 100 MB limit. Do not add `.exe` files over 100 MB to the repo.

A passing compile or unit test is **not** hardware verification. Mark BLE, sensor, microphone, TV overlay, tile and OEM behavior as unverified until it is tested on a real device, and say what you tested.

## Pull requests

- Describe what changed, why, and which devices it affects.
- List the exact commands you ran and their results.
- List what you could not test and why.
- Keep the PR focused. One feature or fix per PR.

## Commit messages

Use a short first line in the imperative mood, for example:

```
Fix round-screen button padding on Air Mouse
Add stop ring button to phone watch actions
```

## License

By contributing, you agree that your work is licensed under the MIT License in this repo.
