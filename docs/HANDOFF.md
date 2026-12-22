# HANDOFF — Orbit

Last updated: 2026-12-22 (final) — **Round-screen scrolling fix, watch RAM clean (`CLEAN_RAM`) on watch/PC/phone, and open-source package under `open-source/` — 268/268 tests green (shared 55, phone 47, wear 107, PC 59); release APKs, PC exe and OrbitSetup.exe rebuilt and copied; `open-source/` is the single working tree; hardware unverified.**

## Final pass (2026-12-22): round-screen fix, CLEAN_RAM, open-source package
- **Round-screen fix:** `AirMouseScreen` main column and `CalibrationScrim` (calibration chooser, calibration/test, Fix step, typing) scroll with `verticalScroll` and 48 dp / 44 dp top and bottom padding; horizontal padding 12 dp keeps Slow/Normal/Fast readable. `QuickActionScreen` scrolls with 40 dp top/bottom padding. `BeamFilesScreen` details use 16 dp sides + 42 dp top/bottom. All `ScalingLazyColumn` screens use top 34 dp / bottom 32–34 dp padding.
- **CLEAN_RAM watch action:** shared `WatchActionType.CLEAN_RAM` + rules test; wear `WatchMemoryCleaner` (user-installed app background processes only, Orbit cacheDir, GC, free-RAM report), `WatchActionController` branch + `ramFreeMb` status, `ActionsScreen` local chip + description, manifest `KILL_BACKGROUND_PROCESSES` + launcher `<queries>`; PC `LanWatchActions.CleanRam` + test + `WatchCleanRamButton` + `WatchStopRingButton` + status formatting; phone `watchActionsCard` Clean watch RAM + Stop ring + status formatting. Phone manifest still 0 `INTERNET`.
- **Open-source package:** `open-source/src` synced to latest source; `open-source/docs` holds user guides, maintainer logs and `superpowers/{specs,plans}`; `open-source/.agents/skills` holds project + Android skills (orbit-* refreshed); `AGENTS.md`, `AI_GUIDE.md`, `README.md`, `HOW_TO_USE.md`, `ARCHITECTURE.md`, `CHANGELOG.md`, `PROJECT_CONTEXT.md` updated; `src/pcApp/build-pc.ps1` rebuilds `OrbitSetup.exe` and copies exe/installer into `binaries/` and `installer/`. Root duplicates (`WatchRemote`, `releases`, `Orbit-backups`, root `docs`, `.agents`, `.cloud-attachments`, `graphify-out`, logs/build outputs) removed.
- **Gates (actual runs):** Gradle shared **55/55**, phone **47/47**, wear **107/107** (0 failures/errors; tvApp NO-SOURCE); `dotnet test` **59/59**; release builds **BUILD SUCCESSFUL** (wear 3,450,341 B, phone 1,531,832 B, TV 910,884 B); PC build exit 0 (`Orbit.exe` 187,602,323 B, `OrbitSetup.exe` 259,401,137 B). `aapt2 dump permissions`: phone no `INTERNET`; wear adds `KILL_BACKGROUND_PROCESSES`.
- **Unverified:** no watch/phone/TV ADB target was online (only `emulator-5554`), so no install or device test ran. Air Mouse round scrolling, CLEAN_RAM behavior, new PC/phone buttons/status RAM and all earlier hub/bezel/keyboard/TV items remain hardware-unverified.

## Hub/keyboard/dwell fixes (2026-12-22)
- **Backup:** `Orbit-backups/orbit-ux-keyboard-hub-20261222-1437`.
- **Hub:** two wedges with centre settings circle when no TV (`!tv.paired && tv.availableTvs.isEmpty()`); four wedges PC top / Android right / TV bottom / Settings left when TV is paired or discovered. `OrbitApp` runs TV discovery while resumed and shows a hub TV-found prompt (Pair/Later, Confirm code). `TvScreen` local discovery effect removed.
- **Dwell removed permanently:** `DwellDetector`, `WristTwistRightDetector`, dwell prefs/keys, `AirMouse` dwell/twist/nudge code and UI ring/chip are gone. Bezel left turn = left click, right turn = right click via `RotaryClicks.clickRightForSteps`.
- **Keyboard fixes:** PC typing uses `WifiPcClient` when LAN connected else BLE; PC BLE `PulseTouchpad` and `TextChunkReceived` dispatch to WPF dispatcher; `TextTransferService.OnTextChunk` delivers synchronously; TV `insertText` posts to main handler with callback; `TvServer` sends `TEXT_STATUS` in the callback; overlays refocus after a short delay.
- **Gates:** Gradle shared 54, phone 47, wear 107 (0 failures); `dotnet test` 59; release APKs and `dist/Orbit.exe` built. Watch `10.0.0.2:35429` installed new wear APK (`Success`). Phone ADB offline, so phone APK and TV APK on phone were not updated.
- **Review pass (2026-12-22 15:19):** overlays now consume taps; “Later” dismissal persists; text-status notice clears correctly; PC Air Mouse motion uses BLE link while Type also works over LAN; bezel click sends immediately without a cursor resume delay; TV keyboard draft clears after Send/Cancel; dead click-grace code removed. Gates re-run green (shared 54, phone 47, wear 107, PC 59; release builds + PC build pass); new wear APK installed on watch (`Success`).
- **Hardware unverified:** hub layout/taps, TV-found prompt, bezel clicks, keyboard insertion on PC/TV and overlay focus. No TV was connected.

## UX/architecture pass (2026-12-22)
- **Plan:** `WatchRemote/docs/superpowers/plans/2026-12-21-orbit-ux-architecture-pass.md`, Tasks 1–15 done; G1–G9 defaults accepted. Backups: `Orbit-backups/orbit-{hub,touchpad,calibration-split,watch-mute,mediastore-audio,phone-ui,pc-tv-ui,power-policy}-20261222-*`.
- **Watch:** four-wedge hub always shows PC/Phone/TV/Settings, center ring state, no TV discovery in hub (`TvScreen` owns it), `AirMousePc`/`AirMouseTv` routes, touchpad screens/math/tests deleted. Split calibration prefs (`orbit_calibration_pc`/`orbit_calibration_tv`) with one-time `CalibrationMigration` from legacy keys (legacy kept). `WatchMuteController` applies DND+ringer with restore and ack codes; wear manifest gained `MODIFY_AUDIO_SETTINGS` + `ACCESS_NOTIFICATION_POLICY`. `INSTALL_APK` validates a stored APK by safe beam id and opens `PackageInstaller` consent via `BeamInstaller.promptInstall`. `BeamMediaStore` publishes received audio to `Music/Orbit` (API 29+, no storage permission) with private-file fallback; all audio/file call sites stream through `BeamRepository.openInput`/`resolveAudioSource`.
- **Phone:** 3-tab bottom bar (Home/Send/Settings); Routines is a sub-screen opened from Home; Send has direct Photos/Music/Note/APK/App/Any file buttons; Settings has a Phone name row; Mute watch button uses `WATCH_MUTE`.
- **PC:** hero shows PC name; Settings THIS PC name box saves `OrbitConfig.PcName` and updates `LanServer.UpdatePcName`; `_pcName` passed to `BleClient.StartAsync`; `WatchNameLearned` updates the paired watch name; Watch Actions hint points to Settings → Controller access; `WatchMuteButton` toggles mute.
- **TV:** home adds a TV name row and rename dialog calling `TvServer.renameTv`.
- **Power:** Wi-Fi reconnect backoff uses `PowerPolicy.reconnectDelayMs` (3→6→12→24→30 s; PC client and TV client), 4 s heartbeats carry name payloads, phone polls watch presence only while resumed at 25 s (connected) / 60 s (offline), `OutgoingCommandQueue` waits on events or next due time.
- **Installed (2026-12-22 12:50, wireless ADB):** phone (`TECNO_LH8n`, `10.0.0.5:35991`) `phoneApp-release.apk` and watch (`SM_R965F`, `10.0.0.2:35429`) `wearApp-release.apk` installed in place (`Success`); TV APK copied to phone `/sdcard/Download/Orbit-TV.apk` (910,884 B, SHA-256 matched local). Script: `WatchRemote/install-watch-phone.ps1`. No on-device UI verification was done.
- **Gates (actual runs 2026-12-22):** Gradle shared 54/54, phone 47/47, wear 110/110 (0 failures/skips; tvApp `NO-SOURCE`); `dotnet test` 59/59; release APKs built (phone 1,531,728 B, wear 3,450,281 B, TV 910,884 B); `pcApp/build-pc.ps1` built `dist/Orbit.exe` with no `Orbit.exe` running. Phone manifest still has no `INTERNET`.
- **Unverified on hardware:** every UI interaction in this pass (hub wedges/glows, Air Mouse without touchpad, calibration split/migration, full mute + DND access, `INSTALL_APK` consent, MediaStore playback/send/fallback, phone tabs/rename dialogs, PC/TV name edits, reconnect/poll/queue timing). No phone/TV/watch device tests were run this session.

