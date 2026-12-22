# Watch Remote Recording, Templates, Battery & Lock Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add real-tap routine recording and playback, three routine templates, two-way battery display, and safe phone lock/unlock to the existing Watch Remote phone + Wear OS apps.

**Architecture:** Extend the shared protocol with accessibility steps, battery fields, and recording state. A phone-side `AccessibilityService` records semantic events into normal `Routine` objects and replays them through node actions or gesture fallback. Templates are hard-coded routines added through the existing store. Battery piggybacks on commands plus a phone-to-watch request. Lock uses accessibility; unlock works only for swipe-only keyguards.

**Tech Stack:** Kotlin 2.3.20, AGP 9.5.3, Gradle 9.6.0, compileSdk/targetSdk 37, minSdk 26, Wear Compose Material2, framework Views + Material 3 on the phone, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-11-30-recording-templates-battery-lock-design.md`

## Global Constraints

- `minSdk 26`, `compileSdk 37`, `targetSdk 37`, Kotlin 2.3.20, AGP 9.5.3.
- Both apps use `applicationId com.pieceofsheit.watchremote`; release builds are signed with the local debug key.
- Release builds are the install target; debug Compose on the watch is too slow.
- No Wi-Fi or wireless-debugging toggles.
- No PIN storage, no PIN bypass, no root-only behavior.
- Commands travel only over the Wear OS data layer.
- No git repository: replace every commit step with a successful build check.
- Use existing helpers (`card`, `heroCard`, `sectionTitle`, `statusPill`, `tileButton`, `RoutineStore`, `AppScope`, `WearSync`).
- Run Gradle with `JAVA_HOME` set to `C:\Program Files\Android\Android Studio\jbr`.

## Review Focus

- Password fields, IME key taps and launcher events must never enter a recorded routine.
- Replaying a routine while the phone has a secure lock must stop with a message, not tap the keyguard.
- Watch battery older than 30 minutes must not look live.
- Pressing Record twice must not wipe the first recording.
- A template with a missing permission must still perform its critical action first.

---

### Task 1: Shared protocol fields and payloads

**Files:**
- Modify: `shared/src/main/java/com/pieceofsheit/watchremote/shared/Protocol.kt`
- Test: `phoneApp/src/test/java/com/pieceofsheit/watchremote/phone/ProtocolTest.kt`

**Interfaces:**
- Consumes: existing `Paths`, `StepType`, `RemoteCommand`, `PhoneStatus`, `RoutineStep`.
- Produces: `Paths.BATTERY_REQUEST`, `Paths.BATTERY`; new `StepType` constants; `RoutineStep(x, y, selector, action)`; `PhoneStatus(batteryPercent, batteryCharging, secureLock, recording, recordedSteps)`; `RemoteCommand(watchBatteryPercent, watchCharging)`; `WatchBattery(percent, charging)` with `toJson`/`fromJson`.

- [ ] **Step 1: Write the failing protocol tests**

```kotlin
class ProtocolTest {
    @Test fun routineStepRoundTripsAccessibilityFields() {
        val step = RoutineStep(
            type = StepType.ACCESSIBILITY_CLICK,
            x = 5000,
            y = 2500,
            selector = """{"viewId":"com.app:id/send"}""",
            action = "click",
        )
        assertEquals(step, RoutineStep.fromJson(step.toJson()))
    }

    @Test fun phoneStatusRoundTripsBatteryAndRecording() {
        val status = PhoneStatus(
            connected = true,
            batteryPercent = 82,
            batteryCharging = true,
            secureLock = true,
            recording = true,
            recordedSteps = 3,
        )
        assertEquals(status, PhoneStatus.fromJson(status.toJson()))
    }

    @Test fun remoteCommandRoundTripsWatchBattery() {
        val command = RemoteCommand(
            cmd = StepType.GET_STATUS,
            watchBatteryPercent = 64,
            watchCharging = false,
        )
        assertEquals(command, RemoteCommand.fromJson(command.toJson()))
    }

    @Test fun watchBatteryRoundTrips() {
        val battery = WatchBattery(percent = 64, charging = true)
        assertEquals(battery, WatchBattery.fromJson(battery.toJson()))
    }

    @Test fun batteryPathsAreStable() {
        assertEquals("/remote/battery/request", Paths.BATTERY_REQUEST)
        assertEquals("/remote/battery", Paths.BATTERY)
    }
}
```

- [ ] **Step 2: Run the tests and verify they fail**

Run:
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat :phoneApp:testDebugUnitTest --tests "*ProtocolTest*" --no-daemon --console=plain
```
Expected: compilation fails with unresolved `WatchBattery`, new fields and paths.

- [ ] **Step 3: Add the protocol fields**

