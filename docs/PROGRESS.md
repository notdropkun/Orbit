# Progress — Orbit

Last updated: 2026-12-22 (final) — **Round-screen scrolling, watch RAM clean (`CLEAN_RAM`) and open-source package — 268/268 tests green (shared 55, phone 47, wear 107, PC 59); release APKs, PC exe and OrbitSetup.exe rebuilt and copied into `binaries/` + `installer/`; `open-source/` is the single working tree; hardware unverified.**

## Round-screen fix, watch RAM clean and open-source package (2026-12-22)
- **Round-screen layouts:** `AirMouseScreen` main column and `CalibrationScrim` (used by calibration chooser, calibration/test, Fix step and typing overlays) scroll with `verticalScroll` and 48 dp / 44 dp top and bottom padding; horizontal padding 12 dp keeps Slow/Normal/Fast and 3-chip rows readable. `QuickActionScreen` scrolls with 40 dp top/bottom padding. `BeamFilesScreen` detail view uses 16 dp side and 42 dp top/bottom padding. All `ScalingLazyColumn` screens use top 34 dp / bottom 32–34 dp content padding (Actions, Android ×3, BeamFiles, Music, Settings, Windows ×2, TV ×2).
- **Clean watch RAM (`CLEAN_RAM`):** shared `WatchActionType.CLEAN_RAM` + `ALL` + test; wear `WatchMemoryCleaner` (kills background processes of user-installed apps only, clears Orbit cacheDir, runs GC, reports free RAM), `WatchActionController` branch + `ramFreeMb` in status JSON, `ActionsScreen` local button and describe label, manifest `KILL_BACKGROUND_PROCESSES` + launcher `<queries>`; PC `LanWatchActions.CleanRam` + validation test + `WatchCleanRamButton` + `WatchStopRingButton` + action name + status RAM formatting; phone `watchActionsCard` adds Clean watch RAM + Stop ring and status RAM formatting. Phone manifest still has no `INTERNET`.
- **Open-source package:** synced the latest source from `WatchRemote` into `open-source/src` (build/cache dirs excluded), copied maintainer docs (`PROJECT_CONTEXT`, `HANDOFF`, `PROGRESS`, `TEST_REPORT`, `RECOVERY`, `SKILLS`) into `open-source/docs`, moved `superpowers/{specs,plans}` to `open-source/docs/superpowers`, copied `.agents/skills` and refreshed the `orbit-*` skills, rewrote `AGENTS.md`, updated `AI_GUIDE.md`, `README.md`, `HOW_TO_USE.md`, `ARCHITECTURE.md`, `CHANGELOG.md` and `PROJECT_CONTEXT.md`, and updated `src/pcApp/build-pc.ps1` to rebuild `OrbitSetup.exe` and copy `Orbit.exe`/`OrbitSetup.exe` into `binaries/windows` and `installer`.
- **Gates (actual runs 2026-12-22):** Gradle tests shared **55/55**, phone **47/47**, wear **107/107** (0 failures, 0 errors; tvApp NO-SOURCE), `dotnet test` **59/59** = **268**; `:wearApp:assembleRelease :phoneApp:assembleRelease :tvApp:assembleRelease` → **BUILD SUCCESSFUL in 11m 21s**; wear **3,450,341 B**, phone **1,531,832 B**, TV **910,884 B**; `aapt2 dump permissions` confirmed phone 0 `INTERNET`, wear adds `KILL_BACKGROUND_PROCESSES`; `build-pc.ps1` → `dist/Orbit.exe` **187,602,323 B** and `dist-installer/OrbitSetup.exe` **259,401,137 B**, copied to `binaries/windows/Orbit.exe` and `installer/OrbitSetup.exe`.
- **Cleanup:** removed duplicate root folders/files after sync (`WatchRemote`, `releases`, `Orbit-backups`, root `docs`, root `.agents`, `.cloud-attachments`, `graphify-out`, root duplicate docs/README, logs and build outputs), leaving `open-source/` as the only working tree plus the desktop tool folder `.freebuff`.
- **Hardware unverified (no watch/phone/TV on ADB; only `emulator-5554` online):** Air Mouse round scrolling/button reach, `CLEAN_RAM` result and permission behavior, PC/phone new buttons and status text, and all earlier hub/bezel/keyboard/TV checks were not run on real devices.

## Hub, keyboard and dwell fixes (2026-12-22)
- **Backup:** `Orbit-backups/orbit-ux-keyboard-hub-20261222-1437` (24 files, list in `FILES.txt`).
- **Hub:** `HubHitTest` + `HubScreen` now render two wedges when no TV is paired/found (PC upper-left, Phone lower-right, small centre settings circle) and four wedges when TV is paired/found (PC top, Android right, TV bottom, Settings left). `OrbitApp` runs `WifiTvClient.startDiscovery` while resumed and shows a hub TV-found prompt (Pair/Later, then Confirm code). `TvScreen` local discovery effect removed.
- **Dwell removed permanently:** deleted `DwellDetector`, `WristTwistRightDetector`, dwell prefs/migration keys, UI ring/chip/hints, `AirMouse` dwell/twist/nudge code and `onDwellClick`/`onTwistRightClick`. Tests updated.
- **Bezel clicks:** `RotaryClicks.clickRightForSteps` maps left turn to left click and right turn to right click; `AirMouseScreen` removed rotary scroll/nudge and sends `airMouse.click(right)` with haptic + hint.
- **Keyboard fixes:** watch PC typing sends via `WifiPcClient` when LAN connected, else BLE; PC `MainWindow` dispatches `PulseTouchpad` and `TextChunkReceived` to the WPF dispatcher; `TextTransferService.OnTextChunk` delivers synchronously on that thread; TV `TvAccessibilityService.insertText` runs on the main handler with a result callback; `TvServer` writes `TEXT_STATUS` from that callback and reports `ERROR` when accessibility is null; TV/typing overlays focus the field and show the keyboard after a short delay; TV overlay no longer trims spaces.
- **Gates (actual runs 2026-12-22):** Gradle tests shared **54/54**, phone **47/47**, wear **107/107** (0 failures; tvApp NO-SOURCE), `dotnet test` **59/59** = **267**; release builds succeeded; `dist/Orbit.exe` built (no `Orbit.exe` running). Wear APK 3,450,281 B, TV 910,884 B, phone 1,531,728 B (unchanged/up-to-date from 12:34).
- **Install:** watch `10.0.0.2:35429` `adb install -r wearApp-release.apk` → **Success**. Phone ADB offline, so phone APK and `/sdcard/Download/Orbit-TV.apk` were not updated.
- **Hardware unverified:** hub layout/taps, TV found/pair prompt, bezel left/right click, no accidental right click, PC/TV keyboard insertion and overlay focus were not tested on devices; no TV was connected.
- **Review pass (2026-12-22 15:19):** hub Confirm/TV-found overlays now block taps to wedges; “Later” dismissal is saved with `rememberSaveable`; text-status notices clear after 2.6 s and clear all transport status stores; PC Air Mouse header/motion stays on BLE while Type enables on BLE or LAN; bezel click no longer calls the tap resume delay; TV keyboard draft clears after Send/Cancel; dead click-grace fields/alias removed from `AirMouse`. Re-ran gates: Gradle tests shared 54/54, phone 47/47, wear 107/107; `dotnet test` 59/59; release APKs and `dist/Orbit.exe` built; new wear APK installed on watch (`Success`). Hardware still unverified.


## UX/architecture pass (2026-12-22)
Plan: `WatchRemote/docs/superpowers/plans/2026-12-21-orbit-ux-architecture-pass.md` (G1–G9 defaults accepted). Backups under `Orbit-backups/orbit-{hub,touchpad,calibration-split,watch-mute,mediastore-audio,phone-ui,pc-tv-ui,power-policy}-20261222-*`.
- **Task 6 (four-wedge hub):** `HubHitTest` center radius 20% of min dimension, center/bottom-left open Settings, bounds invalid → None; `HubScreen` always shows PC, Phone, TV (dimmed if unpaired), Settings wedges, center ring state, vector gear; TV discovery moved into `TvScreen` `DisposableEffect(tv.paired)`; `OrbitApp` removed `Touchpad` screen, added `AirMousePc`.
- **Task 7 (touchpad removal):** deleted `TouchpadScreen.kt`, `TouchpadMath.kt`, `TouchpadMathTest.kt`; Windows screen opens Air Mouse (`onAirMouse`); `QuickRoute.screenFor` maps `AirMouse`→PC Air Mouse, `TvAirMouse`→TV Air Mouse, commands→null; 4 new route tests.
- **Task 8 (separate PC/TV calibration):** new `CalibrationStoreKeys.kt` (`orbit_calibration_pc` / `orbit_calibration_tv`, 3 slots each, dwell flag) and `CalibrationMigration.kt` (one-time copy from legacy keys, never deletes legacy data). `WristCalibrationStore` uses PC prefs, `AirMouseCalibrationStore` uses TV prefs; `AirMouse.dwellStore` = absolute store or calibration store. 4 new tests.
- **Task 9 (full watch mute `WATCH_MUTE`):** new `WatchMuteController.kt` applies DND interruption filter then ringer mode, restores only if state still equals what it applied, reports `muted`/`unmuted`/`dnd_access_required`, listens to ringer/DND changes with a `RECEIVER_NOT_EXPORTED` receiver, keeps session prefs `orbit_mute_session`. Wear manifest adds `MODIFY_AUDIO_SETTINGS` and `ACCESS_NOTIFICATION_POLICY`. Watch Actions/Settings expose mute + DND-access hint; phone button is now Mute watch; PC `WatchMuteButton` toggles and sends ack label; status JSON adds `watchMuted`.
- **Task 10 (`INSTALL_APK`):** `BeamRepository.find` (safe beam id only); `BeamInstaller.promptInstall` validates kind/extension/file/APK structure and install permission, then opens the normal `PackageInstaller` consent flow; `WatchActionController` `INSTALL_APK` branch returns clear failure messages for missing/not-APK/needs-permission; `BeamFilesScreen` reuses `promptInstall`.
- **Task 11 (MediaStore audio):** new `BeamMediaStore.kt` publishes received audio to `Music/Orbit` via MediaStore on API 29+ (pending insert, no storage permission) and falls back to app-private storage on any failure. `StoredBeam.mediaUri`; `BeamRepository.exists/openInput/resolveAudioSource`; delete removes owned MediaStore rows; music player, file preview, phone beam sender and PC LAN sender all stream through `openInput`/`resolveAudioSource`.
- **Task 12 (phone UI):** bottom bar is Home / Send / Settings; Routines is a sub-screen opened from Home (`openRoutines`); Send shows direct Photos, Music, Note, APK, App, Any file buttons (`showMoreSendDialog` removed); Settings has a Phone name row that renames via `PhoneIdentity` and pushes status.
- **Task 13 (PC/TV UI + names):** hero shows `This PC · name`; Settings has a THIS PC name box (`PcName_Save` saves to `OrbitConfig.PcName`, updates `LanServer.UpdatePcName`); `_pcName` passed to `BleClient.StartAsync`; `WatchNameLearned` updates paired watch name; Watch Actions hint names Settings → Controller access; Connect tab copy mentions Air Mouse. TV home adds a “TV name” row and rename dialog calling `TvServer.renameTv`.
- **Task 14 (power policy):** `WifiPcClient`/`WifiTvClient` reconnect backoff uses `PowerPolicy.reconnectDelayMs` (3→6→12→24→30 s, reset on session); heartbeat 4 s with name payload in BLE (`BleServer`), PC Wi-Fi and TV; phone polls watch presence only while resumed at `PowerPolicy.pollIntervalMs(LinkSurface.Android, connected)` (25 s / 60 s); `OutgoingCommandQueue` retry loop waits for events or the next due time via `PowerPolicy.nextWakeDelayMs` instead of a fixed 1.5 s tick.
- **Task 15 (docs + gates, actual runs 2026-12-22):**
  - Gradle `:shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest --console=plain` → **BUILD SUCCESSFUL**: shared **54/54** (9 suites), phone **47/47** (11 suites), wear **110/110** (16 suites), tvApp `NO-SOURCE`; 0 failures/errors/skips.
  - `dotnet test WatchRemote/pcApp/OrbitPC.Tests/OrbitPC.Tests.csproj --nologo` → **Passed 59, Failed 0, Skipped 0**. Total **270** tests.
  - `:wearApp:assembleRelease :phoneApp:assembleRelease :tvApp:assembleRelease` → **BUILD SUCCESSFUL**; APKs: phone 1,531,728 B, wear 3,450,281 B, TV 910,884 B (under `WatchRemote/*/build/outputs/apk/release/`). No app ID, signing or dependency changes.
  - `pcApp/build-pc.ps1` (run when no `Orbit.exe` process was running) → **Built `WatchRemote/pcApp/dist/Orbit.exe`**.
  - Manifests: phone has **no `INTERNET`**; wear has `MODIFY_AUDIO_SETTINGS` + `ACCESS_NOTIFICATION_POLICY`; release/watch build retained.