## Android TV absolute Air Mouse (2026-12-21) — **Android TV absolute Air Mouse (`MOUSE_ABS`) + Ecosystem delivery: Part 1 One Orbit, Part 2 internet watch→phone commands, Part 3 watch music player + watch→phone beam + watch↔PC LAN files + phone free-space check, Part 4A approved watch-action allowlist (Data Layer + LAN) and phone↔PC relay commands/text — 234/234 tests green, PC exe republished, release APKs rebuilt; hardware unverified. Phone↔PC file forwarding and "Send to…" picker not built; 4B direct LAN not approved.**

## Android TV absolute Air Mouse (2026-12-21)
- **Goal:** Android TV now uses absolute Air Mouse (`MOUSE_ABS`) instead of the relative mouse (`MOUSE_REL`)/touchpad path as its default.
- **Backup:** `Orbit-backups\orbit-tv-20261221-1045\` (pre-edit copies of touched sources, tests, `AGENTS.md` and docs).
- **Changed:**
  - `WatchRemote\shared\...\TvProtocol.kt`: `TvUdpInput.u/v` expose unsigned 16-bit coordinates (`dx/dy and 0xFFFF`); `encodeUdpAbsolute(sequence, u, v, hmacKey)` emits the 17-byte HMAC-authenticated UDP `MOUSE_ABS` datagram with clamped `0..65535` coordinates.
  - `WatchRemote\wearApp\...\WifiTvClient.kt`: `sendMouseAbsolute(u, v)` conflates the latest position into the UDP queue and frames `MOUSE_ABS` via `encodeUdpAbsolute`; `sendScroll` unchanged.
  - `WatchRemote\wearApp\...\AbsolutePointer.kt`: `clearAnchor()` drops the anchor/filters and resets held centre.
  - `WatchRemote\wearApp\...\AirMouse.kt`: implemented `absolute = true` mode with `AirMouseCalibrationStore` (3 slots), `AbsolutePointer` and `PointerCalibrationWizard` 5 poses (`CENTRE`, `TOP_LEFT`, `TOP_RIGHT`, `BOTTOM_RIGHT`, `BOTTOM_LEFT`); world-frame dwell/twist rates + reference-pixel (`1920×1080`) deltas; recenter clears/reanchors and sends centre; freeze/resume preserves anchor; Capture/Back/Fix/Save/Cancel/Restart lifecycle, preview reanchors neutral, failure/cancel restores previous calibration and clears anchor; 3 profile slots. Relative path unchanged for callers not passing `absolute = true`.
  - `WatchRemote\wearApp\...\AirMouseScreen.kt`: passes `absolute = isTv`; TV hints/copy/accent reference TV/TV cursor; profile chooser uses `hasCalibrationProfile`/`profileSlotCount`; "Full setup (5 poses)" on TV; `AbsoluteCalibrationTarget` and 5-step TV `StepFixChooser`; Done → "Test the response" hint.
  - `WatchRemote\tvApp\...\TvServer.kt`: UDP and TCP `MOUSE_ABS` call `TvAccessibilityService.moveAbsolute(u, v)`; per-move `FOCUS` cue removed from TCP absolute moves.
  - Tests: `TvProtocolTest.udpAbsoluteRoundTripsUnsignedCoordinatesAndRejectsTampering`, `AbsolutePointerTest.clearAnchorDropsTheFrameUntilReanchored`.
- **Gates (actual runs after final edits):** shared **32/32**, phone **46/46**, wear **108/108**, PC **48/48** = **234 passed, 0 failed, 0 skipped**; tvApp has no unit tests (`NO-SOURCE`). `:phoneApp:assembleRelease :wearApp:assembleRelease :tvApp:assembleRelease` → **BUILD SUCCESSFUL in 2m 37s**; `phoneApp-release.apk` **1,529,964 B** (0 `INTERNET`), `wearApp-release.apk` **3,433,773 B**, `tvApp-release.apk` **910,884 B** under `WatchRemote\*\build\outputs\apk\release\`. `releases\Orbit-{Phone,Watch,TV}.apk` and `releases\OrbitSetup.exe` not overwritten (still 2026-12-17 original-cert artifacts).
- **Not installed / unverified on hardware:** no Android TV ADB target was connected (only phone `TECNO_LH8n`; watch `SM-R965F` absent). Real TV APK install, pairing, absolute pointing/cursor, clicks, dwell/twist, bezel scroll and 5-pose calibration all remain to be run on a TV; new TV/watch APKs were not pushed to devices. No manifests, dependencies, signing keys or app IDs changed.

## Ecosystem delivery (2026-12-21)
- **Backups:** `Orbit-backups\orbit-ecosystem-20261219-1059\` and `Orbit-backups\orbit-ecosystem-finish-20261220-0854\` (pre-edit copies of touched sources/docs).
- **Part 1 — One Orbit:** shared `EcosystemProtocol.kt` (`NowPlaying`, `DeviceInfo`, `EcosystemSnapshot`, watch-action/relay contracts). Phone Home dashboard (`EcosystemStore`) with device cards, setup health, search palette, grouped Send tab, and view/run-only routines (removed `RoutineEditorActivity`/`RoutineTemplates` and phone "Unlock"). Watch `WatchEcosystemPublisher` publishes `pcNowPlaying`; PC `PcMediaWatcher` (WinRT GSMTC, 2 s poll) sends BLE `NowPlaying 0x45` (MTU-shrunk JSON) and LAN `PC_NOW_PLAYING 0x48`; watch `PcMediaState` drives Windows/Android now-playing cards.
- **Part 2 — Internet watch→phone commands:** `OutgoingCommandQueue.kt` (persistent queue, `commandId` dedupe, phone `CommandAck`, max 8 attempts, 2 s→60 s backoff, 10 min expiry, failed-command notice), `WatchRemoteClient`/`WatchRepository` transport selection, watch Settings **Internet commands on / Local only** (default Internet on; away sends refused while Local only), `RemoteCommand.commandId`, Nearby/Internet badge. Uses the Wear Data Layer; no phone `INTERNET`; no public force-cloud switch.
- **Part 3 — Files & music everywhere:**
  - Watch music: `WatchMusicController.kt`, `WatchMusicService.kt` (foreground, `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MEDIA_PLAYBACK`; framework `MediaPlayer`/`MediaSession` only, no media3 dependency), `MusicScreen.kt`, `OrbitApp.kt` Music route, Settings music chip; queue is user-sent audio in app-private `BeamRepository`.
  - Watch→phone beam: `WatchBeamSender.kt`, phone `BeamReceiver.kt` (saves to `filesDir/beam-in`, bounded by declared size, acks `/remote/beam/ack`, "From watch" list in `MainActivity`), `BeamFilesScreen` "Send to phone".
  - Watch↔PC LAN files: `PcLanOpcode` `FILE_META 0x49` / `FILE_CHUNK 0x4A` / `FILE_END 0x4B` / `FILE_ACK 0x4C`; 100 MB cap, 8192 B chunks, one outgoing transfer at a time, 20 s ack timeout. Watch `WifiPcClient` sends and receives (temp in `cacheDir`, saved into `BeamRepository`); PC `LanServer.SendFileAsync` and receive to `%USERPROFILE%\Downloads\Orbit` (temp `%TEMP%\Orbit`).
  - Phone Send tab: "Music on watch" list; `sendUris` sums `OpenableColumns.SIZE` and refuses selections larger than the watch's reported `freeBytes` with a dialog.
- **Part 4A — Watch actions (approved allowlist):**
  - Shared `WatchActionType` / `WatchActionRules` / `WatchActionRateLimiter`: `RING`, `SEND_TEXT` (1–500), `SET_TIMER` (1–86400 s), `OPEN_SCREEN` (`music`/`files`/`voice`/`settings`/`hub`/`android`/`windows`), `MUTE_CUES` (`on`/`off`/`toggle`), `MEDIA_CONTROL` (`play_pause`/`play`/`pause`/`next`/`prev`), `GET_STATUS`.
  - Watch: `WatchActionController.kt` (explicit Approve/Deny/Revoke/Clear in Settings, pending parking max 20 + replay, shared per-minute rate limiter, ring 15 s, notes max 30), `ActionsScreen.kt`, `WatchMessageService.kt` (`Paths.WATCH_ACTION` / `WATCH_ACTION_ACK`), `WifiPcClient.kt` (LAN `WATCH_ACTION 0x46` / `WATCH_ACTION_ACK 0x47`, node `lan-pc`), `OrbitSettingsScreen.kt`, `OrbitApp.kt`, `AndroidScreen.kt`.
  - Phone: new `WatchActionSender.kt` (Data Layer, stable controller id in prefs), `PhoneWearListenerService` ack branch, `MainActivity` Watch actions card (ring, status, toggle cues, open music), `WatchActionSenderTest` (3 tests), `PcRelay.kt` adds `FIND_PC`.
  - PC: `LanWatchAction*` / `LanNowPlaying` / `LanRelay*` / `LanIds` / `LanFileMeta` (`LanProtocol.cs`), `BleProtocol.NowPlayingPacket`, `PcCommands.FindPc`, `CommandRouter` `findPc`, `LanServer` outbound/inbound, `MainWindow.xaml(.cs)` new WATCH ACTIONS and FILES & PHONE RELAY cards, controller id at `%LOCALAPPDATA%\Orbit\controller.id` (`pc-<guid>`).
  - Relay (4B deferred): `RelayRules` allowlists, `Paths.RELAY_PC` / `RELAY_PHONE`, LAN `RELAY_TO_PHONE 0x4D`; no direct phone↔PC LAN (would need phone `INTERNET`, not approved).
  - One-way invariant amended in `AGENTS.md` + `docs/PROJECT_CONTEXT.md`; delivery status added to `docs/ECOSYSTEM_RESEARCH.md`.
- **Gates (actual runs after final edits):**
  - `.\gradlew.bat :shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest --console=plain` → **BUILD SUCCESSFUL**; shared **31** (4 suites), phone **46** (11 suites), wear **107** (16 suites), 0 failures; `dotnet test .\WatchRemote\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo` → **48 passed, 0 failed, 0 skipped** = **232 passed**.
  - PC publish: `powershell -ExecutionPolicy Bypass -File .\WatchRemote\pcApp\build-pc.ps1` → `releases\Orbit.exe` = `WatchRemote\pcApp\dist\Orbit.exe` **187,594,131 B** at 2026-12-21 09:12:37 (`%LOCALAPPDATA%\Programs\Orbit` absent, so no installed copy was updated; `releases\OrbitSetup.exe` not rebuilt).
  - `.\gradlew.bat :phoneApp:assembleRelease :wearApp:assembleRelease :tvApp:assembleRelease --console=plain` → **BUILD SUCCESSFUL in 3m 9s**; `phoneApp-release.apk` **1,529,964 B** (09:14:25, **0 `INTERNET`** via `aapt2 dump permissions`), `wearApp-release.apk` **3,417,389 B** (09:15:33; adds `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MEDIA_PLAYBACK`), `tvApp-release.apk` `910,884 B` (up-to-date, 17-12 19:04:18). `releases\Orbit-{Phone,Watch,TV}.apk` were not overwritten (still 17-12 original-cert artifacts).
- **Not built / deferred:** automatic phone↔PC file forwarding (watch relay carries only allowlisted commands/text, not files), "Send to…" target picker / queue / retry-on-reconnect file history, Part 4B direct LAN, Part 4C, extra watch Now Playing tile / phone tile+widget / PC hotkey palette.
- **Installed in place (2026-12-21 10:25):** `adb install -r` over wireless ADB succeeded on phone `TECNO LH8n` (`phoneApp-release.apk`, SHA-256 `2a226484…`) and watch `SM-R965F` (`wearApp-release.apk`, SHA-256 `2caaf9d0…`); on-device APK SHA-256 matched local and `firstInstallTime` was unchanged, so data/permissions were preserved (no uninstall/re-pair needed).
- **Not verified on hardware:** runtime behavior of Parts 1–4A — watch music service/notification/background playback, watch→phone beam, watch↔PC LAN files both ways, phone Watch actions card + approval flow, PC watch-action/file/relay cards, GSMTC now-playing, Find PC relay. The new release APKs are installed on phone/watch; the updated PC exe was not run in this pass.

## Phone↔Watch Beam, Watch Files & Android Quick Controls (2026-12-18/19)
- **Phone → Watch File Beam (`shared/BeamProtocol.kt`, `phoneApp/BeamSender.kt`, `BeamHistoryCodec.kt`, `InstalledApps.kt`, `MainActivity.kt`, `PhoneWearListenerService.kt`, `WearSync.kt`, `AndroidManifest.xml`):**
  - Added 4th tab **Send** in `MainActivity` with live watch status check (tap pill to refresh), 6 quick actions (**Photos**, **Audio**, **APK file**, **Installed app** single-APK extractor via existing `<queries>`, **Text note** with clipboard paste, **Any file**), transfer progress/history with per-row dismiss and **Clear finished**, plus `ACTION_SEND` / `ACTION_SEND_MULTIPLE` share-sheet support (streams and `EXTRA_TEXT` notes).
  - Security & limits: 100 MB cap per file, sanitized filenames (`BeamRules`), `BeamRules.isSafeExternalPath` blocks external `file://` URIs targeting Orbit's private data directory and internal `content://` authorities; **0 `INTERNET` permissions** and **0 storage permissions** in `phoneApp-release.apk`.
