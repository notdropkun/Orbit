# Orbit UX and Architecture Pass — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking. Do not edit source until the plan is reviewed, the execution method is chosen, and the approval gates below are signed off.

**Goal:** Finish the Orbit UX and architecture pass across watch, phone, TV, and PC: clean watch icons/text and an always-four-wedge hub, consistent device names with local rename, a clearer phone companion and PC UI, elevated approved Watch Actions including full watch mute, shared music storage for watch audio, Touchpad removal, separate PC/TV Air Mouse calibration stores, clearer APK/Send flows, and lower idle battery/network wakeups.

**Architecture:** Shared pure Kotlin helpers (`DeviceNames`, `PowerPolicy`, `WatchMutePolicy`, `BeamStorageRules`) hold logic testable without Android or Robolectric. Existing BLE, LAN, TV, and Wear Data Layer protocols gain only optional backward-compatible name fields and new fixed allowlisted Watch Action constants; no new transport is introduced. Watch identity is stored locally and propagated through existing pairing/heartbeat/status payloads. The hub is always four wedges; TV discovery runs only on the TV screen. Watch audio is published to MediaStore (`Music/Orbit`) with private-storage fallback and a dual local/URI resolver; APK/image/text/file storage stays private. PC and TV calibration use separate preference stores and keys with a one-time copy migration. Phone gets three bottom tabs (Home/Send/Settings); PC and watch Watch Action cards are simplified and use full mute.

**Tech Stack:** Kotlin 2.3.20, AGP 9.5.3, Gradle 9.6.0, compileSdk/targetSdk 37, Wear Compose Material 2, Android Views + Material 3, Wear Tiles 1.6.2, JUnit 4, C# .NET 8 WPF (`net8.0-windows10.0.19041.0`), xUnit. Wear `minSdk` is 30, so MediaStore API 29+ is available on supported watches. Shared/phone `minSdk` 26 does not add a supported watch runtime below 30.

**Spec:** `docs/PROJECT_CONTEXT.md`, `docs/HANDOFF.md`, `WatchRemote/docs/superpowers/specs/2026-12-02-computer-control-design.md`, and the user's 2026-12-21 UX/architecture pass request. Constants, protocol fields, file paths and symbols below were verified against the working tree on 2026-12-22.

**Reference inputs:** `AGENTS.md` and `docs/RECOVERY.md` constraints; existing plan style in `WatchRemote/docs/superpowers/plans/2026-12-02-orbit.md`; loaded skills `writing-plans`, `orbit-project-engineer`, `orbit-wear-experience`, `orbit-air-mouse`, `orbit-ble-connectivity` (plus earlier `brainstorming`); Android documentation for MediaStore scoped storage/`MediaStore.Audio` (`IS_PENDING`, `RELATIVE_PATH`), `NotificationManager` DND policy access + `AudioManager` ringer modes, `PackageInstaller`/`REQUEST_INSTALL_PACKAGES`, Wear Compose Material 2; Microsoft Learn WPF and `Windows.Devices.Bluetooth` GATT APIs.

---

## Global Constraints

- No Git repository exists. Do not run `git init` or any Git command. Back up structural/risky edits under `Orbit-backups\orbit-<topic>-<timestamp>` before changing files, and say what changed.
- Keep `applicationId com.pieceofsheit.watchremote` on every Android app.
- Do not change signing keys, dependency pins (including test dependencies), or the build system without explicit approval. No Robolectric or new test frameworks; tests are pure JUnit 4 and xUnit.
- One-way control stays one-way with only the approved 4A Watch Action allowlist. No watch mirroring, arbitrary taps, or unlock. Phone is a relay only: no direct phone↔PC LAN and no phone `INTERNET` permission.
- No stored unlock secrets. No microphone audio to disk. Watch audio streams ADPCM in memory; the music player stores only user-sent audio files.
- Never print, log, or commit API keys, pairing tokens, or DPAPI blobs. The connection test uses a silent WAV.
- Keep Wear Compose Material 2 and release builds for the watch; TV is absolute Air Mouse (`MOUSE_ABS`) with LAN/TV fallback as today.
- Do not kill `Orbit.exe` by name. Ask before stopping or rebuilding a running exe.
- Every source change needs a build/test gate; record the command and result in `docs/PROGRESS.md` and `docs/TEST_REPORT.md`, and update `docs/HANDOFF.md` when the state changes.
- Hardware, BLE, sensor, microphone, tile, MediaStore/Samsung Music, and OEM claims stay unverified until tested on the real watch, PC, phone, and TV.
- No implementation begins before plan review and execution-method selection. Items in **Approval Gates** must be resolved before their task starts.

---

## Approval Gates (resolve before the named task)

| Gate | Decision needed | Proposed default | First task |
| --- | --- | --- | --- |
| G1 | Device name model and propagation | Canonical display name trimmed/collapsed/control-stripped to 24 code points; local rename on watch, phone, PC, TV; BLE wire name stays 16 UTF-8 bytes (code-point safe); full name rides optional trailing/JSON fields. `controllerId` stays stable so grants do not break. | Task 1, Task 4 |
| G2 | Hub wedge layout and unpaired TV behavior | Always four wedges: top-left PC, top-right Phone, bottom-right TV, bottom-left Settings; center ring = live link status, tap center opens Settings. Unpaired TV wedge is visible and dimmed, tap opens TV pairing; no background TV discovery on Hub or anywhere except `TvScreen`. Wedge labels use device names with 1-line ellipsis. | Task 6 |
| G3 | Full watch mute scope and permissions | Add `WATCH_MUTE` (`on`/`off`/`toggle`) plus wear permissions `MODIFY_AUDIO_SETTINGS` and `ACCESS_NOTIFICATION_POLICY`; DND `INTERRUPTION_FILTER_NONE` + silent ringer mode; restore prior state only if Orbit still owns the change. Keep `MUTE_CUES` for compatibility. Watch Actions stay on existing LAN (PC) and Data Layer (phone) transports; no BLE Watch Action transport. | Task 9 |
| G4 | `INSTALL_APK` Watch Action | Add fixed action `INSTALL_APK`; payload is a stored APK `StoredBeam.id`; validate `BeamPaths.isSafeId`, require `BeamKind.APK` + private stored APK file in `BeamRepository`, open the existing `PackageInstaller` consent flow; never silent-install. | Task 10 |
| G5 | Watch audio MediaStore behavior | New audio (`BeamKind.AUDIO`) publishes to `MediaStore.Audio` under `Music/Orbit` with `IS_PENDING`; fallback to private `filesDir/beam` when insert/publish fails. Existing private audio stays playable in place; no destructive migration unless explicitly approved. Deleting a watch item deletes the app-owned MediaStore row; non-audio stays private. | Task 11 |
| G6 | Touchpad removal and legacy route | Remove `OrbitScreen.Touchpad`, `TouchpadScreen.kt`, `TouchpadMath.kt`, `TouchpadMathTest.kt`; `QuickRoute.AirMouse` / `orbit://airmouse` maps to PC Air Mouse (`AirMouseScreen(isTv=false)`); Windows screen chip becomes "Air Mouse" for that route. | Task 7 |
| G7 | Phone companion layout | Three bottom tabs Home/Send/Settings. Routines leave bottom nav: Home preview "All routines" opens a Routines sub-screen. Send tab keeps clear direct actions (Photos, Music, Note, File/APK) and removes the ambiguous "More" dialog. Settings gains phone name rename. | Task 12 |
| G8 | PC/TV calibration separation | Separate stores: PC wrist in `orbit_calibration_pc` (`wrist_*`), TV absolute in `orbit_calibration_tv` (`pointer_*`), each with its own dwell key; one-time copy migration from `orbit_settings`; legacy keys kept for rollback. PC 3-pose / TV 5-pose wizards unchanged. | Task 8 |
| G9 | Battery/connectivity thresholds | Heartbeat interval 4 s; watch-side server/TCP timeouts stay 16 s (PC BLE timeout 20 s); reconnect backoff 3→6→12→24→30 s for both Wi-Fi PC and TV; status polling only on Hub/Android with 25 s connected / 60 s disconnected (none on other screens); command queue sleeps until next due work instead of fixed 1.5 s wakeups. | Task 2, Task 14 |

---

## Review Focus (uncovered failure modes pinned to tests)

1. **UTF-8 truncation splits a code point or leaves a stale name after rename.** A 16-byte BLE name with emoji/CJK must not split a character or produce mojibake; legacy peers must still parse the first fixed bytes. Pinned to `DeviceNamesTest` (Task 1), `PcProtocolTest` (Task 4), and `BleProtocolTests` (Task 4).
2. **Hub hit geometry/accessibility drifts from the four-wedge drawing, or TV discovery starts in the background again.** Wedge taps must hit the drawn wedge for every size and TV must not start discovery outside `TvScreen`. Pinned to `HubHitTestTest` (Task 6) and `QuickRouteTest`/route-check test (Task 7) plus a static check that `startDiscovery` is called only from `TvScreen`.
3. **New optional fields break old peers or leak stale names.** Parsing payloads with no trailing name (old PC/phone/TV) must return the same values as today; names must update on pairing, heartbeat, and rename. Pinned to legacy-fixture tests in `PcProtocolTest`, `PcLanProtocolTest`, `TvProtocolTest`, `BleProtocolTests`, `ProtocolTest`, and `EcosystemProtocolTest` (Task 4).
4. **Full mute clobbers a user's pre-existing DND/silent state or fails to restore.** Orbit must record only what it changed and restore only if the system state still matches what Orbit applied; a user change while muted wins. Pinned to pure `WatchMutePolicyTest` (Task 9) and permission/action validation tests (Task 3).
5. **Calibration migration loses profiles or PC/TV still share keys; MediaStore insert failure breaks playback.** Moving stores must preserve active slots/profiles and keep each target isolated; audio with no URI (or failed publish) must still resolve to its private file, and deleting must not crash on a missing URI. Pinned to `CalibrationStoreKeysTest` (Task 8) and `BeamStorageRulesTest` (Task 11).

---

## Verification Gates

