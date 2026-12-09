# AI_GUIDE.md: change Orbit with an AI assistant

Works with Claude, Codex, Gemini, Cursor, Antigravity, OpenCode or any coding assistant. Everything the assistant needs is in this repository.

Rules live in [`AGENTS.md`](AGENTS.md). Setup and usage live in [`README.md`](README.md).

## 1. Starter prompt
Paste this, and replace the bracket:

> Read `AGENTS.md`, `AI_GUIDE.md`, and `README.md`.
> Make the following change inside `src/`: **[describe your feature or customization]**.
> Keep all invariants (`com.pieceofsheit.watchremote`, Phone `0 INTERNET`, one-way control), add/update unit tests, run the full Android + .NET test and release build gates, and refresh `binaries/` + `installer/OrbitSetup.exe`.

## 2. Where things live
| Component | Key source paths |
| --- | --- |
| Shared protocol, crypto and theme | `src/shared/.../shared/Protocol.kt`, `TvProtocol.kt`, `OrbitThemeTokens.kt`, `OrbitSoundEngine.kt` |
| Watch hub, Air Mouse and BLE | `src/wearApp/.../wear/OrbitApp.kt`, `HubScreen.kt`, `AirMouse.kt`, `WristPointer.kt`, `AirMouseScreen.kt`, `BleServer.kt`, `WifiTvClient.kt`, `OrbitTileService.kt` |
| Phone actions and accessibility | `src/phoneApp/.../PhoneWearListenerService.kt`, `PhoneController.kt`, `RoutineAccessibilityService.kt`, `InstalledApps.kt`, `PhoneUi.kt` |
| Android TV server and cursor | `src/tvApp/.../tv/TvServer.kt`, `TvAccessibilityService.kt`, `TvHomeScreen.kt`, `TvKeepAliveService.kt` |
| Windows PC app and installer | `src/pcApp/OrbitPC/Ble/BleClient.cs`, `Input/InputController.cs`, `Windows/CommandRouter.cs`, `MainWindow.xaml`, `Tray/TrayIcon.cs`, `src/pcApp/OrbitInstaller/` |
| Watch glyphs and theme | `src/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/OrbitTheme.kt` |

## 3. Safe modification recipes
**Add a watch action for the PC.** Add the command in `Protocol.kt`, send it from the watch screen, handle it in `src/pcApp/OrbitPC/Windows/CommandRouter.cs`, add a test on both sides.

**Add a phone control.** Add the command to the shared protocol, handle it in `PhoneController.kt` (called from `PhoneWearListenerService.kt`), add the watch button. Do not add `INTERNET` permission.

**Add a TV shortcut or key.** Handle it in `TvServer.kt` and, if it needs system input, `TvAccessibilityService.kt`. Keep frames HMAC-authenticated.

**Change colors or accents.** Edit theme tokens in `OrbitThemeTokens.kt`. Accents sync across Watch, Phone, TV and PC, so update all four.

**Tune Air Mouse feel.** Work in `AirMouse.kt` and `WristPointer.kt`. Keep auto-pause, startup grace and link gating.

**Change the installer.** Work in `src/pcApp/OrbitInstaller/`. Keep Start Menu shortcut, optional Desktop shortcut, optional Start with Windows (`--tray`), Installed Apps entry and `--silent` mode.

## 4. Review checklist before you accept AI output
- [ ] `applicationId` is still `com.pieceofsheit.watchremote` in `wearApp` and `phoneApp`
- [ ] `phoneApp` manifest still has no `INTERNET` permission
- [ ] No new cloud calls, accounts or telemetry
- [ ] Pairing still needs the 6-digit code and watch-side approval
- [ ] Tests added or updated, all gates in `AGENTS.md` pass
- [ ] Release Watch APK tested, not a debug build
- [ ] `binaries/` and `installer/OrbitSetup.exe` refreshed
- [ ] `README.md` updated if behavior changed