In `Protocol.kt`:
- Add `BATTERY_REQUEST = "/remote/battery/request"` and `BATTERY = "/remote/battery"` to `Paths`.
- Add the new `StepType` constants exactly as named in the spec.
- Add `x`, `y`, `selector`, `action` to `RoutineStep`; write them in `toJson` only when non-null and read them in `fromJson` with `optInt`/`optString`.
- Add `batteryPercent`, `batteryCharging`, `secureLock`, `recording`, `recordedSteps` to `PhoneStatus` with the defaults from the spec. Use JSON keys `battery`, `charging`, `secureLock`, `recording`, `recordedSteps`.
- Add `watchBatteryPercent`, `watchCharging` to `RemoteCommand`; use JSON keys `battery` and `charging`, and omit them when null.
- Add `data class WatchBattery(val percent: Int, val charging: Boolean)` with `toJson()` and `fromJson(raw: String?): WatchBattery?`. Use JSON keys `percent` and `charging`. Clamp percent to `0..100`.

- [ ] **Step 4: Run the tests and verify they pass**

Run the command from Step 2. Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: Build the shared module**

Run:
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat :shared:assembleDebug --no-daemon --console=plain
```
Expected: `BUILD SUCCESSFUL`.

---

### Task 2: Node selector value object

**Files:**
- Create: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/NodeSelector.kt`
- Test: `phoneApp/src/test/java/com/pieceofsheit/watchremote/phone/NodeSelectorTest.kt`

**Interfaces:**
- Consumes: `org.json.JSONObject`.
- Produces: `data class NodeSelector(val viewId: String? = null, val text: String? = null, val desc: String? = null, val cls: String? = null, val pkg: String? = null)` with `toJson(): String` and `fromJson(raw: String?): NodeSelector?`. Used by `Recorder` and `AccessibilityController`.

- [ ] **Step 1: Write the failing test**

```kotlin
class NodeSelectorTest {
    @Test fun roundTripsAllFields() {
        val selector = NodeSelector(
            viewId = "com.app:id/send",
            text = "Send",
            desc = "Send message",
            cls = "android.widget.Button",
            pkg = "com.app",
        )
        assertEquals(selector, NodeSelector.fromJson(selector.toJson()))
    }

    @Test fun blankAndMalformedJsonReturnNull() {
        assertNull(NodeSelector.fromJson(null))
        assertNull(NodeSelector.fromJson(""))
        assertNull(NodeSelector.fromJson("not json"))
    }

    @Test fun blankFieldsBecomeNull() {
        val selector = NodeSelector.fromJson("""{"text":"","viewId":"  "}""")
        assertEquals(NodeSelector(), selector)
    }
}
```

- [ ] **Step 2: Run the test and verify it fails**

Run:
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat :phoneApp:testDebugUnitTest --tests "*NodeSelectorTest*" --no-daemon --console=plain
```
Expected: unresolved `NodeSelector`.

- [ ] **Step 3: Implement `NodeSelector`**

Use `JSONObject`; write only non-blank fields. `fromJson` returns null for blank/malformed input and maps blank strings to null. Add `fun matches(node: AccessibilityNodeInfo): Int` only if needed later; keep the value object pure for now.

- [ ] **Step 4: Run the test and verify it passes**

Run the command from Step 2. Expected: `BUILD SUCCESSFUL`.

---

### Task 3: Recorder pure helpers

**Files:**
- Create: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/RecorderSupport.kt`
- Test: `phoneApp/src/test/java/com/pieceofsheit/watchremote/phone/RecorderSupportTest.kt`

**Interfaces:**
- Consumes: `RoutineStep`, `StepType`, `NodeSelector`.
- Produces:
  - `RecorderTiming.delayFor(elapsedMs: Long): Int?`
  - `RecorderMerge.shouldMergeScroll(previous: RoutineStep?, previousAtMs: Long, nowMs: Long, selector: String): Boolean`
  - `RecorderMerge.shouldMergeText(previous: RoutineStep?, previousAtMs: Long, nowMs: Long, selector: String): Boolean`
  - `RecorderFilter.isIgnoredPackage(pkg: String?, ownPackage: String, imePackages: Set<String>, homePackage: String?): Boolean`
  - `RecorderFilter.isPasswordInput(className: String?, isPassword: Boolean): Boolean`
  - `RecorderState.start(): Boolean`, `stop(): Boolean`, `isRecording: Boolean`.

- [ ] **Step 1: Write the failing tests**