Run from `WatchRemote` unless noted. Baseline before this pass: shared 32, wear 108, phone 46, PC 48 = 234 tests passing.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest --console=plain
.\gradlew.bat :phoneApp:assembleRelease :wearApp:assembleRelease :tvApp:assembleRelease --console=plain
& 'C:\Program Files\dotnet\dotnet.exe' test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo
powershell -ExecutionPolicy Bypass -File .\pcApp\build-pc.ps1
```

After every task run the narrowest relevant test task, then the full gate before the final task. Expected counts shift as tests are added/removed; record exact numbers in `docs/TEST_REPORT.md`.

---

## File Map

**New files**

- `WatchRemote/shared/src/main/java/com/pieceofsheit/watchremote/shared/DeviceNames.kt` — display name normalization, BLE-safe truncation, optional UTF-8 trailing names.
- `WatchRemote/shared/src/main/java/com/pieceofsheit/watchremote/shared/PowerPolicy.kt` — heartbeat, reconnect backoff, poll interval, queue wake decisions, `LinkSurface`.
- `WatchRemote/shared/src/main/java/com/pieceofsheit/watchremote/shared/WatchMutePolicy.kt` — pure mute state/restore decisions.
- `WatchRemote/shared/src/main/java/com/pieceofsheit/watchremote/shared/BeamStorageRules.kt` — media-vs-private location choice, dual resolver metadata rules.
- `WatchRemote/shared/src/test/java/com/pieceofsheit/watchremote/shared/DeviceNamesTest.kt`, `PowerPolicyTest.kt`, `WatchMutePolicyTest.kt`, `BeamStorageRulesTest.kt`.
- `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/DeviceIdentity.kt` — watch name store and `WatchMuteController` (Android side) or split `WatchMuteController.kt`.
- `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/CalibrationStoreKeys.kt` — pure key/prefix/migration helpers for PC vs TV calibration.
- `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/BeamMediaStore.kt` — Android MediaStore insert/delete wrapper with private fallback.
- `WatchRemote/wearApp/src/test/java/com/pieceofsheit/watchremote/wear/CalibrationStoreKeysTest.kt`.
- `WatchRemote/phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/PhoneIdentity.kt` — phone name store.
- `WatchRemote/pcApp/OrbitPC/Config/DeviceNameRules.cs` + `OrbitPC.Tests/DeviceNameRulesTests.cs`.
- Watch/phone/TV screen files are edited in place; see tasks.

**Modified files (main)**

- Shared: `EcosystemProtocol.kt` (add `WATCH_MUTE`, `INSTALL_APK`, rules), `Protocol.kt` (`PhoneStatus.name`).
- Wear: `HubHitTest.kt`, `HubScreen.kt`, `OrbitApp.kt`, `MainActivity.kt`, `WindowsScreen.kt`, `QuickRoute.kt`, `QuickActionActivity.kt`, `OrbitSettingsScreen.kt`, `ActionsScreen.kt`, `WatchActionController.kt`, `AirMouse.kt`, `AirMouseScreen.kt`, `AirMouseCalibrationStore.kt`, `WristPointer.kt`, `BeamStore.kt`, `BeamFilesScreen.kt`, `BeamInstaller.kt`, `WatchMusicService.kt`, `WatchBeamSender.kt`, `WifiPcClient.kt`, `WifiTvClient.kt`, `BleServer.kt`, `PcProtocol.kt`, `PcStore.kt`, `PhoneStore.kt`, `WatchEcosystemPublisher.kt`, `WatchRepository.kt`, `OutgoingCommandQueue.kt`, `AndroidManifest.xml` (gated), `res/xml/beam_paths.xml`.
- Phone: `MainActivity.kt`, `PhoneStatusProvider.kt`, `WatchActionSender.kt`, `WatchActionSenderTest.kt` (existing), `WearSync.kt`, `MainActivity` UI helpers in `PhoneUi.kt` only if needed.
- TV: `TvStore.kt`, `TvServer.kt`, `TvHomeScreen.kt`, `TvActivity.kt` (pass rename callbacks/tvName).
- PC: `Ble/BleProtocol.cs`, `Ble/BleClient.cs`, `Ble/PairingService.cs`, `Lan/LanProtocol.cs`, `Lan/LanServer.cs`, `Lan/LanStore.cs`, `Config/ConfigStore.cs`, `MainWindow.xaml`, `MainWindow.xaml.cs`, `MainWindow` watch action card; tests under `OrbitPC.Tests/`.
- Deleted: `wearApp/.../wear/TouchpadScreen.kt`, `TouchpadMath.kt`, `src/test/.../wear/TouchpadMathTest.kt`.

**Modified docs (final task):** `docs/PROGRESS.md`, `docs/TEST_REPORT.md`, `docs/HANDOFF.md`, `docs/PROJECT_CONTEXT.md`, `WatchRemote/README.md` (only if behavior/instructions changed).

---

### Task 1: Shared device-name rules (Kotlin and C#)

**Files:**
- Create `WatchRemote/shared/src/main/java/com/pieceofsheit/watchremote/shared/DeviceNames.kt`
- Create `WatchRemote/shared/src/test/java/com/pieceofsheit/watchremote/shared/DeviceNamesTest.kt`
- Create `WatchRemote/pcApp/OrbitPC/Config/DeviceNameRules.cs`
- Create `WatchRemote/pcApp/OrbitPC.Tests/DeviceNameRulesTests.cs`

**Interfaces:**
```kotlin
object DeviceNames {
    const val MAX_DISPLAY_CHARS = 24
    const val MAX_BLE_NAME_BYTES = 16
    fun normalize(raw: String?): String?
    fun display(raw: String?, fallback: String): String
    fun bleSafe(raw: String?, fallback: String): String
    fun parseOptionalUtf8(payload: ByteArray, offset: Int = 0, maxBytes: Int = MAX_BLE_NAME_BYTES): String?
}
```
```csharp
namespace OrbitPC.Config;
public static class DeviceNameRules
{
    public const int MaxDisplayChars = 24;
    public const int MaxBleNameBytes = 16;
    public static string? Normalize(string? raw);
    public static string Display(string? raw, string fallback);
    public static string BleSafe(string? raw, string fallback);
    public static string? ParseOptionalUtf8(byte[] payload, int offset = 0, int maxBytes = MaxBleNameBytes);
}
```

Rules (both languages): strip control chars, collapse internal whitespace runs to one space, trim; truncate by Unicode code points (never split surrogate pairs) to 24; blank → `null`. `display` returns `normalize(raw) ?: normalize(fallback) ?: ""`. `bleSafe` truncates the normalized fallback-applied string by whole code points so UTF-8 length ≤ 16 bytes. `parseOptionalUtf8` returns `null` for zero-length, blank, or invalid UTF-8, otherwise the normalized decoded value (display cap 24).

- [ ] Back up shared/PC naming files: `New-Item -ItemType Directory -Force 'Orbit-backups\orbit-device-names-<timestamp>'` and copy any existing files you will touch.
- [ ] Write `DeviceNamesTest` first: whitespace/control collapsing; `"   "` → `null`; 30 ASCII chars → 24; emoji at the 24-code-point boundary intact; 6 CJK chars stay 18 bytes; BLE-safe 20-char name ≤ 16 bytes; `bleSafe("Galaxy Watch 6 Classic")` never splits a multi-byte char; `parseOptionalUtf8(byteArrayOf())` → `null`; malformed bytes `0xFF, 0xFE` → `null`; valid trailing name parsed at offset 3. Run `.\gradlew.bat :shared:testDebugUnitTest --console=plain` and confirm it fails before implementation.
- [ ] Implement `DeviceNames.kt`. Use `Character.codePointAt`/`Character.charCount` loops and a strict UTF-8 decoder (`CodingErrorAction.REPORT` on malformed/unmappable) inside `runCatching`.
- [ ] Run `:shared:testDebugUnitTest` and confirm new tests pass.
- [ ] Write `DeviceNameRulesTests` first (same cases in xUnit `[Theory]`/`[Fact]`, including emoji/Latin-1 UTF-8 decode and trailing parse at offset); run `dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo` expecting failure.
- [ ] Implement `DeviceNameRules.cs` using `Rune`/`StringBuilder` or manual `char.ConvertToUtf32` walking, `Encoding.UTF8` with `DecoderExceptionFallback` for strict parsing.
- [ ] Re-run PC tests green, then record the gate in `docs/PROGRESS.md` under this plan.

---

### Task 2: Shared power/backoff policy

**Files:**
- Create `WatchRemote/shared/src/main/java/com/pieceofsheit/watchremote/shared/PowerPolicy.kt`
- Create `WatchRemote/shared/src/test/java/com/pieceofsheit/watchremote/shared/PowerPolicyTest.kt`

**Interfaces:**
```kotlin
enum class LinkSurface { Hub, Android, Other }

object PowerPolicy {
    const val HEARTBEAT_INTERVAL_MS = 4_000L
    const val PEER_TIMEOUT_MS = 16_000L
    const val POLL_CONNECTED_MS = 25_000L
    const val POLL_DISCONNECTED_MS = 60_000L
    fun reconnectDelayMs(attempt: Int): Long
    fun pollIntervalMs(surface: LinkSurface, connected: Boolean): Long?
    fun nextWakeDelayMs(pendingCount: Int, nextDueAtMs: Long?, nowMs: Long): Long?
}
```
- `reconnectDelayMs`: sequence 3 000, 6 000, 12 000, 24 000, 30 000; negative/large attempts clamp to ends.
- `pollIntervalMs`: `Hub`/`Android` → connected 25 000 else 60 000; `Other` → `null` (no poll).
- `nextWakeDelayMs`: `null` when `pendingCount == 0` (caller suspends on a flow event); `0` when pending and due time is null or already due; otherwise `nextDueAtMs - nowMs`.

- [ ] Write `PowerPolicyTest` first: backoff table for attempts 0..8; polling matrix for all `LinkSurface` values and connected/disconnected; queue wake for empty/future/due/past/null due. Run `:shared:testDebugUnitTest`, expect failure.
- [ ] Implement `PowerPolicy.kt` as pure Kotlin (no Android imports).
- [ ] Run `:shared:testDebugUnitTest` green. Wiring is done in Tasks 6 and 14, not here.

---

### Task 3: Watch Action allowlist additions and pure mute policy (gated by G3/G4)

**Files:**
- Modify `WatchRemote/shared/src/main/java/com/pieceofsheit/watchremote/shared/EcosystemProtocol.kt`
- Create `WatchRemote/shared/src/main/java/com/pieceofsheit/watchremote/shared/WatchMutePolicy.kt`
- Create `WatchRemote/shared/src/test/java/com/pieceofsheit/watchremote/shared/WatchMutePolicyTest.kt`
- Create `WatchRemote/shared/src/test/java/com/pieceofsheit/watchremote/shared/WatchActionRulesTest.kt` (if no existing rules test; check first with `Get-ChildItem shared\src\test -Recurse -Filter *.kt`)

**Interfaces:**
```kotlin
object WatchActionType {
    // existing RING, SEND_TEXT, SET_TIMER, OPEN_SCREEN, MUTE_CUES, MEDIA_CONTROL, GET_STATUS
    const val WATCH_MUTE = "WATCH_MUTE"
    const val INSTALL_APK = "INSTALL_APK"
}
// WatchActionRules
val ALLOWED_MUTE_MODES: Set<String> = setOf("on", "off", "toggle")
fun validationError(request: WatchActionRequest): String?
```
Validation additions:
- `MUTE_CUES`: same allowed set (`ALLOWED_MUTE_MODES`); unchanged behavior.
- `WATCH_MUTE`: payload trimmed lowercase must be null/blank or in `ALLOWED_MUTE_MODES`; otherwise `"Mute mode not allowed"`.
- `INSTALL_APK`: payload trimmed must be non-blank and `BeamPaths.isSafeId(payload.trim())`; otherwise `"Invalid APK id"`. `value` ignored/rejected only if non-null? Keep consistent with other actions: ignore.

```kotlin
enum class RingerState { NORMAL, VIBRATE, SILENT }
enum class DndState { OFF, PRIORITY, NONE }
data class SystemMuteSnapshot(val ringer: RingerState, val dnd: DndState)
data class MuteSession(val previous: SystemMuteSnapshot, val applied: SystemMuteSnapshot)
sealed interface MuteDecision {
    data class Apply(val target: SystemMuteSnapshot, val session: MuteSession) : MuteDecision
    data class Restore(val snapshot: SystemMuteSnapshot) : MuteDecision
    data object ClearSession : MuteDecision
    data object NoChange : MuteDecision
}
object WatchMutePolicy {
    val MUTED_TARGET = SystemMuteSnapshot(RingerState.SILENT, DndState.NONE)
    fun decide(mode: String?, current: SystemMuteSnapshot, session: MuteSession?): MuteDecision
    fun onExternalChange(current: SystemMuteSnapshot, session: MuteSession?): MuteDecision
    fun isMuted(session: MuteSession?, current: SystemMuteSnapshot): Boolean
}
```
Semantics: `on` (or `toggle` with no session, or blank) records `previous = current` and applies `MUTED_TARGET`, unless already `isMuted` (then `NoChange`). `off` (or `toggle` with session): if session exists and `current == session.applied`, `Restore(session.previous)`; if session exists and current differs, `ClearSession`; with no session, `NoChange`. Unknown mode → `NoChange`. `onExternalChange` returns `ClearSession` when a session exists and current differs from applied, else `NoChange`.

- [ ] Write `WatchActionRulesTest` first: both new actions in `WatchActionType.ALL`; `WATCH_MUTE` accepts null/blank/on/off/toggle (case/space trimmed) and rejects `"max"`; `INSTALL_APK` accepts a generated `BeamPaths.newId()`/safe id and rejects path traversal (`"../x"`, `"a/b"`, blank, > max length); existing 7 actions validate exactly as before (regression cases for each).
- [ ] Write `WatchMutePolicyTest` first: turn on captures previous; repeated on no-op; toggle on/off restores; restoring from previous NORMAL/OFF gives `Restore`; user changes ringer or DND while muted then off → `ClearSession` (never restores); `onExternalChange` clears only on difference; blank mode toggles; unknown mode no-op.
- [ ] Run `:shared:testDebugUnitTest`, expect failure; implement `WatchMutePolicy.kt` and `EcosystemProtocol.kt` changes; rerun green.
- [ ] Stop here until G3/G4 are approved; Android permission/controller wiring lives in Tasks 9 and 10.

---

### Task 4: Backward-compatible name propagation in existing protocols

**Files:**
- Modify `WatchRemote/shared/src/main/java/com/pieceofsheit/watchremote/shared/Protocol.kt` (`PhoneStatus`)
- Modify `WatchRemote/shared/src/main/java/com/pieceofsheit/watchremote/shared/PcLanProtocol.kt` (`PcLanNames`)
- Modify `WatchRemote/shared/src/main/java/com/pieceofsheit/watchremote/shared/TvProtocol.kt` (`TvNames`)
- Modify `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/PcProtocol.kt` (`PcHeartbeat`, `heartbeat`, `parseHeartbeat`, `parseHeartbeatName`, `parseHeartbeatAckName`)
- Modify `WatchRemote/pcApp/OrbitPC/Ble/BleProtocol.cs`, `Ble/BleClient.cs`, `Ble/PairingService.cs`
- Modify `WatchRemote/pcApp/OrbitPC/Lan/LanProtocol.cs`, `Lan/LanServer.cs`, `Lan/LanStore.cs`
- Modify `WatchRemote/tvApp/src/main/java/com/pieceofsheit/watchremote/tv/TvServer.kt`
- Tests: `shared/.../PcLanProtocolTest.kt`, `TvProtocolTest.kt`; `wear/.../PcProtocolTest.kt`; `phone/.../ProtocolTest.kt`, `EcosystemProtocolTest.kt`; `pcApp/OrbitPC.Tests/BleProtocolTests.cs`, `LanProtocolTests.cs`

**Interfaces:**
```kotlin
// Protocol.kt
data class PhoneStatus(
    // existing fields unchanged
    val name: String? = null, // last parameter, serialized as optional "name"
)

