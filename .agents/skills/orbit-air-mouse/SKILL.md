---
name: orbit-air-mouse
description: Work on Orbit's watch air mouse (absolute orientation pointer, calibration wizard, 1 euro filter, measured deadband, bezel clicks, two-finger drag, latency/drift tuning). Use when changing AbsolutePointer, AirMouse, PointerCalibrationWizard, AirMouseScreen, calibration feel, or click/drag recognition.
---

# Orbit air mouse

> **Current (2026-12-22):** TV Air Mouse uses absolute orientation pointing
> (`AbsolutePointer`); PC Air Mouse uses the relative wrist path. Both use the
> calibration wizard. **Dwell and wrist-twist clicks are removed permanently.**
> Treat `docs/PROJECT_CONTEXT.md` and `docs/HANDOFF.md` as authoritative for
> constants/state; this skill is a task guide.

## Files
| File | Responsibility |
| --- | --- |
| `AbsolutePointer.kt` | orientation ray, curve, asymmetric ranges, deadband, 1€ filter |
| `AirMouse.kt` | sensor selection, 10 ms sampling, 15 ms sends, preview, calibration state |
| `PointerCalibrationWizard.kt` | FULL/QUICK capture, stability, drift settle, edge rejection |
| `AirMouseScreen.kt` | round-safe scrollable layout, preview, bezel clicks, two-finger drag, typing overlay |
| `MouseMapper.kt` / `ClickDetector.kt` / `MotionMath.kt` | legacy relative path; not the default |

## Sensor and axes
- Prefer `TYPE_GAME_ROTATION_VECTOR` (gyro + accelerometer, no magnetometer),
  then `TYPE_ROTATION_VECTOR`, then raw `TYPE_GYROSCOPE`.
- Sample at 100 Hz (`registerListener(..., 10_000)`); send at most every 15 ms.
- **Absolute path:** the pointer ray is the device +Y column of the rotation
  matrix (`rotation[1], [4], [7]`), so wrist roll does not move the cursor. The
  neutral pose is captured when the screen opens and on recenter; never reuse it
  across a posture change or restart.
- **Legacy relative path:** device X rotation → vertical, device Y → horizontal
  (`dx = -omegaY`, `dy = -omegaX`). This is not the default.

## Cursor pipeline (current absolute)
1. Build a neutral frame from the captured +Y ray; derive yaw/pitch per sample.
2. Response curve `0.45|t| + 0.55|t|²` per axis (edge slope ~1.55×, centre 0.45×).
3. Apply the calibration-time deadband: enter at `2.5σ`, release at `0.55×` the
   band. σ is measured during the drift step.
4. 1€ filter per axis: `minCutoff=1.8 Hz`, `beta=2.2`, `dCutoff=1.2 Hz`.
5. Map to absolute screen coordinates with per-side yaw/pitch ranges; clamp to the
   screen. Slow/Normal/Fast scale the range (1.3× / 1.0× / 0.75×), not a gain.
6. Send at 15 ms; update the on-watch preview at 33 ms; UI at 80 ms.

## Calibration
- **Full setup:** centre → right → left → top → bottom → 1.6 s drift. Each pose
  needs 700 ms within ~1.5°. The drift step ignores the first 500 ms while the
  wrist settles, then measures yaw/pitch σ.
- **Quick tune:** re-centre and re-measure noise; keep the saved ranges.
- Reject tiny edges (<5° yaw / <3° pitch); they make a side hyper-sensitive.
- The preview dot and Slow/Normal/Fast run before Save/Retry/Cancel. `Center` is
  the quick recenter chip. Preview/calibration suppresses live cursor sends.

## Clicks and drag (current, hardware-unverified)
- **Bezel left turn = left click; right turn = right click.** `RotaryClicks.clickRightForSteps`
  maps negative steps to left click and positive steps to right click; `RotaryClicks`
  keeps the remainder and caps at 4 steps per event. Haptics: light tick for left,
  long press for right.
- **Two-finger press-and-hold on the background = left button down** after a
  100 ms gate + 120 ms settle, then the pointer follows the wrist; release sends
  button up. Cancel, disconnect, app stop and PC shutdown release the button.
- **Dwell and wrist-twist clicks are removed permanently** from runtime, UI, prefs
  and detectors. `ClickDetector` remains only as a legacy relative helper; do not
  re-add dwell or twist triggers.
- If bezel direction feels inverted on a device, fix the sign in the rotary handler,
  not the pointer mapping.

## Pinch reality — do not overclaim
- No public Wear OS or Samsung API exposes a single thumb-index pinch to
  third-party apps on the Galaxy Watch6 Classic.
- Wear OS 7 `Modifier.oneHandedGesture` / `GestureEvent` exposes only
  `GESTURE_DOUBLE_PINCH` and `GESTURE_WRIST_TURN`, is Pixel Watch-first, and is
  in Wear Compose M3. Orbit stays on Material 2.
- Samsung Universal Gestures is an accessibility feature without a public API.
- IMU pinch detectors are research-grade (Xu et al. 2022: 95.7% cross-user,
  0.6 false positives/hour with a trained model and 500+ participants). A
  threshold detector must not be shipped as reliable.
- Open-source watch air mice (WearPointer, WatchPointer, WearMouse) use touch or
  buttons for clicks, not pinch.

## Tuning on hardware
- Latency: timestamp mouse packets for 60 s; target average < 30 ms, max < 60 ms.
- Drift: hold still 2 min; no visible creep. If it creeps, check the measured
  deadband/neutral first, then raise the dead zone or lower `minCutoff` before
  touching the curve.
- Jitter: lower `minCutoff` (more smoothing) only if it does not add perceptible
  lag; otherwise lower `beta`. Do not tune from feel without recording results.
- Clicks: 100 single + 50 right bezel attempts; target ≥ 95% recognized and < 1
  false positive/minute during fast pointing. Check two-finger drag release.
- Battery: compare 10 minutes of air mouse against screen-on idle.

## Gates
- `.\gradlew.bat :wearApp:testDebugUnitTest :wearApp:assembleRelease --console=plain`
- Run `AbsolutePointerTest` and `PointerCalibrationWizardTest`; the legacy path
  uses `MouseMapperTest`/`ClickDetectorTest`.
- Compilation and unit tests do not prove sensor behavior, click accuracy, drag
  release, or battery use. Record those as unverified until tested on the watch.

## Sources
- Game rotation vector: https://developer.android.com/reference/android/hardware/Sensor#TYPE_GAME_ROTATION_VECTOR
- Sensor sampling: https://developer.android.com/reference/android/hardware/SensorManager#registerListener(android.hardware.SensorEventListener,%20android.hardware.Sensor,%20int)
- Wear OS one-handed gestures: https://developer.android.com/training/wearables/compose/one-handed-gestures
- `GestureEvent`: https://developer.android.com/reference/com/google/wear/input/GestureEvent
- 1 euro filter: https://gery.casiez.net/1euro/
- WearPointer: https://gitlab.com/aa22396584/wear-pointer
- WatchPointer: https://github.com/umarz317/WatchPointer
- WearMouse: https://github.com/ginkage/wearmouse
- Xu et al., enabling hand gesture customization: https://3dvar.com/Xu2022Enabling.pdf
- Serendipity (CHI 2016): https://dl.acm.org/doi/10.1145/2858036.2858466