```kotlin
class RecorderSupportTest {
    @Test fun shortPausesAreDroppedAndLongPausesClamp() {
        assertNull(RecorderTiming.delayFor(149))
        assertEquals(150, RecorderTiming.delayFor(150))
        assertEquals(10_000, RecorderTiming.delayFor(60_000))
    }

    @Test fun repeatedScrollsMergeInsideTheWindow() {
        val previous = RoutineStep(StepType.ACCESSIBILITY_SCROLL_FORWARD, selector = "a")
        assertTrue(RecorderMerge.shouldMergeScroll(previous, 1_000, 1_399, "a"))
        assertFalse(RecorderMerge.shouldMergeScroll(previous, 1_000, 1_401, "a"))
        assertFalse(RecorderMerge.shouldMergeScroll(previous, 1_000, 1_200, "b"))
    }

    @Test fun textChangesMergeInsideTheWindow() {
        val previous = RoutineStep(StepType.ACCESSIBILITY_SET_TEXT, selector = "a")
        assertTrue(RecorderMerge.shouldMergeText(previous, 1_000, 1_699, "a"))
        assertFalse(RecorderMerge.shouldMergeText(previous, 1_000, 1_701, "a"))
    }

    @Test fun ownAppImeAndLauncherAreIgnored() {
        assertTrue(RecorderFilter.isIgnoredPackage("com.pieceofsheit.watchremote", "com.pieceofsheit.watchremote", emptySet(), "com.launcher"))
        assertTrue(RecorderFilter.isIgnoredPackage("com.ime", "com.pieceofsheit.watchremote", setOf("com.ime"), "com.launcher"))
        assertTrue(RecorderFilter.isIgnoredPackage("com.launcher", "com.pieceofsheit.watchremote", emptySet(), "com.launcher"))
        assertFalse(RecorderFilter.isIgnoredPackage("com.app", "com.pieceofsheit.watchremote", emptySet(), "com.launcher"))
    }

    @Test fun passwordFieldsAreRejected() {
        assertTrue(RecorderFilter.isPasswordInput("android.widget.EditText", true))
        assertFalse(RecorderFilter.isPasswordInput("android.widget.EditText", false))
        assertTrue(RecorderFilter.isPasswordInput("com.app.PasswordEditText", false))
        assertFalse(RecorderFilter.isPasswordInput("android.widget.Button", false))
    }

    @Test fun startingTwiceKeepsTheRecording() {
        val state = RecorderState()
        assertTrue(state.start())
        assertFalse(state.start())
        assertTrue(state.isRecording)
        assertTrue(state.stop())
        assertFalse(state.stop())
    }
}
```

- [ ] **Step 2: Run the tests and verify they fail**

Run:
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat :phoneApp:testDebugUnitTest --tests "*RecorderSupportTest*" --no-daemon --console=plain
```
Expected: unresolved helpers.

- [ ] **Step 3: Implement the helpers**

- `RecorderTiming`: `MIN_DELAY_MS = 150`, `MAX_DELAY_MS = 10_000`; return null below min, else `coerceIn`.
- `RecorderMerge`: scroll window 400 ms, text window 700 ms; merge only when the previous step has the same `StepType` and the same selector string.
- `RecorderFilter`: ignore null/blank package, the own package, any IME package, and the home package. `isPasswordInput` returns true when the node is marked as a password or the class name contains `Password`.
- `RecorderState`: a simple boolean guard used by `Recorder` so `start()` is idempotent.

- [ ] **Step 4: Run the tests and verify they pass**

Run the command from Step 2. Expected: `BUILD SUCCESSFUL`.

---

### Task 4: Routine templates

**Files:**
- Create: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/RoutineTemplates.kt`
- Test: `phoneApp/src/test/java/com/pieceofsheit/watchremote/phone/RoutineTemplatesTest.kt`

**Interfaces:**
- Consumes: `RoutineStep`, `StepType`.
- Produces: `data class RoutineTemplate(val key: String, val name: String, val description: String, val steps: List<RoutineStep>)` and `RoutineTemplates.all: List<RoutineTemplate>`.

- [ ] **Step 1: Write the failing tests**

```kotlin
class RoutineTemplatesTest {
    @Test fun hasThreeTemplates() {
        assertEquals(listOf("sos", "hide", "find-phone"), RoutineTemplates.all.map { it.key })
    }

    @Test fun sosRingsBeforeFlashlight() {
        val types = RoutineTemplates.all.first { it.key == "sos" }.steps.map { it.type }
        assertEquals(
            listOf(
                StepType.VOLUME_SET,
                StepType.RINGER_NORMAL,
                StepType.FIND_PHONE_START,
                StepType.FLASHLIGHT_ON,
            ),
            types,
        )
        assertEquals(100, RoutineTemplates.all.first { it.key == "sos" }.steps[0].value)
    }

    @Test fun hideMutesBeforePermissionSteps() {
        val types = RoutineTemplates.all.first { it.key == "hide" }.steps.map { it.type }
        assertEquals(StepType.VOLUME_MUTE, types.first())
        assertEquals(StepType.RINGER_SILENT, types[1])
        assertEquals(StepType.BRIGHTNESS_SET, types[3])
        assertEquals(5, RoutineTemplates.all.first { it.key == "hide" }.steps[3].value)
    }

    @Test fun findPhoneRingsAtFullVolume() {
        val steps = RoutineTemplates.all.first { it.key == "find-phone" }.steps
        assertEquals(StepType.VOLUME_SET, steps[0].type)
        assertEquals(100, steps[0].value)
        assertEquals(StepType.RINGER_NORMAL, steps[1].type)
        assertEquals(StepType.FIND_PHONE_START, steps[2].type)
    }
}
```