- **Installed in place (2026-12-22 12:50, wireless ADB):** phone `10.0.0.5:35991` (`TECNO_LH8n`) `phoneApp-release.apk` `Success`, watch `10.0.0.2:35429` (`SM_R965F`) `wearApp-release.apk` `Success`, TV APK copied to phone `/sdcard/Download/Orbit-TV.apk` (910,884 B, SHA-256 `b9dc52e6…` matched local). Helper script: `WatchRemote/install-watch-phone.ps1`. Installing is not hardware verification.
- **Hardware unverified:** wedge hub taps/glows, touchpad-less Air Mouse flows, PC/TV calibration split + migration, full mute DND path (needs DND access), `INSTALL_APK` consent dialog, MediaStore playback/send and fallback, phone 3-tab layout/rename dialogs, PC/TV name boxes, reconnect/heartbeat/poll timing and queue wake behavior have not been tested on physical watch, phone, TV or PC.

## Android TV absolute Air Mouse (2026-12-21)
- **Goal:** TV Air Mouse uses absolute pointing (`MOUSE_ABS`), not the relative mouse (`MOUSE_REL`)/touchpad path as its default.**Android TV absolute Air Mouse (`MOUSE_ABS`) + Ecosystem delivery: Part 1 One Orbit, Part 2 internet watch→phone commands, Part 3 watch music player + watch→phone beam + watch↔PC LAN files, Part 4A approved watch-action allowlist + phone↔PC relay commands/text** — 234 tests green, PC exe republished, release APKs built; hardware unverified).

## Android TV absolute Air Mouse (2026-12-21)
- **Goal:** TV Air Mouse uses absolute pointing (`MOUSE_ABS`), not the relative mouse (`MOUSE_REL`)/touchpad path as its default.
- **Backup:** `Orbit-backups\orbit-tv-20261221-1045\` (pre-edit copies of touched sources, tests, `AGENTS.md` and docs).
- **End-to-end path:** watch `AbsolutePointer` computes normalized `(u, v)` `0..65535` (centre `32768, 32768`) → `PcPacket.mouseAbsolute(u, v)` (`0x12`) → `OrbitApp.AirMouseTv` maps `PcOpcode.MOUSE_ABS` → `WifiTvClient.sendMouseAbsolute(u, v)` → authenticated UDP `TvOpcode.MOUSE_ABS` → `TvServer` → `TvAccessibilityService.moveAbsolute(u, v)`. TCP `MOUSE_ABS` remains accepted; per-move `FOCUS` cue removed from `TvServer` on TCP absolute moves.
- **Transport (`shared/TvProtocol.kt`, `wearApp/WifiTvClient.kt`):** 17-byte UDP datagram `[opcode][seq][u(2)][v(2)][hmac8]` with unsigned 16-bit coordinates (`TvUdpInput.u/v` = `dx/dy and 0xFFFF`); `encodeUdpAbsolute` clamps to `0..65535`. `sendMouseAbsolute` conflates to the latest position (lossy/latest-wins) and `sendScroll` is unchanged.
- **Watch (`wearApp`):**
  - `AbsolutePointer.kt`: `clearAnchor()` drops the anchor/filters and resets held centre.
  - `AirMouse.kt`: implemented `absolute = true` mode with `AirMouseCalibrationStore` (3 slots), `AbsolutePointer`, and `PointerCalibrationWizard` using 5 poses (`CENTRE`, `TOP_LEFT`, `TOP_RIGHT`, `BOTTOM_RIGHT`, `BOTTOM_LEFT`); QUICK is centre only. Start/stop reset absolute state; `setSensitivity` updates range scale; freeze/resume preserves the anchor without reanchoring; absolute recenter clears the anchor and sends centre; absolute nudge is a no-op. Lifecycle: explicit Capture/Back, preview after Done reanchors at the captured neutral, Fix step (`reeditCalibrationStep`), Save commits to the active slot, Cancel/Restart/Fail restore the previous calibration and `clearAnchor()`. Dwell/twist in absolute mode derive world-frame angular rates with reference-pixel (`1920×1080`) deltas + fractional carry; send cadence 16 ms and send-only-when-changed.
  - `AirMouseScreen.kt`: passes `absolute = isTv` and absolute calibration callback; TV copy/hints reference pointing at the TV/TV cursor and use the TV accent; profile chooser uses `AirMouse.hasCalibrationProfile(slot)` / `profileSlotCount()`; TV labels "Full setup (5 poses)"; `CalibrationOverlay` renders the 5 TV poses via `AbsoluteCalibrationTarget`; `StepFixChooser` lists the 5 TV steps (and the legacy 3 wrist steps); Done → "Test the response" hint + FocusTick/LongPress, Failed → notice + FocusTick.
- **TV (`tvApp/TvServer.kt`):** UDP loop handles `MOUSE_ABS` alongside `MOUSE_REL`/`SCROLL` via `accessibility.moveAbsolute(decoded.u, decoded.v)`; TCP `MOUSE_ABS` also calls `moveAbsolute`.
- **Tests added:** `TvProtocolTest.udpAbsoluteRoundTripsUnsignedCoordinatesAndRejectsTampering` (unsigned `65535/40000`, `0/32768`, clamping `70000/-5`, tampered HMAC rejected) and `AbsolutePointerTest.clearAnchorDropsTheFrameUntilReanchored`.
- **Gates (actual runs after final source edits):**
  - `$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'; .\gradlew.bat :shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest :tvApp:testDebugUnitTest --console=plain` → **BUILD SUCCESSFUL**; shared **32/32** (4 suites), phone **46/46** (11 suites), wear **108/108** (16 suites), tvApp `NO-SOURCE`; 0 failures/skips. Total **234 passed** with PC 48.
  - `& 'C:\Program Files\dotnet\dotnet.exe' test .\WatchRemote\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo` → **Passed 48, Failed 0, Skipped 0** (109 ms).
  - `.\gradlew.bat :phoneApp:assembleRelease :wearApp:assembleRelease :tvApp:assembleRelease --console=plain` → **BUILD SUCCESSFUL in 2m 37s**. Outputs: `phoneApp-release.apk` **1,529,964 B** (`09:14:25`, **0 `INTERNET`** via `aapt2 dump permissions`), `wearApp-release.apk` **3,433,773 B** (`10:54:41`), `tvApp-release.apk` **910,884 B** (`10:55:00`). `aapt2 dump badging` confirmed package `com.pieceofsheit.watchremote`, versionCode 1 / versionName 1.0 for all three. No manifest, dependency pin, signing key or app-ID changes.