- **Watch Files Viewer, Audio/Text/APK Inspector & Android Controls (`wearApp/BeamStore.kt`, `BeamFormat.kt`, `BeamMedia.kt`, `BeamInstaller.kt`, `BeamFilesScreen.kt`, `WatchMessageService.kt`, `WatchRemoteClient.kt`, `AndroidScreen.kt`, `OrbitSettingsScreen.kt`, `OrbitApp.kt`, `AndroidManifest.xml`):**
  - `WatchMessageService` receives `/remote/beam/meta` + `/remote/beam/<id>` `ChannelClient` streams into app-private `filesDir/beam/`, plays `OrbitCue.DISCOVERED`, and replies with `/remote/beam/ack`.
  - `BeamFilesScreen` (reachable from both **Android → Watch files** and **Settings → Files & media**, returning to caller on Back): category filter chips, storage summary, sampled RGB_565 photo viewer (with failure state), async `MediaPlayer` audio player with `AudioAttributes` + `-10s` / `Play/Pause` / `+10s`, in-app UTF-8 text note viewer (`<= 24 KB` preview), `PackageManager.getPackageArchiveInfo` APK inspector (app label, version, package, already-installed check, **Open** app button), and `PackageInstaller` session install (`REQUEST_INSTALL_PACKAGES` added in `wearApp/AndroidManifest.xml`) + `FileProvider` `Open` fallback.
  - `AndroidScreen` gained **Watch files (N)** shortcut, **Mute** (`VOLUME_MUTE_TOGGLE`), **Brightness** presets (`Dim` 20% / `Mid` 55% / `Max` 100%), and **Do Not Disturb** toggle (`DND_ON`/`DND_OFF`) backed by new `PhoneStatus.dndOn` (`PhoneStatusProvider.kt`, `Protocol.kt`).
  - Backups: `Orbit-backups\orbit-beam-files-20261218-2324\` and `Orbit-backups\orbit-beam-polish-20261219-0005\`.
- **Gates (actual runs after final edit):**
  - `:shared` **31/31**, `:phoneApp` **37/37**, `:wearApp` **107/107**, `OrbitPC.Tests` **42/42** = **217 passed, 0 failed, 0 skipped**.
  - `:phoneApp:assembleRelease` (`1,521,216` B, **0 `INTERNET`** verified via `aapt2 dump permissions`), `:wearApp:assembleRelease` (`3,286,193` B), `:tvApp:assembleRelease` (`910,884` B) → **BUILD SUCCESSFUL**.
- **Pending:** install new `phoneApp-release.apk` (currently `TECNO_LH8n` holds `releases\Orbit-Phone.apk` signed with old cert `ce39fa49…`, so upgrading to new-cert `1D:32:68:5C…` requires uninstall/re-grant permissions) and `wearApp-release.apk` on real Galaxy Watch; hardware verification of Data Layer streaming, `MediaPlayer`, `PackageInstaller`, and DND/brightness controls.

## Watch surprise UI pass (2026-12-18)
- **Changed (wearApp only, 4 files):** `HubScreen.kt` (rim comet when any link is Connected — accent, 16 s/lap — or Connecting — warning, 2.6 s/lap; static under reduced motion; Hub taps play the TAP cue with the haptic), `OrbitSettingsScreen.kt` + `OrbitApp.kt` (new **Live links** card for PC / Phone / TV with dot, name and `OK` / `..` / `OFF` / `NEW`, battery level bar, screen transition gains a subtle 0.96→1.0 / 1.0→1.02 depth scale), `OrbitTheme.kt` (`LinkState.statusColor()` and `statusLabel()` shared by badge, dot, Hub and Settings). No PC, phone, TV, shared, manifest, dependency or app-ID changes. Backup: `Orbit-backups\orbit-wear-surprise-20261218-2139\`.
- **Gates:** `.\gradlew.bat :wearApp:testDebugUnitTest :wearApp:assembleRelease --console=plain` (`JAVA_HOME=jbr`) → **BUILD SUCCESSFUL**; wear **102 tests, 0 failures, 0 skipped**; `wearApp-release.apk` 3,219,997 B (new local debug cert). The 2026-12-17 full-suite result (shared 23, phone 28, PC 42 = 195) still stands.
- **Emulator:** added AVD `OrbitWear` (Wear OS 5, API 34, x86_64, 454×454) on `system-images;android-34;android-wear;x86_64`; installed the release APK and captured Hub, Settings (Live links) and Windows pairing in `docs\mockups\wear-surprise-2026-12-18\` (the Settings capture predates the final compact-label tweak; the final APK installed but the T3 device daemon dropped before recapture). The emulator has no PC/phone peer, so the connected/connecting comet, the TAP cue and the battery bar fill were not seen running. Real watch hardware was not re-tested (not connected over ADB).
- **Pending:** user review of these watch-only changes before any matching PC pass.

## Post-format recovery (2026-12-17)
- **Location / toolchain:** project restored at `C:\Users\advaa\OneDrive\Documents\Orbit`. Android SDK installed at `C:\Users\advaa\AppData\Local\Android\Sdk` (cmdline-tools 19.0, platform-tools 37.0.3, `platforms;android-37.0`, `build-tools;36.0.0` + `37.0.0`); `WatchRemote\local.properties` repointed to it; `JAVA_HOME = C:\Program Files\Android\Android Studio\jbr` (JBR 25). .NET SDK 8.0.428 present. `adb` now available at `<sdk>\platform-tools\adb.exe` (not on PATH).
- **WIP reverted:** the restored `wearApp` contained the interrupted 2026-12-14 Windows Air Mouse experiment (`MouseMapper.kt` undeclared `MAX_DELTA_PER_FRAME`, `AirMouse.kt` `motionClicksEnabled`, `OrbitApp.kt` `AirMouseWindows` route, `WindowsScreen.kt` Air Mouse chip). Reverted to the approved touchpad-only source; pre-revert WIP copies kept in `Orbit-backups\orbit-wip-revert-20261217-1847\`. `AirMouseScreen.kt` was untouched by the WIP and is unchanged.
- **Gates:** `:shared` 23, `:phoneApp` 28, `:wearApp` 102, `OrbitPC.Tests` 42 = **195 passed, 0 failed, 0 skipped**; tvApp has no unit tests. `:phoneApp:assembleRelease`, `:wearApp:assembleRelease`, `:tvApp:assembleRelease` succeed; new local APKs (same sizes as the 2026-12-14 releases) are under `WatchRemote\*\build\outputs\apk\release\`.
- **Signing changed for new builds:** the original `C:\Users\advaa\.android\debug.keystore` was not restored/discovered. AGP generated a new debug keystore (`SHA-256 1D:32:68:5C:DB:D1:8E:6C:51:98:43:F4:44:CA:B2:E4:96:C3:E9:57:EE:15:F3:1B:2A:05:4C:6E:13:AF:A1:6D`). `releases\` and `open-source\binaries\` still hold the original `ce39fa49…`-signed artifacts and were **not** overwritten. New-signature APKs will not `install -r` over existing device installs; recover the original keystore from backup or uninstall/re-pair devices.
- **Not restored:** pairing data (`%LOCALAPPDATA%\Orbit\config.json`, `lan.json`), ADB keys, `Orbit-backups\` history from the old PC (new backups are created under the project root), installed PC app, Graphify CLI/venv (existing `open-source\graphify-out` is stale from 2026-12-09).
- **Hardware verification:** unchanged — still pending on real watch/phone/TV/router; see the 2026-12-13/14 sections below.

## Release artifact refresh (2026-12-14)

`releases\` and `open-source\binaries\` were stale (Dec 9) while the source had moved on. Both are now current:
- `releases\Orbit-Watch.apk` 3,219,997 B, `Orbit-Phone.apk` 1,480,196 B, `Orbit-TV.apk` 910,884 B — built from current source, `versionCode 1` / `versionName 1.0`, package `com.pieceofsheit.watchremote`, same debug certificate as installed builds (`SHA-256 ce39fa49…`), so `install -r` upgrades in place without touching data. Phone APK still has **0 `INTERNET`** (watch/TV need `INTERNET` for LAN sockets only).
- All four shipped audio OGGs are inside the **release** watch APK; R8 obfuscates resource names but sizes match exactly (`res/5K.ogg` 15,266, `res/D3.ogg` 10,181, `res/if.ogg` 8,708, `res/uK.ogg` 8,154).
- `OrbitSetup.exe` republished (259,368,369 B) embedding the current build: 187,532,691 B payload, SHA-256 `D6D6A191…`, identical to `releases\Orbit.exe`, `pcApp\dist\Orbit.exe` and `%LocalAppData%\Programs\Orbit\Orbit.exe`.
- `open-source\installer\OrbitSetup.exe` and `open-source\binaries\{watch,phone,tv,windows}` refreshed from `releases\`.
- Installed watch/phone still run the 2026-12-13 debug APKs — fine for testing; no need to reinstall unless you want the exact release bits.

No source changed in this step, so the 195-test / 0-warning result from 2026-12-13 still stands.

## Audio + Phase 7 checkpoint (2026-12-13, evening)

### Shipped
- **Approved audio set installed.** Four recorded cues replaced or added to `shared/src/main/res/raw/`: `orbit_connected.ogg` (single bell, yfjesse #235911), `orbit_connecting.ogg` (soft shimmer, CJDeets #449645), `orbit_disconnected.ogg` (the same bell pitched a fifth down, derived from #235911), `orbit_inspect.ogg` (page turn, quobud #442857). All CC0; provenance in `docs/audio/sfx-proposal-2026-12-12/LICENSES-round2.md` and `LICENSES-round3.md`.
- **`OrbitSoundEngine` rewritten around them** (`shared/.../OrbitSoundEngine.kt`):
  - `recordedResource()` maps a cue to its asset; recorded cues load through `SoundPool.load(context, resId, 1)`, the rest still synthesize in memory. No asset weight for micro-ticks nobody hears.
  - New `OrbitCue.INSPECT`, plus `OrbitCue.isStatus` for the four link-state cues.
  - **Single-active-status rule**: starting CONNECTING / CONNECTED / DISCONNECTED / DISCOVERED stops the previous status stream, so a reconnect cannot stack a shimmer on top of a bell.
  - **`OrbitCueGate`** (40 ms) drops a repeated cue. Two code paths genuinely report the same event — the BLE connect callback and the authenticated-session callback both played CONNECTED, which doubled the chime.
  - **Silent mode**: cues are skipped when `AudioManager.ringerMode == RINGER_MODE_SILENT`.
  - `synthesizeCuePcm` is now a documented fallback for every cue, so the engine still makes a sound if an asset is ever stripped, and the existing WAV test stays total over the enum.
- **Phone**: opening the routine editor plays INSPECT (`MainActivity.openEditor`). That is the only "detail sheet" the phone actually has.
- **Windows**: `Audio/PcSounds.cs` + three embedded WAVs (`Assets/sounds/`, `LogicalName="%(Filename)%(Extension)"`) and a **FEEDBACK** card in Settings with "Play link sounds on this PC", **off by default**, persisted as `OrbitConfig.PcSounds`. Cues fire on a real state transition only (`PlayStatusCue`, guarded by `_lastStatus`), because `UpdateStatus` also redraws on battery ticks.
- **Phase 7 fixes**:
  - **Autostart was dead.** `App.OnStartup` skipped `window.Show()` for `--tray`, and all startup work (BLE + LAN) lived in `MainWindow_Loaded`, which never fires for a window that is never shown. A tray start therefore ran with no Bluetooth and no LAN listener until someone opened the window from the tray — the exact path autostart takes at login. `MainWindow_Loaded` now delegates to `public BeginStartupAsync()`, and `App` calls it directly in tray mode. Verified: tray start now logs `LAN control listening`, and a BLE session came up 19 s later.
  - `WifiPcClient.runReconnectLoop` backed off from a flat 3 s retry to 3 → 6 → 12 → 24 → 30 s, reset to 3 s the moment a session opens. Out of range, the old loop hammered the socket every three seconds forever — the largest avoidable battery cost on the Wi-Fi path.
  - `TouchpadScreen` only pins `keepScreenOn` while `connected || typingOpen`. It used to hold the screen on behind a "Pair with Orbit" hint, which burned battery doing nothing.
  - Tile refresh audited: `OrbitTiles.requestUpdate` is event-driven only, no polling. LAN heartbeat left at 2 s / 16 s timeout because changing it needs both sides.

### Tests / builds (actual runs)
- `:shared` **23/23** (adds `OrbitSoundEngineTest`: recorded assets distinct, synthesized cues have none, status-cue set, fallback audio for every cue, gate window/independence/reset), `:phoneApp` **28/28**, `:wearApp` **102/102**, `OrbitPC.Tests` **42/42** → **195 tests, 0 failed, 0 skipped**.
- `:phoneApp:assembleDebug`, `:wearApp:assembleDebug`, `:tvApp:assembleDebug`, PC Debug build: **BUILD SUCCESSFUL**, PC 0 warnings / 0 errors.
- Verified the four OGGs are actually inside `wearApp-debug.apk` at `res/raw/`, and that the three WAVs survive single-file publish as manifest resources named `orbit_connected.wav` etc.
- **Verified at runtime:** phone APK installed on the connected TECNO, launches with no crash log; Windows Settings captured with the new FEEDBACK card (`docs/mockups/windows-deck-2026-12-13/settings-feedback.png`, `settings-feedback-bottom.png`).
- **Not verified:** nobody has heard these on a watch. Cue levels, loudness against haptics, and silent-mode behaviour need the hardware.

### Firewall (resolved)
- Private-profile inbound rules now exist for both `%LocalAppData%\Programs\Orbit\Orbit.exe` and the dev `pcApp\dist\Orbit.exe` ("Orbit PC (Private, installed)" / "(Private, dev build)"). Wi-Fi control no longer triggers a prompt. Existing Public-profile rules untouched.

### Still needs the user's devices
Right-click absence, screen-off/reconnect, touchpad feel, keyboard insertion, bezel direction, LAN pairing on a real router, tile online/offline, actual battery delta, and **how the new cues sound**.

### Device state as of 2026-12-13 11:31
- Wear build installed on the watch over wireless adb (SM-R965F, `10.0.0.2`), app launched, no crash. Data preserved (`install -r`, version 1.0, same debug key).
- The PC's `config.json` lost its watch token during this session (`WatchName` and `TokenHex` are null, `Paired=False`), so **BLE needs re-pairing**. The watch was mid-Wi-Fi-pairing with SAS `812228` when the PC window was opened. Nothing in this session wrote the token; the clearing happened between 11:29:40 and 11:30:41.

### Next steps
1. Install `wearApp-debug.apk` on the watch and `Orbit.exe` (or run the debug build) and walk the hardware checklist.
2. Listen for the three link cues plus INSPECT; if a cue is too loud or too long on the wrist, say which — levels are per-asset and cheap to change.
3. Phase 7 remainder if wanted: measure standby drain with LAN paired and unpaired.

## Premium update checkpoint (2026-12-13) — superseded by the entry above

### Completed since 2026-12-12
- **Phase 5 direction A — phone shell** (`phoneApp/.../MainActivity.kt`, `PhoneUi.kt`): true-black tabbed shell (Home / Routines / Settings), "Now controlling" hero with connection pill and Prev/Play/Next, 2-column 12-action grid, routines preview plus full routines tab, settings tab, hairline cards, uppercase section labels. `:phoneApp:assembleDebug` green.
- **Phase 5 direction C — Windows Command Deck** (`pcApp/OrbitPC/MainWindow.xaml`, `MainWindow.xaml.cs`, `Theme.xaml`): two-column deck. Control tab = watch hero, watch-touchpad activity surface with gesture legend and sensitivity chips, 2x2 Media/Windows/Text/Wi-Fi tiles. Connect tab = paired summary, scan card, Wi-Fi explanation, "what travels where". Settings tab = accent chips, startup, diagnostics. New `OrbitTab` and `OrbitTile` styles; every previously named control and handler preserved.
  - Stale "Air mouse" copy and the "Tap TYPE in Air Mouse" instruction are gone; the Text tile now documents watch keyboard / Gboard voice typing.
  - **Fixed a dead end:** a paired PC had no route back to the scan card. Connect now shows a PAIRED WATCH summary with "Pair another watch", and `ShowPairing()` scrolls to it.
  - Verified by building and launching the debug exe and capturing all three tabs (UI Automation tab select + `PrintWindow`, so z-order cannot lie). All 18 static and 5 dynamic resource keys resolve.
  - Window default is 780x640 (was 720) so Control has no dead band at the bottom; sensitivity pills gained an idle background and border so all three read as chips.
- **Phase 6 — audio proposal drafted, NOT implemented** (`docs/audio/sfx-proposal-2026-12-12/`): 10 trimmed, level-matched CC0 candidates from Freesound, `PROPOSAL.md` with licence/provenance table and cue-to-event mapping, self-contained `audition.html` with embedded audio, `build-audition.ps1` to regenerate.

### Tests / builds (2026-12-13, actual runs)
- `:shared` **16/16**, `:phoneApp` **28/28**, `:wearApp` **102/102**, `OrbitPC.Tests` **42/42** → **188 tests, 0 failed, 0 skipped**.
- PC debug build: **0 warnings, 0 errors**.

### Open issues found while verifying
- Windows Firewall prompts for `Orbit.exe` on first launch of the LAN listener. The prompt runs on a protected desktop and could not be answered programmatically; **Orbit must be allowed on Private networks for Wi-Fi control to work**. No firewall rule was created by the agent.
- The LAN server binds at startup, so the prompt appears before any watch pairs.

### Pending decisions
- **Audio**: approve cues 1–8 (9 and 10 stay alternates), approve with edits, or reject — `docs/audio/sfx-proposal-2026-12-12/PROPOSAL.md`.
- **Firewall**: allow Orbit on Private networks (needed for Wi-Fi control) or stay BLE-only.

### Next steps
1. Answer the two decisions above.
2. If audio is approved: add clips to `shared/src/main/res/raw`, extend `OrbitSoundEngine` (cue enum, 40 ms bezel debounce, single-active-status rule, honour sound toggle and watch silent mode), add the Windows opt-in toggle, add unit tests.
3. Install rebuilt APKs plus `Orbit.exe` and run the hardware checklist.
4. Phase 7 performance/battery audit and final docs refresh.

## Premium update checkpoint (2026-12-12) — superseded by the entry above

### Completed
- **Phase 1/2 — Windows touchpad replaces Air Mouse** (`wearApp/TouchpadScreen.kt`, `TouchpadMath.kt`, `OrbitApp.kt`, `WindowsScreen.kt`, `MainActivity.kt`, `PcProtocol.kt`; `pcApp/OrbitPC/Ble/BleProtocol.cs`, `BleClient.cs`, `Input/InputController.cs`):
  - Relative-swipe touchpad with tap / right-tap, dedicated hold L/R buttons, TYPE overlay (multiline), sensitivity chips, drag support, sub-pixel accumulator and gesture rejection for a late second/third finger.
  - Physical bezel **Scroll Mode** (CW = down, CCW = up) default, optional **Click Mode** (CCW = left, CW = right), persisted in `BezelMode`; software dial removed; wrist-twist clicking is not used on Windows.
  - New BLE opcode `MOUSE_WHEEL = 0x14` end-to-end (`PcPacket.wheel`, `ParseMouseWheel`, `WheelReceived`, `InputController.Wheel`).
- **Screen-off / reconnect**: `MainActivity.onStop` no longer stops `BleServer` (moved to `onDestroy`), so screen dim no longer drops the PC link; PC `BleClient` keeps scanning/reconnecting.
- **Keyboard text**: watch-native keyboard / Gboard voice typing only, sent as plain UTF-8 text (no transcription service); `TextTransferService` still types into the focused field or copies to clipboard, and now also receives LAN text.
- **Phase 3 — Wi-Fi-first Windows control (encrypted)**:
  - `shared/PcLanProtocol.kt`: ECDH P-256 + 6-digit watch-side SAS, HMAC-signed pairing/auth frames, **AES-GCM** sealed command/text/apps payloads, UDP beacon (`ORBITPC1`, port `41752`) + `_orbit-pc._tcp.` NSD, chunked text and app-list framing.
  - `pcApp/OrbitPC/Lan/LanCrypto.cs`, `LanProtocol.cs`, `LanStore.cs`, `LanServer.cs`: private-LAN-only TCP server on `41751`, watch-initiated pairing with on-screen code, replay-resistant auth (nonce + HMAC proof), heartbeat, unpair, command/text/apps dispatch.
  - `wearApp/WifiPcClient.kt`: discovery, pairing confirm UI, reconnect loop, encrypted session, command/text/apps flows; `WindowsScreen` gains a Wi-Fi card (pair/approve/cancel/forget, connected state) and Windows commands/apps prefer LAN when connected; BLE remains for the touchpad and as fallback.
  - PC `MainWindow` starts the LAN server on load and routes LAN commands/text/apps through the existing `CommandRouter`, `TextTransferService` and `PcAppRegistry`.
- **Phase 4 — second customizable tile**: `QuickTile.kt` (device + curated command + persisted config), `OrbitQuickTileService.kt` (offline state + Open Orbit fallback, no polling), `TileActionActivity` quick-action path, `QuickRoute.quickActionPending`, Settings “Quick tile” section, manifest registration, `tile_quick` string. Existing Orbit Shortcuts tile unchanged; `OrbitTiles.requestUpdate` now refreshes both.

### Tests / builds (2026-12-12, actual runs)
- `:shared:testDebugUnitTest` **16/16** (adds `PcLanProtocolTest`: GCM round-trip, wrong key, tamper, opcode relabel, MAC, ECDH agreement, SAS order, Unicode chunking, beacon parsing).
- `:phoneApp:testDebugUnitTest` **28/28**.
- `:wearApp:testDebugUnitTest` **102/102** (adds `TouchpadMathTest`, `QuickTileTest`).
- `OrbitPC.Tests` **42/42** (adds `LanProtocolTests`; includes wheel test).
- Total **188** tests, 0 failed, 0 skipped.
- `:wearApp:assembleRelease`, `:phoneApp:assembleRelease`, `:tvApp:assembleRelease`, PC debug build: **BUILD SUCCESSFUL**.
- **Hardware status: NOT verified on devices.** Touchpad feel, bezel direction, keyboard insertion, right-click absence, screen-off reconnect, LAN pairing on a real router, tile behavior and battery impact still need the user's watch/PC/phone/TV.

### Pending decisions
- Phase 5: premium TV-inspired visual redesign of phone/Windows — **needs approval of 2–3 mockups before applying**; watch identity stays, working watch screens are not redesigned.
- Phase 6: licensed premium sound inventory — **approval required before implementation**.
- Preserve existing pairs/data/routines; no destructive changes. Backups: `Orbit-backups\orbit-premium-update-20261212-1632` (full) and `Orbit-backups\orbit-lan-tiles-20261212-1718` (source, no build output).
- Phase 5 mockups rendered from `docs/mockups/premium-2026-12-12.html` (A Spatial Glass phone, B Studio Mono Windows, C Command Deck Windows) — awaiting direction approval.

### Next steps
1. Install rebuilt APKs + `Orbit.exe` and run the hardware checklist (right-click, screen-off, touchpad gestures, keyboard, bezel, LAN pair/forget, tile offline/online, battery).
2. Phase 5 mockups for phone + Windows, then apply after approval.
3. Phase 6 sound inventory proposal, then implement after approval.
4. Phase 7 performance/battery audit (`WifiPcClient` reconnect backoff, tile update frequency, keepScreenOn usage) and final docs refresh (`AGENTS.md` counts are stale).

---

## Previous checkpoint — 2026-12-09 22:24 (STABLE CHECKPOINT / Feature Freeze)

## Final Checkpoint Summary (2026-12-09 22:24)
- **Code & Builds**: Green across all 5 modules (`153/153` tests: `:shared` **7**, `:phoneApp` **28**, `:wearApp` **85**, `OrbitPC.Tests` **33**; **0** failed, **0** skipped).
- **Open-Source Release Package (`open-source/`)**: Complete standalone distribution with Apple-style studio hero & device `mockups/`, unified `icons/` (PNG, `.ico`, 24 SVGs, ecosystem map), all-in-one `README.md`, `AI_GUIDE.md`, `AGENTS.md`, `docs/`, clean `src/`, `binaries/`, `installer/OrbitSetup.exe` (`259,208,625` B) + `Install-All.ps1`, and `graphify-out/` (`2,524` nodes, `6,318` edges, `148` communities).
- **Windows PC Installation**: Installed `%LocalAppData%\Programs\Orbit\Orbit.exe` (`187,286,931` B) with Start Menu / Windows Search shortcut, Desktop shortcut, Windows Startup (`HKCU\...\Run\Orbit --tray`, enabled), and Windows Installed Apps uninstaller (`Uninstall.ps1`).
- **If Resuming Later**: Install `Orbit-Phone.apk` & `Orbit-TV.apk` via `OrbitSetup.exe` or `connect-*.ps1 -SkipBuild`; add `LICENSE` + `.github/workflows/build.yml` + `graphify-out/` to `.gitignore` before pushing `open-source/` to GitHub.

## Workspace layout
- `README.md` — Root overview of all folders (`releases/`, `WatchRemote/`, `docs/`, `Orbit-backups/`).
- `releases/` — Latest binaries (`Orbit.exe`, `Orbit-Watch.apk`, `Orbit-Phone.apk`, `Orbit-TV.apk`).
- `docs/` — Project engineering documentation (`PROJECT_CONTEXT.md`, `HANDOFF.md`, `PROGRESS.md`, `TEST_REPORT.md`, `RECOVERY.md`, `SKILLS.md`).
- Installed PC app: `%LocalAppData%\Programs\Orbit\Orbit.exe` with Desktop shortcut, Start Menu / Windows Search shortcut, and Windows Startup Run entry (`--tray`, enabled in `StartupApproved\Run`).

## Status at a glance
| Area | State |
| --- | --- |
| Source/build | Green across all 5 modules: shared **7**, wear **85**, phone **28**, PC **33** tests (153 passed, 0 failed); `wearApp-release.apk`, `phoneApp-release.apk`, and Windows `Orbit.exe` rebuilt |
| Watch APK | Fixed accidental Air Mouse click/tunnel leaks (`AirMouseScreen` pause/stop lifecycle + 2-finger guard, `WristTwistRightDetector` tuning, startup click grace), optimized Watch battery (`TvScreen`/`WindowsScreen` idle `keepScreenOn`, conditional TV discovery, 4s BLE heartbeat, 15ms IMU polling, 25s Hub/Android phone poll), unified orbital icon (`ic_launcher.xml`); rebuilt `wearApp-release.apk` (3,110,941 B, 18:03:05) and **installed (`Success`)** on `10.0.0.4:46349` (`SM_R965F`) |
| Phone APK | Unified orbital icon (`ic_launcher.xml`, `ic_orbit.xml`); rebuilt `phoneApp-release.apk` (1,434,828 B, 18:01:45, **0 `INTERNET`**); pending ADB install when phone reconnects |
| TV APK | Built `tvApp-release.apk` (867,820 B, 17:06:55, already uses orbital `tv_icon.xml`); **pending ADB install** (`connect-tv.ps1 -SkipBuild`) |
| PC app | Gated input/command handling in `BleClient.Handle()` strictly behind `LinkState.Connected` + `20 s` heartbeat timeout, embedded unified orbital `Assets/orbit.ico` (exe/window) + `TrayIcon.cs` + `MainWindow.xaml` header emblem; `pcApp\dist\Orbit.exe` (187,286,931 B, 18:01:24) verified launching cleanly (`--tray`); `OrbitPC.Tests` **33/33 passed** |
| Permissions | LAN-only `INTERNET` + Wi-Fi discovery approved for `wearApp` & `tvApp` (`usesCleartextTraffic="false"`, private RFC1918 LAN check); `tvApp` declares `RECEIVE_BOOT_COMPLETED` + `FOREGROUND_SERVICE_SPECIAL_USE`; `phoneApp` has **0 `INTERNET`** |
| Skills | `leanback-to-compose-tv-migration` added (38 project skills total; `SKILLS.md` updated) |

## Recent changes (2026-12-09 18:04)
### Click-Leak Hardening, Watch Battery Optimization & Unified Orbital App Icon
- **Accidental PC Click & Open-Tunnel Fixes (`AirMouseScreen.kt`, `AirMouse.kt`, `WristPointer.kt`, `BleServer.kt`, `BleClient.cs`)**:
  - Added `LifecycleEventObserver` (`ON_START`/`ON_RESUME`/`ON_PAUSE`/`ON_STOP`) in `AirMouseScreen` so screen dims/Ambient/backgrounding immediately release drag state, freeze input, and unregister IMU sensors cleanly.
  - Added a `450 ms` startup/resume click grace (`CLICK_GRACE_MS`) in `AirMouse.kt` and tightened `WristTwistRightDetector` (`speedThreshold = 4.0f`, `minAngle = 0.34f`, `dominanceRatio = 2.1f`, `cooldownMs = 900L`) so casual wrist movement/drops do not misfire right clicks.
  - Hardened two-finger touch handling in `AirMouseScreen.kt` against consumed pointers and `< 25 ms` / `< 35 ms` capacitive edge spikes.
  - Drained queued reliable BLE packets on disconnect in `BleServer.kt`, and gated `BleClient.Handle()` mouse/click/text/command events strictly behind `State == LinkState.Connected`.
- **Watch Battery Drain Optimization (`TvScreen.kt`, `WindowsScreen.kt`, `HubScreen.kt`, `WifiTvClient.kt`, `BleServer.kt`, `OrbitApp.kt`, `AirMouse.kt`)**:
  - Scoped `view.keepScreenOn` on `TvScreen` and `WindowsScreen` exclusively to active pairing (`pairing !is PairingUi.None`) and released `keepScreenOn` in `AirMouseScreen` when typing/paused.
  - Gated passive `WifiTvClient.startDiscovery` in `HubScreen` so discovery + `MulticastLock` run only when `!tv.paired`, and ensured `stopDiscovery()` releases `ConnectivityManager` Wi-Fi callbacks when no TV session is active.
  - Reduced periodic radio/sensor wakes: BLE heartbeat `2 s -> 4 s` (paired with `BleClient.HeartbeatTimeout` `20 s`), Air Mouse IMU polling `10_000 us -> 15_000 us` (`16 ms` send cadence), and Phone `GET_STATUS` polling slowed to `25 s` and skipped outside `Hub`/`Android` screens.
- **Unified Orbital Icon Across Phone, Watch & PC (`tv_icon.xml` design)**:
  - Updated `wearApp/src/main/res/drawable/ic_launcher.xml`, `phoneApp/src/main/res/drawable/ic_launcher.xml`, and `phoneApp/src/main/res/drawable/ic_orbit.xml` to the obsidian `#080B12` + cyan `#64D2FF` orbital ring and upper-right satellite mark.
  - Generated multi-resolution `pcApp/OrbitPC/Assets/orbit.ico` (`16..256 px`), set `<ApplicationIcon>` in `OrbitPC.csproj`, and updated `MainWindow.xaml` (window icon + header emblem) and `TrayIcon.cs` tray icon.

