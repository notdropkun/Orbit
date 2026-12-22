# Orbit — project context

Last updated: 2026-12-22. This supersedes the recovered 2026-12-06 notes where
they conflict. It records behavior, decisions and constraints; it does not
replace `src/README.md` for install, pairing steps or troubleshooting.

## Current UX and architecture (2026-12-22)
The watch hub changes with TV state. With no TV paired/found it is two diagonal
wedges: PC (upper-left), Phone (lower-right) and a small centre circle for
Settings. When a TV is paired or discovered it is four wedges: PC (top), Android
(right), TV (bottom), Settings (left). TV discovery runs in `OrbitApp` while
resumed; a found TV shows an in-app prompt on the hub (Pair/Later, then Confirm
code) before TV appears as a wedge. Dwell and wrist-twist clicks are removed
permanently. The bezel sends left click (left turn) / right click (right turn).
PC typing uses the PC Wi-Fi link when connected, else BLE; TV text insertion
runs on the TV main thread and PC BLE callbacks dispatch to the WPF thread. The touchpad screens are gone — PC Air Mouse lives
under Windows and TV Air Mouse under Android TV. Air Mouse and its overlays scroll
vertically with 44–48 dp top/bottom padding so corner buttons can reach the centre
of the round screen; other watch lists use larger top/bottom content padding.
PC and TV calibrations are
separate stores (`orbit_calibration_pc`, `orbit_calibration_tv`, 3 slots each)
migrated once from legacy keys without deleting them. Watch-initiated full mute
uses `WATCH_MUTE` (DND filter + ringer with restore only if state still
matches). `INSTALL_APK` only opens the normal watch `PackageInstaller` consent
for a stored APK found by safe beam id. `CLEAN_RAM` is a PC/phone/watch action:
`WatchMemoryCleaner` kills background processes of user-installed apps, clears
Orbit temp cache, runs GC and reports free RAM; `GET_STATUS` includes `ramFreeMb`. Received audio is published to
MediaStore `Music/Orbit` on API 29+ with app-private fallback; deletes remove
owned rows. Phone bottom bar is Home / Send / Settings with Routines as a Home
sub-screen. PC, phone and TV each have a rename control (PC name in Settings,
phone name in Settings, TV name on the TV home). Power policy: Wi-Fi reconnect
backoff 3→6→12→24→30 s, 4 s heartbeats with device-name payloads, phone polls
watch presence only while resumed (25 s connected / 60 s offline), and the
outgoing command queue waits on events or the next due time.

## What Orbit is
One Galaxy Watch dial controls a Windows PC and an Android phone. The split hub
has **Windows upper-left** and **Android lower-right** with a small centre gear
button for settings; when a TV is paired/found it becomes four wedges (PC top,
Android right, TV bottom, Settings left).
Phone control uses the Wear OS data layer; PC control uses a direct BLE GATT link.
Direction is one-way by default: watch → PC/phone. PC/phone reply only with
pairing, status, routines, battery, heartbeat and watch-action acknowledgements.
The approved 4A exception is the fixed, watch-approved, revocable, rate-limited
watch-action allowlist described under Ecosystem features below.

## Repository layout
```
open-source/
  README.md, AGENTS.md, AI_GUIDE.md, GEMINI.md, .gitignore
  .agents/skills/                         # project + official Android skills
  binaries/{windows,watch,phone,tv}/      # ready-to-run Orbit.exe and APKs
  installer/OrbitSetup.exe, Install-All.ps1
  icons/, mockups/                        # brand assets and README images
  docs/                                   # guides + maintainer logs:
    ARCHITECTURE.md, CHANGELOG.md, HOW_TO_USE.md, ICONS.md,
    PAIRING_AND_SETUP.md, TROUBLESHOOTING.md,
    PROJECT_CONTEXT.md, HANDOFF.md, PROGRESS.md, TEST_REPORT.md,
    RECOVERY.md, SKILLS.md, superpowers/{specs,plans}/
  src/                                    # full source tree (Gradle root)
    README.md                             # install/pairing/troubleshooting reference
    shared/                               # protocol, crypto, theme, watch-action rules
    phoneApp/                             # Android phone app (Views + Material)
    tvApp/                                # Android TV companion (Compose TV Material)
    wearApp/                              # Wear OS app (Compose Material 2 + Tiles)
    pcApp/OrbitPC/                        # C# WPF .NET 8 Windows app
    pcApp/OrbitPC.Tests/                  # xUnit tests
    pcApp/OrbitInstaller/                 # OrbitSetup.exe source
    connect-{both,phone,tv,watch}.ps1     # wireless ADB build/install helpers
```