// PcLanProtocol.kt
object PcLanNames {
    fun encodeHeartbeat(name: String?): ByteArray   // empty when name is null/blank
    fun decodeHeartbeat(payload: ByteArray): String? // DeviceNames.parseOptionalUtf8(payload, 0, 256)
}

// TvProtocol.kt
object TvNames {
    fun encodeHeartbeat(name: String?): ByteArray
    fun decodeHeartbeat(payload: ByteArray): String?
}

// PcProtocol.kt
fun heartbeat(sensitivity: Int, batteryPercent: Int, charging: Boolean, name: String? = null): ByteArray
fun parseHeartbeatName(packet: ByteArray): String?   // trailing payload bytes after index 4, max 16
fun parseHeartbeatAckName(packet: ByteArray): String? // bytes after index 2, max 16
```
```csharp
// BleProtocol.cs
public sealed record WatchHeartbeat(int Sensitivity, int BatteryPercent, bool Charging, string? WatchName);
public static WatchHeartbeat ParseWatchHeartbeat(BlePacket packet);
public static byte[] HeartbeatAck(string? pcName = null);
public static bool MatchesOrbitService(IEnumerable<Guid> serviceUuids);
// LanProtocol.cs
public static byte[] HeartbeatPayload(string? name);
public static string? ParseHeartbeatName(byte[] payload);
```

Propagation map (all optional/backward-compatible; old receivers ignore trailing bytes or fields):
- **Watch → PC (BLE):** watch heartbeat appends up to 16 UTF-8 bytes of `WatchIdentity.name(context)` after the existing 3 bytes. PC `ParseWatchHeartbeat` reads the old 3 bytes exactly as today and parses the trailing name with `DeviceNameRules.ParseOptionalUtf8(payload, 3, 16)`.
- **PC → watch (BLE):** `PairRequest` carries `DeviceNameRules.BleSafe(pcName, Environment.MachineName)` in the existing 16-byte name slot; `HeartbeatAck(pcName)` appends BLE-safe PC name. Watch parses pair name with `DeviceNames.parseOptionalUtf8(packet, 18, 16)` and ack name with `parseHeartbeatAckName`.
- **Watch ↔ PC (LAN):** `HEARTBEAT` payload = `PcLanNames.encodeHeartbeat(watchName)`; `HEARTBEAT_ACK` payload = `PcLanNames.encodeHeartbeat(pcName)`. Empty payload remains valid and means "no name update".
- **Watch ↔ TV:** `HEARTBEAT` payload = `TvNames.encodeHeartbeat(watchName)`; `HEARTBEAT_ACK` payload = `TvNames.encodeHeartbeat(tvName)`. Empty payload remains valid.
- **Phone → watch:** `PhoneStatus.name` JSON field (capped 80 chars on parse); legacy JSON without `name` yields `null`.
- **PC BLE scanning:** `BleClient.FindAddressAsync` filters advertisements with `BleProtocol.MatchesOrbitService(adv.ServiceUuids.Select(u => u.Guid))` and never compares `_watchName` to the GATT local name (renames must not break reconnect).
- **LAN/TV pairing:** watch name in `PAIR_HELLO` comes from `WatchIdentity`; PC name in `PAIR_CHALLENGE`/beacons comes from PC config `PcName`; TV name in TV pairing beacon/challenge comes from `TvStore.tvName()`. `LanServer` updates `LanPairingRecord.WatchName` only when a heartbeat carries a different non-blank name, and updates `LanPairingRecord.PcName` via `UpdatePcName(string name)` when the PC setting changes.

- [ ] Write the shared protocol tests first: `PcLanProtocolTest` (`encodeHeartbeat(null)` is empty; `decodeHeartbeat(ByteArray(0))` is null; round-trip `"Desk PC"`, CJK/emoji ≤ 24 code points; malformed bytes null); `TvProtocolTest` (same via `TvNames`); `ProtocolTest` (`PhoneStatus` JSON with `name`, legacy JSON without `name` → null, overlong name capped 80); `EcosystemProtocolTest` (snapshot with phone/pc/tv/watch names round-trips and legacy snapshot still parses). Run `:shared:testDebugUnitTest :phoneApp:testDebugUnitTest`, expect failures.
- [ ] Write `PcProtocolTest` additions first: legacy 5-byte heartbeat parse unchanged (`parseHeartbeat` values); heartbeat with `name = "Galaxy Watch 6 Classic"` truncates to ≤16 bytes at a code-point boundary and `parseHeartbeatName` returns it; old 5-byte heartbeat has null name; legacy 2-byte `HEARTBEAT_ACK` has null name; ack with PC name returns it; `parse` keeps handling legacy `PAIR_REQUEST` names (including 16-byte truncated UTF-8 without crashing). Run `:wearApp:testDebugUnitTest`, expect failure.
- [ ] Implement Kotlin shared helpers, `PhoneStatus.name`, and `PcProtocol.kt` changes; rerun shared/phone/wear tests green.
- [ ] Write PC tests first: `BleProtocolTests` (PairRequest name with emoji stays ≤16 bytes and round-trips through `ParseName`; `ParseWatchHeartbeat` legacy 3-byte payload → name null; named payload → name; `HeartbeatAck()` stays 2 bytes, `HeartbeatAck("PC")` appends name; `MatchesOrbitService` true only when Orbit UUID present), `LanProtocolTests` (`HeartbeatPayload(null)` empty, legacy empty payload parse null, named payload round-trips, malformed bytes null). Run PC tests, expect failure; implement C# changes and rerun green.
- [ ] Update PC runtime wiring: `BleClient.StartAsync(tokenHex, watchName, pcName = null)` stores `_pcName`; `ApproveAsync` sends `BleProtocol.PairRequest(_tokenHex, _pcName)`; `PairingService.PairAsync` passes `DeviceNameRules.BleSafe(pcName, ...)` through `PairRequest`; `BleClient` notification handler uses `ParseWatchHeartbeat`, raises `WatchNameLearned` when a different non-blank name arrives, and sends `HeartbeatAck(_pcName)`; `LanServer` heartbeat case reads/updates watch name and replies with `HeartbeatPayload(_pcName)`; add `LanServer.UpdatePcName(string name)` and `LanStore.EnsureIdentity(record, defaultPcName)` so beacon/challenge names come from config (Task 5 supplies `_config.PcName`).
- [ ] Update TV runtime wiring: `TvServer` heartbeat case parses watch name from payload and updates stored `TvPairingRecord.watchName` only when changed; reply `HEARTBEAT_ACK` with `TvNames.encodeHeartbeat(store.tvName())`. Watch clients `WifiPcClient`/`WifiTvClient` heartbeat broadcast and ack handling are wired in Task 5 once identity stores exist.
- [ ] Run `:shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest` and PC tests. Record gate in `docs/PROGRESS.md`. No Android permissions or new transports were added.

---

### Task 5: Local identity stores, rename UI, and name wiring (gated by G1)

**Files:**
- Create `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/DeviceIdentity.kt`
- Create `WatchRemote/phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/PhoneIdentity.kt`
- Modify `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/PcStore.kt`, `WifiPcClient.kt`, `WifiTvClient.kt`, `BleServer.kt`, `WatchEcosystemPublisher.kt`, `OrbitSettingsScreen.kt`, `OrbitApp.kt`
- Modify `WatchRemote/phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/MainActivity.kt`, `PhoneStatusProvider.kt`, `WearSync.kt`, `WatchActionSender.kt`
- Modify `WatchRemote/pcApp/OrbitPC/Config/ConfigStore.cs`, `MainWindow.xaml`, `MainWindow.xaml.cs`, `Lan/LanStore.cs`
- Modify `WatchRemote/tvApp/src/main/java/com/pieceofsheit/watchremote/tv/TvStore.kt`, `TvHomeScreen.kt`, `TvActivity.kt`, `TvServer.kt`
- Modify `WatchRemote/shared/src/main/java/com/pieceofsheit/watchremote/shared/Protocol.kt` (`PhoneStatus.name` from Task 4)
- Tests: `WatchRemote/pcApp/OrbitPC.Tests/ConfigStoreTests.cs` (PcName round-trip/migration), `LanProtocolTests.cs`; existing `WatchActionSenderTest.kt` if it asserts controller name.

**Interfaces:**
```kotlin
// wear/DeviceIdentity.kt
object WatchIdentity {
    fun name(context: Context): String
    fun rename(context: Context, raw: String?): Boolean // false when normalize returns null
}
// phone/PhoneIdentity.kt
object PhoneIdentity {
    fun name(context: Context): String
    fun rename(context: Context, raw: String?): Boolean
}
// watch stores
class PcStore(context: Context) { /* existing */ fun updateName(name: String?) }
class PcLanWatchStore(context: Context) { /* existing */ fun updateName(name: String?) }
class TvWatchStore(context: Context) { /* existing */ fun updateName(name: String?) }
// phone
suspend fun pushStatus(context: Context) // WearSync.kt: sends PhoneStatus JSON to authorized watch nodes on Paths.STATUS
// TV
class TvStore(context: Context) {
    fun tvName(): String // DeviceNames.display(stored, Build.MODEL ?: "Android TV")
    fun setTvName(raw: String?): Boolean
    fun updateWatchName(raw: String?): Boolean
}
// PC config
public sealed class OrbitConfig { public string? WatchName { get; set; } ... public string? PcName { get; set; } }
```
Defaults: watch fallback `Build.MODEL ?: "Wear OS"`; phone fallback `Build.MODEL ?: "Android phone"`; PC fallback `Environment.MachineName`; TV fallback `Build.MODEL ?: "Android TV"`. Stores use new private prefs files `orbit_identity` (watch/phone, key `display_name`) and `orbit_identity`/existing `orbit.json` field `PcName`/`tv_name` on TV. Existing stored names never rewritten on read; rename normalizes with `DeviceNames.normalize` and saves or returns false.

- [ ] Write failing tests where pure: `ConfigStoreTests` (`PcName` persists, null/missing stays null, existing config file loads without migration break); `LanProtocolTests` (EnsureIdentity with default PC name uses normalized name, preserves existing non-blank `PcName`). UI rename behavior on Watch/Phone/TV is verified by compile + device checklist (no Robolectric). Run PC tests expecting failure; implement `OrbitConfig.PcName`/`LanStore.EnsureIdentity` default param and rerun green.
- [ ] Implement `WatchIdentity` (prefs `orbit_identity`, key `display_name`, fallback `Build.MODEL ?: "Wear OS"`) and `PhoneIdentity` (same, fallback `Build.MODEL ?: "Android phone"`).
- [ ] Wire watch name sources: `PcLanWatchStore.watchName()` and `TvWatchStore.watchName()` return `WatchIdentity.name(appContext)`; `WifiPcClient`/`WifiTvClient` pair hello and heartbeats use `WatchIdentity.name`; `BleServer.sendHeartbeatNow()` sends `PcProtocol.heartbeat(..., name = WatchIdentity.name(context))`; `WatchEcosystemPublisher.publish` uses `WatchIdentity.name(context)` for `EcosystemSnapshot.watch.name`. Add `PcStore.updateName`, `PcLanWatchStore.updateName`, `TvWatchStore.updateName` (normalize and persist only when changed).
- [ ] Wire watch name receivers: `BleServer` handles `HeartbeatAck` name → `PcStore.updateName` and state refresh; `WifiPcClient` `HEARTBEAT_ACK` name → `PcLanWatchStore.updateName` + `_state.pcName`; `WifiTvClient` `HEARTBEAT_ACK` name → `TvWatchStore.updateName` + `_state.tvName`; `WifiPcClient`/`WifiTvClient` pairing results store names from `PAIR_CHALLENGE`/`PAIR_RESULT` normalized via `DeviceNames`.
- [ ] Watch settings rename: add a "Watch name" row/button in `OrbitSettingsScreen.kt` (Wear M2 `AlertDialog`/`TextField`) that calls `WatchIdentity.rename(context, input)` and confirms inline; add the same rename dialog to `TvScreen`/`OrbitSettingsScreen` for paired PC/TV names? Local-only rename: watch edits only watch name. Keep PC/TV/phone names display-only on watch. Put the watch name dialog on `OrbitSettingsScreen` (launched from Hub center/Settings gear) and keep settings rows compact.
- [ ] Phone name: `PhoneIdentity.rename` + Settings tab "Phone name" row with dialog; `PhoneStatusProvider.build` includes `name = PhoneIdentity.name(context)`; watch `WatchEcosystemPublisher` uses `PhoneStatus.name` for `DeviceInfo.phone.name` (fallback existing) and `WatchRepository` stores `PhoneStatus` (name flows to `WatchRepository.phone.name` used by Hub/Android/Windows screens); `WearSync.pushStatus(context)` sends fresh status to authorized nodes on `Paths.STATUS` after rename and on status refresh; `WatchActionSender` `controllerName = PhoneIdentity.name(context)` (cap 80 in JSON). Do not touch phone `INTERNET` or add permissions.
- [ ] PC name: add `PcName` field in `OrbitConfig`; PC Settings tab adds "PC name" `TextBox` + Save button (`PcNameBox`, `PcNameSaveButton`) reading/writing `DeviceNameRules.Display(box.Text, Environment.MachineName)`; startup passes `_pcName` to `BleClient.StartAsync` and `LanServer.UpdatePcName`; `PairingService.PairAsync(device, _pcName)`; `WatchAction_Click`/`SendWatchActionAsync` controllerName uses `_pcName` (controllerId remains the existing `"pc-" + Environment.MachineName.ToLowerInvariant()` to preserve grants); `MainWindow` subscribes to `BleClient.WatchNameLearned` and updates `_config.WatchName`, saves config, and refreshes header/pairing text. `BleClient` logs use `_pcName` not `Environment.MachineName`.
- [ ] TV name: `TvStore.tvName()` uses `DeviceNames.display(prefs.getString(KEY_TV_NAME, null), Build.MODEL ?: "Android TV")`; add `setTvName(raw)` and `updateWatchName(raw)`; `TvHomeScreen` adds a small "Rename TV" action (TV remote `TextField` dialog or minimal focusable row) wired through `TvActivity` to `TvStore.setTvName`; `TvServer` pairing beacon/challenge and heartbeat ack use the new name; `TvServer` heartbeat updates paired watch name only when changed.
- [ ] Build watch/phone/TV compile + full tests (`:shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest`, PC tests). Record gate in `docs/PROGRESS.md`.

---

### Task 6: Watch text/icon cleanup and always-four-wedge hub (gated by G2)

**Files:**
- Modify `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/HubHitTest.kt`, `HubScreen.kt`, `OrbitApp.kt`
- Modify watch screens with text/icon defects found by the scan (expect `BeamFilesScreen.kt`, `ActionsScreen.kt`, `OrbitSettingsScreen.kt`, `WindowsScreen.kt`, `TvScreen.kt`, `AirMouseScreen.kt`)
- Modify `WatchRemote/wearApp/src/test/java/com/pieceofsheit/watchremote/wear/HubHitTestTest.kt`
- No discovery code remains in `HubScreen.kt`; `TvScreen.kt` owns `WifiTvClient.startDiscovery`/`stopDiscovery` (and `OrbitApp.kt` TV branch does not start discovery directly).

**Interfaces:**
```kotlin
enum class HubTarget { Windows, Android, Tv, Settings, None }