## Earlier changes (2026-12-09 17:52)
### Unified Single Orbit Shortcut Tile (`OrbitTileService`)
- **`wearApp` (`OrbitTileService.kt`, `OrbitTiles.kt`, `QuickRoute.kt`, `MainActivity.kt`, `AndroidManifest.xml`, `strings.xml`, `QuickRouteTest.kt`)**:
  - Removed individual `WindowsTileService`, `AndroidTileService`, and `TvTileService`.
  - Registered one single **Orbit Shortcuts** tile (`OrbitTileService`) styled with True Black `#000000` + active `OrbitAccent`.
  - Shows up to **3 direct-launch items (`TV`, `Phone`, `PC`) ONLY for devices currently connected** (`OrbitTileTargets.visibleTargets`), opening straight into the matching screen (`OrbitScreen.Tv`, `OrbitScreen.Android`, `OrbitScreen.Windows`) or fallback `Open Orbit` (`OrbitScreen.Hub`) when none are connected.

## Earlier changes (2026-12-09 17:22)
### Watch Android TV Shortcut Tile (`TvTileService`)
- **`wearApp` (`TvTileService.kt`, `OrbitTiles.kt`, `QuickRoute.kt`, `TileActionActivity.kt`, `QuickActionActivity.kt`, `MainActivity.kt`, `WifiTvClient.kt`, `WindowsTileService.kt`, `AndroidManifest.xml`, `strings.xml`, `QuickRouteTest.kt`)**:
  - Added **Orbit TV Shortcuts** watch-face Tile (`TvTileService`) featuring one-tap **TV Air Mouse** launch, **Back / Play / Mute** remote actions, and up to 2 dynamic **Pinned TV App Shortcuts** (or fallback **Home / Remote** buttons) over the unified True Black `#000000` + selected Accent palette.
  - Extended `QuickRouteParser` & `TileActionActivity` with `orbit://tv`, `orbit://tv/airmouse`, `orbit://tv/nav/<KEY>`, and `orbit://tv/app/<PACKAGE>`, auto-refreshing tiles on TV connect/disconnect, shortcut pin/unpin, pairing changes, and theme accent changes.