- **Release artifacts:** `releases\Orbit-{Phone,Watch,TV}.apk` and `releases\OrbitSetup.exe` were **not** overwritten (still 2026-12-17 original-cert artifacts; `releases\Orbit.exe` was refreshed 2026-12-21). New APKs are under `WatchRemote\*\build\outputs\apk\release\`.
- **Hardware unverified:** no Android TV ADB target connected (only phone `TECNO_LH8n` listed; watch `SM-R965F` absent). Real TV install, pairing, absolute cursor movement, clicks, dwell/twist, bezel scroll and 5-pose calibration remain unverified on hardware.

## Ecosystem delivery (2026-12-19/21)
- **Backups:** `Orbit-backups\orbit-ecosystem-20261219-1059\` and `Orbit-backups\orbit-ecosystem-finish-20261220-0854\`.
- **Shared (`EcosystemProtocol.kt`, `Protocol.kt`, `PcLanProtocol.kt`):** `NowPlaying`, `DeviceInfo`, `EcosystemSnapshot`, `RelayRequest`, `RelayRules`, `WatchActionRequest`/`WatchActionResponse`/`WatchActionRules`/`WatchActionRateLimiter`, `ControllerGrant`; `RemoteCommand.commandId`; `Paths` for BEAM/WATCH_ACTION/RELAY; `PcLanOpcode` `WATCH_ACTION 0x46`, `WATCH_ACTION_ACK 0x47`, `PC_NOW_PLAYING 0x48`, `FILE_META 0x49`, `FILE_CHUNK 0x4A`, `FILE_END 0x4B`, `FILE_ACK 0x4C`, `RELAY_TO_PHONE 0x4D`; `PcLanFileRules` (100 MB cap, 8192 B chunks, 120-char names).
- **Phone (`phoneApp`):**
  - Home dashboard (`EcosystemStore`, device cards, setup health, search palette, grouped Send, "From watch" history); routines reduced to view/run-only (`RoutineEditorActivity`, `RoutineTemplates` and phone "Unlock" removed; test `RoutineEditorActivity` removed); `WearSync.isAuthorizedWatchNode` tightened.
  - New `WatchActionSender.kt` (Data Layer `Paths.WATCH_ACTION`/`WATCH_ACTION_ACK`, stable controller id), `PhoneWearListenerService` ack branch, `MainActivity` Watch actions card + "Music on watch" list + free-space check in `sendUris`, `PcRelay.kt` allowlist adds `FIND_PC`, `BeamReceiver.kt` saves watch beams to `filesDir/beam-in` and acks.
  - New `WatchActionSenderTest.kt` (3 tests).
- **Watch (`wearApp`):**
  - Part 1/2: `WatchEcosystemPublisher.kt`, `OutgoingCommandQueue.kt` (`CommandRetryPolicy`, persistent queue, ack dedupe, failed notice), `WatchRemoteClient.kt` (Nearby/Internet transport, Local-only refusal), `WatchRepository.kt` pending/failed actions, `OrbitSettingsScreen.kt` Internet/Local-only switch + controller access, Nearby/Internet badge.
  - Part 3: `WatchMusicController.kt`, `WatchMusicService.kt` (foreground media playback, framework `MediaPlayer`/`MediaSession`), `MusicScreen.kt`, `OrbitApp.kt` Music route, `WatchBeamSender.kt`, `BeamFilesScreen.kt` "Send to phone"/"Send to PC", `WifiPcClient.kt` LAN file send + receive, `PcMediaState.kt`, `PcProtocol.kt` (`NOW_PLAYING 0x45`, `FIND_PC`), `WindowsScreen.kt` now-playing card + Find PC.
  - Part 4A: `WatchActionController.kt` (explicit approve/deny/revoke/clear, pending parking max 20 + replay, per-minute rate limiter, ring 15 s, notes max 30), `ActionsScreen.kt`, `WatchMessageService.kt` (Data Layer watch actions + relay), `WifiPcClient.kt` LAN watch actions; manifest adds `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MEDIA_PLAYBACK`.
- **PC (`pcApp/OrbitPC`):**
  - `Lan\LanProtocol.cs` (watch action/now-playing/relay ids/meta), `Ble\BleProtocol.cs` (`NowPlaying` 0x45, MTU shrink), `Ble\PcCommands.cs`/`CommandRouter.cs` (`FIND_PC`), new `Windows\PcMediaWatcher.cs`, `Lan\LanServer.cs` outbound watch action/file/now-playing/relay + inbound ack/file receive to `Downloads\Orbit`.
  - `MainWindow.xaml`/`.xaml.cs`: WATCH ACTIONS card and FILES & PHONE RELAY card, controller id `%LOCALAPPDATA%\Orbit\controller.id`, now-playing publish on BLE/LAN, status updates.
- **Docs:** one-way invariant amended in `AGENTS.md` and `docs/PROJECT_CONTEXT.md` (4A allowlist, approval/revoke/rate limit, relay-only 4B); ecosystem behavior section added to `docs/PROJECT_CONTEXT.md`; delivery status added to `docs/ECOSYSTEM_RESEARCH.md`.
- **Gates (actual runs):**
  - `.\gradlew.bat :shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest --console=plain` (`JAVA_HOME=jbr`) → **BUILD SUCCESSFUL**; shared **31/31**, phone **46/46** (11 suites), wear **107/107** (16 suites).
  - `& 'C:\Program Files\dotnet\dotnet.exe' test .\WatchRemote\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo` → **Passed 48, Failed 0, Skipped 0** (81 ms). Total **232 passed**.
  - `powershell -ExecutionPolicy Bypass -File .\WatchRemote\pcApp\build-pc.ps1` → **Built** `WatchRemote\pcApp\dist\Orbit.exe`; `releases\Orbit.exe` 187,594,131 B at 2026-12-21 09:12:37.
  - `.\gradlew.bat :phoneApp:assembleRelease :wearApp:assembleRelease :tvApp:assembleRelease --console=plain` → **BUILD SUCCESSFUL in 3m 9s**; `phoneApp-release.apk` **1,529,964 B** (09:14:25, 0 `INTERNET` via `aapt2 dump permissions`), `wearApp-release.apk` **3,417,389 B** (09:15:33), `tvApp-release.apk` 910,884 B (up-to-date).
- **Installed (2026-12-21 10:25):** `adb install -r` succeeded on phone `TECNO LH8n` (`phoneApp-release.apk`, device SHA-256 matched local `2a226484…`) and watch `SM-R965F` (`wearApp-release.apk`, SHA-256 matched `2caaf9d0…`); `firstInstallTime` unchanged, data preserved.
- **Not done / unverified:** phone↔PC file forwarding via watch, "Send to…" picker/queue/retry history, 4B direct LAN (needs phone `INTERNET` approval); all runtime hardware behavior of Parts 1–4A unverified; updated PC exe not run; `releases\Orbit-{Phone,Watch,TV}.apk` and `releases\OrbitSetup.exe` not refreshed.

## Phone↔Watch Beam, Watch Files & Android Quick Controls (2026-12-18/19)
- **Backups:** `Orbit-backups\orbit-beam-files-20261218-2324\` and `Orbit-backups\orbit-beam-polish-20261219-0005\`.
- **Shared (`BeamProtocol.kt`, `Protocol.kt`):** `/remote/beam/{meta,ack,<id>}` protocol, `BeamKind` (`IMAGE`/`AUDIO`/`APK`/`FILE`), `BeamRules` (100 MB cap, filename/MIME sanitization, `isReadableText`, `isSafeExternalPath`), `BeamMeta`/`BeamAck`/`BeamPendingCodec`, and backward-compatible `PhoneStatus.dndOn`.
- **Phone (`phoneApp`):**
  - `MainActivity.kt`, `BeamSender.kt`, `BeamHistoryCodec.kt`, `InstalledApps.kt`, `PhoneWearListenerService.kt`, `WearSync.kt`, `PhoneStatusProvider.kt`, `AndroidManifest.xml`, drawables `ic_{send,photo,music,apk,apps,note,file}.xml`.
  - Added **Send** bottom tab + `ACTION_SEND`/`ACTION_SEND_MULTIPLE` share-sheet handler (media/files and `EXTRA_TEXT` notes); supports picking **Photos**, **Audio**, **APK file**, **Installed app** (beams single-APK installed apps via existing `<queries>` and warns on split bundles), **Text note** (with clipboard paste), and **Any file**.
  - Blocks untrusted `file://` URIs pointing inside Orbit's private directories and internal `content://` authorities; **0 `INTERNET`** and **0 storage permissions**.
- **Watch (`wearApp`):**
  - `BeamStore.kt`, `BeamFormat.kt`, `BeamMedia.kt`, `BeamInstaller.kt`, `BeamFilesScreen.kt`, `WatchMessageService.kt`, `WatchRemoteClient.kt`, `AndroidScreen.kt`, `OrbitSettingsScreen.kt`, `OrbitApp.kt`, `AndroidManifest.xml`, `res/xml/beam_paths.xml`.
  - Receives `ChannelClient` streams into `filesDir/beam/`, plays `OrbitCue.DISCOVERED`, sends `BeamAck`.
  - `BeamFilesScreen` (opened from `AndroidScreen` or `OrbitSettingsScreen`) offers category filters, storage summary, sampled image viewer with error fallback, async `MediaPlayer` audio player with `-10s`/`+10s`, in-app UTF-8 text previewer, APK metadata inspector (`getPackageArchiveInfo` + **Open** when installed), `PackageInstaller` APK install (`REQUEST_INSTALL_PACKAGES`), and `FileProvider` `ACTION_VIEW`.
  - `AndroidScreen` gained **Watch files**, **Mute** (`VOLUME_MUTE_TOGGLE`), **Brightness** presets (`20%`/`55%`/`100%`), and **Do Not Disturb** toggle (`DND_ON`/`DND_OFF`).
- **Gates (actual runs after final edit):**
  - `.\gradlew.bat :shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest :phoneApp:assembleRelease :wearApp:assembleRelease :tvApp:assembleRelease --console=plain` (`JAVA_HOME=jbr`) → **BUILD SUCCESSFUL in 16m 10s**; `:shared` **31/31** (4 suites), `:phoneApp` **37/37** (10 suites), `:wearApp` **107/107** (16 suites); `phoneApp-release.apk` `1,521,216` B (**0 `INTERNET`** via `aapt2 dump permissions`), `wearApp-release.apk` `3,286,193` B, `tvApp-release.apk` `910,884` B.
  - `dotnet test .\WatchRemote\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo` → **42 passed, 0 failed, 0 skipped** (217 total).
- **Not verified:** real Watch↔Phone Wear OS Data Layer file transfer, `MediaPlayer` playback, `PackageInstaller` flow, and DND/brightness/mute controls on physical phone & watch.

