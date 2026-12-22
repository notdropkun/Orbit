# Orbit — Computer Control from the Watch — Design

Date: 2026-12-02
Status: Approved with amendments
Scope: watch app, phone app, new Windows app

## Intent

The watch becomes a one-way remote for one Windows PC and one Android phone. It
controls media, closes all apps, minimizes all apps, and locks either device.
For the PC it also acts as an air mouse: the watch gyroscope moves the cursor and
watch taps click.

The why: the phone and PC are already the two screens the user controls from the
wrist. This removes the need to pick up either device for common actions.

## Brand

The project and all three apps are renamed **Orbit**.

- Why Orbit: the watch sits at the center; the PC and phone orbit it. The watch
  hub is a circle split by an orbital slash.
- App label: `Orbit` on the watch, phone, and Windows app.
- Wordmark: `ORBIT` in wide, uppercase letter spacing, with a small ring-and-dot
  mark.
- Tagline: "Your wrist, in control."
- The Gradle root project and README are renamed. The Android application ID and
  Kotlin packages stay `com.pieceofsheit.watchremote` for v1 so the existing Wear
  Data Layer pairing and installed data survive; only the display name changes.
  A package rename is a separate migration if requested.

## Goals

- Watch → Windows PC: media play/pause, next, previous; close all visible apps;
  minimize all; lock; air-mouse cursor movement and click.
- Watch → Android phone: media play/pause, next, previous; close all apps;
  minimize all; lock.
- One Windows PC and one Android phone maximum. Pairing is stored and survives
  app restarts. Either device is optional: a phone-only user keeps the existing
  app.
- First open shows a full-screen circular hub: the circle is cut by a sharp
  diagonal slash into a Windows half and an Android half. Tapping a half opens
  that device's controls or pairing. No long home list.
- A Wear OS tile exposes quick actions without opening the app. Android actions
  send directly; Windows actions open a one-shot quick-command screen because the
  BLE link lives in the app.
- A modern, consistent visual language across the watch, phone, and Windows app:
  dark surfaces, blue Windows accent, green Android accent, rounded cards, large
  type, and restrained motion.
- Windows app starts on boot, runs minimized to the tray, and is not always-on.
- Optimized for a Galaxy Watch 6 and Windows 10/11.

## Non-goals

- PC → watch or phone → watch control. PC → watch carries only the pairing
  handshake (request, rejection, unpair) and heartbeat acknowledgement; phone →
  watch carries only existing status, routines, and battery.
- Remote control over the internet. Local Bluetooth only; no account, no relay,
  no server, no eSIM/LTE path.
- More than one PC or one phone.
- Controlling the watch from the PC or phone.
- A Windows control window for the watch; the watch is the remote.
- A custom watch face or complication. Orbit adds a Wear OS tile, which is the
  scrollable widget beside the watch face; it cannot draw inside an arbitrary
  watch face.
- Changing the existing phone↔watch status, routine, battery, recording, or
  lock/unlock behavior.

## Anti-goals

- A pairing menu that never goes away, or a main screen that silently loses a
  device without saying so.
- A tray app that opens a window on every boot.
- Sending cursor movement over Wi-Fi or through the phone.
- Storing a PIN, password, or Windows credential.
- Closing apps by force-killing processes or discarding unsaved work.
- A second transport stack for Android; the existing Wear Data Layer stays.

## Constraints

- Watch: Wear OS, Compose Material2, minSdk 26, targetSdk 37, package
  `com.pieceofsheit.watchremote`.
- Phone: existing programmatic Views, Material 3 dark theme, same package.
- Windows: new C# .NET 8 WPF app, self-contained x64 executable. No MSIX, no
  admin rights, no account.
- Direct BLE only for watch↔PC. Mouse control must use Bluetooth.
- Android control uses the existing Wear Data Layer command path.
- No git repository; builds and tests are the gates.

## Approaches considered

### A. Watch hosts BLE, Windows connects (chosen)

The watch app runs a BLE GATT server and advertises while it is open. The Windows
app runs in the tray and connects as a GATT client. The watch sends control and
mouse packets as notifications; the PC writes only pairing handshake messages and
heartbeat acknowledgement.

Why: standard Android GATT server APIs on the watch; Windows GATT client works
from an unpackaged WPF app; no MSIX or signing certificate; no background service
on the watch. Trade-off: Windows owns the connection interval, so the air mouse
may be around 30 Hz. A hardware spike measures this before the full build.

### B. Windows hosts BLE, watch connects