- [ ] **Step 2: Run the tests and verify they fail**

Run:
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat :phoneApp:testDebugUnitTest --tests "*RoutineTemplatesTest*" --no-daemon --console=plain
```
Expected: unresolved `RoutineTemplates`.

- [ ] **Step 3: Implement the templates**

Create the three templates exactly as ordered in the tests. Names: `SOS`, `Hide`, `Can't Find My Phone`. Descriptions are one line each and explain the critical action.

- [ ] **Step 4: Run the tests and verify they pass**

Run the command from Step 2. Expected: `BUILD SUCCESSFUL`.

---

### Task 5: Accessibility service, access check, and lock action

**Files:**
- Create: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/RemoteAccessibilityService.kt`
- Create: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/AccessibilityAccess.kt`
- Create: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/AccessibilityController.kt`
- Create: `phoneApp/src/main/res/xml/accessibility_service_config.xml`
- Modify: `phoneApp/src/main/AndroidManifest.xml`
- Modify: `phoneApp/src/main/res/values/strings.xml`

**Interfaces:**
- Consumes: `AccessibilityService`, `AccessibilityManager`, `Settings`.
- Produces:
  - `RemoteAccessibilityService.instance: RemoteAccessibilityService?`
  - `AccessibilityAccess.isEnabled(context: Context): Boolean`
  - `AccessibilityAccess.openSettings(context: Context)`
  - `AccessibilityController.isReady(): Boolean`
  - `AccessibilityController.lockScreen(): Boolean`

- [ ] **Step 1: Add the service config**

`accessibility_service_config.xml` sets `accessibilityEventTypes` to view clicked, long clicked, text changed, scrolled, and window state changed; `accessibilityFeedbackType="feedbackGeneric"`; `notificationTimeout="100"`; `canRetrieveWindowContent="true"`; `canPerformGestures="true"`; `accessibilityFlags="flagReportViewIds"`; `description="@string/accessibility_description"`; `isAccessibilityTool="false"`.

- [ ] **Step 2: Add the service and permission row support**

- `RemoteAccessibilityService` extends `AccessibilityService`; set/clear `instance` in `onServiceConnected`/`onDestroy`; leave `onAccessibilityEvent` empty for Task 7; `onInterrupt` is empty.
- `AccessibilityAccess.isEnabled` checks `AccessibilityManager.getEnabledAccessibilityServiceList(FEEDBACK_ALL_MASK)` for the service package/class.
- `AccessibilityAccess.openSettings` starts `Settings.ACTION_ACCESSIBILITY_SETTINGS` with `FLAG_ACTIVITY_NEW_TASK`.
- `AccessibilityController.isReady` returns `instance != null`.
- `AccessibilityController.lockScreen` calls `performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)` on API 28+, returns false below 28 or when not ready.
- Manifest: declare the service with `android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE"`, `android:exported="true"`, the `android.accessibilityservice.AccessibilityService` intent filter, and the `android.accessibilityservice` meta-data.
- Strings: add `accessibility_description` explaining recording, replay and lock, and that data stays on the device.

- [ ] **Step 3: Build and verify the service is declared**

Run:
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat :phoneApp:assembleDebug --no-daemon --console=plain
```
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 4: Manual check**

Install the debug APK on the test phone, open **Settings → Accessibility**, and confirm **Watch Remote** appears. Do not enable it yet if the recorder is not built.

---

### Task 6: Playback, lock/unlock executor, and editor entries

**Files:**
- Modify: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/AccessibilityController.kt`
- Create: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/PlaybackPolicy.kt`
- Create: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/PhoneWakeController.kt`
- Create: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/UnlockActivity.kt`
- Modify: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/PhoneCommandExecutor.kt`
- Modify: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/RoutineText.kt`
- Modify: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/RoutineEditorActivity.kt`
- Modify: `phoneApp/src/main/AndroidManifest.xml`
- Modify: `phoneApp/src/main/res/values/themes.xml`
- Test: `phoneApp/src/test/java/com/pieceofsheit/watchremote/phone/PlaybackPolicyTest.kt`