## Stack and pins
| Item | Value |
| --- | --- |
| AGP / Gradle / Kotlin | 9.5.3 / 9.6.0 / 2.3.20 |
| compileSdk / targetSdk | 37 / 37 |
| minSdk | phone 26, wear 30 |
| Compose BOM | 2026.03.01 |
| Wear Compose | 1.7.2 (`compose-material`, Material 2) |
| Tiles / ProtoLayout | 1.6.2 / 1.4.2 |
| Play Services Wearable | 20.0.1 |
| PC app | C# WPF, `net8.0-windows10.0.19041.0`, self-contained `win-x64` |
| Signing | release APKs use the standard debug key (sideload only) |
| App ID | `com.pieceofsheit.watchremote` (both Android apps) |

## Architecture
### Watch (`wearApp`)
- `MainActivity` owns BLE permissions/lifecycle; `OrbitApp` is the screen state
  machine; `WatchRepository` caches state process-wide.
- `BleServer` advertises the service, accepts one central, pairs (code + 16-byte
  token), authenticates, heartbeats, and notifies commands.
- `WatchRemoteClient`/`WatchMessageService` handle the Wear data layer with the
  phone; `OrbitTileService` renders the tile and quick actions.
- Air Mouse is absolute pointing (`AbsolutePointer`, `AirMouse`) with a
  calibration wizard (`PointerCalibrationWizard`) and persisted neutral/ranges
  (`AirMouseCalibrationStore`). The legacy relative path (`MouseMapper`,
  `ClickDetector`, `MotionMath`) remains in the tree but is not the default.
- Voice capture is `WatchVoiceRecorder`: 16 kHz mono `VOICE_RECOGNITION`, IMA
  ADPCM 4-bit, 500-byte chunks, 60 s cap, no file written.

### Android TV (`tvApp`)
- `TvActivity`/`TvHomeScreen` is the TV companion (pairing code, D-pad remote,
  installed apps, accent sync); `TvAccessibilityService` renders the floating
  pointer overlay and injects cursor moves (`moveAbsolute(u, v)`), clicks, drag,
  scroll, nav and text; `TvServer` runs the LAN-only NSD/TCP/UDP server.
- Watch TV Air Mouse is absolute: `AirMouseScreen(isTv = true)` builds
  `AirMouse(absolute = true)` → `AbsolutePointer` normalized `(u, v)` `0..65535`
  → `PcPacket.mouseAbsolute` (`MOUSE_ABS 0x12`) → `WifiTvClient.sendMouseAbsolute`
  → authenticated UDP `MOUSE_ABS` (17-byte `[opcode][seq][u][v][hmac8]`, unsigned
  coordinates, latest-wins) or TCP → `TvServer` → `TvAccessibilityService.moveAbsolute`.
- TV calibration uses `AirMouseCalibrationStore` (3 slots) and 5 poses
  (`CENTRE`, `TOP_LEFT`, `TOP_RIGHT`, `BOTTOM_RIGHT`, `BOTTOM_LEFT`); Quick is
  centre only. The watch bezel sends left click (left turn) / right click (right
turn) on TV and PC.

### Phone (`phoneApp`)
- `PhoneWearListenerService` receives commands/status requests over the data layer.
- Executors cover media, volume/ringer/DND, flashlight, find-phone, lock/unlock,
  close-all/minimize-all, brightness, app/URL launch, and routines.
- `AccessibilityService` powers recording/replay and lock/unlock; recording stores
  semantic nodes, not raw coordinates. Routines live in SharedPreferences and
  sync to the watch as JSON.
- Foreground service + boot receiver keep the app reachable; no INTERNET permission.

### PC (`pcApp`)
- `BleClient` scans by service UUID, connects, pairs/authenticates, receives mouse,
  button, command and audio packets, and sends only pairing/status/heartbeat-ack
  packets.
- `MainWindow`/`TrayIcon` provide status, pairing, sensitivity, autostart, voice
  provider configuration, and log access.
- Input/window control uses `SendInput`, media keys and top-level window
  enumeration; Orbit's own window and the shell are excluded from Close all.
- Voice: `AudioAssembler` decodes ADPCM into an in-memory 16 kHz mono WAV;
  `VoiceService` orchestrates consent, transcription, insertion/clipboard and
  status; `TranscriptionClient` holds the per-provider HTTP adapters.
