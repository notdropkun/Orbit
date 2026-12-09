# Orbit Icons & Visual Assets

All Orbit brand marks, app launcher icons, TV banner, Windows `.ico`, and Android action vector icons are collected here inside [`icons/`](../icons/) for easy browsing, reuse, or replacement.

## Primary App Icons

| Asset | Preview | Used On | Source File |
| --- | --- | --- | --- |
| **Unified Orbit App Icon** (`256px` PNG & SVG) | ![Orbit App Icon](../icons/orbit-app-icon.png) | Watch Launcher, Phone Launcher, TV App Icon, PC Titlebar | `src/wearApp/.../drawable/ic_launcher.xml`<br>`src/phoneApp/.../drawable/ic_launcher.xml`<br>`src/tvApp/.../drawable/tv_icon.xml` |
| **Windows System Tray & EXE Icon** (`128px` PNG & multi-size `.ico`) | ![Orbit Tray Icon](../icons/orbit-tray-icon.png) | Windows `Orbit.exe`, `OrbitSetup.exe`, Desktop/Start Menu shortcuts, Tray | `icons/orbit-pc.ico`<br>`src/pcApp/OrbitPC/Assets/orbit.ico`<br>`src/pcApp/OrbitPC/Tray/TrayIcon.cs` |
| **Android TV Leanback Banner** (`480x270` PNG & SVG) | ![Orbit TV Banner](../icons/orbit-tv-banner.png) | Android TV Home Screen Channel / Launcher Card | `src/tvApp/.../drawable/tv_banner.xml` |

---

## Exported SVG Vector Collection (`icons/svg/`)

Every vector drawable used in the Android apps is exported as standard `.svg` inside `icons/svg/`:

- **App & Identity**: `tv_icon.svg`, `tv_banner.svg`, `wear_ic_launcher.svg`, `phone_ic_launcher.svg`, `phone_ic_orbit.svg`, `phone_ic_notification.svg`
- **Media & Navigation**: `phone_ic_play_pause.svg`, `phone_ic_previous.svg`, `phone_ic_next.svg`, `phone_ic_arrow_up.svg`, `phone_ic_arrow_down.svg`, `phone_ic_refresh.svg`, `phone_ic_settings.svg`
- **Phone Hardware & Actions**: `phone_ic_volume_up.svg`, `phone_ic_volume_down.svg`, `phone_ic_ring.svg`, `phone_ic_flashlight.svg`, `phone_ic_lock.svg`, `phone_ic_unlock.svg`, `phone_ic_record.svg`, `phone_ic_stop_record.svg`, `phone_ic_stop.svg`, `phone_ic_copy.svg`, `phone_ic_delete.svg`

> **Watch UI Glyphs**: On Wear OS (`wearApp`), crisp icons for Back, Keyboard, Apps, Volume, Lock, Flashlight, Ring, Record, Trash, and Settings are rendered procedurally on Compose `Canvas` inside `src/wearApp/src/main/java/com/pieceofsheit/watchremote/wear/OrbitTheme.kt` (`OrbitGlyph`).

---

## How to Swap / Customize All App Icons

1. Replace the SVG/vector path in:
   - `src/wearApp/src/main/res/drawable/ic_launcher.xml`
   - `src/phoneApp/src/main/res/drawable/ic_launcher.xml` and `ic_orbit.xml`
   - `src/tvApp/src/main/res/drawable/tv_icon.xml` and `tv_banner.xml`
2. Replace `src/pcApp/OrbitPC/Assets/orbit.ico` (with `16, 24, 32, 48, 64, 256 px` PNG frames) and update `CreateIcon()` in `src/pcApp/OrbitPC/Tray/TrayIcon.cs` + header canvas in `MainWindow.xaml`.
3. Rebuild all releases (`.\pcApp\build-pc.ps1` and `.\gradlew.bat :wearApp:assembleRelease :phoneApp:assembleRelease :tvApp:assembleRelease`).
