# Orbit

**Your wrist, in control.**

Orbit puts your Windows PC and Android phone on one Galaxy Watch dial. Tap the Windows half for media, window, lock and air-mouse controls. Tap the Android half for phone media, volume, ringer, flashlight, routines and recording.

One direction only: the watch controls the PC and the phone. The PC and phone never control the watch. The one exception is the approved watch-action allowlist (ring, mute, status, open screen, timer, media, send text, install a stored APK after you confirm on the watch).

On the watch, the hub is a four-wedge dial: Windows, Android, Android TV and Settings. Tapping the centre opens Settings. Air Mouse is opened from the Windows and Android TV screens; there is no separate touchpad. PC and TV calibrations are stored separately. Received audio is saved to Music/Orbit on Android 10+ (with app-private fallback).

On the phone, the bottom bar is Home, Send and Settings. Routines are opened from Home. Send has direct buttons for Photos, Music, Note, APK, App and Any file. Rename the phone in Settings.

On the PC, Settings has a THIS PC name box; the watch and phone show that name. The TV home has a TV name row.

## Modules

| Module | Installed on | Purpose |
| --- | --- | --- |
| `wearApp` | Samsung Galaxy Watch (Wear OS 3+) | Hub, Windows/Android screens, air mouse, tile |
| `phoneApp` | Android phone | Executes watch commands, routines, recording, battery and lock |
| `pcApp` | Windows PC | BLE link, cursor/media/window control, tray app |
| `shared` | — | Wear OS message paths and JSON protocol |

The two Android apps share the package name `com.pieceofsheit.watchremote`, which Wear OS needs for data-layer messages. Do not change it.

## Watch features

- **Split hub**: a full-screen circle with a sharp diagonal slash, Windows upper-left and Android lower-right. The gear at the bottom opens settings.
- **One PC and one phone**: pairing screens disappear after pairing and return after a disconnect or forget. There is no second-device slot.
- **Windows**: previous/play-pause/next, close all windows, minimize all, lock PC, reconnect, Forget PC and sensitivity (slow/normal/fast).
- **Air mouse**: move your hand to move the cursor. A quick twist of the watch face left clicks; twist right to right-click (short/long haptic). The screen stays on while it is open. Pinch is not used: Wear OS does not expose single-pinch to third-party apps on this watch.
- **Android**: media, close all apps, minimize all apps, lock/unlock, volume, ringer, flashlight, find phone, record/stop, routines and a Refresh action.
- **Battery**: the phone's battery appears on the watch and the watch's battery appears on the phone.
- **Tile**: add Orbit from the Wear OS tile editor. Android buttons fire immediately through the phone app; Windows buttons open a short one-shot status screen and air mouse opens the watch app.
- **Recording and templates**: SOS, Hide and Can't Find My Phone templates; recorded routines replay taps, long presses, typing and scrolling through Android's AccessibilityService.

## Windows app

The Windows app is a dark Orbit window with a tray icon. It starts with Windows on first run and can run tray-only.

### Build and run

Requires Windows 10 (build 19041 or newer), a Bluetooth LE adapter and the .NET 8 SDK.

```powershell
powershell -ExecutionPolicy Bypass -File .\pcApp\build-pc.ps1
.\pcApp\dist\Orbit.exe
```

The script publishes a self-contained `pcApp\dist\Orbit.exe`; the PC that runs it does not need the .NET SDK. Run it with `--tray` to start hidden in the notification area.

The tray menu has **Open**, **Pair watch**, **Start with Windows**, **Open log** and **Quit**. Closing the window hides Orbit to the tray; it keeps running so the watch can reconnect. **Quit** actually exits.

Orbit starts with Windows by default on the first run. The setting is applied again on later launches, so moving `Orbit.exe` does not leave a stale autostart entry.

### Pair the watch and PC

1. On the watch: **Orbit** → tap the **Windows** half → **Pair Windows**. A six-digit code appears.
2. On the PC: right-click the Orbit tray icon → **Pair watch** (or use the pairing card in the window).
3. Select the watch in the list and click **Pair selected watch**.
4. Confirm that the code on the PC matches the watch, then approve on the watch.

Pairing needs the Bluetooth link to report an MTU of at least 40. If it does not, Orbit shows:

> Bluetooth MTU is too small. Move the watch and PC closer and retry.

Move the devices closer, keep the watch screen awake and try again. A successful pairing stores a random session token on both sides; later launches reconnect automatically without the code. Three wrong tokens clear the pairing.

To unpair, use **Forget PC** on the watch or **Forget watch** in the PC window. The other side drops the pairing the next time it connects and both pairing cards return.

### Windows controls