- Config at `%LOCALAPPDATA%\Orbit\config.json`; log at
  `%LOCALAPPDATA%\Orbit\orbit.log`.

### Shared protocol
- Data-layer paths: `/remote/command`, `/remote/status`, `/remote/routines`,
  `/remote/battery/request`, `/remote/battery`.
- BLE service `5f3a0001-7c2e-4b9a-9d6f-1a2b3c4d5e6f`; control characteristic
  `5f3a0002-…`; packet `[version=1][opcode][payload]`.
- Opcodes: `0x10` mouse move, `0x11` click, `0x12` absolute mouse, `0x13` mouse
  button, `0x20` command, `0x30` pairing code+token, `0x31` pair/auth request,
  `0x32` cancel, `0x33` reject, `0x34` unpair, `0x35` approve, `0x36` cancel,
  `0x40` heartbeat, `0x41` heartbeat ack, `0x42` voice status (PC→watch),
  `0x50` audio start, `0x51` audio data, `0x52` audio end.
- PC accepts only `MEDIA_PLAY_PAUSE`, `MEDIA_NEXT`, `MEDIA_PREV`,
  `CLOSE_ALL_PC`, `MINIMIZE_ALL_PC`, `LOCK_PC`.
- TV LAN protocol (separate from PC BLE): private-LAN-only guard, ECDH P-256 +
  6-digit SAS pairing, HMAC-signed TCP frames, and 17-byte HMAC-authenticated UDP
  datagrams. Opcodes `0x10 MOUSE_REL`, `0x11 CLICK`, `0x12 MOUSE_ABS`,
  `0x13 MOUSE_BUTTON`, `0x14 SCROLL`, `0x20 NAV`, `0x40` heartbeat, `0x43`/`0x44`
  TV apps, `0x45` open app, `0x48` accent, `0x53` text. UDP `MOUSE_ABS` carries
  unsigned 16-bit `u`/`v` in the `dx`/`dy` fields; `MOUSE_REL`/`SCROLL` stay
  signed.

## Air Mouse — current behavior (2026-12-21)
- **TV absolute pointing.** `AirMouseScreen(isTv = true)` builds
  `AirMouse(absolute = true)`. `AbsolutePointer` maps the device +Y column of the
  game rotation vector (roll-invariant) to normalized `(u, v)` in `0..65535`
  (centre `32768, 32768`), and the watch sends `PcPacket.mouseAbsolute` (`0x12`)
  through `WifiTvClient.sendMouseAbsolute`. The legacy relative
  `AirMouse`/`MouseMapper` path remains only for non-absolute callers (PC Air
  Mouse); the separate touchpad screen was removed.
- **TV transport.** UDP `MOUSE_ABS` is a 17-byte HMAC-authenticated datagram
  `[opcode][seq][u][v][hmac8]` with unsigned 16-bit coordinates (`TvUdpInput.u/v`
  = `dx/dy and 0xFFFF`); TCP `MOUSE_ABS` is also accepted. `sendMouseAbsolute`
  conflates to the latest position (lossy, latest-wins) to avoid head-of-line
  blocking. `TvServer` calls `TvAccessibilityService.moveAbsolute(u, v)` and no
  longer plays a per-move `FOCUS` sound on TCP absolute moves.
- **Mapping and filter.** `PointerCalibration` stores a 5-pose corner matrix
  (`CENTRE`, `TOP_LEFT`, `TOP_RIGHT`, `BOTTOM_RIGHT`, `BOTTOM_LEFT`) plus
  per-side ranges (3–60°), noise figures and a soft deadband (2.5σ, clamp
  0.0008–0.005 rad). Response curve is `0.45|t| + 0.55|t|²`. One Euro filter per
  axis: `minCutoff=2.2 Hz`, `beta=6.0`, `dCutoff=1.5 Hz`; a 300 ms still-hold
  latches at rest. Slow/Normal/Fast scale the angular range
  (1.3× / 1.0× / 0.75×).