object HubHitTest {
    const val CENTER_RADIUS_FRACTION = 0.20f
    fun centerRadius(width: Float, height: Float): Float
    fun target(x: Float, y: Float, width: Float, height: Float): HubTarget
}
```
Geometry (shared by drawing and hit testing): canvas center `(width/2, height/2)`; center circle radius `min(width, height) * CENTER_RADIUS_FRACTION`; inside it → `Settings`. Outside it: `dx = x - cx`, `dy = y - cy`; outside canvas bounds or non-positive dimensions → `None`; `dx < 0 && dy < 0` → `Windows` (top-left), `dx >= 0 && dy < 0` → `Android` (top-right), `dx >= 0 && dy >= 0` → `Tv` (bottom-right), `dx < 0 && dy >= 0` → `Settings` (bottom-left). Spoke gaps sit on the vertical and horizontal radii from the center ring to the rim.

`HubScreen` behavior:
- Four wedges always visible. Labels: `pc.pcName ?: "PC"`, `phone.name ?: "Phone"`, `tv.tvName ?: "TV"`, `"Settings"`; each `DeviceBlock` label is 10sp, `maxLines = 1`, `softWrap = false`, `overflow = TextOverflow.Ellipsis`; status uses one consistent 9sp `statusLabel` line; vector `DeviceGlyphCanvas` icons for PC/phone/TV/gear (no Unicode/emoji glyphs). Center ring shows live/connecting/idle status using the same palette; tapping center opens Settings.
- Unpaired TV wedge is drawn dimmed (`alpha` lower), still tappable; `onTv` opens `TvScreen` (call `WifiTvClient.connectIfPaired(context)` only if `tv.paired`, then `screen = OrbitScreen.Tv`); unpaired TV shows status `Not paired`. No discovered-TV overlay or discovery callbacks in `HubScreen`; remove `onPairDiscoveredTv`/`onApproveDiscoveredTv`/`onCancelDiscoveredTv`/`onDismissDiscoveredTv` parameters and `TvScreen`/`OrbitApp` call sites accordingly.
- Accessibility: content description lists all four devices with names and status; custom actions `"PC"`/name → Windows, `"Phone"`/name → Android, `"Android TV"` → TV (works even when unpaired), `"Settings"` → Settings. Do not gate the TV action on `hasTv`.
- `TvScreen.kt` contains `DisposableEffect(tv.paired) { if (!tv.paired) WifiTvClient.startDiscovery(context); onDispose { WifiTvClient.stopDiscovery() } }`; if the same effect currently exists in `OrbitApp` for `OrbitScreen.Tv`, remove the duplicate and let `TvScreen` own it. `TvScreen` keeps pairing/confirmation overlays.

- [ ] Back up modified files under `Orbit-backups\orbit-hub-<timestamp>`.
- [ ] Rewrite `HubHitTestTest` first: `centerIsSettings`; quadrant centers map to Windows/Android/Tv/Settings for a 200×200 canvas; center radius scales with the smaller dimension on a rectangular canvas; corners/edges stay in the expected quadrant; `Tv` is returned at bottom-right without any paired flag; zero/negative dimensions and points outside bounds → `None`. Run `:wearApp:testDebugUnitTest`, expect failure.
- [ ] Implement `HubHitTest.kt` with `centerRadius` and the new `target(x, y, width, height)`. Remove the old 2-slice/3-slice branches and `hasTv` parameter.
- [ ] Before editing `HubScreen`, run `Select-String -Path 'WatchRemote\wearApp\src\main\java\com\pieceofsheit\watchremote\wear\*.kt' -Pattern '[\uFFFD]|Â|â€|ðŸ|●|○|▶|⏸|⏹|⏭|⏮|🔊|🔇|📁|🎵|⚙'` and list real defects vs intentional text; replace mojibake and decorative glyph icons with proper Kotlin `\uXXXX` escapes or plain ASCII/vector icons (for example replace the corrupted loading text in `BeamFilesScreen.kt` with `"Loading..."`). Do not change behavior or add permissions.
- [ ] Redraw `HubCanvas`/`HubScreen`: always four wedges (spokes along 0°/90°/180°/270° with 2dp gaps and rounded outer arc), center status ring, name labels with ellipsis, dimmed unpaired TV, new content descriptions/actions; remove discovery effect/overlays and imports. Update `OrbitApp` Hub call to drop discovery callbacks and keep `onTv` opening `OrbitScreen.Tv`; ensure TV discovery effect lives only in `TvScreen.kt`.
- [ ] Run `:wearApp:testDebugUnitTest`, expect all green. Run a static check: `Select-String -Path 'WatchRemote\wearApp\src\main\java\com\pieceofsheit\watchremote\wear\*.kt' -Pattern 'WifiTvClient\.startDiscovery\('` must show only `WifiTvClient.kt` (definition) and `TvScreen.kt` (call). Record gate in `docs/PROGRESS.md`.

---

### Task 7: Remove Touchpad and route legacy air-mouse paths to PC Air Mouse (gated by G6)

**Files:**
- Delete `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/TouchpadScreen.kt`, `TouchpadMath.kt`, `WatchRemote/wearApp/src/test/java/com/pieceofsheit/watchremote/wear/TouchpadMathTest.kt`
- Modify `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/OrbitApp.kt`, `MainActivity.kt`, `WindowsScreen.kt`, `QuickRoute.kt`, `QuickActionScreen.kt` (copy only if it mentions Touchpad)
- Modify `WatchRemote/wearApp/src/test/java/com/pieceofsheit/watchremote/wear/QuickRouteTest.kt`

**Interfaces:**
```kotlin
// OrbitApp.kt
sealed interface OrbitScreen {
    // Hub, Windows, Android, Tv, AirMousePc, AirMouseTv, Settings, Files, Music, Actions
    data object AirMousePc : OrbitScreen
    data object AirMouseTv : OrbitScreen
}
// QuickRoute.kt (pure mapping used by MainActivity)
object OrbitRoutes {
    fun screenFor(route: QuickRoute): OrbitScreen? // AirMouse -> AirMousePc, TvAirMouse -> AirMouseTv, Hub/Windows/Android/Tv -> matching screens; PcCommand/AndroidCommand/TvNav/TvApp -> null
}
// WindowsScreen
fun WindowsScreen(..., onAirMouse: () -> Unit, ...) // replaces onTouchpad
```
- `OrbitApp`: `OrbitScreen.AirMousePc -> AirMouseScreen(onBack = { screen = OrbitScreen.Windows }, onSend = { packet -> BleServer.send(packet) }, sensitivity = ..., onSensitivity = ..., isTv = false)`; back handling maps `AirMousePc -> Windows`; remove `OrbitScreen.Touchpad` branch and enum entry; `WindowsScreen` call uses `onAirMouse = { screen = OrbitScreen.AirMousePc }`. Keep `OrbitScreen.AirMouseTv` unchanged.
- `MainActivity.kt`: replace the `when` mapping for `QuickRoute.AirMouse` (`OrbitScreen.Touchpad`) with `OrbitRoutes.screenFor(route)`; verify `orbit://airmouse` intent and quick action both open `AirMousePc`; `QuickActionActivity` continues to treat `QuickRoute.AirMouse` as a non-command route that opens Orbit.
- `WindowsScreen`: remove the "Touchpad" chip and its Bluetooth-off copy ("Turn it on for Touchpad." → "Turn it on for Air Mouse."); add/rename chip `"Air Mouse"` calling `onAirMouse`; remove the `onTouchpad` parameter.
- No remaining Kotlin references to `TouchpadScreen`, `TouchpadMath`, `OrbitScreen.Touchpad`, or `onTouchpad` in `wearApp/src`.