**Interfaces:**
- Consumes: `NodeSelector`, `RoutineStep`, `StepType`, `StepResult`, `AccessibilityController`.
- Produces:
  - `AccessibilityController.click(step): StepResult`, `longClick(step)`, `setText(step)`, `scroll(step, forward: Boolean)`.
  - `PlaybackPolicy.secureLockMessage(secure: Boolean): String?`
  - `PhoneWakeController.wake(context)`, `isSecure(context)`, `dismissKeyguard(context): Boolean`.
  - `PhoneCommandExecutor.executeStep(step: RoutineStep): StepResult` overload used by `runRoutine`; the existing `executeStep(type, value, text)` stays for watch commands and phone buttons.
  - `PhoneCommandExecutor` handles the new step types.
  - `RoutineText.describe` handles the new step types.
  - `RoutineEditorActivity` "Phone control" category with Lock, Wake, Unlock.

- [ ] **Step 1: Write the failing secure-lock policy test**

```kotlin
class PlaybackPolicyTest {
    @Test fun secureLockStopsPlaybackWithAMessage() {
        assertEquals(
            "Phone has a secure lock. Unlock it on the phone.",
            PlaybackPolicy.secureLockMessage(true),
        )
        assertNull(PlaybackPolicy.secureLockMessage(false))
    }
}
```

- [ ] **Step 2: Run the test and verify it fails**

Run:
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat :phoneApp:testDebugUnitTest --tests "*PlaybackPolicyTest*" --no-daemon --console=plain
```
Expected: unresolved `PlaybackPolicy`.

- [ ] **Step 3: Implement playback and lock**

- `PlaybackPolicy.secureLockMessage` returns the exact message for `true`, null for `false`.
- `AccessibilityController` finds nodes by `NodeSelector` in this order: view id, text, description, class + package. Click/long click/text/scroll use the node action first, then gesture fallback. Use relative `x/y` scaled to the current display for the fallback. Never set text into a password node.
- `PhoneWakeController` acquires a short `SCREEN_BRIGHT_WAKE_LOCK or ACQUIRE_CAUSES_WAKEUP`, and uses `KeyguardManager.isKeyguardSecure` for the secure check.
- `UnlockActivity` is transparent, `noHistory`, excluded from recents, `setShowWhenLocked(true)`, `setTurnScreenOn(true)`, calls `requestDismissKeyguard`, and finishes after 800 ms. Add the transparent theme in `themes.xml` and the activity to the manifest.
- `PhoneCommandExecutor`:
  - `ACCESSIBILITY_CLICK`, `ACCESSIBILITY_LONG_CLICK`, `ACCESSIBILITY_SET_TEXT`, `ACCESSIBILITY_SCROLL_FORWARD`, `ACCESSIBILITY_SCROLL_BACKWARD` → `AccessibilityController`, with a clear "Enable Accessibility on the phone" failure when not ready.
  - `LOCK_PHONE` → `AccessibilityController.lockScreen()`.
  - `WAKE_PHONE` → `PhoneWakeController.wake` only. It never dismisses the keyguard, so it works without accessibility.
  - `UNLOCK_PHONE` → secure check first; secure returns the policy message. If accessibility is not ready, return "Enable Accessibility on the phone". Otherwise `PhoneWakeController.dismissKeyguard`.
  - `runRoutine` calls `executeStep(step)` for each step so selector/x/y/action reach the controller. It calls `PhoneWakeController.wake` before the first accessibility step. Secure stops with the policy message. When not secure, it dismisses the keyguard once; if accessibility is not ready, it stops with "Enable Accessibility on the phone".
- `RoutineText` describes recorded taps as "Tap <text or class>" and text as "Type <text>", scrolls as "Scroll up/down", lock/wake/unlock with plain labels.
- `RoutineEditorActivity` adds a "Phone control" category with Lock phone, Wake phone, Unlock phone.

- [ ] **Step 4: Run the tests and verify they pass**

Run:
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat :phoneApp:testDebugUnitTest --no-daemon --console=plain
```
Expected: all unit tests pass.

- [ ] **Step 5: Build the phone app**

Run:
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat :phoneApp:assembleDebug --no-daemon --console=plain
```
Expected: `BUILD SUCCESSFUL`.

---

### Task 7: Recorder, notification, and watch start/stop commands

**Files:**
- Create: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/Recorder.kt`
- Create: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/RecorderStopReceiver.kt`
- Modify: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/RemoteAccessibilityService.kt`
- Modify: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/PhoneWearListenerService.kt`
- Modify: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/PhoneStatusProvider.kt`
- Modify: `phoneApp/src/main/AndroidManifest.xml`
- Modify: `phoneApp/src/main/res/values/strings.xml`