Smoother mouse because the watch can request a high connection priority, but a
Windows GATT server from an unpackaged WPF app is unproven and may force MSIX
packaging. Rejected for v1; fallback if the spike shows A is unusable.

### C. Bluetooth Classic RFCOMM

Best throughput, but Wear OS RFCOMM support on the Watch 6 must be proven and
Windows needs a third-party RFCOMM library. Rejected for v1; fallback if A fails.

## Architecture

Three codebases:

| Part | Language | Role |
| --- | --- | --- |
| `wearApp` | Kotlin, Compose Material2 | Remote UI, BLE GATT server, gyro reader |
| `phoneApp` | Kotlin, Views | Executes Android commands from the watch |
| `pcApp` | C# .NET 8 WPF | BLE client, tray app, Windows actions |

### Watch

- `MainActivity` hosts the hub, Windows screen, Android screen, air mouse, and
  settings.
- `OrbitTileService` renders the Wear OS tile and handles its quick actions.
- `BleServer` object: `BluetoothGattServer`, advertiser, connection state,
  notification sender. Runs from `onStart` to `onStop`. If Wear OS stops the
  activity when the screen dims, the link drops and reconnects when the app
  returns; that lifecycle drop is not treated as a device loss. Air mouse keeps
  the screen on.
- `AirMouse` object: gyroscope listener, low-pass filter, dead zone, delta
  accumulator, sends packets at about 30 Hz.
- `PcStore`: SharedPreferences for the paired PC name, token, and a paired flag.
  The Bluetooth address is stored for display only, never for identity.
  `PhoneStore` keeps the phone-paired flag and display name.
- `WatchRepository` gains PC connection state and phone connection state; the UI
  observes them.
- Existing phone command code (`WatchRemoteClient`) is unchanged except for the
  new Android step types.

### Windows

- Single-instance WPF app. Closing the window hides it to the tray; Quit exits.
  The autostart entry passes `--tray`, so boot starts hidden with no window.
- `BleClient`: scans for the watch service UUID, connects to the stored watch,
  subscribes to notifications, reconnects every 5 s while the tray app runs.
- `PairingService`: lists nearby watches during pairing, receives the code,
  writes the pair request with the token and PC name, and waits for the watch
  approval.
- `CommandRouter`: maps opcodes to Windows actions.
- `InputController`: `SendInput` relative mouse and media keys.
- `WindowController`: enumerate visible top-level windows for close-all;
  `MinimizeAll` via the shell COM object; `LockWorkStation` for lock.
- `ConfigStore`: JSON in `%LOCALAPPDATA%\Orbit\config.json`.
- `Autostart`: `HKCU\Software\Microsoft\Windows\CurrentVersion\Run`, on by
  default at first run, with a Start with Windows checkbox that writes or removes
  the entry.
- `Log`: rolling text log in `%LOCALAPPDATA%\Orbit\orbit.log`.

## BLE protocol

- Service UUID: `5f3a0001-7c2e-4b9a-9d6f-1a2b3c4d5e6f`
- Control characteristic UUID: `5f3a0002-7c2e-4b9a-9d6f-1a2b3c4d5e6f`
  - Properties: notify (watch → PC), write (PC → watch).
  - CCCD required for notifications.
- The Windows client relies on the OS-negotiated MTU, typically 247 on Windows
  10/11. Pairing packets need at least 40 bytes; if the MTU stays at 23, pairing
  fails with a clear error. Mouse and command packets fit the default 20-byte
  payload.
- Packet layout: `[version:1][opcode:1][payload:n]`, version `1`.

| Opcode | Direction | Payload | Meaning |
| --- | --- | --- | --- |
| `0x10` | watch → PC | `int16 dx`, `int16 dy` | relative mouse move |
| `0x11` | watch → PC | `byte button` (1 left, 2 right) | click |
| `0x20` | watch → PC | UTF-8 command | media/close/minimize/lock |
| `0x30` | watch → PC | `int32 code`, `byte[16] token` | pairing code and reconnect token |
| `0x31` | PC → watch | `byte[16] token`, UTF-8 name | pair request, or authenticate a reconnect |
| `0x32` | PC → watch | none | pairing cancelled on the PC |
| `0x33` | watch → PC | none | token rejected; PC should forget the watch |
| `0x34` | both | none | unpair |
| `0x35` | watch → PC | none | pairing approved on the watch, or reconnect authenticated |
| `0x36` | watch → PC | none | pairing cancelled on the watch |
| `0x40` | watch → PC | `byte sensitivity` (0 slow, 1 normal, 2 fast), `byte batteryPercent`, `byte flags` (bit 0 charging) | heartbeat |
| `0x41` | PC → watch | none | heartbeat acknowledgement |