- [ ] Back up `Orbit-backups\orbit-touchpad-<timestamp>` with copies of the three deleted files and modified files.
- [ ] Update `QuickRouteTest` first: add `airMouseOpensPcAirMouse()` asserting `OrbitRoutes.screenFor(QuickRoute.AirMouse) == OrbitScreen.AirMousePc`; add `tvAirMouseOpensTvAirMouse()`, `hubRouteOpensHub()`, and `commandRoutesHaveNoDirectScreen()`; keep existing parse tests. Run `:wearApp:testDebugUnitTest`, expect failure.
- [ ] Add `AirMousePc`/`OrbitRoutes`, remove Touchpad enum/branch, update MainActivity/WindowsScreen/OrbitApp wiring, delete the three Touchpad files. If `OrbitApp` references `TouchpadScreen` compile fails until removed, which is expected.
- [ ] Run `:wearApp:testDebugUnitTest` green. Record wear count change (baseline 108 minus 11 Touchpad tests plus new tests) in `docs/PROGRESS.md`; `Select-String -Path 'WatchRemote\wearApp\src\**\*.kt' -Pattern 'Touchpad'` must return no source/test matches (docs updated in Task 15).

---

### Task 8: Separate PC wrist and TV absolute calibration stores (gated by G8)

**Files:**
- Create `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/CalibrationStoreKeys.kt` (pure keys + migration helper types)
- Create `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/CalibrationMigration.kt` (Android `SharedPreferences` copy)
- Modify `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/WristPointer.kt` (`WristCalibrationStore` in these files, near line 462)
- Modify `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/AirMouseCalibrationStore.kt`
- Modify `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/AirMouse.kt`, `AirMouseScreen.kt`
- Create `WatchRemote/wearApp/src/test/java/com/pieceofsheit/watchremote/wear/CalibrationStoreKeysTest.kt`

**Interfaces:**
```kotlin
enum class CalibrationTarget { PC, TV }

object CalibrationStoreKeys {
    const val LEGACY_PREFS = "orbit_settings"
    const val PC_PREFS = "orbit_calibration_pc"
    const val TV_PREFS = "orbit_calibration_tv"
    const val MIGRATION_FLAG = "calibration_split_v1"
    const val LEGACY_DWELL_KEY = "air_mouse_dwell_enabled"
    const val DWELL_KEY = "dwell_enabled"
    fun prefsFor(target: CalibrationTarget): String
    fun isLegacyKeyFor(target: CalibrationTarget, key: String): Boolean
    // PC: key startsWith "wrist_"; TV: key startsWith "pointer_"; both: key == LEGACY_DWELL_KEY
}

internal object CalibrationMigration {
    fun ensureMigrated(context: Context, target: CalibrationTarget)
    // one-time per target prefs file; flag in target prefs; copies matching legacy keys
    // only when not already present; never deletes legacy keys.
}

interface DwellPreferenceStore {
    fun isDwellEnabled(): Boolean
    fun setDwellEnabled(enabled: Boolean)
}
```
- `WristCalibrationStore(context)` remains the PC store: prefs `CalibrationStoreKeys.PC_PREFS`, keys `wrist_profile_0..2`, `wrist_active_profile`, dwell key `dwell_enabled` (migrated from legacy `air_mouse_dwell_enabled`); implements `DwellPreferenceStore`; calls `CalibrationMigration.ensureMigrated(context, CalibrationTarget.PC)` before first use.
- `AirMouseCalibrationStore(context)` becomes the TV store: prefs `CalibrationStoreKeys.TV_PREFS`, keys `pointer_profile_0..2`, `pointer_active_profile`, and all legacy `pointer_*` live keys; adds `isDwellEnabled()/setDwellEnabled` backed by `dwell_enabled` in TV prefs; implements `DwellPreferenceStore`; calls `CalibrationMigration.ensureMigrated(context, CalibrationTarget.TV)`. Keep `load()` legacy live-key migration logic unchanged except it now reads from the TV prefs file.
- `AirMouse`: add `private val dwellStore: DwellPreferenceStore = if (absolute) absoluteStore!! else calibrationStore`; replace every `calibrationStore.isDwellEnabled()` / `calibrationStore.setDwellEnabled(...)` (lines ~66, 199, 259) with `dwellStore`; keep `profileCalibration`/`absoluteProfileCalibration` slot logic as is, so PC unlocks PC wrist profiles and TV unlocks TV absolute profiles.
- `AirMouseScreen`: PC (`isTv=false`) copy states "PC Air Mouse — wrist pointer"; TV (`isTv=true`) states "TV Air Mouse — point at screen"; profile chooser titles "PC wrist profiles" vs "TV screen profiles"; calibration chooser copy notes PC calibration is separate from TV calibration and each has 3 slots; keep 3-pose PC (wrist) and 5-pose TV (absolute) wizards unchanged.

- [ ] Back up `Orbit-backups\orbit-calibration-split-<timestamp>` with copies of `WristPointer.kt`, `AirMouseCalibrationStore.kt`, `AirMouse.kt`, `AirMouseScreen.kt`.
- [ ] Write `CalibrationStoreKeysTest` first: PC and TV prefs names differ and neither equals `LEGACY_PREFS`; `dwellKey() != LEGACY_DWELL_KEY`; predicate matrix (`wrist_profile_0`, `wrist_active_profile`, `wrist_*` → PC only; `pointer_profile_0`, `pointer_active_profile`, `pointer_yaw_range`, `pointer_yaw_positive` → TV only; `air_mouse_dwell_enabled` → both; `air_mouse_dwell_other`/`other` → neither); key generation for slots clamps out-of-range slots like existing stores. Run `:wearApp:testDebugUnitTest`, expect failure.
- [ ] Implement `CalibrationStoreKeys.kt`, `CalibrationMigration.kt`, update both stores and `AirMouse`/`AirMouseScreen`; run `:wearApp:testDebugUnitTest` green. Existing `WristPointerTest`/`PointerCalibrationWizardTest`/`AirMouse`-related tests must remain green without changing their inputs.
- [ ] Verify no other caller constructs `AirMouse`/stores with old assumptions: `Select-String -Path 'WatchRemote\wearApp\src\**\*.kt' -Pattern 'WristCalibrationStore\(|AirMouseCalibrationStore\('` shows only `AirMouse.kt`, `AirMouseScreen.kt` wiring (and test files if any). Record gate and the unverified device-side migration in `docs/PROGRESS.md`/`docs/HANDOFF.md` later.

---

### Task 9: Full watch mute (`WATCH_MUTE`) with permissions gate (gated by G3)

**Files:**
- Modify `WatchRemote/wearApp/src/main/AndroidManifest.xml` (add `android.permission.MODIFY_AUDIO_SETTINGS`, `android.permission.ACCESS_NOTIFICATION_POLICY` only)
- Create `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/WatchMuteController.kt`
- Modify `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/WatchActionController.kt`, `ActionsScreen.kt`, `OrbitSettingsScreen.kt`, `OrbitApp.kt` (settings/controller access entry), `OrbitSoundEngine` call sites if needed (no change to cue toggle)
- Modify `WatchRemote/pcApp/OrbitPC/MainWindow.xaml`, `MainWindow.xaml.cs` (add Mute watch button/state), `WatchRemote/phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/MainActivity.kt` (`watchActionsCard`)
- Tests: `shared/.../WatchMutePolicyTest`/`WatchActionRulesTest` (Task 3); `wear/.../WatchActionController` existing tests? Check none exist; add pure helper tests in `WatchMuteController` only if a pure mapper exists (Android `NotificationManager` calls stay out of JVM tests).