## Earlier changes (2026-12-09 17:10)
### Apple HIG Accessibility, Typography, Button Restraint & Native Desktop Chrome Polish
- **WCAG AA Contrast & Reduced Motion (`OrbitThemeTokens.kt`, `Theme.xaml`, `MainWindow.xaml.cs`, `themes.xml`)**:
  - Updated `BLUE` to `#5B97FF` with `#040B1A` dark ink (**`6.85:1`** contrast ratio vs `3.11:1`), and lifted `TEXT_MUTED` from `#6B7282` (`3.85:1`) to `#8890A0` (**`5.78:1`** on `#121318`, **`6.13:1`** on `#0A0B0E`).
  - Added `OrbitMotion.isReduced(context)` (`ANIMATOR_DURATION_SCALE <= 0f`) honored across `TvHomeScreen.kt` (skip slide/sweep loops), `OrbitTheme.kt` (skip spring scaling & dot pulse), and `PhoneUi.kt` (`attachSpatialPress`).
- **Watch Restraint, Minimum Sizes & Casing (`TvScreen.kt`, `OrbitSettingsScreen.kt`, `OrbitTheme.kt`)**:
  - Lifted all `9.sp`–`10.sp` captions to **`>= 11.sp`**, bumped `OrbitActionChip` minimum height (`38.dp`), unified section titles to Sentence case, and restrained primary solid-fill prominent chips strictly to `OK` on `TvScreen` and active accent swatch chips in Settings.