## Watch Surprise UI Pass (2026-12-18, wearApp only)
- **Scope:** only `wearApp` changed — `HubScreen.kt`, `OrbitSettingsScreen.kt`, `OrbitTheme.kt`, `OrbitApp.kt`. PC, phone, TV, shared, manifests, dependencies, build files and app IDs untouched. Backup at `Orbit-backups\orbit-wear-surprise-20261218-2139\`.
- **Hub live comet (`HubScreen.kt`):** a small comet-tail arc now hugs the outer hub rim whenever any link is `Connected` (accent, 16 s per lap) or `Connecting` (warning color, 2.6 s per lap); nothing is drawn when idle. Reduced motion (`OrbitMotion.isReduced`) shows a static arc instead of animating. Hub activations also play the existing `TAP` cue at 0.25 gain next to the long-press haptic.
- **Settings (`OrbitSettingsScreen.kt`, `OrbitApp.kt`):**
  - New **Live links** card at the top: PC / Phone / TV rows with status dot, device name and compact `OK` / `..` / `OFF` / `NEW` code; each row has a merged accessibility description. `OrbitApp` now passes the collected `pc`, `phone` and `tv` states (defaults keep existing callers compiling).
  - **Watch battery** card gained a color-coded bar (green above 40%, amber 21–40%, red at 20% or below).
  - `OrbitTheme.kt` gained `LinkState.statusColor()` and `LinkState.statusLabel()`; `StatusBadge`, `StatusDot` and the Hub status text now share them (no visual change).
- **Navigation (`OrbitApp.kt`):** screen switches keep the fade and add a subtle depth scale — incoming 0.96 → 1.0 over 190 ms, outgoing 1.0 → 1.02 over 140 ms.
- **Gates (actual runs):**
  - `.\gradlew.bat :wearApp:testDebugUnitTest :wearApp:assembleRelease --console=plain` (`JAVA_HOME=jbr`) → **BUILD SUCCESSFUL in 4m 22s**; wearApp **102 tests, 0 failures, 0 skipped, 15 suites**; `wearApp-release.apk` 3,219,997 B (22:31:21, new local debug cert). Confirmed `Live links` is present in `classes.dex`.
  - No shared/phone/PC source changed, so the 2026-12-17 results (shared 23, phone 28, PC 42; 195 total) stand.
- **Emulator smoke (Wear OS 5, API 34, x86_64, 454×454 round):** created AVD `OrbitWear` on `system-images;android-34;android-wear;x86_64`, installed the new release APK with `adb install -r` (new local debug cert), granted the two BLE runtime permissions. Hub, Settings (Live links) and the Windows pairing screen rendered; see `docs\mockups\wear-surprise-2026-12-18\`. The Settings capture predates the final compact `OK` / `..` / `OFF` / `NEW` label tweak; the final APK installed, but the T3 device daemon dropped (`Remote daemon is unavailable`) before it could be recaptured. The emulator has no PC/phone peer, so the connected/connecting comet motion, the TAP cue and the battery bar's non-empty states were not exercised there. Early launches ANR'd on first frame inside `HardwareRenderer.setStopped` while the host had <0.5 GB free RAM; it settled once the screen was kept awake (`dumpsys battery set ac 1`, `svc power stayon true`).
- **Not verified:** real Galaxy Watch hardware was not connected over ADB during this pass; comet motion/battery cost, tap cue loudness and the new Settings rows remain to be checked on the wrist.

## Recovery Baseline + Toolchain Restore (2026-12-17)
- **Android toolchain installed** on the fresh `advaa` account: SDK at `C:\Users\advaa\AppData\Local\Android\Sdk` with cmdline-tools 19.0, platform-tools 37.0.3, `platforms;android-37.0`, `build-tools;36.0.0` and `37.0.0`; `WatchRemote\local.properties` updated from the stale `Teseract` path. `JAVA_HOME` set per shell to `C:\Program Files\Android\Android Studio\jbr` (JBR 25). .NET SDK 8.0.428 already present.
- **Interrupted 2026-12-14 Windows Air Mouse WIP reverted** to the approved touchpad-only source: declared-constant error removed in `MouseMapper.kt` (restored `Short.MIN_VALUE…MAX_VALUE` clamp), `motionClicksEnabled` removed from `AirMouse.kt`, `OrbitScreen.AirMouseWindows` route/back-handler/screen branch removed from `OrbitApp.kt`, and the Air Mouse chip + text removed from `WindowsScreen.kt` (single Touchpad chip restored). Pre-revert WIP copies saved at `Orbit-backups\orbit-wip-revert-20261217-1847\`.
- **Gates (actual runs):**
  - `dotnet test .\WatchRemote\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo` → **Passed 42, Failed 0, Skipped 0**.
  - `.\gradlew.bat :shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest --console=plain` (JAVA_HOME=jbr) → **BUILD SUCCESSFUL**; shared **23**, phoneApp **28**, wearApp **102**, all 0 failures/skips.
  - `.\gradlew.bat :phoneApp:assembleRelease :wearApp:assembleRelease :tvApp:assembleRelease :tvApp:testDebugUnitTest --console=plain` → **BUILD SUCCESSFUL**; APKs `wearApp-release.apk` 3,219,997 B, `phoneApp-release.apk` 1,480,196 B, `tvApp-release.apk` 910,884 B (same sizes as the 2026-12-14 releases; outputs under `WatchRemote\*\build\outputs\apk\release\`). tvApp has no unit tests.
- **Signing:** original `debug.keystore` was not present; the build generated a new one at `C:\Users\advaa\.android\debug.keystore` (SHA-256 `1D:32:68:…:A1:6D`), distinct from the shipped `releases\` certificate `ce39fa49…`. `releases\` and `open-source\binaries\` were left untouched (still old signature).
- **Still missing / unverified:** pairing data, ADB keys, old `Orbit-backups\` snapshot folder, installed PC app, fresh Graphify graph; hardware checklist unchanged and not run.

## Release Artifact Refresh (2026-12-14)
- **Release APKs rebuilt from current source and synced to `releases\`**: `Orbit-Watch.apk` 3,219,997 B, `Orbit-Phone.apk` 1,480,196 B, `Orbit-TV.apk` 910,884 B. All three are `versionCode 1` / `versionName 1.0`, package `com.pieceofsheit.watchremote`, signed with the existing debug cert (`SHA-256 ce39fa49…`), so they install over the current builds in place. Phone APK still has **0 `INTERNET`**; watch/TV keep `INTERNET` for the LAN protocol only.
- **Audio assets survive R8**: the release watch APK contains all four OGGs, resource-obfuscated but byte-identical (`res/5K.ogg` 15,266 = connecting, `res/D3.ogg` 10,181 = inspect, `res/if.ogg` 8,708 = disconnected, `res/uK.ogg` 8,154 = connected).
- **`OrbitSetup.exe` republished** (259,368,369 B) and now embeds the current app: its gzip payload is 187,532,691 B, SHA-256 `D6D6A191…`, identical to `releases\Orbit.exe`, `pcApp\dist\Orbit.exe` and the installed `%LocalAppData%\Programs\Orbit\Orbit.exe`.
- **`open-source\binaries\{watch,phone,tv,windows}` and `open-source\installer\OrbitSetup.exe` refreshed** from `releases\` so both distributions match.
- Installed watch/phone still run the 2026-12-13 debug APKs; nothing about the release rebuild changes pairing or stored data.

## Audio Delivery + Phase 7 Audit (2026-12-13, evening)
- **Approved cues installed** (`shared/src/main/res/raw/`): `orbit_connected.ogg` (single bell, yfjesse #235911), `orbit_connecting.ogg` (soft shimmer, CJDeets #449645), `orbit_disconnected.ogg` (bell pitched a fifth down, derived from #235911), `orbit_inspect.ogg` (page turn, quobud #442857). All CC0 and verified by id against the Openverse mirror.
- **`OrbitSoundEngine`** now maps each cue to a recorded asset (`recordedResource`) and only synthesizes the rest; adds `OrbitCue.INSPECT` and `isStatus`, a **single-active-status** rule that stops the previous link cue, a 40 ms `OrbitCueGate` that kills doubled chimes (two callbacks both played CONNECTED), and silent-mode suppression via `AudioManager.ringerMode`.
- **`synthesizeCuePcm`** retained as a documented fallback for every cue so no path can end up silent.
- **Phone**: INSPECT plays when the routine editor opens.
- **Windows**: `Audio/PcSounds.cs` with three embedded WAVs and a Settings **FEEDBACK** toggle ("Play link sounds on this PC"), off by default, persisted as `OrbitConfig.PcSounds`; cues fire only on real state transitions.
- **Phase 7**: `WifiPcClient` reconnect backoff 3→30 s (was a flat 3 s forever, worst battery cost on the Wi-Fi path) reset on session open; `TouchpadScreen` pins `keepScreenOn` only while connected or typing instead of behind a dead "Pair with Orbit" hint; tile updates confirmed event-driven (no polling). **Autostart was dead and is now fixed**: `--tray` skipped `window.Show()`, and BLE plus the LAN listener were started from `MainWindow_Loaded`, so a login start sat in the tray with no link at all until the window was opened. `BeginStartupAsync()` is now public and called directly in tray mode; verified a tray start dialling LAN and a BLE session 19 s later.
- **Firewall closed out**: Private-profile rules created for the installed and dev `Orbit.exe`; no prompt on next launch.
- **Verification**: `:shared` 23, `:phoneApp` 28, `:wearApp` 102, `OrbitPC.Tests` 42 = **195 tests, 0 failed, 0 skipped**; wear/phone/TV debug APKs and PC Debug build succeed (PC 0 warnings). Assets confirmed inside the APK and inside the assembly. Phone APK installed and launched on the TECNO with an empty crash buffer; Windows Settings captured with the new card. **Audio has not been heard on a watch — hardware verification remains.**

## Premium Update — Phase 5 UI and Phase 6 audio proposal (2026-12-13) — audio superseded by the delivery entry above
- **Phone shell, direction A (`MainActivity.kt`, `PhoneUi.kt`)**: true-black tabbed shell with Home / Routines / Settings, "Now controlling" hero (connection pill, Prev/Play/Next), 2-column 12-action grid, routines preview and full routines tab, settings tab, hairline cards, uppercase section labels. Debug build green.
- **Windows Command Deck, direction C (`MainWindow.xaml`, `MainWindow.xaml.cs`, `Theme.xaml`)**: Control tab (watch hero, watch-touchpad activity surface, gesture legend, sensitivity chips, 2x2 Media/Windows/Text/Wi-Fi tiles), Connect tab (paired summary, scan card, Wi-Fi explanation, transport table), Settings tab (accent, startup, diagnostics). `OrbitTab` / `OrbitTile` styles added; all existing named controls and handlers kept. Stale Air Mouse copy removed.
  - Closed a dead end: paired PCs can now reach the scan card through a PAIRED WATCH summary and "Pair another watch"; `ShowPairing()` targets that summary when already paired.
  - Window default 780x640 (was 720) to remove dead space; sensitivity pills given idle background and border.
  - Verified by launching the debug exe and capturing all three tabs with UI Automation selection plus `PrintWindow`. All 18 static and 5 dynamic resource keys resolve.
- **Audio proposal, not implemented (`docs/audio/sfx-proposal-2026-12-12/`)**: 10 CC0 Freesound candidates, trimmed to mono 48 kHz, RMS-matched and peak-safe (all ≤ −2.7 dBFS). `PROPOSAL.md` covers provenance, licensing, cue-to-event mapping and the rules the set would ship with; `audition.html` embeds the audio so it can be judged without downloading anything.
- **Verification**: `:shared` 16, `:phoneApp` 28, `:wearApp` 102, `OrbitPC.Tests` 42 = **188 tests, 0 failed, 0 skipped**; PC debug build 0 warnings. **Hardware still not verified.**
- **Open issue**: Windows Firewall prompts for `Orbit.exe` when the LAN listener starts; Orbit must be allowed on Private networks, and no rule was created by the agent.

## Premium Update — Touchpad, Secure Windows Wi-Fi, Quick Tile (2026-12-12)
- **Windows Touchpad (`TouchpadScreen.kt`, `TouchpadMath.kt`, `OrbitApp.kt`, `WindowsScreen.kt`, `MainActivity.kt`, `PcProtocol.kt`; `BleProtocol.cs`, `BleClient.cs`, `InputController.cs`)**: Air Mouse removed from the Windows UX and replaced with a touchpad-only screen (relative swipe, tap/right-tap, hold L/R, multiline TYPE overlay, sensitivity, haptics, drag). Bezel Scroll Mode default (CW down / CCW up) plus optional Click Mode (CCW left / CW right); wheel opcode `0x14` added end-to-end. `TouchpadMathTest` covers accumulator, gesture rejection and rotary gating.
- **Connection & text fixes**: `MainActivity.onStop` no longer stops `BleServer` (screen-off disconnect), PC auto-reconnect retained; keyboard text uses the native watch keyboard only and is delivered as plain UTF-8 via the existing assembler.
- **Secure Windows Wi-Fi (`shared/PcLanProtocol.kt`, `pcApp/OrbitPC/Lan/*`, `wearApp/WifiPcClient.kt`)**: ECDH P-256 pairing + watch-side 6-digit SAS, HMAC-signed pairing/auth, AES-GCM encrypted commands/text/apps, UDP beacon + NSD, private-LAN-only TCP server on `41751`. `WindowsScreen` gains pair/approve/cancel/forget UI; Windows commands, text and app launching prefer LAN when connected, BLE remains for touchpad and fallback. `PcLanProtocolTest` + `LanProtocolTests` added.
- **Second tile (`QuickTile.kt`, `OrbitQuickTileService.kt`, `TileActionActivity.kt`, `QuickRoute.kt`, `OrbitSettingsScreen.kt`, manifest/strings)**: User picks device (Windows/Phone/TV) + a curated command; tile shows offline state with Open Orbit and polls nothing. Settings has a Quick tile section; the original Orbit Shortcuts tile is untouched.
- **Verification**: `:shared` 16, `:phoneApp` 28, `:wearApp` 102, `OrbitPC.Tests` 42 = **188 tests, 0 failed, 0 skipped**; wear/phone/TV release builds and PC debug build succeed. **Hardware not verified.**

## Final Checkpoint (2026-12-09 22:24)
- **Desktop & Multi-Device Installer (`WatchRemote/pcApp/OrbitInstaller/`, `open-source/installer/OrbitSetup.exe`)**: Built self-contained `.NET 8` WPF setup wizard (`259,208,625` B) embedding gzipped `Orbit.exe`, managing Start Menu/Search, Desktop, Startup (`--tray`), Installed Apps uninstaller (`Uninstall.ps1`), and optional USB/Wireless ADB APK pushes; verified `--silent` install + `33/33` `OrbitPC.Tests` inside `open-source/src/`.
- **Open-Source Package & Visual Showcase (`open-source/`)**: Created `README.md` (`17,546+` B all-in-one guide), `AI_GUIDE.md`, `AGENTS.md`, `.gitignore`, `binaries/`, `docs/`, `icons/` (`orbit-app-icon`, `orbit-tray-icon`, `orbit-tv-banner`, `orbit-pc.ico`, `orbit-ecosystem-map.png`, 24 SVGs), `mockups/` (`orbit-hero.png`, `mockup-watch-pc.png`, `mockup-watch-phone.png`, `mockup-watch-tv.png`, `mockup-watch-experience.png`), and `graphify-out/` (`graph.html`, `GRAPH_REPORT.md`, `graph.json`).

## Workspace Cleanup & Windows Installation (2026-12-09 18:15)
- **Organized Folder Layout (`README.md`, `AGENTS.md`, `docs/`, `releases/`, `Orbit-backups/`)**:
  - Consolidated `PROJECT_CONTEXT.md`, `HANDOFF.md`, `PROGRESS.md`, `TEST_REPORT.md`, `RECOVERY.md`, and `SKILLS.md` into `Orbit\docs\` and updated `AGENTS.md` links.
  - Created `Orbit\releases\` containing `Orbit.exe`, `Orbit-Watch.apk`, `Orbit-Phone.apk`, and `Orbit-TV.apk`; updated `WatchRemote\pcApp\build-pc.ps1` to sync `Orbit.exe` to both `releases\` and `%LocalAppData%\Programs\Orbit\`.
  - Archived `WatchRemote\.superpowers` into `Orbit-backups\superpowers-sdd`, removed `pcApp\dist\Orbit.pdb`, and removed unused Nov 30 `node_modules/` + `package.json`/`package-lock.json` leftovers (`18.16 MB`).
- **Windows Startup, Start Menu / Search & Desktop (`%LocalAppData%\Programs\Orbit\Orbit.exe`)**:
  - Installed `Orbit.exe` (`187,286,931` B) locally outside OneDrive sync.
  - Created `Orbit.lnk` shortcuts in Start Menu (`%APPDATA%\Microsoft\Windows\Start Menu\Programs\Orbit.lnk`) and Desktop (`C:\Users\Teseract\OneDrive\Desktop\Orbit.lnk`).
  - Configured `HKCU:\Software\Microsoft\Windows\CurrentVersion\Run\Orbit` (`"...Orbit.exe" --tray`) and `StartupApproved\Run\Orbit` (`Enabled`).

## Current state
All unit test and release build gates passed: `:shared` (**7**), `:wearApp` (**85**), `:phoneApp` (**28**), and `OrbitPC.Tests` (**33**) = **153 tests passed, 0 failed, 0 skipped**. Live deployments verified: **Watch** (`wearApp-release.apk` 3,110,941 B) installed on `10.0.0.4:46349`, and **PC** (`Orbit.exe` 187,286,931 B) verified starting cleanly (`--tray`). Pending ADB installs when devices are connected: **Phone** (`phoneApp-release.apk` 1,434,828 B, **0 `INTERNET`**) and **TV** (`tvApp-release.apk` 867,820 B) via `.\connect-tv.ps1 -SkipBuild`.

## Click-Leak Hardening, Watch Battery Optimization & Unified Orbital Icon (2026-12-09 18:04)
- **Click & Tunnel Fixes (`AirMouseScreen.kt`, `AirMouse.kt`, `WristPointer.kt`, `BleServer.kt`, `BleClient.cs`)**: Stopped `AirMouse` cleanly on `ON_PAUSE`/`ON_STOP`, added `450 ms` startup/resume click grace, tightened `WristTwistRightDetector` (`speedThreshold = 4.0f`, `minAngle = 0.34f`, `dominanceRatio = 2.1f`, `cooldownMs = 900L`), filtered consumed/sub-`25 ms` touch spikes, drained queued BLE packets on disconnect, and gated `BleClient.Handle()` mouse/click/text/command opcodes behind `LinkState.Connected`.
- **Watch Battery (`TvScreen.kt`, `WindowsScreen.kt`, `HubScreen.kt`, `WifiTvClient.kt`, `BleServer.kt`, `OrbitApp.kt`, `AirMouse.kt`)**: Removed idle `view.keepScreenOn` locks outside active pairing/Air Mouse, restricted `WifiTvClient.startDiscovery` (`MulticastLock` + Wi-Fi callback) to `!tv.paired`, bumped BLE heartbeat to `4 s` (`20 s` PC timeout), matched Air Mouse IMU period to `15_000 us` (`16 ms` send), and scoped `25 s` phone status polling to `Hub`/`Android`.
- **Unified Orbital Icon (`wearApp`, `phoneApp`, `OrbitPC`)**: Ported `tv_icon.xml` (`#080B12` + `#64D2FF` ring & upper-right satellite dot) to `wearApp/ic_launcher.xml`, `phoneApp/ic_launcher.xml` & `ic_orbit.xml`, generated `pcApp/OrbitPC/Assets/orbit.ico` (`ApplicationIcon` + window icon), and updated `MainWindow.xaml` + `TrayIcon.cs`.

## Single Dynamic Orbit Shortcut Tile (`OrbitTileService`) (2026-12-09 17:52)
- **`OrbitTileService.kt` + `OrbitTiles.kt` + `AndroidManifest.xml`**: Replaced separate PC/Android/TV tiles with one `Orbit Shortcuts` tile styled with True Black `#000000` + selected `OrbitAccent`. Filters live connections (`OrbitTileTargets.visibleTargets`) so only connected devices among TV, Phone, and PC appear (max 3; tapping opens directly into `OrbitScreen.Tv`, `OrbitScreen.Android`, or `OrbitScreen.Windows`).
- **`QuickRoute.kt` + `MainActivity.kt` + `QuickRouteTest.kt`**: Added `orbit://windows`, `orbit://android`, and `orbit://tv` direct screen launch routes and unit tests (`85/85` passing).

## Watch Android TV Shortcut Tile (`TvTileService`) (2026-12-09 17:22)
- **`TvTileService.kt` + `OrbitTiles.kt` + `AndroidManifest.xml`**: Added `Orbit TV Shortcuts` tile synced to True Black + selected `OrbitAccent`, showing live TV link status, **TV Air Mouse** primary button, **Back / Play / Mute**, and up to 2 **Pinned TV App Shortcuts** (`TvWatchStore.loadShortcuts()`, auto-refreshed on pin/connect/accent change).
- **`QuickRoute.kt` + `TileActionActivity.kt` + `MainActivity.kt` + `QuickRouteTest.kt`**: Added `orbit://tv`, `orbit://tv/airmouse`, `orbit://tv/nav/<KEY>`, and `orbit://tv/app/<PACKAGE>` routes and tile execution.

## Apple HIG Accessibility, Typography & Native Chrome Polish (2026-12-09 17:10)
- **Contrast & Reduce Motion (`OrbitThemeTokens.kt`, `Theme.xaml`, `TvHomeScreen.kt`, `OrbitTheme.kt`, `PhoneUi.kt`)**: Fixed `BLUE` (`#5B97FF` on `#040B1A` = `6.85:1`) and `TEXT_MUTED` (`#8890A0` = `5.78:1` on cards, `6.13:1` on panels); wired `OrbitMotion.isReduced(context)` across TV, Watch, and Phone animations.
- **Typography, Restraint & Casing (`TvScreen.kt`, `OrbitSettingsScreen.kt`, `OrbitTheme.kt`, `PhoneUi.kt`, `MainActivity.kt`)**: Bumped all Watch `< 11.sp` text to `>= 11.sp`, Phone body/muted to `15.5f`/`13f`, removed decorative section dots and duplicate slogans, and limited solid prominent buttons on Watch `TvScreen` to `OK`.
- **Resizable Windows 11 Native Chrome (`MainWindow.xaml`, `MainWindow.xaml.cs`, `Theme.xaml`)**: Switched `OrbitPC` from fixed borderless `470x750` to resizable `SingleBorderWindow` (`CanResizeWithGrip`, `MinWidth=430`, `MinHeight=640`, immersive DWM dark title bar) and lifted `< 10 pt` desktop text to `11–13.5 pt`.

## Click/Bezel Fix, TV Auto-Start & True Black + 4-Accent Revamp (2026-12-09 16:50)
- **Click & Bezel Fixes (`TvAccessibilityService.kt`, `Wear TvScreen.kt`, `WifiTvClient.kt`)**: Added top-down interactive window node hit-testing (`ACTION_CLICK`/`ACTION_LONG_CLICK`) + WebView/TV-aware scrolling (`ACTION_SCROLL_FORWARD`/`BACKWARD` + gesture/DPAD fallback), fixed `DPAD_CENTER` across API < 33 & visible cursor, disabled Watch `ScalingLazyColumn` rotary hijack in Remote mode (`rotaryScrollableBehavior = null` + `onPreRotaryScrollEvent`), and bound Watch UDP sockets to `wifiNetwork`.
- **TV Boot Auto-Start & Setup Script (`TvKeepAliveService.kt`, `TvBootReceiver.kt`, `connect-tv.ps1`)**: Added foreground service + boot receiver (`BOOT_COMPLETED`, `LOCKED_BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`) and automated wireless/LAN ADB TV installer script `connect-tv.ps1`.
- **Unified True Black (`#000000`) + 4 Accents (`Blue`, `Pink`, `Purple`, `Teal`)**: Overhauled `OrbitThemeTokens.kt`, `TvHomeScreen.kt`, Watch `OrbitTheme.kt`/`HubScreen.kt`/`OrbitSettingsScreen.kt`, Phone `themes.xml`/`PhoneUi.kt`/`MainActivity.kt`, and Windows PC `ConfigStore.cs`/`Theme.xaml`/`MainWindow.xaml`/`MainWindow.xaml.cs` so accent choices dynamically recolor borders, active controls, pills, status indicators, cursor rings, and switches across every app.

## TV APK Sideload + Remote Shortcuts/Bezel Scroll + Unified Obsidian Accent UI (2026-12-09 16:16)
- **Unified Obsidian + Accent Palette (`OrbitThemeTokens.kt`)**: Added shared `#0A0B0F`–`#202430` obsidian surfaces + selectable `Blue`, `Pink`, `Purple`, and `Black` accent tokens (`OrbitAccent` + `OrbitThemeStore`), applied across Watch (`OrbitTheme.kt`, `OrbitSettingsScreen.kt`, `HubScreen.kt`, `TvScreen.kt`, `AirMouseScreen.kt`), Phone (`PhoneUi.kt`, `MainActivity.kt`), and TV (`TvHomeScreen.kt`, `TvServer.kt` live `SET_ACCENT` sync).
- **TV APK Downloader (`ApkDownloadManager.kt`, `TvServer.kt`, `AndroidManifest.xml`, `tv_file_paths.xml`)**: Added `https://`-only APK sideloading (300 MB limit, `PK` ZIP header & redirect validation, progress streamed back to Watch & displayed on TV, launching system PackageInstaller via scoped `FileProvider`).
- **TV App Shortcuts, Remote & Bezel Scroll (`TvAppRegistry.kt`, `TvAccessibilityService.kt`, `WifiTvClient.kt`, `TvScreen.kt`)**: Added installed TV app discovery, Watch-side pinned app shortcuts (`TvWatchStore`), clean D-pad + `Mute`/`Play` remote card, Gboard `Type` + `Get APK` overlays, and always-on Watch6 Classic bezel scroll wheel (`onRotaryScrollEvent` -> `WifiTvClient.sendScroll`) right inside normal TV remote mode.

## Android TV Wi-Fi + Apple/Samsung Spatial UI + Sound Overhaul (2026-12-09 11:01)
- **Skill**: Installed official `android/skills@leanback-to-compose-tv-migration` (`.agents/skills`, 38 project skills total). Backup created at `Orbit-backups\orbit-tv-redesign-20261209-1045`.
- **Shared TV Protocol & Audio (`TvProtocol.kt`, `OrbitSoundEngine.kt`)**: Added private-LAN RFC1918 guard, ECDH P-256 + 6-digit SAS verification, HMAC-SHA256 TCP/UDP motion (`0x10`) & bezel scroll (`0x14`) framing, NSD + `ORBITTV1` pairing beacon, `TvTextAssembler`, and synthesized `SoundPool` cues (`CONNECTING`, `CONNECTED`, `DISCONNECTED`, `DISCOVERED`, `TAP`).
- **Companion TV App (`:tvApp`)**: `TvAccessibilityService` floating spatial pointer overlay, `dispatchGesture` click/long-press/drag/web-scroll, `ACTION_SET_TEXT` keyboard insertion, `TvServer` LAN TCP/UDP/NSD service, and `TvHomeScreen` (`androidx.tv:tv-material:1.1.0`) with ambient aura, frosted glass cards, 6-digit code display, and Pair New Device control.
- **Watch 3-Slice Hub, Discovery Popup & Spatial Mode (`:wearApp`)**: Adaptive `HubScreen` / `HubHitTest` (2-slice when unpaired; Left=PC / Right=Phone / Lower=TV / Center=Settings once TV paired), Home-screen discovery popup on TV pair beacon, Settings TV pairing + `Glass UI` vs `Classic` secondary mode + sound mute toggles in `OrbitTheme.kt`/`OrbitSettingsScreen.kt`, and `AirMouseScreen` TV Wi-Fi streaming + physical bezel web scrolling (`WifiTvClient.sendScroll`).
- **Phone Frosted Spatial Overhaul (`:phoneApp`)**: Updated `PhoneUi.kt`, `themes.xml`, `MainActivity.kt`, and `PhoneWearListenerService.kt` with spatial obsidian gradients, specular borders, pointer-down spring press feedback, technical sound toggle, and routine trigger audio cue.

## Air Mouse Root-Cause Fix + Windows App Launcher (2026-12-09 10:00)
- **BLE stability (`BleServer.kt`)**: Added `onNotificationSent` `notifyAck` pacing (`120 ms` timeout + 8 ms retry) and conflated both `MOUSE` and `MOUSE_ABS` inside `flushMouse()`, preventing `reliableChannel` flooding and 16 s heartbeat timeouts.
- **Touch/HUD isolation (`AirMouseScreen.kt`)**: Separated the touch gesture `Box` behind the control `Column` so tapping `Center`, `Calibrate`, sensitivity chips, `TYPE`, or `Back` cannot freeze or send stray clicks, and removed the `25° resumeGate` trap.
- **Wrist-ergonomic pointing & DPI scaling (`MotionMath.kt`, `WristPointer.kt`, `MouseMapper.kt`, `AirMouse.kt`, `InputController.cs`)**: Horizon-projected + calibrated wrist-hinge quaternion delta motion (`TYPE_GAME_ROTATION_VECTOR`), 3-step `WristCalibrationWizard` + 3-slot `WristCalibrationStore`, retuned `OneEuroFilter`, `Center` cursor recentering (`32768, 32768`), and `primaryScreenHeight / 1080` relative scaling on Windows.
- **Open PC app (`PcAppRegistry.cs`, `BleProtocol.cs`, `CommandRouter.cs`, `MainWindow.xaml.cs`, `PcProtocol.kt`, `BleServer.kt`, `OrbitApp.kt`, `WindowsScreen.kt`)**: Allowlist-only `shell:AppsFolder` + Start Menu app discovery on PC, chunked BLE JSON push (`0x44`), `GET_PC_APPS` / `OPEN_PC_APP:<id>` routing, and searchable `PcAppPickerScreen` (`pc://apps`) on the watch.

## Major Refinement Update (2026-12-09 09:34)
- **Air Mouse P0/P1**: resolved duplicate `resumeAfterClick()` in `AirMouseScreen.kt`; verified exact corner-map calibration, rest latch, 1€ filter, and touch-first gestures (tap left, 2-finger tap right, 2-finger hold drag, bezel nudge).
- **Gboard text transfer**: backed up and removed `Voice/`, `Audio/`, `WatchVoiceRecorder.kt`, `Adpcm.kt`, `RECORD_AUDIO`, and API key config. Added `TYPE` + `TypingOverlay` in `AirMouseScreen.kt`, chunked UTF-8 `TEXT_CHUNK` (`0x53`) + `TEXT_STATUS` (`0x42`) in `PcProtocol.kt`/`BleProtocol.cs`, and `TextAssembler`/`TextTransferService`/`InputController.TypeText` (`VK_RETURN` + `KEYEVENTF_UNICODE`) + `TextInputCard` on PC.
- **Installed-app picker & editable routines**: added `Paths.APPS` / `InstalledApp` / `RoutineValidator` in `shared/Protocol.kt`; added `InstalledApps.kt` (PackageManager `<queries>` + package-change `BroadcastReceiver`), searchable app picker with icons, and full step parameter/wait editing in `RoutineEditorActivity.kt`; added on-watch phone app launcher & routine editor in `AndroidScreen.kt`.
- **Connectivity**: added `BluetoothAdapter.ACTION_STATE_CHANGED` handling in `BleServer.kt` + BT-required Air Mouse notice, `Radio.StateChanged` + full exception logging in `BleClient.cs`, nearby-first Data Layer routing with cloud/mobile-data fallback in `WatchRemoteClient.kt`/`WearSync.kt`, and documented LAN-only Wi-Fi architecture (blocked only by `AGENTS.md` `no INTERNET` rule pending user approval).
- **Watch UI revamp & perf**: redesigned `OrbitTheme.kt`, `HubScreen.kt`, `WindowsScreen.kt`, `AndroidScreen.kt`, `AirMouseScreen.kt`, `OrbitSettingsScreen.kt`, `QuickActionScreen.kt`, and Tiles (`OrbitTiles.kt`, `WindowsTileService.kt`, `AndroidTileService.kt`) with dark Linux-inspired boxy cards/buttons, `OrbitGlyph` icons, selective monospace, press scale + haptics; scoped state collection inside `OrbitApp` screens and moved startup phone query off main thread.

## Recovered feature state (from `.superpowers/sdd/*/progress.md`)
The `2026-12-02-orbit` plan is implemented through Task 18, with Task 20 docs and
a partial Task 19 hardware spike. Highlights:
- Orbit naming, app labels, and release APKs.
- Shared Android app actions (`CLOSE_ALL_APPS`, `MINIMIZE_ALL_APPS`).
- Phone close-all/minimize, Orbit phone UI, permissions, routines, recording,
  templates, lock/unlock, battery.
- Watch protocol/pairing/sensitivity logic, stores/link state, BLE GATT server.
- Watch hub/theme/settings/shell, Windows screen, Android screen, air mouse.
- PC config/log/autostart, input/window helpers, BLE client/pairing/router,
  WPF shell, tray, single-file packaging.
- Watch tile and quick actions (`orbit://open`, `orbit://airmouse`).

