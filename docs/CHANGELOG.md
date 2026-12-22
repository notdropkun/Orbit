# Changelog — Orbit

All notable changes to Orbit. The detailed evidence log lives in
[`PROGRESS.md`](PROGRESS.md) and [`TEST_REPORT.md`](TEST_REPORT.md).

## 2026-12-22 — Round-screen fix, watch RAM clean, open-source package
- **Round-screen layouts:** Air Mouse main screen and its overlays (calibration
  chooser, calibration/test, Fix step, typing) now scroll vertically with 44–48 dp
  top/bottom padding so corner buttons (Center, Setup, Slow/Normal/Fast, Pause/Save,
  Cancel/Send) can move into the centre of the circle. `QuickActionScreen` also
  scrolls with safe padding; `BeamFilesScreen` details use 42 dp top/bottom padding;
  all `ScalingLazyColumn` screens use larger top/bottom content padding.
- **Clean watch RAM (`CLEAN_RAM`):** new approved watch action. Buttons on the PC
  Watch Actions card, phone Watch actions card and watch Actions screen. Watch side
  (`WatchMemoryCleaner`) kills background processes of user-installed apps, clears
  Orbit temp cache, runs garbage collection and reports free RAM. Wear manifest adds
  `KILL_BACKGROUND_PROCESSES` (for this action only) and a launcher `<queries>` block.
  `GET_STATUS` now returns `ramFreeMb`, shown by PC and phone status. PC and phone
  also gain a **Stop ring** button (`RING` payload `stop`).
- **Open-source package:** source, docs, skills and build scripts are collected under
  `open-source/` for GitHub upload; maintainer logs and design specs are in
  `open-source/docs/`; project skills are in `open-source/.agents/skills/`.

## 2026-12-22 — Hub, keyboard and Air Mouse cleanup
- **Adaptive hub:** two wedges with a small centre settings circle when no TV is
  paired/found (PC upper-left, Phone lower-right); four wedges (PC top, Android right,
  TV bottom, Settings left) when a TV is paired or discovered. TV discovery runs in
  `OrbitApp` while resumed; a found TV shows a Pair/Later prompt and Confirm code card.
- **Dwell and wrist-twist clicks removed permanently** from runtime, UI, prefs and
  detectors.
- **Bezel on Air Mouse:** left turn = left click, right turn = right click. TV remote
  still scrolls with the bezel.
- **Keyboard fixes:** PC typing uses the LAN client when connected, else BLE. PC BLE
  mouse/text callbacks dispatch to the WPF UI thread; text delivery is synchronous on
  that thread. TV `insertText` runs on the main thread with a callback; typing overlays
  focus the field and open the keyboard reliably.

## 2026-12-22 — UX / architecture pass
- Removed touchpad screens; PC Air Mouse lives under Windows, TV Air Mouse under TV.
- Separate PC/TV calibration stores (`orbit_calibration_pc`, `orbit_calibration_tv`,
  3 slots each) with one-time migration from legacy keys.
- Full watch mute (`WATCH_MUTE`), `INSTALL_APK` consent flow, MediaStore audio
  (`Music/Orbit`), phone 3-tab layout (Home/Send/Settings), rename controls on PC,
  phone and TV, power-policy reconnect/heartbeat/poll tuning.

## 2026-12-21 — Android TV absolute Air Mouse and ecosystem
- TV Air Mouse uses absolute pointing (`MOUSE_ABS` over authenticated UDP/TCP) with
  a 5-pose corner calibration.
- Shared ecosystem protocol: now-playing, device cards, watch music player, watch→phone
  file beam, watch↔PC LAN files, approved watch-action allowlist with explicit
  watch-side approval, phone↔PC command/text relay through the watch.

## 2026-12-17 to 2026-12-20 — Earlier deliveries
- Android TV companion app + Wi-Fi pairing (`ECDH P-256`, HMAC frames).
- Phone→watch file beam, watch files viewer (image/audio/text/APK), PC app launcher,
  voice transcription on PC, unified Orbit icons/theme palette, `Orbit Shortcuts` tile,
  routines/editor and battery/status features.