**Interfaces:**
```kotlin
// WatchMuteController.kt
object WatchMuteController {
    const val PC_LAN_CONTROLLER_ID = WatchActionController.PC_LAN_NODE // "lan-pc"
    fun currentSnapshot(context: Context): SystemMuteSnapshot
    fun canChangeDnd(context: Context): Boolean // NotificationManager.isNotificationPolicyAccessGranted
    fun openDndAccessSettings(context: Context) // Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
    suspend fun setMuted(context: Context, mode: String?): WatchActionResponse // executes policy decisions
    suspend fun execute(context: Context, request: WatchActionRequest): WatchActionResponse
    fun onSystemStateChanged(context: Context) // reconcile stored session via WatchMutePolicy.onExternalChange
}
```
Android mapping (in controller, not shared): `RingerState.NORMAL/VIBRATE/SILENT` ↔ `AudioManager.RINGER_MODE_NORMAL/VIBRATE/SILENT`; `DndState.OFF/PRIORITY/NONE` ↔ `NotificationManager.INTERRUPTION_FILTER_ALL/PRIORITY/NONE`. Persist the active `MuteSession` (previous + applied enums + timestamp) in prefs `orbit_mute_session` only while muted; clear when restored/cleared. Before applying: if `!canChangeDnd(context)` return `WatchActionResponse(ok=false, message="Allow Do Not Disturb access for Orbit in Settings", data="dnd_access_required")`; if `mode` is `on`/`toggle` and notifications policy access missing, also open/point to settings. Apply order: set DND filter then ringer mode silent via `AudioManager.setRingerMode`; on restore use reverse order and only if current snapshot equals `session.applied` (policy decision). `MUTE_CUES` stays in `WatchActionController.execute` unchanged (`OrbitSoundEngine.setEnabled`); `WATCH_MUTE` delegates to `WatchMuteController.execute`. Register a `BroadcastReceiver` for `AudioManager.RINGER_MODE_CHANGED_ACTION` / `NotificationManager.INTERRUPTION_FILTER_CHANGED` (dynamic, app process only) in `WatchMuteController` to call `onSystemStateChanged`; no new manifest receiver. Approve/rate-limit already applied by `WatchActionController.handle`; `WATCH_MUTE` works through existing `runLocal` and approved-controller paths (LAN PC + phone Data Layer). `WatchActionController.approve()` pending replay includes new actions automatically via `execute`.
- `ActionsScreen`: add a local "Mute watch" toggle row (works without controller approval via `runLocal`) and show a DND access hint/button calling `WatchMuteController.openDndAccessSettings(context)` when missing; keep existing Cue toggle. `OrbitSettingsScreen` controller access section shows "Allow full mute (DND + silent)" status/hint; explicit user tap opens the system DND access screen; no silent permission bypass. Manifest adds only the two permissions; do not add `WRITE_SETTINGS` (already phone-only) or any storage permission.
- PC UI: Watch Actions card replaces/extends `WatchMuteButton` label ("Mute watch" / "Unmute watch") sending `WATCH_MUTE` `toggle`; keep `MUTE_CUES` available if a separate "Cues" toggle is desired, otherwise map existing button to `WATCH_MUTE` and show `_watchMuted` from ack (`data`/message "muted"/"unmuted"); PC `LanWatchActions` (in `LanProtocol.cs` or `LanServer.cs`?) add `public const string WatchMute = "WATCH_MUTE";` and validate payload `on/off/toggle` (mirror `WatchActionRules`). Phone `MainActivity.watchActionsCard`: add "Mute watch" (`WATCH_MUTE`) alongside Ring/Status/Open music; show DND-access message from failure response; keep `MUTE_CUES` if space allows else move to overflow.
- [ ] Confirm G3 sign-off before editing `AndroidManifest.xml` or adding constants (Task 3 is also gated). Back up `Orbit-backups\orbit-watch-mute-<timestamp>`.
- [ ] Add failing shared tests if not already in Task 3: `WATCH_MUTE` validation and policy restore cases; add PC `LanProtocolTests`/validation tests if `LanWatchActions` lives in testable code (`Select-String -Path 'WatchRemote\pcApp\OrbitPC\Lan\*.cs' -Pattern 'class LanWatchActions'` to locate; if in `LanServer.cs` WPF-coupled, move the constants/`Validate` into a pure `Lan/LanWatchActions.cs` and test it).
- [ ] Implement `WatchMuteController.kt`, wire `WatchActionController.execute` (`WATCH_MUTE` branch; `MUTE_CUES` untouched), manifest permissions, Actions/Settings UI, PC/phone buttons and validation; build `:wearApp:testDebugUnitTest :phoneApp:testDebugUnitTest` and PC tests.
- [ ] Release compile gate: `.\gradlew.bat :wearApp:assembleRelease :phoneApp:assembleRelease --console=plain` (no APK install yet). Verify manifest has exactly the two new wear permissions and no phone `INTERNET`. Record gate and mark full mute hardware-unverified until run on the watch (`adb shell dumpsys notification`/ringer check per checklist).
- [ ] Note: `ACCESS_NOTIFICATION_POLICY` still requires user granting DND access in system settings at runtime; `MODIFY_AUDIO_SETTINGS` is an install-time permission.

---

### Task 10: `INSTALL_APK` Watch Action (gated by G4)

**Files:**
- Modify `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/WatchActionController.kt`
- Modify `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/BeamInstaller.kt` (expose a result-returning install-prompt launcher for an existing `StoredBeam`)
- Modify `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/BeamFilesScreen.kt` (reuse the same launcher)
- Modify `WatchRemote/shared/.../EcosystemProtocol.kt` (validation from Task 3)
- Modify `WatchRemote/pcApp/OrbitPC/Lan/*` or `MainWindow.xaml`/`MainWindow.xaml.cs` (optional send-install button next to received APK / watch action)
- Modify `WatchRemote/phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/MainActivity.kt` (optional "Install on watch" action on a sent APK receipt only if a stored pending APK id is available; otherwise omit and rely on PC/phone Watch Action UI sending a known APK id)
- Tests: `shared/.../WatchActionRulesTest` (safe id validation); Android install flow is compile + manual gate.

**Interfaces:**
```kotlin
// WatchActionController.execute(context, request): WatchActionResponse
// WatchActionType.INSTALL_APK branch:
//   val id = request.payload?.trim().orEmpty()
//   val item = BeamRepository.find(id)
//   if (item == null) -> ok=false "APK not found on watch"
//   if (item.kind != BeamKind.APK || !item.name.endsWith(".apk", ignoreCase = true)) -> ok=false "Not an APK"
//   BeamInstaller.promptInstall(context, item) -> ok=true "Install prompt opened" | ok=false message
// BeamInstaller
suspend fun promptInstall(context: Context, item: StoredBeam): Result<Unit>
```
- Only stored items in `BeamRepository` (private storage) are eligible; never accept a path/URL/bytes from the request. `BeamPaths.isSafeId` is re-checked in the controller. `BeamInstaller.promptInstall` reuses `inspectApk` validation (must be a valid APK package archive), calls the existing `PackageInstaller` session/consent intent (same path as the Files screen Install button, including the `REQUEST_INSTALL_PACKAGES` unknown-sources flow) and returns failure if the item is gone or malformed. Watch still shows the Android install consent dialog; no silent install.
- PC/phone request builders: add a way to send `INSTALL_APK` with the watched APK's beam `id` (e.g., PC "Install on watch" button in the Files/Relay card after sending an APK, using the beam id returned by BeamExchanger/PC file send; if no id is tracked, keep sending through existing Files card flow and show a hint "Send an APK from Files, then tap Install on watch" with the id recorded in the Files card state). Add `LanWatchActions.InstallApk = "INSTALL_APK"` validation mirroring `WatchActionRules` (safe id pattern).
- [ ] Confirm G4 sign-off; back up `Orbit-backups\orbit-install-apk-action-<timestamp>`.
- [ ] Shared test already covers safe-id validation (Task 3); add cases for path traversal and missing/blank payload. Add PC validation test if `LanWatchActions.Validate` is pure.
- [ ] Implement controller branch, `BeamInstaller.promptInstall`, reuse in `BeamFilesScreen`; wire PC/phone action send buttons where an APK beam id is already available (do not fake an id).
- [ ] Run `:shared:testDebugUnitTest :wearApp:testDebugUnitTest :phoneApp:testDebugUnitTest` and PC tests; compile `:wearApp:assembleRelease :phoneApp:assembleRelease`. Record gate; mark install-prompt behavior hardware-unverified until tested on the watch.

---

### Task 11: Watch audio storage in MediaStore with private fallback (gated by G5)

**Files:**
- Create `WatchRemote/shared/src/main/java/com/pieceofsheit/watchremote/shared/BeamStorageRules.kt`
- Create `WatchRemote/shared/src/test/java/com/pieceofsheit/watchremote/shared/BeamStorageRulesTest.kt`
- Create `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/BeamMediaStore.kt`
- Modify `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/BeamStore.kt`
- Modify `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/BeamFilesScreen.kt`, `WatchMusicService.kt`, `WatchBeamSender.kt`, `WifiPcClient.kt`, `WatchMessageService.kt` (only receive call sites if signatures change)
- Modify `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/BeamInstaller.kt` only if an audio path check is needed (APK remains private)

**Interfaces:**
```kotlin
// shared/BeamStorageRules.kt
enum class BeamSourceChoice { MEDIASTORE, PRIVATE, MISSING }
object BeamStorageRules {
    const val MEDIA_RELATIVE_DIR = "Music/Orbit"
    const val LOCATION_PRIVATE = "private"
    const val LOCATION_MEDIASTORE = "mediastore"
    fun shouldPublishToMediaStore(kind: BeamKind, mediaStoreAvailable: Boolean): Boolean
    fun locationFor(mediaUri: String?): String
    fun resolveSource(mediaUri: String?, mediaReadable: Boolean, privateFileExists: Boolean): BeamSourceChoice
    fun isSafeMediaUri(raw: String?): Boolean // trim, startsWith("content://"), length <= 512, no whitespace
}
```
```kotlin
// wear/BeamStore.kt
data class StoredBeam(
    val id: String, val name: String, val storedName: String, val mime: String,
    val kind: BeamKind, val sizeBytes: Long, val savedAt: Long,
    val mediaUri: String? = null,
)
sealed interface BeamOpenSource {
    data class Media(val uri: Uri) : BeamOpenSource
    data class PrivateFile(val file: File) : BeamOpenSource
    data object Missing : BeamOpenSource
}
object BeamRepository {
    // existing API kept; additions:
    fun openInput(context: Context, item: StoredBeam): InputStream?
    fun exists(context: Context, item: StoredBeam): Boolean
    fun resolveAudioSource(context: Context, item: StoredBeam): BeamOpenSource
}
// wear/BeamMediaStore.kt
object BeamMediaStore {
    fun isAvailable(context: Context): Boolean
    fun publishAudio(context: Context, item: StoredBeam, sourceFile: File): String?
    fun deleteAudio(context: Context, uriString: String): Boolean
    fun canRead(context: Context, uriString: String): Boolean
    fun openInput(context: Context, uriString: String): InputStream?
}
```
Storage behavior:
- `receive`: candidate audio is first written to the private `.part` then renamed to a final private file (existing size/name validation unchanged). After building `StoredBeam(mediaUri = null)`:
  - If `BeamStorageRules.shouldPublishToMediaStore(meta.kind, BeamMediaStore.isAvailable(appContext))`: call `BeamMediaStore.publishAudio(appContext, item, finalFile)`; on non-null URI, save `item.copy(mediaUri = uri)` and delete the private copy (keep `storedName` metadata for compatibility); on null/exception, keep the private file (fallback). Non-audio kinds always stay private.
  - `publishAudio`: `ContentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, ContentValues)` with `DISPLAY_NAME = BeamRules.sanitizeName(item.name)` (ensure an audio extension from `BeamRules.extensionFor(mime)` when missing), `MIME_TYPE = item.mime`, `RELATIVE_PATH = "Music/Orbit"`, `IS_PENDING = 1`; copy bytes from `sourceFile` to `openOutputStream(uri, "w")`; `update(..., IS_PENDING = 0)`; on any failure `delete(uri)` and return null. No storage permissions are added (app-owned rows on API 29+; wear minSdk 30).