**Interfaces:**
- Consumes: `RecorderSupport` helpers, `NodeSelector`, `RoutineStore`, `WearSync`, `AppScope`.
- Produces:
  - `Recorder.isRecording: Boolean`
  - `Recorder.stepCount: Int`
  - `Recorder.start(context): Boolean`
  - `Recorder.stopAndSave(context): Routine?`
  - `Recorder.onAccessibilityEvent(context: Context, event: AccessibilityEvent)`
  - `RecorderStopReceiver` for the notification action.
  - `PhoneStatusProvider` reports `recording` and `recordedSteps`.

- [ ] **Step 1: Implement the recorder**

`Recorder` uses `RecorderState`, `RecorderTiming`, `RecorderMerge`, and `RecorderFilter`. Read the foreground package from `RemoteAccessibilityService.instance?.rootInActiveWindow?.packageName`. Build the IME package set from `InputMethodManager.enabledInputMethodList`, and the home package from the activity that resolves `Intent.CATEGORY_HOME`.

- `start(context)`: if already recording return false; if accessibility is not ready return false without clearing anything. Otherwise clear steps, set state, record the current foreground app as `OPEN_APP` when it has a launcher intent, show an ongoing notification.
- `stopAndSave(context)`: stop, cancel the notification, return null for an empty recording, otherwise save `Routine(UUID, "Recorded HH:mm", steps, 1)` through `RoutineStore`, push routines on `AppScope`, and return it.
- `onAccessibilityEvent`:
  - Ignore events from the own package, the current IME, the launcher, system UI, and password nodes.
  - `TYPE_VIEW_CLICKED` → `ACCESSIBILITY_CLICK`; `TYPE_VIEW_LONG_CLICKED` → `ACCESSIBILITY_LONG_CLICK`.
  - `TYPE_VIEW_TEXT_CHANGED` → `ACCESSIBILITY_SET_TEXT`, merge within 700 ms.
  - `TYPE_VIEW_SCROLLED` → forward/backward from `getScrollDelta()` on API 28+, merge within 400 ms.
  - `TYPE_WINDOW_STATE_CHANGED` → `OPEN_APP` when the package changes and has a launcher intent.
  - Add `DELAY` for elapsed time before each step, except the first.
  - Store the node selector and relative x/y.
- Notification: channel `recording`, ongoing, title "Recording routine", text with step count, Stop action to `RecorderStopReceiver`. Add a note that force-stopping the app loses the recording.
- `RecorderStopReceiver` calls `Recorder.stopAndSave` and shows a toast/notification.
- `RemoteAccessibilityService.onAccessibilityEvent` forwards to `Recorder.onAccessibilityEvent(this, event)`.
- Manifest: register `RecorderStopReceiver` with `android:exported="false"`.

- [ ] **Step 2: Wire watch start/stop and status**

- `PhoneWearListenerService` handles `START_RECORD` and `STOP_RECORD`:
  - START: `Recorder.start(context)`; status message "Recording", "Already recording", or "Enable Accessibility on the phone".
  - STOP: `Recorder.stopAndSave(context)`; push routines; status message "Saved <name>" or "Nothing recorded".
  - Always send status immediately after the command.
- `PhoneStatusProvider` adds `recording = Recorder.isRecording` and `recordedSteps = Recorder.stepCount`.

- [ ] **Step 3: Build and run unit tests**

Run:
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat :phoneApp:testDebugUnitTest :phoneApp:assembleDebug --no-daemon --console=plain
```
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 4: Manual recorder check**

Enable the accessibility service, start recording from the phone, tap a button and type in a normal app, stop from the notification, and confirm a routine appears in the list and on the watch. Confirm a password field is not recorded.

---

### Task 8: Two-way battery

**Files:**
- Create: `wearApp/src/main/java/com/pieceofsheit/watchremote/wear/WatchBatteryReader.kt`
- Create: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/WatchBatteryStore.kt`
- Create: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/WatchBatteryAge.kt`
- Modify: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/PhoneStatusProvider.kt`
- Modify: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/PhoneWearListenerService.kt`
- Modify: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/WearSync.kt`
- Modify: `wearApp/src/main/java/com/pieceofsheit/watchremote/wear/WatchRemoteClient.kt`
- Modify: `wearApp/src/main/java/com/pieceofsheit/watchremote/wear/WatchMessageService.kt`
- Test: `phoneApp/src/test/java/com/pieceofsheit/watchremote/phone/WatchBatteryAgeTest.kt`

**Interfaces:**
- Consumes: `WatchBattery`, `Paths.BATTERY_REQUEST`, `Paths.BATTERY`, `RemoteCommand`.
- Produces:
  - `WatchBatteryReader.read(context): WatchBattery?`
  - `WatchBatteryStore.Entry(percent, charging, atMs)`
  - `WatchBatteryStore.update(context, battery)`
  - `WatchBatteryStore.current(context): Entry?`
  - `WatchBatteryAge.label(ageMs: Long): String`
  - `WearSync.requestWatchBattery(context)`
  - `WatchRemoteClient.sendBattery(context, nodeId, battery)`
  - `PhoneStatusProvider` fills phone battery and secure lock.
  - `WatchMessageService` replies to `BATTERY_REQUEST`.