- **Calibration.** `PointerCalibrationWizard` uses explicit **Capture**, a
  320 ms stable window (1.2° limit, 80 ms tap guard) and noise measurement at
  centre. Full setup captures centre + four corners; Quick re-centres and
  re-measures noise while keeping the saved mapping. Done reanchors at the
  captured neutral and enters preview (`Test it`, dot + Slow/Normal/Fast), where
  Fix step re-edits one pose, Save commits to the active profile slot, and
  Cancel/Restart/Failure restore the previous calibration and `clearAnchor()`.
  `AirMouseCalibrationStore` keeps 3 slots; `AirMouseScreen` lists slots via
  `hasCalibrationProfile`/`profileSlotCount`. TV copy labels it "Full setup (5
  poses)" and draws `AbsoluteCalibrationTarget`.
- **Runtime anchor.** `AbsolutePointer` anchors on the first valid sample or on
  `recenter()`; `recenter()` sends centre and clears/reanchors the frame.
  Freeze/resume keeps the anchor; absolute nudge is a no-op. Calibration preview
  suppresses cursor sends, and cancel/disconnect/app stop release held buttons.
- **Gestures and clicks.** Dwell click and wrist-twist click are removed from
  runtime, prefs and detectors. Click grace is 450 ms after start/resume. Output
  is capped at 16 ms and sent only when changed. On TV and PC, bezel left turn =
  left click, right turn = right click; background tap = left click; two-finger
  tap = right click; two-finger hold = drag (100 ms gate + 120 ms settle).
  `ClickDetector`/`MouseMapper` remain legacy only.

## Voice typing — current behavior (2026-12-08)
- **Watch.** Hold the centre mic; `RECORD_AUDIO` is declared with
  `microphone required=false`. Capture is 16 kHz mono, ADPCM 4-bit, 500-byte
  chunks (~62.5 ms), 60 s cap enforced on the final read. Audio is streamed, never
  written to a file. Voice needs MTU ≥ 517 (509-byte notifications).
- **BLE priority.** Reliable control > audio > relative mouse. Audio uses a
  120-packet drop-oldest queue, so clicks/heartbeats cannot stall.
- **PC assembly.** `AudioAssembler` decodes each packet independently and builds a
  16 kHz mono WAV in memory. `VoiceService` transcribes off the UI thread, types
  into the focused editable field, refuses password fields, and copies to the
  clipboard when no editable field is focused. Read-only `ValuePattern` fields are
  not treated as editable.
- **Providers.** `VoiceProviders` lists OpenAI, Google Gemini, Anthropic Claude,
  DeepSeek, OpenRouter and a custom OpenAI-compatible endpoint. Per-provider
  DPAPI-protected keys live in `VoiceKeys`; per-provider models in `VoiceModels`;
  legacy `VoiceKeyProtected`/`TranscriptionModel` migrate into the OpenAI slot.
- **Request shapes.**
  | Provider | Request |
  | --- | --- |
  | OpenAI | multipart `POST /v1/audio/transcriptions` with `file` + `model` |
  | Custom | same as OpenAI, base URL normalized to end in `/audio/transcriptions` |
  | DeepSeek | multipart `POST https://api.deepseek.com/v1/tools/asr`, `file`, no model |
  | OpenRouter | JSON `input_audio {data, format:"wav"}` to `/api/v1/audio/transcriptions` |
  | Gemini | `POST …/models/{model}:generateContent`, `inline_data` audio + `x-goog-api-key` |
  | Anthropic | **unsupported**: Claude has no audio input or STT API |
- **Status codes (PC→watch `0x42`).** 0 ready, 1 disabled, 2 transcribing, 3 inserted,
  4 copied, 5 no speech, 6 password field, 7 error, 8 too long, 9 provider
  unsupported. The watch maps 9 to “Provider has no speech-to-text”.
- **Connection test.** Uploads a 0.35 s silent WAV, never microphone audio, and
  reports the provider’s real error text with key-shaped fragments redacted.
- **Secrets.** Keys are never logged or sent anywhere except the selected provider.
  `VoiceRequest.ToString()` prints `[redacted]`. The PC config contains pairing
  tokens and DPAPI blobs; never commit or share it, and re-enter keys after a
  Windows user/machine change because DPAPI is user-bound.

## Ecosystem features — current behavior (2026-12-21)
### Part 1 — One Orbit
- Shared `EcosystemProtocol.kt` adds `NowPlaying`, `DeviceInfo`,
  `EcosystemSnapshot` (published by `WatchEcosystemPublisher` with `pcNowPlaying`,
  watch files/audio and device roles), watch-action and relay contracts.
- Phone Home is a live dashboard (`EcosystemStore`, device cards, setup health,
  search palette, grouped Send tab); phone routines remain view/run-only — edit and
  record on the watch. Phone "Unlock" and routine editor/templates were removed.