- `ensureLoaded`: replace `fileFor(appContext, it).isFile` with `exists(appContext, it)`; `exists` is true if `mediaUri` resolves/reads (or query row exists) or private `fileFor(...).isFile`. Legacy private audio with null URI stays listed and playable.
- `resolveAudioSource`: use `BeamStorageRules.resolveSource(mediaUri, mediaReadable, privateFileExists)`; return `Media(uri)` when readable, else `PrivateFile(file)` when present, else `Missing`.
- `openInput`: open `contentResolver.openInputStream(uri)` for Media items, `FileInputStream` for private, null when missing.
- `delete(context, id)`: remove index entry, delete private file if present, and if `mediaUri != null` call `BeamMediaStore.deleteAudio(appContext, mediaUri)`; ignore already-missing rows; clear install state as today.
- `encodeItems`/`decodeItems`: add optional `"mediaUri"`; decode only when `BeamStorageRules.isSafeMediaUri(raw)` else null; old items without the field decode with `mediaUri = null`.
- Playback/send call sites: `BeamFilesScreen.BeamAudioPlayer` uses `resolveAudioSource` (`MediaPlayer.setDataSource(context, uri)` or `setDataSource(file.absolutePath)`); `WatchMusicService.loadTrack` uses the same; `WatchBeamSender.send`/`transfer` and `WifiPcClient` watch-file relay (around line 464) replace `BeamRepository.fileFor(...)` with `BeamRepository.openInput(...)` (streaming upload; close stream on all paths). APK/image/text viewers remain private-file based.
- Unverified/hardware: Samsung Music/Gallery visibility of `Music/Orbit` rows, MediaStore behavior on Wear OS, and delete-from-Samsung-Music sync are device gates (Task 15 checklist).

- [ ] Confirm G5 (deletion/migration policy: new audio only; legacy private audio stays in place; deleting a watch item removes the app-owned MediaStore row). Back up `Orbit-backups\orbit-mediastore-audio-<timestamp>`.
- [ ] Write `BeamStorageRulesTest` first: only `AUDIO` + available publishes (APK/IMAGE/FILE never; unavailable never); `locationFor` distinguishes null vs URI; `resolveSource` matrix (readable URI preferred; unreadable URI + private present → `PRIVATE`; unreadable + absent → `MISSING`; no URI + private → `PRIVATE`; no URI + absent → `MISSING`); `isSafeMediaUri` accepts `content://media/...`, rejects blank/http/path/traversal/whitespace/overlong. Run `:shared:testDebugUnitTest`, expect failure; implement rules, rerun green.
- [ ] Implement `BeamMediaStore.kt` and `BeamRepository` changes; update audio playback/send call sites. Run `:wearApp:testDebugUnitTest` (existing `BeamFormatTest`/`BeamProtocolTest` must stay green; add wear tests only for pure helpers if extracted).
- [ ] Build `:wearApp:assembleRelease`; verify manifest permission list unchanged (no storage permissions) and `Select-String -Pattern 'fileFor\(' wearApp\src\main` shows only private viewers/APK install/`openInput` internals, not audio playback or `WatchBeamSender`. Record gate in `docs/PROGRESS.md`; mark MediaStore/Samsung Music hardware-unverified.

---

### Task 12: Phone companion UI cleanup (gated by G7)

**Files:**
- Modify `WatchRemote/phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/MainActivity.kt`
- Modify `WatchRemote/phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/PhoneUi.kt` only if shared helpers are needed for the new layout
- Modify `WatchRemote/phoneApp/src/main/java/com/pieceofsheit/watchremote/phone/PhoneStatusProvider.kt`, `WatchActionSender.kt` (name wiring from Task 5; button wiring from Tasks 9/10)
- Modify `WatchRemote/phoneApp/src/test/java/com/pieceofsheit/watchremote/phone/WatchActionSenderTest.kt` if controller name behavior is covered there
- No phone `INTERNET`, no new permissions.

**Screens/behavior:**
- `buildUi()` creates three tab views and `buildNav()` has three items: **Home** (index 0), **Send** (1), **Settings** (2). `selectTab(index)` validates `navItems.size == 3` and indexes `[homeScroll, sendScroll, settingsScroll]`; `header()` settings icon calls `selectTab(2)`. Remove the bottom `Routines` tab.
- **Home:** keep header, search, connection hero, setup health, Orbit dashboard, quick actions, watch actions card, routines preview. The routines preview's "See all" opens a Routines sub-screen (a full-screen/section view built from the existing `buildRoutinesTab` content with a back button returning to Home) instead of switching tabs; routines actions (`RUN_ROUTINE` etc.) unchanged. Tighten copy and keep cards consistent (same padding/typography helpers in `MainActivity`/`PhoneUi`); show phone name where header/subtitle identifies the device.
- **Send:** rebuild `buildSendTab` as a clear one-page sender: `tabHeader("Send to Watch", ...)`, "Watch delivery" status card, then a labeled destination/section with explicit buttons: **Photos**, **Music**, **Note**, **File (any file including APK)**, **Installed app** (if APK export is available), each wired to the existing sender methods that `showMoreSendDialog` currently calls; remove the "More" button and `showMoreSendDialog` ambiguity (no hidden choices). Keep "Music on watch", "Transfers" with Clear finished, and "From watch" sections. Preserve all existing transfer logic, MIME handling, progress, and permission checks; only the chooser UI changes.
- **Settings:** keep background card, permissions card, add "Phone name" row (from Task 5) with dialog, keep footnote; remove dead/crowded copy. `Settings` header must not reference tab index 3.
- **Navigation/back:** sub-screen flag `showingRoutines` (or similar `mutableStateOf`) so system back from Routines returns to Home; tab switch clears it. Ensure `HOME` tab reselect closes sub-screen.

- [ ] Back up `Orbit-backups\orbit-phone-ui-<timestamp>` (copy `MainActivity.kt`, `PhoneUi.kt`).
- [ ] Implement the 3-tab `buildUi`/`buildNav`/`selectTab` changes and Routines sub-screen; compile to catch index/visibility issues (e.g. `sendScroll` indices, `visibility` setup).
- [ ] Rebuild `buildSendTab`: replace `showMoreSendDialog` call site with direct buttons; delete `showMoreSendDialog` once unused. Keep confirmation dialogs for destructive transfer clear.
- [ ] Update selected-tab/visibility logic for 3 tabs; fix `header()` settings index; run `:phoneApp:testDebugUnitTest` (46 baseline tests must stay green; add no Android UI unit tests). Build `:phoneApp:assembleRelease`; verify merged manifest still has no `INTERNET` (`Select-String -Path 'WatchRemote\phoneApp\build\intermediates\merged_manifest\release\processReleaseManifest\AndroidManifest.xml' -Pattern 'INTERNET'` after build; if path differs, search `phoneApp\build\intermediates` for merged manifest). Record gate in `docs/PROGRESS.md`.

---

### Task 13: PC UI cleanup and paired-device naming polish

**Files:**
- Modify `WatchRemote/pcApp/OrbitPC/MainWindow.xaml`, `MainWindow.xaml.cs`
- Modify `WatchRemote/pcApp/OrbitPC/Lan/LanWatchActions.cs` (pure constants/validation extracted for Task 9/10 if not already a file)
- Tests: `WatchRemote/pcApp/OrbitPC.Tests/ConfigStoreTests.cs`, `LanProtocolTests.cs` (pure name/validation cases)

**Changes:**
- **Header/Hero card:** `WatchNameText` shows `_config.WatchName` (updated live from BLE/LAN heartbeats via `WatchNameLearned` / `LanServer.WatchName` status) or "No watch paired"; subtitle shows PC name `_pcName`; pairing status pill copy stays short. Preserve existing battery/charging/connection elements.
- **Watch Actions card:** keep one primary row **Ring watch**, **Mute watch** (`WATCH_MUTE` `toggle`, label "Mute watch"/"Unmute watch" from `_watchMuted` updated by ack; use `LanWatchActions.WatchMute`), **Watch status**; secondary row **Play/Pause** (`MEDIA_CONTROL` `play_pause`), **Next** (`MEDIA_CONTROL` `next`), **Timer** (`SET_TIMER`), **Send note** (`SEND_TEXT` existing text box/flow). Remove redundant duplicate mute/cue button if present; if keeping cue-only mute, label it "Mute cues" so full mute vs cue mute are unambiguous. Collapse the approval explanation to one line: "Approve this PC on the watch: Settings > Controller access." (Show pending state from `ack.PendingApproval` / `pendingApproval`.) Use `ApplyWatchActionAck` to set `_watchMuted` from ack message/data containing "muted"/"unmuted" and render error text on failure (e.g. DND access required).
- **Files & Phone Relay card:** keep file send/receive and phone relay; if Task 10 adds "Install APK on watch" for a sent APK, label it clearly and keep `BeamPaths.isSafeId` id validation; no new file transfer behavior.
- **Settings tab:** keep `AutostartCheck`, `PcSoundCheck`, `ForgetButton` (local diagnostics), add **PC name** row (`PcNameBox`, `PcNameSaveButton`) from Task 5 with inline saved/error status; group sections with consistent card/heading styling and spacing; no new dependencies or window chrome changes.
- **Connect tab:** make pairing/watch labels use `_pcName`/`_config.WatchName`; confirm pairing code strip/pairing instructions still reference watch approval only; no protocol changes here beyond Task 4/5.
- **Build caution:** `Orbit.exe` is file-locked while running. If `Get-Process Orbit -ErrorAction SilentlyContinue` returns a process, ask the user before stopping it and before running `build-pc.ps1`; never kill by name as cleanup.

- [ ] Back up `Orbit-backups\orbit-pc-ui-<timestamp>` (copy `MainWindow.xaml`, `MainWindow.xaml.cs`, and modified test files; back up existing `Orbit.exe` path if `build-pc.ps1` will overwrite it).
- [ ] Add failing/adjusting PC tests first where pure: `LanWatchActions` validation for `WATCH_MUTE` (`on/off/toggle`, rejects other), `INSTALL_APK` safe id, and existing actions unchanged; `ConfigStoreTests` for `PcName` persisted/trimmed-on-save? (store raw; normalize at display/send). Run PC tests expecting failure, implement pure changes, rerun green.
- [ ] Edit XAML/code-behind for layout, labels, Watch Actions card wiring (`WatchAction_Click` dispatch for `WATCH_MUTE`/`MEDIA_CONTROL`/`SET_TIMER`/`SEND_TEXT`), `ApplyWatchActionAck`, and `_pcName` usage. Keep all existing event handlers/names referenced by code-behind.
- [ ] Run PC tests and build (`dotnet test`, then `powershell -ExecutionPolicy Bypass -File .\pcApp\build-pc.ps1` only after resolving running-exe permission). Do not kill `Orbit.exe`. Record gate in `docs/PROGRESS.md`.

---

### Task 14: Battery and connectivity policy wiring (gated by G9)

**Files:**
- Modify `WatchRemote/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/WifiPcClient.kt`, `WifiTvClient.kt`, `BleServer.kt`, `OrbitApp.kt`, `OutgoingCommandQueue.kt`
- Modify `WatchRemote/pcApp/OrbitPC/Lan/LanServer.cs`, `Ble/BleClient.cs` (constants/labels only where needed; keep timeouts)
- Tests: `PowerPolicyTest` (Task 2); manual/logcat verification on hardware.

