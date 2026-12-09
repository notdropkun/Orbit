# Watch Remote: recording, templates, battery, lock — design

Date: 2026-11-30
Status: draft for approval
Target devices: Samsung Galaxy Watch 6 + Android phone

## Intent

Make the watch a practical remote for the phone, not only a button panel:

- Record a sequence of real taps on the phone and replay it as a routine.
- Add ready-made routines (SOS, Hide, Can't Find My Phone) with one tap.
- Show battery in both directions.
- Lock the phone from the watch, and unlock when the phone has no secure lock.

The user explicitly dropped Wi-Fi / wireless-debugging control. It is out of scope.

## Goals

1. **Recorder**: Start recording from the phone or watch, tap in other apps, stop,
   and get a normal routine that appears on the watch and replays.
2. **Templates**: Three built-in routines that can be added to the normal routine
   list and run from the watch.
3. **Battery**: Watch shows phone battery; phone shows watch battery.
4. **Lock**: Lock from the watch. Wake and unlock only when the lock screen is
   swipe-only. Secure lock shows "Unlock on phone" and never stores a PIN.
5. **Finish the interrupted release build**: the last release APKs predate two
   small UI width fixes. Rebuild and reinstall them, and keep the installers on
   release.

## Non-goals

- No Wi-Fi or wireless-debugging toggles.
- No PIN/pattern/password bypass, no PIN storage, no root-only tricks.
- No raw touch recording in games or custom-drawn screens.
- No recording foreground service in v1. A recording lives while the
  accessibility service process lives; a force-stop or process kill loses it.
- No cloud service; the Wear OS data layer remains the only transport.
- No iOS app.

## Constraints

- Android does not expose raw touch coordinates to normal apps. Recording real
  taps requires an AccessibilityService. It sees semantic events (clicked view,
  text, scroll) and can replay with `dispatchGesture` or node actions.
- A secure keyguard cannot be dismissed by a normal app. Only the user (or root)
  can unlock it.
- Background activity starts are restricted. An enabled AccessibilityService is
  an exemption, so unlock requires accessibility to be on.
- Both apps share `applicationId com.pieceofsheit.watchremote`; release builds
  are signed with the local debug key.
- Release builds are required for acceptable watch performance; debug Compose
  measured 129 ms median frame time, release measured 14 ms.
- `minSdk 26`, `targetSdk 37`, Kotlin 2.3.20, AGP 9.5.3.

## Decisions from the design review

These are builder calls with sensible defaults; the user can correct any of them.

- **Playback state**: a routine containing accessibility steps first wakes the
  phone and dismisses a swipe-only keyguard. While the phone is currently locked
  with a PIN, pattern, password or biometric, the routine stops with
  "Phone has a secure lock. Unlock it on the phone." An already-unlocked phone
  plays normally. No PIN is stored.
- **Recording start screen**: the recorder captures the foreground app at start
  (if it has a launcher intent) as the first `OPEN_APP` step. A watch-started
  recording therefore replays in the right app.
- **Recording survival**: in-memory only. No recording FGS in v1. The
  notification copy says the recording is lost if the app is force-stopped.
- **Unlock without accessibility**: returns "Enable Accessibility on the phone".
  Wake-only still works, but does not dismiss a secure lock.
- **Event noise**: ignore our own package, the current IME, the launcher, system
  UI, and password fields. Merge repeated scroll events on the same node within
  400 ms into one step. Debounce text changes at 700 ms and update the last text
  step instead of appending keystrokes.
- **Template failures**: templates are ordered critical-first. The executor still
  stops on the first failure. Templates are not permission-gated at Add time;
  the phone permission card is the gate.
- **Watch battery freshness**: request it when the phone app opens and piggyback
  it on commands. Store a timestamp; show "last seen 2h ago" after 30 minutes.
- **Record toggles**: `START_RECORD` / `STOP_RECORD` reply with status
  immediately. `START_RECORD` is idempotent and does not clear an active
  recording.
- **Goal 5**: rebuild release APKs after the pending UI fixes and reinstall on
  both devices. "Keep the installers" means `connect-both.ps1` and the two older
  scripts stay pointed at release APKs.

## Approaches considered

### Recording

- **A. Accessibility recorder (chosen).** Records clicks, long clicks, text,
  scrolls, app launches, and delays. Replays by finding the same node, then falls
  back to the recorded position. Works in normal apps; not in games/canvas.
- **B. Watch Remote commands only.** Reliable but cannot capture taps in other
  apps. Kept as the fallback when accessibility is off.
- **C. ADB raw touch recording.** Exact touches but needs a PC/USB each time.
  Rejected.

### Lock / unlock

- **A. Accessibility global action (chosen).** `GLOBAL_ACTION_LOCK_SCREEN` locks;
  a transparent activity uses `requestDismissKeyguard` for swipe-only locks.
  Secure locks are reported, not bypassed.
- **B. Device admin.** Can lock but still cannot unlock a secure keyguard, and
  adds another permission screen. Rejected.
- **C. Root/device-owner PIN injection.** Insecure and not portable. Rejected.

### Battery

- **A. Request/response plus piggyback (chosen).** The phone asks the watch for
  battery when its UI opens; every watch command also carries battery. No new
  polling loop.
- **B. Piggyback only.** Simpler but stale when the watch app is closed. Rejected.

### Templates

- Hard-coded `RoutineTemplates` object (chosen). Small, no assets, easy to test.

## Design

### Shared protocol (`shared/Protocol.kt`)

New paths:

```
BATTERY_REQUEST = "/remote/battery/request"   // phone -> watch
BATTERY         = "/remote/battery"           // watch -> phone
```

New `StepType` values:

```
ACCESSIBILITY_CLICK
ACCESSIBILITY_LONG_CLICK
ACCESSIBILITY_SET_TEXT
ACCESSIBILITY_SCROLL_FORWARD
ACCESSIBILITY_SCROLL_BACKWARD
LOCK_PHONE
WAKE_PHONE
UNLOCK_PHONE
START_RECORD      // control message
STOP_RECORD       // control message
```

`RoutineStep` gains optional fields, serialized only when present:

```
x: Int?        // 0..10000, relative to screen width
y: Int?        // 0..10000, relative to screen height
selector: String?  // JSON: viewId, text, desc, cls, pkg
action: String?    // "click" | "long" | "forward" | "backward"
```

`PhoneStatus` gains:

```
batteryPercent: Int = -1
batteryCharging: Boolean = false
secureLock: Boolean = false
recording: Boolean = false
recordedSteps: Int = 0
```

`RemoteCommand` gains:

```
watchBatteryPercent: Int? = null
watchCharging: Boolean? = null
```

New `WatchBattery` payload:

```
data class WatchBattery(val percent: Int, val charging: Boolean)
```

JSON keys: `battery`, `charging`, `secureLock`, `recording`, `recordedSteps`.

### Recorder (`phoneApp`)

`RemoteAccessibilityService`:

- Declared with `BIND_ACCESSIBILITY_SERVICE`, `canRetrieveWindowContent`,
  `canPerformGestures`, and event types: view clicked, long clicked, text
  changed, scrolled, window state changed.
- Exposes a singleton instance for `AccessibilityController`.
- Forwards events to `Recorder` only while recording.

`Recorder` (singleton, main-thread state):

- `start(context)`: idempotent. If already recording, keep the existing steps.
  Otherwise clear steps, set recording, remember the foreground app, show a
  persistent notification.
- `stopAndSave(context)`: stop, remove the notification, build
  `Routine(UUID, "Recorded HH:mm", steps, 1)`, save, push to the watch, and
  return the routine. Empty recording saves nothing.
- For each event, add a `DELAY` step for elapsed time (150 ms–10 s) before the
  action. Consecutive text changes to the same field update the last text step
  instead of adding many steps.
- Ignore events from our own package, the current IME, the launcher, system UI,
  and password fields.
- Record app launches when the foreground package changes to a package with a
  launcher intent (`OPEN_APP`). Record the start app once at the beginning.
- Convert node bounds to relative `x/y`; store a selector JSON with view id,
  text, content description, class, and package.
- Merge repeated scroll events on the same node within 400 ms; record one
  `ACCESSIBILITY_SCROLL_*` step with the final direction.
- Notification: "Recording routine" with a Stop action and step count. Stop
  saves and shows a toast/notification; it does not force the app open.
- No foreground service in v1. The notification says a force-stop loses the
  recording.

Start/stop entry points:

- Phone: a Record card above the routine list, toggling to Stop & save.
- Watch: a Record section with one chip, toggling Record / Stop recording (N).
- Notification action: Stop.
- `START_RECORD` / `STOP_RECORD` send an immediate status reply so the watch
  chip flips without waiting for the 10 s poll.

### Playback (`phoneApp`)

`AccessibilityController`:

- Before the first accessibility step, call `prepareForAccessibility()`: wake the
  screen. If the phone is currently locked with a credential, fail with
  "Phone has a secure lock. Unlock it on the phone." Otherwise dismiss the
  keyguard and wait for it to finish dismissing before the first input step.
- Find a node in `rootInActiveWindow` by selector, in this order: view id, text,
  content description, class + package. Prefer a node whose bounds are closest
  to the recorded relative position when several match.
- Click: `ACTION_CLICK`; fall back to a gesture tap at the node center.
- Long click: `ACTION_LONG_CLICK`; fall back to a 600 ms gesture.
- Text: `ACTION_SET_TEXT` on an editable node. Never replay into a password
  field.
- Scroll: `ACTION_SCROLL_FORWARD/BACKWARD`; fall back to a swipe gesture.
- Lock: `GLOBAL_ACTION_LOCK_SCREEN` on API 28+.
- All actions return a `StepResult`; a missing node fails with a clear message.

`PhoneCommandExecutor` handles the new step types and the lock/wake/unlock
steps. It checks that accessibility is enabled before accessibility steps and
returns "Enable Accessibility on the phone" otherwise.

### Lock / unlock

- `LOCK_PHONE`: lock via accessibility.
- `WAKE_PHONE`: acquire a short screen wake lock only. Works without
  accessibility; it does not dismiss the keyguard.
- `UNLOCK_PHONE`: requires accessibility. If `KeyguardManager.isDeviceLocked`
  (the phone is locked right now and needs credentials), return
  "Phone has a secure lock. Unlock it on the phone." Otherwise start
  `UnlockActivity` and wait for the keyguard to finish dismissing.
- `UnlockActivity`: transparent, no history, excluded from recents,
  `setShowWhenLocked(true)`, `setTurnScreenOn(true)`,
  `requestDismissKeyguard`, finish after ~800 ms.
- No PIN is stored or transmitted. Secure lock is a hard stop.

### Battery

- `PhoneStatusProvider` reads `ACTION_BATTERY_CHANGED`: level, scale, charging.
- `WatchBatteryReader` reads the same sticky intent on the watch.
- `WatchRemoteClient.send` attaches watch battery to every command.
- `PhoneWearListenerService` writes it to `WatchBatteryStore`
  (SharedPreferences + StateFlow) with a timestamp.
- Phone UI sends `BATTERY_REQUEST` when it resumes; `WatchMessageService`
  replies with `BATTERY`. This keeps the value fresh even when the watch app is
  closed.
- Phone connection card shows "Watch battery: 82% (charging)" or "Last seen
  2h ago" after 30 minutes.
- Watch status area shows "Phone battery: 64% (charging)".

### Templates

`RoutineTemplates` in `phoneApp`:

- **SOS**: volume 100, ringer normal, ring phone, flashlight on. Critical action
  first; flashlight last so a camera-permission failure does not stop the ring.
- **Hide**: mute, ringer silent, DND on, brightness 5, flashlight off, media
  pause. Mute works without permissions; later steps may fail individually.
- **Can't Find My Phone**: volume 100, ringer normal, ring phone.

Phone UI: a Templates card with name, one-line description, and Add. Add creates
a new routine with a fresh UUID, saves, syncs, and refreshes the list. Templates
become normal routines; the watch needs no template code.

### UI

Phone (dark Material 3, existing helpers):

- Permissions card gains an **Accessibility** row (recording, lock, replay) with
  status and Open.
- Quick Controls gains a Lock / Unlock row.
- New Templates section with three rows.
- New Record card above Routines: Record a routine / Stop & save, with a
  recording dot and step count.
- Connection card gains a watch battery line.

Watch (Wear Compose, release build):

- Status chip plus a small phone-battery line.
- New Record section: one chip, Record / Stop recording (N).
- Phone section gains Lock / Unlock chips.
- Keep `ScalingLazyColumn`; Watch 6 has enough power.

### Tests

- `RoutineStep` JSON round-trip with the new fields.
- `PhoneStatus`, `RemoteCommand`, and `WatchBattery` JSON round-trips.
- `RoutineTemplates` contains the expected step types, non-empty steps, and the
  critical action before optional ones.
- Pure `RecorderTiming` helper: no delay under 150 ms, clamp at 10 s.
- Pure `RecorderMerge` helper: repeated scrolls within 400 ms collapse to one
  step; text changes within 700 ms update the last text step.
- Selector JSON round-trip.
- Manual: record a tap and text in Settings/Chrome, replay; add each template
  and run; battery both directions; lock and swipe-only unlock; secure-lock
  message; release install.

## Risks

- Accessibility recording is semantic, not raw; games and canvas apps will not
  record reliably. The UI will say so.
- Replay is best-effort: layout changes can break selector matching.
- Banking and some security apps may block accessibility.
- The service can read screen content while enabled. It records only while the
  user starts recording, and recorded data stays on the phone and paired watch.
- Secure lock cannot be bypassed by a normal app.
- A process kill loses an in-progress recording (no FGS in v1).
- Watch 6 is assumed to handle the extra items; release build is required.

## Open items for the builder

- Notification channel names and exact copy.
- Whether to add global Back/Home steps in a later version (not in v1).
- Default recorded routine name format.
- Exact wording for the accessibility privacy explanation.