The `2026-11-30-recording-templates-battery-lock` plan was completed earlier and
is reflected in the phone and watch features above.

### Pairing root cause (2026-12-05)
The PC's Realtek Bluetooth adapter had been left disabled by a failed
`Disable-PnpDevice`. After a reboot and `pnputil /enable-device`, a 20 s scan saw
the watch advertising the Orbit service at ~-69 dBm. Orbit was restarted against
the working radio; watch-side approval was not completed.

## Recovery work (2026-12-06)
- Repointed `WatchRemote/local.properties` to the current SDK.
- Installed .NET 8 SDK 8.0.428.
- Installed 10 official Android skills; created 3 project skills.
- Created `AGENTS.md`, `PROJECT_CONTEXT.md`, `SKILLS.md`, `TEST_REPORT.md`,
  `RECOVERY.md`, and this file.
- Corrected two install-script output strings from "Watch Remote" to "Orbit".
- Upgraded `connect-both.ps1`: reuses already-connected devices, pre-fills mDNS
  endpoints, supports `-Phone`/`-Watch`/`-PairPhone`/`-PairWatch`/`-SkipBuild`,
  and reports adb failures instead of aborting.
- Re-ran baseline Android unit tests/builds and PC tests (see `TEST_REPORT.md`).

## BLE stability + air mouse (2026-12-06)
Backup before changes:
`C:\Users\Teseract\OneDrive\Documents\Orbit-backups\orbit-20261206-202025`.