**Wiring:**
- **Reconnect backoff:** `WifiPcClient.runReconnectLoop` and `WifiTvClient.runReconnectLoop` both replace hard-coded sequences (PC 3→6→12→24→30 s, TV flat 3 s) with `PowerPolicy.reconnectDelayMs(attempt)`; reset `attempt = 0` on a successful authenticated session; increment after each failure; keep Wi-Fi/network availability waits unchanged. No tight retry loop on unreachable host.
- **Heartbeats:** `WifiPcClient` heartbeat job sends `PcLanOpcode.HEARTBEAT to PcLanNames.encodeHeartbeat(WatchIdentity.name(app))` every `PowerPolicy.HEARTBEAT_INTERVAL_MS` (4 s) instead of empty payload every 2 s; `WifiTvClient` heartbeat job sends `TvOpcode.HEARTBEAT to TvNames.encodeHeartbeat(WatchIdentity.name(app))` every 4 s; both handle `HEARTBEAT_ACK` name payloads and update stored peer names (Task 5). `BleServer.sendHeartbeatNow()` cadence stays 4 s using `PowerPolicy.HEARTBEAT_INTERVAL_MS`; PC `BleClient` heartbeat timer/watcher remain 2 s/20 s timeout; `PcLanOpcode` server `LanServer` `ReceiveTimeout = 16_000` and TV `soTimeout = 16_000` remain (4 s beat < 16 s timeout); use shared `PEER_TIMEOUT_MS` where Kotlin constants exist. Heartbeat naming must survive 4 s cadence with no dropped sessions on real Wi-Fi (hardware gate).
- **Phone status polling:** in `OrbitApp`, remove the fixed `while (true)` poll loop that wakes every 25 s on all screens. Keep the resume-time refresh (`GET_ROUTINES`, `GET_APPS`, `GET_STATUS`, `WatchEcosystemPublisher.publish`). Add screen-scoped polling using `snapshotFlow { screen }`/`LaunchedEffect(screen)`:
  - `Hub` → `LinkSurface.Hub`, `Android` → `LinkSurface.Android`, everything else → `LinkSurface.Other` (no polling, no periodic wake).
  - While on Hub/Android, send `GET_STATUS` then `delay(PowerPolicy.pollIntervalMs(surface, phone.link == LinkState.Connected) ?: return@launch)` (25 s connected, 60 s disconnected); cancel immediately when the screen changes; recompute connected state each iteration.
- **Command queue wakeups:** replace `OutgoingCommandQueue`'s fixed 1.5 s retry loop with event/due-time waiting: when `_pending` is empty, suspend on `_pending.first { it.isNotEmpty() }` (no timer); when pending, compute `nextDueAt = minOf(nextAttemptAt)` and `delayMs = PowerPolicy.nextWakeDelayMs(pending.size, nextDueAt, now)`; if `delayMs == null` suspend for change; if `delayMs == 0` attempt due items; otherwise `withTimeoutOrNull(delayMs) { _pending.first { ... earliest earlier item added ... } }`. Ensure adding a new command or receiving an ack wakes the loop promptly. Keep `CommandRetryPolicy` (max 8 attempts, 2 s base doubling to 60 s, 10 min expiry, 15 s deferred retry) unchanged. Loop cancels with service/app scope as today.
- **TV discovery:** already removed from Hub in Task 6; confirm `WifiTvClient.startDiscovery` is only active while `TvScreen` is visible and stops on dispose.
- **Scope guard:** do not add background services, JobScheduler, exact alarms, wake locks, or new permissions. Keep existing foreground service behavior.

- [ ] Back up `Orbit-backups\orbit-power-policy-<timestamp>` (copy the five wear files and PC files).
- [ ] Confirm `PowerPolicyTest` covers backoff/poll/queue decisions (Task 2). Add a small pure helper test in `OutgoingCommandQueue` if a pure `nextWakeDelayMs` wrapper is added there (otherwise rely on `PowerPolicyTest`).
- [ ] Apply reconnect backoff + heartbeat payload/cadence changes in `WifiPcClient`/`WifiTvClient`/`BleServer`; run `:wearApp:testDebugUnitTest`.
- [ ] Rewrite `OrbitApp` polling effect and `OutgoingCommandQueue` wait loop; build `:wearApp:testDebugUnitTest` and `:wearApp:assembleRelease` (compile guarantees coroutine/flow APIs resolve; no new deps).
- [ ] Run PC tests; confirm no PC timeout drifted below 4 s heartbeat + margin. Record gate in `docs/PROGRESS.md`; mark battery idle measurements and heartbeat stability hardware-unverified until checklist run.

---

### Task 15: Documentation, full automated gates, and hardware verification checklist

**Files:**
- Modify `docs/PROGRESS.md`, `docs/TEST_REPORT.md`, `docs/HANDOFF.md`, `docs/PROJECT_CONTEXT.md`
- Modify `WatchRemote/README.md` only for changed user-facing behavior (Touchpad removal, 3-tab phone, Watch Actions/full-mute access, rename, MediaStore `Music/Orbit`, PC name)
- Do not edit historical entries; append dated entries (2026-12-22 or actual execution date) and keep hardware items marked **unverified** until run on devices.

- [ ] Update `docs/PROGRESS.md`: one entry per task/commit-equivalent with backup folder, files changed, exact test command and result counts, and release/PC build results.
- [ ] Update `docs/TEST_REPORT.md`: new totals per module (shared, wear, phone, PC; subtract 11 removed Touchpad tests; add new pure tests) and a table of automated vs hardware checks; do not claim 234 unless unchanged (it will change).
- [ ] Update `docs/HANDOFF.md`: current state, what was implemented, exact gate results, unresolved/unverified hardware list (see checklist below), and next actions. Keep the rule that a passing compile/test is not hardware verification.
- [ ] Update `docs/PROJECT_CONTEXT.md`: device naming/propagation, four-wedge hub and TV discovery rule, 3-tab phone, Watch Actions allowlist incl. `WATCH_MUTE`/`INSTALL_APK`, MediaStore audio + private fallback, calibration stores separation, power policy, Touchpad removal.
- [ ] Run the full automated gate from `WatchRemote`:
  ```powershell
  $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
  .\gradlew.bat :shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest --console=plain
  .\gradlew.bat :phoneApp:assembleRelease :wearApp:assembleRelease :tvApp:assembleRelease --console=plain
  & 'C:\Program Files\dotnet\dotnet.exe' test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo
  powershell -ExecutionPolicy Bypass -File .\pcApp\build-pc.ps1
  ```
  Before `build-pc.ps1`, check `Get-Process Orbit -ErrorAction SilentlyContinue`; if running, ask the user before stopping it (never kill by name). Do not overwrite `releases\Orbit-Phone/Watch/TV.apk` original-cert artifacts unless the user explicitly asks; release outputs stay under `WatchRemote\*\build\outputs\apk\release\`.
- [ ] Verify manifests one last time: wear has only the two approved new permissions (`MODIFY_AUDIO_SETTINGS`, `ACCESS_NOTIFICATION_POLICY`), phone has no `INTERNET`, no app ID/signing/dependency changes, no stored unlock secrets/mic audio to disk.
- [ ] Record hardware checklist below as **Not run** in `docs/HANDOFF.md`/`docs/TEST_REPORT.md` until actually executed.

#### Hardware verification checklist (all Not run until tested)

| # | Check | Evidence to record |
| --- | --- | --- |
| 1 | Hub: four wedges visible, names/ellipsis, all quadrant taps + center open expected screens, dimmed unpaired TV opens TV pairing, no background TV discovery on Hub, TalkBack labels | Watch screenshots/logcat; adb dumpsys/wifi |
| 2 | Rename watch, phone, PC, TV; names propagate to other screens/heartbeats; PC BLE reconnect after watch rename; legacy peers without name fields still pair/connect | Device screens + PC logs (no tokens) |
| 3 | Full mute: grant DND access via watch Settings; `WATCH_MUTE` on/off/toggle from watch, PC, phone; restores prior ringer/DND; user changes DND while muted then unmute does not clobber; missing access shows hint | `adb shell dumpsys audio`/`notification` before/after |
| 4 | `INSTALL_APK`: send APK phone→watch, trigger from PC/phone; PackageInstaller consent appears; invalid/missing id rejected | Watch screenshots/ack JSON (redact) |
| 5 | MediaStore audio: sent MP3 appears in `Music/Orbit` and playable from watch Music/Files; deletion removes row; publish failure falls back private; legacy private audio still plays; Samsung Music visibility | MediaStore query/adb + Samsung Music screenshot |
| 6 | Calibration: PC 3-pose and TV 5-pose profiles independent, migrate legacy profiles once, dwell per target, UI copy clarity | Watch screen; prefs dump values only |
| 7 | Phone UI: 3 tabs, Routines sub-screen/back, Send direct actions (Photos/Music/Note/File/APK/Installed app), transfers/from watch, Settings rename | Screenshots; adb manifest check for no INTERNET |
| 8 | PC UI: Settings PC name save/restart, Watch Actions card (Ring/Mute/Status/Media/Timer/Send note), approval hint/states, pairing status | PC screenshots/logs |
| 9 | Connectivity/battery: heartbeats 4 s on BLE/LAN/TV, reconnect backoff, status polling only on Hub/Android (25 s/60 s), queue idle no wakeups, 1 h idle drain baseline | Battery historian/logcat/battery stats |
| 10 | TV: rename TV, TV heartbeat name updates, pairing via hub→TV screen, TV Air Mouse unchanged, legacy `orbit://airmouse` opens PC Air Mouse | TV/watch screenshots; adb am start route |

---

## Backup Plan

- Before each task, create `Orbit-backups\orbit-<topic>-<timestamp>` and copy every file to be modified or deleted (especially Touchpad files, manifests, PC XAML/code-behind, `Orbit.exe` before rebuild). Record folder path in `docs/PROGRESS.md`.
- No Git commands. If a task must be abandoned, restore from the backup folder and remove only files created by that task after user confirmation.

## Self-Review / Coverage Map

- Watch icon/text defects, vector icons, mojibake cleanup → Task 6 (and `recordInstall` label cleanup in Task 6).
- Consistent device names, local rename, propagation, legacy compatibility → Tasks 1, 4, 5; tests `DeviceNamesTest`, `DeviceNameRulesTests`, `PcProtocolTest`, `BleProtocolTests`, `LanProtocolTests`, `ProtocolTest`, `EcosystemProtocolTest`.
- Always-four-wedge hub, TV wedge, no background TV discovery → Task 6 (`HubHitTestTest`, static discovery check).
- Companion UI cleanup (3 tabs, Send cleanup, Home/Settings cleanup) → Task 12.
- Elevated approved Watch Actions, full mute, APK install → Tasks 3, 9, 10, 13 (approvals G3/G4; `WatchMutePolicyTest`, `WatchActionRulesTest`).
- Shared/public music storage with private fallback → Task 11 (`BeamStorageRulesTest`, hardware gate).
- Touchpad removal + legacy route → Task 7 (`QuickRouteTest`/`OrbitRoutes`).
- PC/TV Air Mouse calibration separation/UX → Task 8 (`CalibrationStoreKeysTest`, device migration gate).
- APK/Send cleanup → Tasks 10, 12, 13.
- Battery/connectivity optimization → Tasks 2, 6, 14 (`PowerPolicyTest`, hardware gate).
- Docs and verification gates → Task 15.
- No new dependencies (no Robolectric), no signing/ID/build-system changes, no phone `INTERNET`, no stored secrets, no silent installs/unlock, no microphone audio to disk.

## Open Approvals Before Implementation

Reply with decisions on **G1–G9** in the Approval Gates table (accept defaults or specify changes), then choose execution:
1. **Subagent-driven** (fresh subagent per task with review between tasks), or
2. **Inline execution** (execute tasks in order in this session).

No source files were edited while producing this plan. The baseline automated counts (shared 32, wear 108, phone 46, PC 48 = 234) come from `docs/HANDOFF.md` and must be re-run as the first execution gate.