- **Phone Craft & Readability (`PhoneUi.kt`, `MainActivity.kt`)**:
  - Lifted `bodyText` to `15.5f` and `mutedText` to `13f`; removed decorative section title dots and header slogan chrome.
- **Windows Native Window Chrome & Typography (`MainWindow.xaml`, `MainWindow.xaml.cs`, `Theme.xaml`)**:
  - Switched from borderless fixed `470x750` window to resizable native `SingleBorderWindow` (`CanResizeWithGrip`, `MinWidth=430`, `MinHeight=640`, `DwmSetWindowAttribute` immersive dark title bar), removed fake `–`/`×` chrome buttons & subtitle clutter, and raised `9.5–10 pt` captions/labels to `>= 11–12 pt`.

## Earlier changes (2026-12-09 16:50)
### Click + Bezel Fixes, TV Boot Auto-Start, APK Installer Removal & True Black + 4-Accent Unified Revamp
- **TV Click & Scroll Fixes (`TvAccessibilityService.kt`, `Wear TvScreen.kt`, `WifiTvClient.kt`)**:
  - Updated `TvAccessibilityService.click` to hit-test top-to-bottom interactive `windows` at cursor coordinates and trigger `ACTION_CLICK` / `ACTION_LONG_CLICK` directly on TV UI nodes (fixing clicks across Leanback, Compose TV, and Settings on non-touchscreen TVs), with touch `dispatchGesture` + focused-node / `DPAD_CENTER` fallback for WebViews/games.
  - Updated `TvAccessibilityService.scroll` to prefer gesture swipe in browsers/WebViews and `ACTION_SCROLL_FORWARD` / `ACTION_SCROLL_BACKWARD` (with gesture & D-pad fallback) across native TV apps; fixed `DPAD_CENTER` on API < 33 and cursor-visible mode.
  - Updated Watch `TvScreen.kt` to disable `ScalingLazyColumn` rotary focus (`rotaryScrollableBehavior = null` when in Remote mode) + handle `.onPreRotaryScrollEvent`/`.onRotaryScrollEvent`, and bound `WifiTvClient` UDP sockets to `wifiNetwork?.bindSocket(udpSock)`.