- PC publishes now-playing from `Windows\PcMediaWatcher` (WinRT GSMTC, polled
  every 2 s): BLE `NowPlaying 0x45` (JSON, shrinks artist then title to fit the
  MTU) and LAN `PC_NOW_PLAYING 0x48`. Watch stores it in `PcMediaState` and shows
  now-playing on its Windows/Android cards.

### Part 2 — Internet watch→phone commands
- `OutgoingCommandQueue` persists commands with a `commandId` for dedupe, retries
  with backoff (max 8 attempts, 2 s→60 s, 10 min expiry) until the phone's
  `CommandAck`, and keeps a failed-command notice.
- Watch Settings has **Internet commands on / Local only** (default Internet on).
  Nearby sends go direct; away sends are refused while Local only is on. Transport
  is shown as Nearby or Internet. The Wear Data Layer picks the route (Google's
  cloud relay may carry messages), and there is no public force-cloud switch, so
  "Internet" is not guaranteed while the phone is nearby. Phone still has no
  `INTERNET` permission.

### Part 3 — Files & music everywhere
- **Watch music player:** `WatchMusicController` + foreground `WatchMusicService`
  (`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`; framework
  `MediaPlayer`/`MediaSession` only, no media3 dependency), `MusicScreen`, Settings
  music chip. The queue is the user-sent audio already in app-private
  `BeamRepository`; watch microphone audio is still never stored.
- **Watch→phone beam:** `WatchBeamSender` reuses `BeamPaths`/`BeamMeta`/`BeamAck` in
  reverse; phone `BeamReceiver` saves to `filesDir/beam-in` (bounded by the
  declared size), replies on `/remote/beam/ack`, and lists items under "From
  watch". Phone→watch beam is unchanged (100 MB cap, sanitized names, watch
  `PackageInstaller`). The phone Send tab lists "Music on watch" and refuses a
  selection larger than the watch's reported free space.
- **Watch↔PC LAN files:** 100 MB cap, 8192-byte chunks, sanitized names ≤120
  chars; frames `FILE_META 0x49`, `FILE_CHUNK 0x4A` (raw bytes), `FILE_END 0x4B`,
  `FILE_ACK 0x4C`; one outgoing transfer at a time, sender waits for a matching-id
  ack up to 20 s. Used from Watch Files ("Send to PC") and the PC Files & Phone
  Relay card. PC saves incoming watch files to `%USERPROFILE%\Downloads\Orbit`
  (temp in `%TEMP%\Orbit`); watch receiving from PC is handled in `WifiPcClient`.
- **Not implemented yet:** automatic phone↔PC file forwarding, a "Send to…"
  target picker, and retry-on-reconnect history for files. The watch relay carries
  only allowed relay commands/text, not files stored on the watch.

### Part 4A — Approved controller→watch actions
- Fixed allowlist (`WatchActionType` / `WatchActionRules`): `RING` (`stop`
  payload stops ringing), `SEND_TEXT` (1–500 chars), `SET_TIMER` (1–86400 s),
  `OPEN_SCREEN` (`music`, `files`, `voice`, `settings`, `hub`, `android`, `windows`),
  `MUTE_CUES` (`on`/`off`/`toggle`), `MEDIA_CONTROL`
  (`play_pause`/`play`/`pause`/`next`/`prev`), `GET_STATUS`, `WATCH_MUTE`,
  `INSTALL_APK`, `CLEAN_RAM`. `CLEAN_RAM` uses `WatchMemoryCleaner` (background
  processes of user-installed apps only, Orbit temp cache, GC, free-RAM report);
  wear manifest adds `KILL_BACKGROUND_PROCESSES` for this action only.
  IDs ≤64 chars and controllerId ≤80 chars. No screen mirroring, arbitrary taps,
  unlock, or file access beyond Orbit's own storage.
- Watch `WatchActionController` accepts a controller only after **Approve** under
  Settings, Controller access; approved controllers share a per-minute rate
  limiter (`WatchActionRateLimiter`). Unapproved requests are parked (max 20) with
  `pendingApproval=true` and replayed on Approve; controllers can be revoked
  individually or all cleared. Ring auto-stops after 15 s; notes are capped at 30
  × 500 chars.
- **Phone→watch:** `WatchActionSender` sends `Paths.WATCH_ACTION` over the Data
  Layer (stable controller id in phone prefs), watch acks `WATCH_ACTION_ACK`;
  phone Home has the Watch actions card (ring, stop ring, status, mute, open
  music, clean watch RAM).