- [ ] **Step 1: Write the failing battery-age test**

```kotlin
class WatchBatteryAgeTest {
    @Test fun recentBatteryLooksLive() {
        assertEquals("just now", WatchBatteryAge.label(0))
        assertEquals("just now", WatchBatteryAge.label(29 * 60_000L))
    }

    @Test fun staleBatteryIsLabelled() {
        assertEquals("last seen 2h ago", WatchBatteryAge.label(2 * 60 * 60_000L))
    }
}
```

- [ ] **Step 2: Run the test and verify it fails**

Run:
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat :phoneApp:testDebugUnitTest --tests "*WatchBatteryAgeTest*" --no-daemon --console=plain
```
Expected: unresolved `WatchBatteryAge`.

- [ ] **Step 3: Implement battery**

- `WatchBatteryReader.read` reads the sticky `ACTION_BATTERY_CHANGED` intent; return null when level is invalid; clamp to `0..100`; charging is `EXTRA_STATUS` charging or full.
- `WatchBatteryAge.label` returns "just now" under 30 minutes, "last seen <n>m ago" under 60 minutes, and "last seen <n>h ago" after.
- `WatchBatteryStore` stores percent, charging, and `System.currentTimeMillis()` in SharedPreferences; expose a `StateFlow<Entry?>` and `current`.
- `PhoneStatusProvider` adds `batteryPercent`, `batteryCharging`, `secureLock` from `BatteryManager` and `KeyguardManager`.
- `WatchRemoteClient.send` attaches `WatchBatteryReader.read(context)` to every `RemoteCommand`.
- `WatchMessageService` handles `Paths.BATTERY_REQUEST` and replies on `Paths.BATTERY` to `event.sourceNodeId`.
- `PhoneWearListenerService` dispatches on `event.path` before parsing a `RemoteCommand`: `Paths.BATTERY` parses `WatchBattery` and updates `WatchBatteryStore`, then returns; all other paths keep the current command flow. It also updates the store from `command.watchBatteryPercent`/`watchCharging` on every command.
- `WearSync.requestWatchBattery` sends an empty `BATTERY_REQUEST` to all watches.
- `WatchRemoteClient.sendBattery` sends the `WatchBattery` JSON to a node.

- [ ] **Step 4: Run tests and build**

Run:
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat :phoneApp:testDebugUnitTest :phoneApp:assembleDebug :wearApp:assembleDebug --no-daemon --console=plain
```
Expected: `BUILD SUCCESSFUL`.

---

### Task 9: Phone UI — accessibility, templates, record, battery, lock

**Files:**
- Modify: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/MainActivity.kt`
- Modify: `phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/PhoneUi.kt` only if a helper is missing
- Create: `phoneApp/src/main/res/drawable/ic_lock.xml`
- Create: `phoneApp/src/main/res/drawable/ic_unlock.xml`
- Create: `phoneApp/src/main/res/drawable/ic_record.xml`
- Create: `phoneApp/src/main/res/drawable/ic_stop_record.xml`

**Interfaces:**
- Consumes: `AccessibilityAccess`, `Recorder`, `RoutineTemplates`, `WatchBatteryStore`, `WatchBatteryAge`, `WearSync`, `StepType`.
- Produces: no public API; UI only.

- [ ] **Step 1: Add the accessibility permission row**

Add fields `accessibilityStatus` and `accessibilityButton`. In `permissionsCard`, add a row titled "Accessibility", description "Required for recording, replay and locking.", action "Open" → `AccessibilityAccess.openSettings(this)`. In `refreshPermissionUi`, call `updateRow(..., AccessibilityAccess.isEnabled(this), "Open")`.

- [ ] **Step 2: Add lock/unlock tiles**

Add a `tileRow` with `tileButton(R.drawable.ic_lock, "Lock") { runStep(StepType.LOCK_PHONE) }` and `tileButton(R.drawable.ic_unlock, "Unlock") { runStep(StepType.UNLOCK_PHONE) }` to `quickControlsCard`.

- [ ] **Step 3: Add templates**

Add `content.addView(sectionTitle("Templates"))` and `content.addView(templatesCard())` before the Routines header. `templatesCard` renders each `RoutineTemplates.all` row with name, description and an Add button. `addTemplate(template)` creates `Routine(UUID.randomUUID().toString(), template.name, template.steps, 1)`, saves with `RoutineStore`, pushes on `AppScope`, refreshes routines, and toasts "Added <name>".

- [ ] **Step 4: Add the record card**

Add a `recordCard()` above the routine list: status text, a recording dot, and a primary button. `refreshRecordUi()` sets "Record a routine" or "Stop & save (N steps)" and calls `Recorder.start(this)` or `Recorder.stopAndSave(this)`; if start returns false, toast "Enable Accessibility on the phone". On stop, toast the saved routine name and refresh routines. Call `refreshRecordUi()` in `onResume` and after each toggle.

- [ ] **Step 5: Add watch battery to the connection card**

Add `watchBatteryText` under the watch detail. In `refreshWatchStatus`, read `WatchBatteryStore.current(this)` and show `"Watch battery ${percent}%${if (charging) " (charging)" else ""} · ${WatchBatteryAge.label(age)}"` or "Watch battery unknown". In `onResume`, call `AppScope.scope.launch { WearSync.requestWatchBattery(applicationContext) }`.

- [ ] **Step 6: Build and screenshot**

Run:
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat :phoneApp:assembleDebug --no-daemon --console=plain
```
Expected: `BUILD SUCCESSFUL`. Install and screenshot the phone home and routine editor; check that nothing overlaps and the new sections fit.