- **TV Auto-Start (`tvApp/AndroidManifest.xml`, `TvBootReceiver.kt`, `TvKeepAliveService.kt`)**: Added foreground Wi-Fi server keepalive service + boot/package-replace receiver + Accessibility auto-bind startup, plus `connect-tv.ps1`.
- **Removed APK Installer**: Removed `ApkDownloadManager.kt`, `tv_file_paths.xml`, `REQUEST_INSTALL_PACKAGES`, `Get APK` UI, and `INSTALL_APK`/`APK_STATUS` handlers cleanly.
- **Unified True Black (`#000000`) + 4 Accents (`Blue`, `Pink`, `Purple`, `Teal`) across ALL 4 apps**:
  - Updated `OrbitThemeTokens.kt` (`BG_PRIMARY = 0xFF000000`, vibrant `BLUE`/`PINK`/`PURPLE`/`TEAL` accents).
  - Updated `tvApp` (`TvHomeScreen.kt` accent borders/badges/swatches/focused highlights + `TvAccessibilityService` cursor ring), `wearApp` (`OrbitTheme.kt` dynamic accent across all screens + `HubScreen.kt` + `OrbitSettingsScreen.kt`), `phoneApp` (`themes.xml`, `PhoneUi.kt`, `MainActivity.kt`), and **`pcApp/OrbitPC`** (`ConfigStore.cs`, `Theme.xaml`, `MainWindow.xaml`, `MainWindow.xaml.cs` with live WPF `DynamicResource` accent switcher).

## Earlier changes (2026-12-09 16:16)
### TV APK Sideloading + Watch Remote Shortcuts & Always-On Bezel Scroll + Unified Obsidian Accent Theme
- **`:shared` (`OrbitThemeTokens.kt`, `TvProtocol.kt`, `TvProtocolTest.kt`)**:
  - Created unified obsidian surface palette (`OrbitPaletteTokens`: `#0A0B0F`, `#12141B`, `#171A23`, `#202430`) and `OrbitAccent` (`BLUE`, `PINK`, `PURPLE`, `BLACK`) with `OrbitThemeStore` persistence.
  - Added opcodes `GET_TV_APPS` (`0x43`), `TV_APPS_CHUNK` (`0x44`), `OPEN_TV_APP` (`0x45`), `INSTALL_APK` (`0x46`), `APK_STATUS` (`0x47`), `SET_ACCENT` (`0x48`), `TvNavKey.MUTE` + `PLAY_PAUSE`, `TvAppInfo`, `TvAppsAssembler`, and `TvApkUrlValidator.sanitizeHttpsUrl`.