### BLE root cause and fix
- `BleClient.RunAsync` disposed the live `GattLink` in a `finally` immediately
  after `ApproveAsync`, then entered the connected loop on a disposed link. The
  watch re-advertised, so the PC reconnected every 11–13 s.
- The link now stays alive for the whole session. `ValueChanged` is attached
  before CCCD subscription; disconnect waits on `ConnectionStatusChanged` and
  `GattSession.SessionStatusChanged` with a 500 ms poll as a safety net.
- The PC now sends `HeartbeatAck` (`0x41`) through the serialized write gate.
- Watch auth timer moved to CCCD enable (15 s) with a 30 s connection guard.
  Mouse deltas are accumulated and coalesced into one packet by a single
  serialized writer; clicks, commands, and heartbeats use a reliable channel
  polled first. Connection, MTU, CCCD, auth timeout, and notify
  failures log under tag `OrbitBle`.
- `BleClient` approval timeout is 15 s because it only runs with a stored token;
  first-time pairing keeps the 60 s window.

### Air mouse
- `AirMouse` uses `TYPE_GAME_ROTATION_VECTOR` (fallback rotation vector, then
  gyro), 100 Hz sampling, quaternion-delta angular velocity, 20 ms sends.
- `MouseMapper` uses a 1 euro filter, radial dead zone, speed-dependent gain,
  and sub-pixel remainder decay.