- **Close all** sends `WM_CLOSE` to top-level windows owned by other processes. Orbit's own window and the Windows shell are excluded, so File Explorer windows stay open.
- **Minimize all** minimizes every top-level window.
- **Lock PC** locks the Windows session.
- **Media** uses the system media keys and controls the active player.
- **Air mouse** uses `SendInput`; sensitivity is set on the watch and mirrored to the PC. Cursor motion comes from the watch's rotation-vector sensor, not the touchscreen.

Logs live in `%LOCALAPPDATA%\Orbit\orbit.log`. The tray's **Open log** opens that folder.

## Android phone

### Build and install

```powershell
powershell -ExecutionPolicy Bypass -File .\connect-both.ps1
```

`connect-both.ps1` builds both APKs, connects both devices over wireless ADB, and installs to the phone and watch. It reuses devices that are still connected and pre-fills endpoints it discovers over mDNS. Pass endpoints directly for scripted runs (`-Phone <ip:port> -Watch <ip:port>`), pair once with `-PairPhone`/`-PairWatch`, or add `-SkipBuild` to reinstall the existing APKs. You can also install one device at a time:

```powershell
powershell -ExecutionPolicy Bypass -File .\connect-phone.ps1
powershell -ExecutionPolicy Bypass -File .\connect-watch.ps1
```

Release APKs are minified and signed with the local debug key for sideloading:

```
phoneApp\build\outputs\apk\release\phoneApp-release.apk
wearApp\build\outputs\apk\release\wearApp-release.apk
```

Use release on the watch. Debug Compose can drop to a few frames per second; release stays smooth.

The project is pinned to AGP 9.5.3, Gradle 9.6.0, Kotlin 2.3.20 and compileSdk 37. JDK 17 or newer is required; Android Studio's bundled JBR works.

### Phone permissions

Open **Orbit** and grant:

1. **Camera** — flashlight control.
2. **Notification access** — read and control the active media session. Without it media falls back to key events, which some apps ignore.
3. **Do Not Disturb access** — silent ringer and DND routine steps.
4. **Modify system settings** — brightness routine steps.
5. **Accessibility → Orbit** — recording, replaying taps, and lock/unlock.
6. **Notifications** — shows the background service status.
7. **Battery optimization** — choose **Unrestricted** so the phone answers the watch after a reboot.

Turn on **Start with phone** in the phone app, allow notifications and set battery usage to **Unrestricted** (Samsung: **Settings → Apps → Orbit → Battery → Unrestricted**) so the watch can reach the phone after a reboot.

The phone app declares no internet permission. Commands travel over the Wear OS data layer; the watch-to-PC link is direct Bluetooth LE.

### Use the phone side

1. Open **Orbit** on the watch. The phone half turns green when the phone app answers.
2. Use media, volume, ringer, flashlight, find phone, lock/unlock, record and routines.
3. To create a routine: phone app → **+ New** → name it → **Add step** → choose a category → choose the action. Reorder with the arrows, set **Repeat** up to 20 times, then **Save routine**. The phone pushes it to the watch; **Refresh** on the watch also fetches it.
4. Pairing is automatic when the phone app and watch app are both installed. If the phone card says disconnected, open the phone app once and tap **Refresh** on the watch.

## Recording routines

Recording uses Android's AccessibilityService, so enable **Accessibility → Orbit** first.

1. Tap **Start recording** in the phone app, or **Record** on the watch.
2. Switch to any app and tap, long-press, type or scroll.
3. Stop with the notification, **Stop & save** in the phone app, or the record chip on the watch.
4. The recording is saved as "Recorded HH:mm" and appears in the routine list and on the watch.

Recordings are semantic: they store what was tapped and typed, then find the element again on replay. Games and canvas apps that expose no accessibility nodes cannot be recorded reliably. If the phone has a PIN, pattern, password or biometric lock, playback stops with a message; only a swipe-only lock can be dismissed. Force-stopping the phone app during a recording loses it.

## Templates

The phone app lists **SOS**, **Hide** and **Can't Find My Phone** under **Templates**. Tap **Add** to create a normal routine with that name; it runs from the phone or watch like any other routine.

Templates stop at the first failed step. If a step needs a permission you have not granted, earlier steps stay applied and later steps are skipped.

- **SOS** raises the volume, sets the ringer to normal, rings the phone and turns on the flashlight.
- **Hide** mutes, silences, enables Do Not Disturb, dims the screen, turns off the flashlight and pauses playback.
- **Can't Find My Phone** raises the volume, sets the ringer to normal and rings the phone.

## Lock and unlock