Commands: `MEDIA_PLAY_PAUSE`, `MEDIA_NEXT`, `MEDIA_PREV`, `CLOSE_ALL_PC`,
`MINIMIZE_ALL_PC`, `LOCK_PC`. The PC rejects any other command string.

The watch generates the 16-byte token when pairing starts and sends it with the
code. The PC name is capped at 16 UTF-8 bytes. The PC writes `0x31` with the
token and its name; the watch shows "Pair with <name>?" and the code, and only
stores the PC after the user taps Approve. Approve sends `0x35`; Cancel sends
`0x36`. Both sides time out after 60 seconds. On reconnect, the PC writes `0x31`
with the stored token; a match marks the PC connected and sends `0x35` without a
prompt. A wrong token gets `0x33` and a disconnect; three wrong tokens clear the
stored PC. `0x34` clears pairing on both sides when delivered. If the watch
forgets the PC while the PC is offline, the PC clears on the next `0x33`. If the
PC forgets the watch while offline, it stops connecting and the watch keeps a
stale entry until the user taps Forget there.

The code is a visual check on both screens; the watch-side Approve is the actual
authorization, so a central cannot silently self-approve. The 60-second window and
one-central limit bound pairing exposure. The token stops later impersonation.
Bonding and encryption are future work.

Mouse deltas are signed 16-bit; the watch clamps each packet and the PC clamps
the final cursor position to the virtual screen. Fractional remainders are kept
on the PC so slow movement does not stall.

## Watch UI

### Visual language

- Full-bleed `#0B0F14` background with a faint radial glow behind the hub.
- The watch is round: every screen uses round-safe padding, `ScalingLazyColumn`
  for scrolls, and no content under the bezel.
- Cards are 18 dp radius, 1 dp border, 14 dp padding. Chips are pill-shaped.
- Windows uses the blue accent; Android uses the green accent. Text and muted
  tones are shared.
- Type: large 20–24 sp titles, 14–16 sp body, 11–12 sp captions. Roboto.
- Motion: 180–220 ms fade/slide between hub and device screens, a short scale
  press on halves, and a haptic on connect. No heavy blur; release build only.

### Hub

```
        ╭───────────────╮
      ╱   WINDOWS       ╲
     │   DESKTOP-01      │
     │   ● Connected     │
     │        ╱          │
     │      ◯ Orbit      │
     │    ╱              │
     │   ANDROID         │
      ╲  Pixel 9  ●      ╱
        ╰───────────────╯
```

- The hub is a full-screen circle cut by a sharp diagonal slash from lower-left
  to upper-right, about 35°. The gap is 3 dp. A 22 dp circular notch sits at the
  center and holds the Orbit ring mark.
- Upper-left half: Windows, blue glow, monitor glyph, device name, status dot,
  and one line: `Pair`, `Open`, or `Reconnect`.
- Lower-right half: Android, green glow, phone glyph, device name, status dot,
  and one line: `Pair`, `Open`, or `Reconnect`.
- Each half is one large touch target. Tap opens that device screen. If the
  device is not paired, it opens the pairing flow inside that half.
- A small gear at the bottom edge opens Orbit settings: default sensitivity,
  watch battery, About, Forget all.
- No `Continue` button. The hub is always usable; an unpaired half simply says
  `Pair`, and settings remain reachable. This replaces the old long home list.
- Status: green dot connected, amber dot reconnecting, grey dot not paired, red
  dot disconnected. The dot pulses only while reconnecting.
- If a device drops while its screen is visible, that screen shows a
  `Disconnected` card with `Reconnect` and `Back`. If it drops while the hub is
  visible, the half's dot turns red and its line becomes `Reconnect`. A drop while
  the app is closed is shown on the next open; the hub does not force a pairing
  screen.
- A lifecycle stop when the watch app leaves the screen is not a device loss; the
  link reconnects on return.

### Pairing

- Windows: tap the Windows half → `Pair Windows` → the watch advertises and shows
  a large 6-digit code. The PC connects, writes its token and name, and the watch
  shows `Pair with <name>?` with the code and `Approve` / `Cancel`. Approve is the
  authorization. Timeout 60 seconds. Reconnect uses the stored token with no
  prompt.
- Android: the phone is auto-detected on first open; if the phone app responds,
  the half is already paired. If not, `Pair phone` checks the Wear node and stores
  its display name. No code.