- `ClickDetector` implements wrist twist: positive Z = left, negative Z = right,
  2.2 rad/s + 0.12 rad threshold, 400 ms cooldown, re-arm below 0.5 rad/s.
- The full-screen tap/long-press click layer was removed. Back and sensitivity
  chips remain.
- Single-pinch is not implemented: no public Wear OS/Samsung API exposes it on
  this watch. Wear OS 7 one-handed gestures are double-pinch/wrist-turn only,
  Pixel Watch-first, and live in Compose M3.

### Skills
- Added `orbit-ble-connectivity` and `orbit-air-mouse` under `.agents/skills`;
  OpenCode discovery was confirmed by the harness.

### Gates
- Phone 26 tests, wear 40 tests (added `ClickDetectorTest`, `MotionMathTest`,
  expanded `MouseMapperTest`), PC 21 tests: 0 failures.
- `phoneApp`/`wearApp` release APKs and the self-contained `Orbit.exe` rebuilt.
- Hardware gates are **unverified**: `adb devices` was empty. This includes the
  10-minute one-connect test, genuine drop/reconnect, latency/drift, and click
  accuracy.

## Tiles, Windows UI, performance, reconnect (2026-12-07)
Backup before the tile split:
`C:\Users\Teseract\OneDrive\Documents\Orbit-backups\orbit-tiles-pre-split-20261207-221819`.

### Windows companion redesign
- Rebuilt the paired/unpaired layout: status dot, watch card with battery bar and
  live "last seen", control grid, read-only sensitivity pills, settings card,
  auto-hiding notices, styled scrollbar, and a proper scan placeholder.
- The pairing card sits directly under the watch card when unpaired, because
  pairing is the primary first-run action.
- Verified with `PrintWindow(..., 2)` captures: the paired window (470×750)
  shows the full `Galaxy Watch6 Classic (17JW)` name, controls, sensitivity, and
  settings/footer without clipping; the unpaired view opens on the pairing card
  with the scan/list placeholder.
- Control remains one-way; the sensitivity display says to adjust on the watch.

### Tiles
- Replaced the single combined tile with `WindowsTileService` (PC status dot,
  direct Air Mouse, prev/play/next, Lock PC) and `AndroidTileService` (phone
  status/battery, media, Find phone, Flashlight).
- Shared `OrbitTiles.requestUpdate` refreshes both tiles safely; `BleServer`
  only triggers it when `(link, paired)` changes, and updater failures are
  swallowed per tile.
- Android route allowlist extended with `FIND_PHONE_START` and
  `FLASHLIGHT_TOGGLE`; `QuickRouteTest` covers both.
- Both services are registered with labels `Orbit Windows`/`Orbit Android` and
  appear in `dumpsys package` after install.
- **Unverified:** adding the tiles to the carousel, their circular layouts, and
  every tile action. This requires the watch UI.

### Navigation performance
- Panel confirmed at 60 Hz (only mode `480×480 @ 60.000004`).
- Baseline loop of 15 screen switches: 419 frames, 52 janky (12.41%), 50th 22 ms,
  90th 57 ms, 95th 101 ms, 99th 150 ms, 8 missed vsync, 47 slow UI frames.
- Changes: screen fades no longer animate layout size
  (`ContentTransform.using(null)`); the hub background, slash, and gear are
  cached with `drawWithCache` instead of rebuilding brushes/offsets per frame.
- Post-change run: 345 frames, 45 janky (13.04%), 50th 26 ms, 90th 69 ms, 42 slow
  UI frames. Four further 3-switch rounds measured ~8.5–8.9% janky frames.
- Memory/threads across 12 navigation cycles: PSS flat near 43 MB, 31 threads —
  **no cumulative leak** from repeated navigation or reinstall.
- Honest result: the two edits produced no repeatable win; jank is dominated by
  first composition of each destination screen. A Perfetto/simpleperf trace is
  the next step if navigation jank still needs to come down.
- `adb install -r` of the rebuilt release APK (same debug cert) preserved pairing
  and app data.

### Reconnect bug and watchdog
- Reproduced: after a watch-app restart, Windows kept the old GATT link marked
  connected, so the PC waited for a disconnect that never arrived while the
  watch expired its 30 s guard and showed "Connecting".
- Fixed in `BleClient`: a 15 s heartbeat-staleness watchdog ends the stale
  session (the watch sends a heartbeat every 2 s), and the disconnect watcher
  gets a linked `CancellationTokenSource` so it stops immediately.
- Hardware evidence: watch app killed ~22:49:39 → PC logged
  `BLE heartbeat missing for 16 s; reconnecting` at 22:49:55, ended session 1,
  re-authenticated as session 2 at 22:50:05; watch logged
  `notifications enabled` at 22:50:04. Both UIs then showed Connected.

### Screen-off and reopen behavior
- `MainActivity.onStop` already stops the BLE server, so Orbit is foreground-only by
  design. Screen-off at 22:54:37 ended heartbeats; the PC watchdog ended session 2
  at 22:54:53 (16 s), and reopening Orbit authenticated session 3 at 22:56:25.
- This is correct, not a regression: the PC no longer shows a stale "Connected"
  while Orbit is closed, and it reconnects within seconds of reopening.
- The 10-minute idle gate therefore needs Orbit in the foreground with the screen
  kept awake; otherwise the watch deliberately ends the session.

### Pairing re-verified
- Full flow on hardware: watch showed code `617815`, the PC pairing card showed
  the same code, Approve on the watch succeeded, and the PC token was refreshed.
- Watch hub: `TESERACT · Connected`; PC: Connected, battery 59%, live last-seen.

### Air mouse layout and stationary drift
- The instruction/hint line no longer overlaps the crosshair; it sits above it
  (`%TEMP%\watch-airmouse2.png`).
- With Air Mouse open and the watch untouched on a desk, the PC cursor moved
  **0 px over 10 s**. This is consistent with working bias calibration, but a
  real motion test is still required: a silent notification path would also show
  0 px, so this does not prove cursor injection end to end.
- A "closed" comparison moved 89.5 px; that sample was contaminated (the physical
  mouse was in use) and is not counted.

### Gates
- Wear 44 tests (9 suites), phone 26 tests (8 suites), PC 25 tests: 0 failures.
- `wearApp-release.apk` rebuilt (2,615,193 bytes, 2026-12-07 22:46) and installed
  with `adb install -r`.
- `pcApp\dist\Orbit.exe` rebuilt (187,213,203 bytes, 22:50).
- Hardware verified: pair/approve, restart recovery, screen-off/reopen recovery,
  PC/watch state agreement, one watch→PC command (`Minimized all windows`,
  2026-12-07 23:02:21).
- Hardware unverified: cursor feel/drift/latency, twist clicks, tile add/render,
  phone install, battery drain, 10-minute idle stability.

## Absolute air mouse + voice typing (2026-12-08)
Backup before changes:
`C:\Users\Teseract\OneDrive\Documents\Orbit\Orbit-backups\orbit-airmouse-voice-pre-20261208-191729`.

### Gestures (fixed by the user)
- Bezel clockwise: left click; counter-clockwise: right click; one detent = one
  click. 120 Compose px per detent is an estimate and needs a hardware spike.
- Two-finger press-and-hold on the background: left button down; 100 ms hold
  gate and 120 ms settle, then the pointer follows the wrist; release sends the
  button up. Cancel, disconnect, app stop and PC shutdown all release buttons.
- Wrist-twist click is removed from the default path. `ClickDetector` and
  `MouseMapper` remain in the tree so the old relative path can be restored.
- `Precision` is gone from the watch UI. Slow/Normal/Fast now scale the angular
  range (1.3x / 1.0x / 0.75x), not a global gain.

### Pointing
- `AbsolutePointer` derives yaw/pitch from the device +Y column of the game
  rotation vector, so roll does not move the cursor. Forearm ray, cubic response
  (`0.2|t| + 0.8|t|^3`), 1 euro filter (1.5 Hz / 0.02), 55 Hz output cap.
- On screen open the current pose is the neutral pose and the cursor is sent to
  the screen centre. `Center` re-anchors. Freeze/resume after voice uses a 25°
  re-acquire gate; drag resumes without the gate.
- Five-pose calibration (centre, right, left, top, bottom) averages 700 ms per
  pose, requires 1.5° stability, uses the smaller side range, and clamps to
  3–60°. Calibration is persisted; the neutral pose is always re-captured at
  runtime.