- **Lock** locks the phone or PC immediately.
- **Unlock** wakes the phone and dismisses the keyguard only when the lock is swipe-only or the phone is already unlocked.
- A PIN, pattern, password or biometric is never bypassed. A secure lock shows **Unlock on phone** and the app never stores a PIN or password.
- Both phone actions need the AccessibilityService.

## Battery

The watch shows the phone's battery on the Android half and the phone shows the watch's battery under **Watch connection**. The watch reading includes a last-seen age; values older than 30 minutes read "last seen …". The phone asks for a fresh reading when it opens or resumes, and the watch attaches its battery level to every command and heartbeat.

## Tile

1. From the watch face, swipe to the tile carousel.
2. Tap **Edit** (or the pencil) → **+** → find **Orbit** → add it.
3. Tap a tile button:
   - **Phone** buttons (play, next, lock) send immediately in the background.
   - **PC** buttons (play, next, lock, air mouse) open a small one-shot screen that waits up to 8 seconds for the PC. If it cannot connect it shows **PC not connected** with **Open Orbit**.

When Bluetooth is off or the watch lacks Bluetooth permission, the quick screen says so and offers **Open Orbit**.

## Troubleshooting

**The PC says the MTU is too small**
- Move the watch and PC closer, keep the watch screen awake and retry. Pairing requires MTU 40.

**The watch cannot find the PC**
- Turn Bluetooth on, on both devices.
- Make sure the PC app is running (tray icon present) and the watch has the **Windows** half open so it advertises.
- On the watch, check that Bluetooth permission is granted to Orbit.

**"PC not paired" or "PC not connected"**
- Pair from the watch first, then the PC, and approve the six-digit code on the watch.
- If one side was forgotten, pair both again. Three wrong tokens clear the pairing.
- In the quick action screen, tap **Open Orbit** to retry from the full app.

**Watch says "Phone not reachable"**
- Confirm both APKs are installed and the watch is paired through Galaxy Wearable.
- Open the phone app once, then tap **Refresh** on the watch.
- Toggle Bluetooth or re-open both apps.
- Allow notifications and set the phone app's battery usage to Unrestricted.

**Media buttons do nothing**
- Grant notification access on the phone.
- Start playback first; the phone controls the most recently active session.
- Some apps ignore external media keys.

**Flashlight does not turn on**
- Grant camera permission.
- Close the camera app; Android allows only one torch owner.

**Silent mode does not work**
- Grant Do Not Disturb access.
- Samsung ringer policies can still override third-party apps in some modes.

**Find phone is silent**
- Check alarm volume and that Do Not Disturb is not blocking alarms.
- The alarm stops after 30 seconds; use **Stop** to end it early.

**Routines do not appear on the watch**
- Save the routine, keep the phone app open for a moment, then tap **Refresh** on the watch.

**The phone app does not start after a reboot**
- Turn on **Start with phone**.
- Allow notifications and set battery usage to Unrestricted.
- On Samsung, also check **Settings → Battery and device care → Auto-start**.

**Unlock says "Unlock on phone"**
- The phone has a secure lock. Unlock it on the phone; Orbit never bypasses or stores a PIN, pattern, password or biometric.

**Recording does not capture taps**
- Enable **Accessibility → Orbit**.
- Apps that expose no accessibility nodes (games, canvas apps) cannot be recorded reliably.

## Script format

One command per line. Blank lines and `#` comments are ignored.

```
volume 40
dnd on
ringer vibrate
flashlight off
media play
delay 1500
vibrate 300
```

| Command | Values |
| --- | --- |
| `volume` | `0`–`100`, `up`, `down`, `mute`, `unmute`, `toggle` |
| `ringer` | `normal`, `vibrate`, `silent` |
| `dnd` | `on`, `off` |
| `flashlight` / `torch` | `on`, `off`, `toggle` |
| `media` | `play`, `pause`, `playpause`, `next`, `prev`, `stop`, `ff`, `rw` |
| `findphone` / `find` | `start`, `stop` |
| `vibrate` | duration in ms, default 500 |
| `delay` / `wait` | duration in ms, default 1000 |
| `brightness` | `0`–`100` |
| `openapp` / `app` | package name, e.g. `com.spotify.music` |
| `openurl` / `url` | `http://` or `https://` link |

## Notes

- Release APKs are signed with the standard Android debug key; they are for sideloading, not Play Store distribution.
- The Android apps declare no internet permission. Wear OS may route data-layer messages over Wi-Fi or LTE when Bluetooth is unavailable; messages are best-effort and not queued.
- Routine data lives in the phone app's SharedPreferences and is synced to the watch as JSON.
- Orbit stores PC pairing state in `%LOCALAPPDATA%\Orbit\config.json`. The watch stores the PC token in its own private storage.