- Pairing success plays a short haptic and slides back to the hub with the half
  lit.
- Forget lives in each device screen. It sends `0x34` for Windows when connected,
  then clears locally. Android forget clears the stored phone name and flag; the
  Wear OS pairing itself is unchanged.

### Windows screen

- Header: back chip, `Windows`, status dot.
- Not paired: a pairing card with `Pair Windows`.
- Paired: media row (previous, play/pause, next), `Close all`, `Minimize all`,
  `Lock`, `Air mouse`.
- Settings card: sensitivity (Slow / Normal / Fast), `Forget PC`.
- Disconnected: actions are dimmed and a `Reconnect` card sits at the top.
- `Close all` and `Minimize all` show a brief `Sent` pill; the PC reports the
  close count in its tray balloon.

### Android screen

- Header: back chip, `Android`, status dot.
- Media row, `Close all`, `Minimize all`, `Lock`, `Unlock`.
- Phone controls, unchanged: volume, ringer, flashlight, `Ring` / `Stop`,
  `Record`, `Routines`, `Refresh`.
- Settings card: `Forget phone`, permissions hint.
- Disconnected: actions are dimmed and a `Reconnect` card sits at the top.
- Phone battery sits under the header. Watch battery is in Orbit settings.

### Air mouse

- Full-screen surface with a subtle crosshair, `Air mouse` title, and a back
  chip.
- Gyroscope drives the cursor; the screen stays on.
- Tap = left click; long-press = right click. A long-press suppresses the tap
  click on release.
- Sensitivity chips: Slow, Normal, Fast, stored on the watch. Default Normal.
- A short haptic confirms a click.
- Leaving the screen stops the gyro listener and sends no further motion.

### Watch tile

Wear OS tiles are the scrollable widgets the user sees beside the watch face.
The app cannot force-add a tile; the user adds Orbit from the tile editor.

- `OrbitTileService` shows the Orbit ring, Windows and Android status dots, and
  the phone battery.
- Primary action: open the hub.
- Windows buttons: play/pause, next, lock, air mouse.
- Android buttons: play/pause, next, lock.
- Android buttons send directly through the existing `MessageClient` path; no
  app screen opens.
- Windows buttons deep-link to a one-shot quick-command screen
  (`orbit://pc/MEDIA_PLAY_PAUSE`). It opens, connects if needed, sends, shows a
  one-second confirmation, and closes. Air mouse deep-links straight to the air
  mouse screen.
- Why not direct Windows commands from the tile: the BLE GATT server lives in the
  app. Running it from the tile would require a watch foreground service and an
  ongoing notification, plus a fast idle BLE connection that costs battery. The
  quick-command screen avoids that. An opt-in `Keep PC connected` service is a
  future addition if the user wants instant PC tile actions.
- The tile refreshes on `onStartListening` and when the app publishes a state
  change. Tiles update on the system's schedule, not continuously.

## Phone UI

The phone keeps programmatic Views and the Material 3 dark theme, restyled to
Orbit. No Compose and no `MaterialCardView`; cards stay `LinearLayout`.

- Top bar: Orbit ring mark, `ORBIT` wordmark, and a settings icon.
- Hero card: watch connection, watch battery, phone battery, and a status line.
- Sections: `Watch`, `Actions`, `Routines`, `Record`, `Permissions`.
- `Actions` groups media, volume, ringer, flashlight, ring, and lock/unlock in
  the same order as the watch's Android screen.
- Routine cards use the same 16 dp radius, 1 dp border, and section labels as the
  watch.
- Background: `#0B0F14` with a subtle blue-to-transparent gradient at the top.
- Type: 28 sp display title, 16 sp section labels, 14 sp body, 12 sp captions.
- Press states use a 120 ms ripple/scale; no default Material purple anywhere.

## Windows app

The Windows app uses a custom dark WPF shell, not default WPF controls.

- Borderless window with a custom title bar, 12 px rounded corners, 1 px border,
  and a soft shadow. Segoe UI Variable.
- Header: Orbit ring mark, `ORBIT`, connection pill.
- Status card: watch name, connection, battery, last seen.
- Action grid: media, close all, minimize all, lock, air mouse instructions.
- Pairing card: scan, code confirmation, watch approval state.
- Settings: `Start with Windows`, sensitivity read-only from the heartbeat, log
  folder, `Forget watch`.