- **`:tvApp` (`TvAppRegistry.kt`, `ApkDownloadManager.kt`, `TvServer.kt`, `TvAccessibilityService.kt`, `TvHomeScreen.kt`, `TvActivity.kt`, `AndroidManifest.xml`, `tv_file_paths.xml`)**:
  - Discovers launchable Leanback + Launcher apps (`TvAppRegistry`) and pushes `TV_APPS_CHUNK` to paired Watch on connect / refresh; launches allowlisted apps via `OPEN_TV_APP`.
  - Downloads `https://`-only APK URLs up to 300 MB (`ApkDownloadManager`), verifies `PK` APK header and HTTPS redirects, streams live `APK_STATUS` to Watch & TV UI, and triggers Android TV installer via scoped `FileProvider`.
  - Updated `TvAccessibilityService.handleNav` with real `MUTE`, `PLAY_PAUSE` media key dispatch, and API 33+ D-pad focus navigation fallback to gesture scroll.
  - Unified `TvHomeScreen` onto `OrbitPaletteTokens` + focusable `Theme accent` selector (`Blue`/`Pink`/`Purple`/`Black`, synced live via `SET_ACCENT`) + `APK sideload` progress/install row.
- **`:wearApp` (`WifiTvClient.kt`, `TvScreen.kt`, `OrbitTheme.kt`, `OrbitSettingsScreen.kt`, `HubScreen.kt`, `AirMouseScreen.kt`, `OrbitApp.kt`, `MainActivity.kt`)**:
  - Updated `TvScreen.kt` with compact tactile TV remote (`Back`/`Home`/3-way D-pad/`OK`/`Vol-`/`Vol+`/`Mute`/`Play`), Watch6 Classic physical bezel **always scrolling TV** via `.onRotaryScrollEvent` in normal remote mode, customizable **Pinned TV Shortcuts** (`TvWatchStore`) + `TV Apps` pin/launch picker, `Type` keyboard overlay, and `Get APK` HTTPS URL sideloading overlay.
  - Parameterized `OrbitTheme`, `OrbitActionChip`, `OrbitCard`, `HubScreen`, `AirMouseScreen`, and `OrbitSettingsScreen` on unified Obsidian + selectable `Blue`/`Pink`/`Purple`/`Black` accent (`OrbitThemeStore` + live sync to connected TV).
- **`:phoneApp` (`PhoneUi.kt`, `MainActivity.kt`)**:
  - Unified `UiColors` & `MainActivity` onto `OrbitPaletteTokens` Obsidian + `OrbitAccent` (`Blue`/`Pink`/`Purple`/`Black`) theme selector pills inside Settings/Background card.

## Earlier changes (2026-12-09 11:01)
### Phase 0–2: Android TV (`:tvApp`) + Wi-Fi Protocol (`:shared`) + Watch 3-Slice Hub & Bezel Scroll (`:wearApp`)
- **`:shared` (`TvProtocol.kt`, `TvProtocolTest.kt`)**:
  - Added LAN-only security (`LanSecurity.isPrivateLanAddress` enforcing RFC1918 / ULA / link-local), ECDH P-256 + 6-digit SAS verification, HMAC-SHA256 TCP framing, 17-byte monotonic HMAC-authenticated UDP `MOUSE_REL` (`0x10`) and `SCROLL` (`0x14`) datagrams, pairing beacon (`ORBITTV1`, UDP port `41740`) + `_orbit-tv._tcp.` NSD, and UTF-8 `TvTextAssembler` (`0x53`).
- **`:tvApp` (`TvActivity.kt`, `TvHomeScreen.kt`, `TvAccessibilityService.kt`, `TvServer.kt`, `TvStore.kt`)**:
  - Built Android TV companion app using `androidx.tv:tv-material:1.1.0` (`TvActivity` Leanback launcher).
  - Implemented `TvAccessibilityService` floating spatial pointer overlay, gesture tap (left click), 520 ms long-press (right click), drag (`setButton`), Galaxy Watch bezel web scrolling (`scroll` via `dispatchGesture`), `BACK`/`HOME`/`VOL` nav, and `ACTION_SET_TEXT` + clipboard paste text insertion.
  - Implemented `TvServer` LAN-only TCP/UDP server + NSD + 60 s "Pair New Device" UDP beacon + 6-digit SAS pairing confirmation.
- **`:wearApp` (`WifiTvClient.kt`, `HubHitTest.kt`, `HubScreen.kt`, `TvScreen.kt`, `OrbitSettingsScreen.kt`, `AirMouseScreen.kt`, `OrbitApp.kt`, `MainActivity.kt`)**:
  - Adaptive Watch Hub (`HubScreen.kt`, `HubHitTest.kt`): defaults to 2-slice diagonal (`Windows | Android`) when unpaired, transitions to 3-slice pie (**Left = PC**, **Right = Phone**, **Lower = TV**, **Center = Settings**) once TV is paired.
  - Proactive Home-screen discovery popup (`Tv available to pair` with `Pair` / `Skip` + direct 6-digit Watch-side `Approve`) when TV starts "Pair New Device".
  - Settings TV pairing section (`Pair Android TV` / `Forget TV`) + `TvScreen` navigation & pairing console.
  - Wired `AirMouseScreen(isTv = true)` so calibration, Dwell left-click, Wrist-Twist right-click, Gboard `TYPE` keyboard, `Back`/`Home`, and **Watch6 Classic Bezel Web Scrolling** (`WifiTvClient.sendScroll`) work seamlessly on TV over Wi-Fi (`ConnectivityManager.requestNetwork(TRANSPORT_WIFI)`).

### Phase 3–4: Technical Sound Engine & Apple/Samsung Spatial UI Rework
- **`:shared` (`OrbitSoundEngine.kt`)**: In-memory synthesized PCM/WAV technical chimes via `SoundPool` (`CONNECTING`, `CONNECTED`, `DISCONNECTED`, `DISCOVERED`, `TAP`) with shared preferences mute toggle.
- **`:tvApp` (`TvHomeScreen.kt`, `TvServer.kt`, `TvActivity.kt`) + `:shared` (`OrbitSoundEngine.kt`)**: Redesigned TV studio layout with restrained tvOS / One UI panel hierarchy, animated `AnimatedOrbitMark` orbital sweep during pairing, `AnimatedContent` hero copy transitions, individual 6-digit PIN keycaps, spring D-pad focus/press scaling, `warmUp()`, and `FOCUS` (D-pad navigation), `TOGGLE`, `TAP`, `DISCOVERED`, `CONNECTED`, `DISCONNECTED` sound cues across TV UI and remote click/nav/text events.
- **`:wearApp` (`OrbitTheme.kt`, `OrbitSettingsScreen.kt`, `BleServer.kt`)**: Added switchable secondary watch UI style (`Glass UI` vs `Classic` persisted in `OrbitStyleStore`) featuring frosted vertical gradients, hairline specular borders, snappy spring press compression, and technical sound cues across BLE + Wi-Fi TV events.
- **`:phoneApp` (`PhoneUi.kt`, `themes.xml`, `MainActivity.kt`, `PhoneWearListenerService.kt`)**: Upgraded theme & cards (`0xFF06090F` backdrop, translucent spatial gradient cards, `0xFF64D2FF` accent, pointer-down spring press animation), added `"Technical sound effects"` toggle, and wired watch command audio cue.

## Verification (2026-12-09 11:01)
| Gate | Result |
| --- | --- |
| `:shared:testDebugUnitTest` | **5 tests, 0 failures, 0 skipped, 1 suite** |
| `:wearApp:testDebugUnitTest` | **82 tests, 0 failures, 0 skipped, 13 suites** |
| `:phoneApp:testDebugUnitTest` | **28 tests, 0 failures, 0 skipped, 8 suites** |
| `OrbitPC.Tests` | **33 tests, 0 failures, 0 skipped** |
| `:wearApp:assembleRelease` | **BUILD SUCCESSFUL**; `wearApp-release.apk` 3,078,617 B |
| `:phoneApp:assembleRelease` | **BUILD SUCCESSFUL**; `phoneApp-release.apk` 1,433,336 B (**0 `INTERNET`**) |
| `:tvApp:assembleRelease` | **BUILD SUCCESSFUL**; `tvApp-release.apk` 834,448 B |

## Pending work (in order)
1. **Install APKs on hardware**: Connect Watch, Phone, and Android TV via ADB and install `wearApp-release.apk`, `phoneApp-release.apk`, and `tvApp-release.apk`.
2. **TV setup & Accessibility**: Open **Orbit TV** on your Android TV, enable **Orbit Air Mouse & Text Input** under Accessibility Settings, click **Pair New Device**, and confirm the Home-screen discovery popup + 6-digit code on your Watch.
3. **Verify hardware gates**: Test 3-slice Hub switching, TV Wi-Fi Air Mouse + Dwell/Twist clicks, Bezel web scrolling on TV browser/YouTube, Gboard `TYPE` on TV & PC, Spatial vs Classic watch UI toggle, Sound effects, and restore Watch `screen_off_timeout` (~15 s) when done.
