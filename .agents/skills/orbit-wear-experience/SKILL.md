---
name: orbit-wear-experience
description: UI and interaction guide for the Orbit Wear OS app (split hub, screens, air mouse, tile, theme). Use when editing orbit wearApp Compose UI, navigation, dial geometry, motion, or tile presentation; preserves the existing Material 2 design language.
---

# Orbit wear experience

The watch is the only controller. UI must stay legible on a round screen, work
one-handed, and feel like one product on both halves.

## Current stack
- Kotlin + Jetpack Compose with `androidx.wear.compose:compose-material` **1.7.2**
  (Material **2**, not M3), `compose-foundation`, Compose BOM 2026.03.01.
- Release build is required on device; debug Compose janks.
- Do not migrate to Wear Compose M3 as part of an unrelated change. `wear-compose-m3`
  is available for an explicitly approved migration only.

## Key files (`src/wearApp/src/main/java/com/pieceofsheit/watchremote/wear`)
| File | Responsibility |
| --- | --- |
| `OrbitApp.kt` | Screen state machine, back handling, lifecycle |
| `HubScreen.kt` / `HubHitTest.kt` | Split circle, diagonal slash, gear, hit testing |
| `AndroidScreen.kt` | Phone commands, routines, brightness/volume, recording |
| `OrbitSettingsScreen.kt` | Pairing, sensitivity, controller access, forget |
| `ActionsScreen.kt` | Pending controller approvals, approved controllers, local watch actions (ring, timer, clean RAM, mute) |
| `AirMouseScreen.kt` / `AirMouse.kt` / `AbsolutePointer.kt` / `PointerCalibrationWizard.kt` | Scrollable round-safe Air Mouse, calibration/preview, bezel left/right clicks, two-finger drag, typing overlay |
| `OrbitTheme.kt` | Colors, shared components, scrollbar, chips |
| `OrbitTileService.kt` | Tile buttons and quick-action routing |
| `WatchRepository.kt` / `WatchRemoteClient.kt` | State cache and data-layer sends |

## Design rules
- Hub: full-screen circle. With no TV: sharp diagonal slash, **PC upper-left**,
  **Phone lower-right**, small centre **Settings** circle. With TV paired or found:
  four wedges — **PC top**, **Android right**, **TV bottom**, **Settings left**.
  TV discovery runs in `OrbitApp` while resumed; a found TV shows Pair/Later, then
  Confirm code overlays that block taps to the wedges.
- Pairing cards disappear when paired; they return on disconnect/forget.
  Half dots: green = paired+connected, muted = paired+offline, red = dropped.
- Use the existing `OrbitTheme` colors and components; keep button sizes large
  enough for a fingertip and respect the round safe area. On round screens, make
  layout columns scrollable with 44–48 dp top/bottom padding (or use
  `ScalingLazyColumn` with top 34 dp / bottom 32–34 dp padding) so corner buttons
  can scroll to the centre. Never leave edge buttons in a fixed non-scrollable
  column.
- Navigation stays shallow (hub → device/settings → detail). Back always returns
  toward the hub; do not trap the user in a screen.
- Air mouse keeps the screen on while open; cancel/stop the sensor and heartbeats
  on leave (`onStop`) to protect battery. The calibration overlay replaces the
  normal chips; preview/calibration must suppress live cursor sends. Bezel left
  turn = left click, right turn = right click; no dwell or twist clicks.
- Tile actions are shortcuts, not a persistent remote. Phone tile actions fire
  immediately; Windows actions open the short one-shot screen with the 8 s wait
  and a clear "PC not connected" fallback.
- Respect reduced/ambient behavior and system back gestures; test on the physical
  round display, not only a preview or emulator.

## Verify
- Compile: `.\gradlew.bat :wearApp:assembleRelease --console=plain`.
- Geometry/hit-test changes: run `HubHitTestTest`, then check on-device taps near
  the slash, the gear, and the circle edge.
- Any motion change: confirm it does not drop frames on the release build.