- PC injection uses `SendInput` absolute + `MOUSEEVENTF_VIRTUALDESK`; one display
  is present (1366×768).

### Voice
- Watch: centre mic, press-and-hold, 16 kHz mono `VOICE_RECOGNITION` capture,
  IMA ADPCM 4-bit, 500-byte chunks (~62.5 ms) with predictor/step index per
  packet, 60 s cap enforced on the final read, no file written. `RECORD_AUDIO`
  is declared with `microphone required=false`; no INTERNET permission.
- BLE: `AUDIO_START 0x50`, `AUDIO_DATA 0x51`, `AUDIO_END 0x52`,
  `VOICE_STATUS 0x42` (PC→watch status only). Voice needs MTU ≥ 517 (509-byte
  notification). The writer prioritizes reliable control > audio > relative
  mouse; audio uses a 120-packet drop-oldest queue so clicks/heartbeats cannot
  stall.
- PC: `AudioAssembler` decodes each packet independently and builds a 16 kHz
  mono WAV in memory; `TranscriptionClient` posts it once to
  `https://api.openai.com/v1/audio/transcriptions` with model `gpt-transcribe`.
  The key is DPAPI-protected (`CryptProtectData`) in config.json; consent and
  key are separate. Audio is never written to disk or logged.
- Insertion: UIA classifies the focused element. Password fields are refused.
  Editable fields get Unicode `SendInput`; no editable focus copies to the
  clipboard instead. Read-only `ValuePattern` fields are not treated as editable.
- Watch status codes: 0 ready, 1 disabled, 2 transcribing, 3 inserted,
  4 copied, 5 no speech, 6 password field, 7 error, 8 too long, 9 provider
  unsupported.

### Gates (2026-12-08)
- Wear 63 tests, 0 failures (13 suites): new `AbsolutePointerTest`,
  `RotaryClicksTest`, `AdpcmTest`, `PointerCalibrationWizardTest`;
  `PcProtocolTest` extended.
- PC 32 tests, 0 failures: new `AudioTests` (ADPCM decode, WAV assembly, gap
  counting, truncation); `BleProtocolTests` extended for absolute/button/audio.
- `wearApp-release.apk` (2,631,641 bytes, 2026-12-08 19:57:16) and
  `pcApp\dist\Orbit.exe` (187,245,971 bytes, 19:54) rebuilt; the phone APK is
  unchanged. APK permissions: `VIBRATE`, `RECORD_AUDIO`, Bluetooth; **no
  INTERNET**. ApplicationId is still `com.pieceofsheit.watchremote`; signer is
  still `ce39fa49…`, so `adb install -r` preserves pairing/data.
- The release PC exe starts in `--tray` mode and logs startup without an
  exception; the window layout was **not** visually inspected.
- ADB unavailable (`adb devices` empty). Nothing installed, nothing exercised on
  hardware.

### Hardware unverified
- Bezel detent size and clockwise/ccw direction; false/missed clicks.
- Two-finger detection on the real panel; drag start/settle; button release on
  app stop and disconnect.
- Absolute pointing: reach, corners, small targets, drift with the hand still,
  slow/fast response, posture changes, calibration wizard.
- Voice: permission prompt, capture level, MTU/throughput, packet gaps,
  transcription accuracy (English/Hindi/mixed), insertion, password refusal,
  clipboard fallback, 60 s cap.
- The watch screen timeout is still 600000 ms from benchmarking; **restore it to
  ~15 s** after the hardware session. Auto-rotate must stay off and was not
  written by this work.

### Air-mouse accuracy rework (2026-12-08, later)
- **Mapping:** replaced the cubic response (`0.2|t| + 0.8|t|³`, 2.6× slope at the
  edge, 0.2× at the centre) with a gentler quadratic
  (`0.45|t| + 0.55|t|²`). Edge slope drops to ~1.55×, so edge targets are less
  twitchy while the centre still gets precision.
- **Asymmetric ranges:** calibration now stores positive and negative yaw/pitch
  ranges separately. The old single symmetric range made the shorter wrist
  direction clip before the screen edge.
- **Filter:** 1 euro `beta` raised from `0.02` to `2.2` (radians/rad/s), minimum
  cutoff `1.8 Hz`, derivative cutoff `1.2 Hz`. A 16° step now reaches ~90% in
  about 100 ms instead of ~300 ms; rest is still smoothed heavily.
- **Deadband:** calibration measures still-pose standard deviation for yaw and
  pitch and applies 2.5σ hysteresis (enter at σ·2.5, leave at 0.55× the band).
  Plain sensor noise no longer makes the cursor shimmer.
- **Sampling:** sensor period 20 ms → 10 ms, send interval 18 ms → 15 ms.
- **Calibration flow:** Full setup captures centre, right, left, top, bottom,
  then a 1.6 s drift measurement; Quick tune re-centres and re-measures noise
  while keeping saved ranges. A live preview dot with Slow/Normal/Fast runs
  before Save/Retry/Cancel.
- **Tests:** `AbsolutePointerTest` now covers edge reach, centre precision,
  noise deadband, asymmetric ranges, range scaling, roll invariance and invalid
  poses. `PointerCalibrationWizardTest` covers per-side ranges and quick tune.

### Multi-provider voice (2026-12-08, later)
- Provider registry: OpenAI, Google Gemini, Anthropic Claude, DeepSeek,
  OpenRouter, and a custom OpenAI-compatible endpoint. The PC Voice card selects
  the provider and model, saves a per-provider DPAPI key, and has a connection
  test.
- Request shapes: OpenAI/custom use multipart `/audio/transcriptions`;
  DeepSeek uses multipart `/v1/tools/asr` with no model; OpenRouter uses JSON
  `input_audio` base64; Gemini uses `generateContent` with `inline_data`.
- Anthropic is shown but marked unsupported: Claude has no audio input or
  speech-to-text API. The PC reports status 9 and the watch shows
  "Provider has no speech-to-text" instead of pretending to transcribe.
- Keys are stored per provider in `VoiceKeys` (DPAPI-protected). The old
  `VoiceKeyProtected`/`TranscriptionModel` fields migrate into the OpenAI slot
  on load. Keys are never logged or sent anywhere except the selected provider.
- The connection test uploads a 0.35 s silent WAV, not microphone audio.

### Gates (2026-12-08, accuracy + providers)
- Wear: 68 tests, 0 failures (13 suites), including the rewritten pointer and
  calibration suites.
- Phone: 26 tests, 0 failures (8 suites).
- `:phoneApp:assembleRelease` and `:wearApp:assembleRelease` green; APK still
  `com.pieceofsheit.watchremote` with no `INTERNET` permission.
- PC: 46 tests, 0 failures (`OrbitPC.Tests`), including provider registry,
  local-validation, config-migration, key-redaction and request-ToString tests.
- `powershell -File .\pcApp\build-pc.ps1` rebuilt `pcApp\dist\Orbit.exe`
  (187,274,643 bytes, 2026-12-09 07:46); `wearApp-release.apk` is 2,648,025 bytes
  (07:50). The release exe started in tray mode (`Orbit started. Paired=True,
  Tray=True.`) with no exception. The window layout was **not** visually
  inspected.
- The watch and phone release APKs are installed and hash-matched. The watch
  build completed one authenticated link/command smoke test, but the new Air
  Mouse, calibration and voice paths are not exercised.

### Install evidence (2026-12-09 07:57)
- Watch (SM-R965F, Android 16, 480×480): `lastUpdateTime=2026-12-09 07:57:56`.
  Installed `base.apk` SHA-256 `bedbc5b2…7b2baf` equals
  `wearApp-release.apk` (2,648,025 bytes, 07:50:25).
- Phone (TECNO LH8n, Android 14): `firstInstallTime=2026-12-09 07:57:51`.
  Installed `base.apk` SHA-256 `e94d1919…e091` equals `phoneApp-release.apk`
  (1,421,368 bytes, 2026-12-06 18:24).
- Both devices were online at 08:18 as `10.0.0.3:39497` (watch) and
  `10.0.0.4:39319` (phone). Watch `screen_off_timeout=600000`,
  `accelerometer_rotation=0`.
- New-build smoke: PC connected at 07:59:48, MTU 517, session 1 authenticated;
  `Minimize all` executed at 08:01:04. No Orbit process was running at 08:18 and
  the Windows Application log had no crash event; the cause was not determined
  (likely a user quit).
- No `INTERNET` permission is present in the installed watch package.

### Live provider evidence (user-run, 2026-12-08 21:00–21:07)
- The watch (previous installed APK) connected to the new PC build at MTU 517;
  Minimize all and Close all both executed.
- The new Voice card reached live services: the log records a Gemini-style
  `HTTP 503: This model is currently experiencing high demand` and a
  DeepSeek-style `HTTP 402: Insufficient Balance (request_id: …)`. Both messages
  were parsed and displayed, not crashes.
- Those are model-availability/account failures, so no transcript was produced.
  They do confirm the provider selection, per-provider key storage and the
  connection-test path end to end. Key redaction was added afterwards and is
  unit-tested; OpenAI, OpenRouter and custom endpoints were not exercised.


## Next queue
1. **Watch hardware session.** The new build is already installed; reinstall only
   if the APK hash changes. Keep the watch awake and run the bezel spike first. If
   rotary or two-finger delivery is unreliable, **stop and ask for a fallback**;
   do not silently change the mappings.
2. **Pointing gate.** Run full setup and quick tune; check screen corners, small
   targets, stationary drift, slow/fast motion, and recovery after voice/drag.
   Confirm the preview dot matches the saved result. Tune only from measurements.
3. **Voice gate.** Enable consent, pick a provider, save its key, run the
   connection test, then test English, Hindi, mixed speech, no-field copy,
   password refusal, and the 60 s cap. Confirm audio is not retained and each
   provider's key survives a restart. Anthropic should report "unsupported".
4. **Restore and confirm settings.** Set the watch screen timeout back to ~15 s;
   confirm auto-rotate is still off (do not write it).
5. **Tiles on the watch** (unchanged): add both tiles, check circular layouts,
   exercise every action (Air Mouse, media, Lock PC, Find phone, Flashlight).
6. **Phone checks.** The phone APK is installed (hash-matched); verify pairing and
   the data layer, phone tile, battery, notifications, and quick actions.
7. **BLE idle gate** (unchanged): 10 minutes with Orbit foregrounded and the
   screen awake — one session, zero reconnects; then one genuine radio drop with
   exactly one reconnect.
8. **Battery, performance, manual checklist** (unchanged): 10-minute air-mouse
   drain, a Perfetto trace only if jank is still noticeable, and the full
   `orbit-device-testing` checklist.