---

### Task 10: Watch UI — phone battery, record, lock/unlock

**Files:**
- Modify: `wearApp/src/main/java/com/pieceofsheit/watchremote/wear/MainActivity.kt`

**Interfaces:**
- Consumes: `PhoneStatus.batteryPercent`, `batteryCharging`, `recording`, `recordedSteps`, `StepType.START_RECORD`, `STOP_RECORD`, `LOCK_PHONE`, `UNLOCK_PHONE`.
- Produces: UI only.

- [ ] **Step 1: Add the phone battery line**

After `StatusChip`, add a `Text` item: `"Phone battery ${status.batteryPercent}%${if (status.batteryCharging) " · charging" else ""}"` when `batteryPercent >= 0`, else "Phone battery unknown". Use `MaterialTheme.typography.caption2`.

- [ ] **Step 2: Add the record section**

Add a "Record" section with one `CompactChip`:
- label `"Stop recording (${status.recordedSteps})"` when `status.recording`, else `"Record routine"`.
- onClick sends `StepType.STOP_RECORD` or `START_RECORD`.
- Use primary colors while recording.

- [ ] **Step 3: Add lock/unlock chips**

In the "Phone" section, after the flashlight and ring rows, add a `Row` with two `CompactChip`s: "Lock" → `LOCK_PHONE`, "Unlock" → `UNLOCK_PHONE`, each weight 1.

- [ ] **Step 4: Build the release APK and measure**

Run:
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat :wearApp:assembleRelease --no-daemon --console=plain
```
Expected: `BUILD SUCCESSFUL`. Install on the watch and scroll; the release build must stay smooth (median frame time near 14 ms, not 129 ms).

---

### Task 11: Full verification, release install, README

**Files:**
- Modify: `README.md`

**Interfaces:**
- Consumes: everything above.
- Produces: shippable release APKs and docs.

- [ ] **Step 1: Run all unit tests**

Run:
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat :phoneApp:testDebugUnitTest --no-daemon --console=plain
```
Expected: all tests pass.

- [ ] **Step 2: Build release APKs**

Run:
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"; .\gradlew.bat :phoneApp:assembleRelease :wearApp:assembleRelease --no-daemon --console=plain
```
Expected: `BUILD SUCCESSFUL`; APKs at `phoneApp/build/outputs/apk/release/phoneApp-release.apk` and `wearApp/build/outputs/apk/release/wearApp-release.apk`.

- [ ] **Step 3: Install and run the manual checklist**

With both devices connected:
```powershell
adb -s PHONE install -r phoneApp\build\outputs\apk\release\phoneApp-release.apk
adb -s WATCH install -r wearApp\build\outputs\apk\release\wearApp-release.apk
```

Check:
- Accessibility service appears and can be enabled.
- Record a tap and text in a normal app; stop; routine appears on watch and replays.
- Password field is not recorded.
- SOS, Hide, Can't Find My Phone can be added and run.
- Watch shows phone battery; phone shows watch battery and a last-seen age.
- Lock works; swipe-only unlock works; secure lock shows the message.
- Record twice does not wipe the first recording.
- Watch scrolling remains smooth.

- [ ] **Step 4: Update README**

Add sections:
- **Recording routines**: enable accessibility, record, stop, where the routine appears, limitations (games/canvas, secure lock, process kill).
- **Templates**: how to add and run.
- **Battery**: both directions and last-seen age.
- **Lock/unlock**: lock works; unlock only for swipe-only; secure lock cannot be bypassed; no PIN stored.
- **Release builds**: why release, and that `connect-both.ps1` installs release APKs.

- [ ] **Step 5: Final build check**

Run the release build command from Step 2 one more time and confirm both APKs are newer than the source files.