- Tray menu: Open, Pair watch, Start with Windows (check), Open log, Quit.
- Closing hides to tray; the autostart entry passes `--tray` so boot starts
  hidden. Start with Windows is on by default at first run.
- No default WPF gray chrome, no system title bar, no light theme.

### Behavior

- Pairing:
  1. Watch: Pair Windows starts advertising and shows a 6-digit code.
  2. PC: Pair watch scans for the Orbit service UUID, lists nearby watches by
     their Bluetooth names, and connects to the selected one.
  3. PC receives the code, writes `0x31` with the token and its name, and shows
     "Confirm 123456 on your watch."
  4. Watch shows "Pair with <name>?" and the code. Approve sends `0x35`; both
     store the pairing. Cancel sends `0x36`; the PC clears its pending state.
- Reconnect: if a watch is stored, the tray app scans for it every 5 s while
  running and reconnects silently with the stored token.
- Forget: sends `0x34` if connected, then clears local state. If the watch is
  offline, the PC clears locally and stops connecting; the watch keeps its stale
  entry until the user taps Forget there.
- Close all: enumerate visible, titled, non-tool top-level windows, skip the
  Windows shell, taskbar, desktop, and the PC app itself, post `WM_CLOSE`, and
  show a tray balloon with the count. Apps may prompt to save; that is
  intentional.
- Minimize all: shell `MinimizeAll()`.
- Lock: `LockWorkStation()`.
- Media: `SendInput` media virtual keys.
- No control path writes to the watch except the pairing handshake and heartbeat
  acknowledgement.

## Android controls

- New step types in the shared protocol: `CLOSE_ALL_APPS`, `MINIMIZE_ALL_APPS`.
- `MINIMIZE_ALL_APPS` → accessibility `GLOBAL_ACTION_HOME`.
- `CLOSE_ALL_APPS` → accessibility `GLOBAL_ACTION_RECENTS`, wait 600 ms, find a
  node whose text contains "clear all" or "close all" (case-insensitive), click
  it. If no node is found, fail with "Open Recents and clear all on the phone".
  This is best-effort because OEM Recents screens differ.
- `LOCK_PHONE` and media commands already exist.
- The watch sends these through the existing Wear Data Layer. No new Android
  transport.

## Pairing and state

Watch storage:

| Key | Meaning |
| --- | --- |
| `pc_paired` | a PC is paired |
| `pc_address` | last Bluetooth address, display only |
| `pc_name` | display name |
| `pc_token` | random 16-byte token, the PC identity |
| `phone_paired` | a phone is paired |
| `phone_name` | display name |

- Only one PC and one phone. Pairing a second requires Forget first.
- The watch accepts one BLE central at a time. Pairing mode lasts 60 seconds and
  accepts one central. A new PC is stored only after the user taps Approve on the
  watch. After pairing, a central is only connected once its token matches; other
  tokens are rejected and disconnected.
- The PC stores the watch name and token in its config file. It finds the watch
  by service UUID, not by a stored address.
- Android pairing is the existing Wear OS pairing; "Pair phone" verifies that a
  phone node is reachable and stores its Wear display name. If the phone app
  already responds on first launch, Android is marked paired without a tap, so
  existing users land on the hub with the Android half lit.
- Disconnect detection: BLE connection state on the watch; Wear node capability
  for the phone. A device that drops while its screen is visible shows the
  `Disconnected` card; a drop while the hub is visible turns that half's dot red.
  A drop while the app is not visible is shown on the next open instead of forcing
  a pairing screen. A lifecycle stop when the watch app leaves the screen is not a
  device loss; the link reconnects on return.
- The watch heartbeat runs every 2 s while connected and carries the current
  air-mouse sensitivity plus the watch battery, so the PC status card can show
  both.

## One-way rules

- Watch → PC: control, mouse, pairing code/token, pairing result, auth rejection,
  heartbeat.
- Watch → Android: existing commands plus the two new app actions.
- PC → watch: pairing request/rejection, unpair, and heartbeat acknowledgement
  only. No control or input commands.
- Phone → watch: existing status, routines, and battery only. No control.
- No PC or phone UI exposes a control for the watch.
- PC commands are fire-and-forget. The watch shows a short "Sent" confirmation
  and relies on the connection state; the PC reports the close-all count in a
  tray balloon and its log. No result packet is added.

## UI consistency

Shared tokens, applied in Compose, Android Views, and WPF:

| Token | Value |
| --- | --- |
| background | `#0B0F14` |
| surface | `#151A21` |
| surface variant | `#222A35` |
| text | `#E6EDF3` |
| muted | `#9AA7B5` |
| accent | `#5B9DFF` |
| windows | `#5B9DFF` |
| android | `#3FB950` |
| good | `#3FB950` |
| warn | `#D29922` |
| error | `#F85149` |

- Cards: 18 dp radius on watch, 16 dp on phone, 12 px on Windows; 1 dp/px
  border; 14–16 dp/px padding.
- Type: Roboto on watch and phone; Segoe UI Variable on Windows. Display 28 sp/px,
  title 20–24, section 16, body 14, caption 12. Section labels are uppercase with
  1.2 letter spacing.
- Watch sections: `Windows`, `Android`, `Settings`. Phone sections: `Watch`,
  `Actions`, `Routines`, `Record`, `Permissions`. Windows sections: `Watch`,
  `Actions`, `Pairing`, `Settings`, `About`.
- Windows and Android action order is the same: media, Close all, Minimize all,
  Lock, Air mouse (Windows only).
- Icons: Material glyphs on watch and phone; matching Segoe Fluent geometry on
  Windows. No mixed icon families inside one screen.
- Motion: 180–220 ms on watch, 120 ms press feedback on phone, 150 ms fades on
  Windows. No heavy blur or parallax on the watch.

## Build and install

- `pcApp/OrbitPC/OrbitPC.csproj`, `net8.0-windows10.0.19041.0`, WPF,
  self-contained `win-x64`, single file.
- `pcApp/build-pc.ps1` checks for the .NET 8 SDK, publishes to
  `pcApp/dist/Orbit.exe`, and prints the path.
- The .NET 8 SDK is not installed on this machine; install it with winget or the
  dotnet-install script during implementation.
- The watch and phone keep using `connect-both.ps1`; the APK display names and
  the Gradle root project become Orbit.
- README is retitled Orbit and gains a PC section: build, first run, pairing,
  autostart, tray, tile.

## Testing

- JVM unit tests: new step parsing, mouse delta math, pairing code and token
  validation, watch approve/cancel, auth rejection after three wrong tokens,
  close-all label matching, PC state storage, sensitivity encoding.
- C# unit tests: packet parser, mouse accumulator, window filter, config store,
  token handling, unpair.
- Hardware spike before the full build: prove BLE GATT discovery/connect/notify
  between the Watch 6 and this PC, measure notification rate and cursor feel,
  and confirm the watch can advertise while the app is open. If the mouse is
  unusable, stop and revisit approach B or C.
- Manual checklist: hub halves and slash on the round screen, pair with watch
  approve and cancel, reconnect, forget from each side, wrong-token rejection,
  pairing timeout, phone-only and PC-only operation, disconnect states on hub and
  device screens, every command on both devices, autostart, tray-only boot, mouse
  tap/long-press, sensitivity, tile added/removed, tile Android actions, tile
  Windows quick-command and air-mouse deep links, watch battery drain over 10
  minutes of mouse use.

## Risks

- Windows BLE connection interval may make the mouse choppy. Spike first.
- Wear OS may throttle BLE advertising or the GATT server when the screen dims.
  The link runs from `onStart` to `onStop`; air mouse keeps the screen on.
- Android "close all" depends on OEM Recents labels. Failure is reported, not
  hidden. Clearing all may also stop the phone app's background service; the
  foreground service and autostart mitigate it, but a reconnect may be needed.
- Gyro jitter and drift. Low-pass filter, dead zone, and sensitivity presets.
- The tile updates on the system's schedule and Windows tile actions open the app
  briefly; they are shortcuts, not a persistent background remote.
- A custom WPF shell and the watch hub are more code than default controls; the
  watch must stay on the release build to avoid Compose jank.
- Pairing is local-only and uses a displayed code; the link is not bonded or
  encrypted in v1. The watch-side Approve stops silent pairing, but a user can
  still approve the wrong PC, and a nearby sniffer could observe or replay
  control packets. Bonding and encryption are future work.
- "Consistent UI" is a shared visual language, not shared UI code.

## Builder calls already made

- C# WPF over Electron/Compose Desktop: native tray, autostart, global input,
  and BLE client with no extra runtime.
- Watch-hosted GATT server over PC-hosted: avoids MSIX packaging and keeps the
  watch app foreground-only.
- One characteristic with notify+write over separate channels: fewer moving
  parts; the pairing handshake and heartbeat ack are the only reverse writes.
- Binary packets over JSON: mouse packets must stay small and fixed.
- Best-effort Recents clear over root/ADB: no root, no extra permissions.
