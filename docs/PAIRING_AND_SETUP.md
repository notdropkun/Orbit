# Pairing & Setup Guide (PC, Watch, Phone, and TV)

Follow these steps after installing the apps from `binaries/` and building `OrbitSetup.exe` / `Orbit.exe` with `src/pcApp/build-pc.ps1` (or taking them from a GitHub Release).

---

## 1. Windows PC Setup & Watch Pairing (Bluetooth LE)

1. Run **`OrbitSetup.exe`** on Windows 10/11 (or launch `Orbit.exe`).
2. Make sure Windows **Bluetooth** is turned ON.
3. On your **Galaxy Watch / Wear OS watch**, open **Orbit**, grant Bluetooth permissions when prompted, and tap **Windows**.
4. Tap **Pair PC** on the watch — a **6-digit pairing code** appears.
5. On Windows, open the **Orbit** window (from Start Menu, Desktop, or the system tray icon) and click **Pair watch** (or right-click the tray icon -> **Pair watch**).
6. Select your watch from the scan list and click **Pair selected watch**.
7. Confirm that both screens display the exact same 6-digit code, then tap **Approve** on the watch.

> **Tip**: Keep the watch close to the PC during initial pairing (`MTU >= 40` is required). Once paired, future launches reconnect automatically whenever the watch app is open.

---

## 2. Android Phone Setup & Watch Pairing (Wear OS Data Layer)

1. Install **`binaries\phone\Orbit-Phone.apk`** on your Android phone (must already be paired with your watch via Galaxy Wearable / Wear OS app).
2. Open **Orbit** on the phone and grant all permissions needed for the actions you plan to use:
   - **Camera** — Flashlight toggle
   - **Notification access** — Active media track control
   - **Do Not Disturb access** — Silent ringer & DND routine steps
   - **Modify system settings** — Brightness routine steps
   - **Accessibility → Orbit** — Screen lock/unlock & UI routine recording/playback
   - **Notifications** — Foreground service indicator
   - **Battery usage → Unrestricted** (Samsung: *Settings -> Apps -> Orbit -> Battery -> Unrestricted*) so the watch can wake the phone reliably
3. Turn ON **Start with phone** inside the Orbit phone app.
4. On your watch, open **Orbit → Phone** -> tap **Pair Phone** (or it auto-detects the connected Wear OS node).

---

## 3. Android TV / Google TV Setup & Watch Pairing (Wi-Fi LAN)

1. Install **`binaries\tv\Orbit-TV.apk`** onto your TV using `adb` (or `src\connect-tv.ps1 -SkipBuild`).
2. Open **Orbit** on the TV.
3. Enable **Accessibility → Orbit** inside TV Settings so Orbit can draw the spatial cursor and perform clicks/scrolls/key events. (Also allow "Display over other apps" if prompted.)
4. Make sure your **Watch** and **TV** are connected to the **same local Wi-Fi network** (Router AP isolation disabled).
5. On the TV app, select **Pair New Device** (a 6-digit code appears and the TV broadcasts an encrypted LAN beacon).
6. On the Watch **Hub** screen, tap the **Discovered TV** prompt (or go to **Settings → Android TV**), verify the 6-digit code matches the TV, and tap **Approve**.

---

## 4. Installing APKs Manually with ADB

If you have Android Platform Tools (`adb`) installed:

```powershell
# List connected USB or Wi-Fi ADB devices
adb devices -l

# Connect wirelessly (if USB isn't attached)
adb connect <DEVICE_IP>:<PORT>

# Install matching APKs
adb -s <WATCH_SERIAL> install -r .\binaries\watch\Orbit-Watch.apk
adb -s <PHONE_SERIAL> install -r .\binaries\phone\Orbit-Phone.apk
adb -s <TV_SERIAL>    install -r .\binaries\tv\Orbit-TV.apk
```

Or run the all-in-one helper:
```powershell
powershell -ExecutionPolicy Bypass -File .\installer\Install-All.ps1
```