- **PC→watch:** LAN `WATCH_ACTION 0x46` / `WATCH_ACTION_ACK 0x47`, controller node
  `lan-pc`; PC controller id persisted at `%LOCALAPPDATA%\Orbit\controller.id`
  (`pc-<guid>`). PC Watch Actions card offers ring, mute cues, status, open music,
  timer, media control, clean watch RAM, stop ring and text; watch status shows
  free RAM. BLE carries only now-playing from PC.
- **Relay (4B deferred):** `RelayRules.TO_PC` / `TO_PHONE` allowlists;
  `Paths.RELAY_PC` → watch forwards allowed command/text to PC LAN; PC LAN
  `RELAY_TO_PHONE 0x4D` → watch `Paths.RELAY_PHONE` → phone `PcRelay`. `FIND_PC`
  was added to the PC/watch/phone command sets. No direct phone↔PC LAN; that needs
  phone `INTERNET` permission approval, which is not granted.

## Security and state
- Watch stores `pc_paired/address/name/token` and `phone_paired/name`. One PC and
  one phone; pair a second only after Forget.
- Watch-action controller grants and pending requests live in watch prefs
  (`orbit_watch_actions`); controller revoke/clear is in Settings, Controller
  access. Pairing, rate-limit and allowlist rules above are not bypassed by LAN
  or relay paths.
- Pairing: watch generates the token; PC writes token+name; watch shows
  “Pair with <name>?” and only stores after Approve. 60 s timeout, one central.
  Three wrong tokens clear pairing. `0x34` clears both sides when delivered.
- The BLE link is not bonded/encrypted in v1; bonding/encryption is future work.
  Do not claim otherwise.
- Android unlock never bypasses a secure lock; it only dismisses a swipe-only
  keyguard or acts when already unlocked.
- Android apps have no INTERNET permission; cloud transcription traffic originates
  from the Windows app only. The watch declares `INTERNET` for its existing LAN
  control link and the Data Layer; watch actions never widen this.

## Environment (this machine)
- Android SDK: `C:\Users\Teseract\AppData\Local\Android\Sdk`
  (`local.properties` points there).
- Installed: platform `android-37.0`, build-tools 36.0.0, platform-tools 37.0.3,
  emulator 37.3.10, cmdline-tools 24.0.0, system image `android-34/default/x86_64`;
  AVD `IRL_API_34` exists.
- Android CLI 1.1.17123800, JBR 25.0.4.1, Node 26.14.0, Git 2.56.1.
- .NET SDK 8.0.428 at `C:\Program Files\dotnet`; a fresh shell may be needed for
  `dotnet` to resolve from PATH.
- Devices at handoff: watch `SM-R965F` (Android 16, 480×480) at
  `10.0.0.3:39497`; phone `TECNO LH8n` (Android 14) at `10.0.0.4:39319`.

## Known gaps and requirements
- **Open-source packaging.** The repository is organized under `open-source/`
  for GitHub upload. There is no local Git history; do not initialize or push
  unless the user asks. Record gates in `docs/PROGRESS.md` and `docs/TEST_REPORT.md`.
- New air-mouse constants and calibration thresholds are hardware-unvalidated.
  Tune only from measured results, never from feel alone.
- No successful cloud transcription yet. Live Gemini returned HTTP 503 and
  DeepSeek HTTP 402; OpenAI/OpenRouter/custom were not tried.
- The watch screen timeout is still 600000 ms; auto-rotate must stay off. Restore
  ~15 s after the hardware session.
- `src/README.md` is the source install/pairing reference; for current Air Mouse
  (no dwell/twist), watch actions and round-screen behavior use
  `PROJECT_CONTEXT.md`/`HANDOFF.md` as current.
- The previous build showed BLE heartbeat timeouts at ~15–16 s under some
  conditions. The new build has only one short authenticated smoke test; the
  10-minute idle and genuine radio-drop gates remain.
- Phone install/pairing, tiles, accessibility, OEM behavior and battery drain are
  not re-verified on this build.
- Android TV absolute Air Mouse (`MOUSE_ABS` UDP/TCP), 5-pose TV calibration,
  dynamic hub, TV discovery/pairing prompt, bezel left/right clicks, keyboard
  fixes, round-screen scrolling and `CLEAN_RAM` are built and unit-tested but
  hardware-unverified (no TV ADB target; phone ADB offline at last check).
