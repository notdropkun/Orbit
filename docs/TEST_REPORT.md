# Test report — Orbit

Date: 2026-12-22 (final; **268/268** tests — shared 55, phone 47, wear 107, PC 59; all release APKs, PC exe and OrbitSetup.exe rebuilt from `open-source/src` and copied into `binaries/` + `installer/`; hardware unverified).

## Automated — passed (2026-12-22, round-screen fix + CLEAN_RAM + open-source package)
| Check | Command | Result |
| --- | --- | --- |
| Shared + phone + wear unit tests | `JAVA_HOME=… ./gradlew.bat :shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest --console=plain` (from `open-source/src`) | **BUILD SUCCESSFUL**; shared **55/55**, phone **47/47**, wear **107/107**, 0 failures, 0 errors, 0 skipped |
| PC unit tests | `dotnet test ./pcApp/OrbitPC.Tests/OrbitPC.Tests.csproj --nologo` (from `open-source/src`) | **Passed 59, Failed 0, Skipped 0** |
| Release APKs | `./gradlew.bat :wearApp:assembleRelease :phoneApp:assembleRelease :tvApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL in 11m 21s**; wear **3,450,341 B**, phone **1,531,832 B**, TV **910,884 B** |
| PC + installer build | `powershell -ExecutionPolicy Bypass -File ./pcApp/build-pc.ps1` (no `Orbit.exe` running) | **exit 0**; `Orbit.exe` **187,602,323 B**, `OrbitSetup.exe` **259,401,137 B**; copied to `binaries/windows/` and `installer/` |
| Manifest check | `aapt2 dump permissions` on release APKs | phone has **no `INTERNET`**; wear has `INTERNET` (LAN), `KILL_BACKGROUND_PROCESSES`, `ACCESS_NOTIFICATION_POLICY`, `REQUEST_INSTALL_PACKAGES` |

Changes checked by unit tests only: `CLEAN_RAM` allowlist/validation (shared + PC), existing action tests, all previous suites. Round-screen scrolling/padding, `WatchMemoryCleaner` runtime behavior, PC/phone new buttons and status RAM text compile and build but were not run on hardware. No watch, phone or TV was connected (only `emulator-5554` was online), so nothing was installed this pass.

Note: this pass ran from `open-source/src` (the old `WatchRemote` copy was removed after the open-source sync).

## Automated — passed (2026-12-22, hub/keyboard/dwell fixes)
| Check | Command | Result |
| --- | --- | --- |
| Shared + phone + wear unit tests | `JAVA_HOME=… ./gradlew.bat :shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL**; shared 54/54 (9 suites), phone 47/47 (11 suites), wear 107/107 (16 suites), 0 failures/errors/skips |
| PC unit tests | `dotnet test WatchRemote/pcApp/OrbitPC.Tests/OrbitPC.Tests.csproj --nologo` | **Passed 59, Failed 0, Skipped 0** |
| Release builds | `./gradlew.bat :wearApp:assembleRelease :phoneApp:assembleRelease :tvApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; wear 3,450,281 B (14:54), TV 910,884 B (14:53), phone 1,531,728 B (unchanged/up-to-date) |
| PC build | `pcApp/build-pc.ps1` (no `Orbit.exe` running) | **Built `dist/Orbit.exe`** (187,602,323 B, 14:52) |
| Install | `adb -s 10.0.0.2:35429 install -r wearApp-release.apk` | **Success** (watch SM-R965F). Phone ADB offline; phone APK and TV APK not pushed |

Changes checked by unit tests only: dynamic two/four-wedge hub hit-test, `RotaryClicks.clickRightForSteps`, dwell prefs removal, `WristPointer` without dwell/twist. Keyboard fixes (WPF dispatcher dispatch, synchronous text delivery, TV main-thread insertion) compile and pass PC unit tests but were not exercised on devices. Hub UI, TV-found prompt, bezel clicks, no accidental right click and keyboard insertion remain hardware-unverified; no TV was connected.

Review pass (2026-12-22 15:19): fixed hub overlay tap-through, saved “Later” dismissal, text-status notice timer, PC LAN/Type vs BLE motion link state, bezel click cursor pause, TV keyboard draft reset, and removed dead click-grace code. Re-ran the same gates: shared 54/54, phone 47/47, wear 107/107, PC 59/59, release APKs and PC exe built; wear APK reinstalled on watch `10.0.0.2:35429` (`Success`). Still unverified on hardware.


## Automated — passed (2026-12-22, UX/architecture pass)
| Check | Command | Result |
| --- | --- | --- |
| Shared + phone + wear unit tests | `JAVA_HOME=… ./gradlew.bat :shared:testDebugUnitTest :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL**; shared 54/54 (9 suites), phone 47/47 (11 suites), wear 110/110 (16 suites), 0 failures/errors/skips; tvApp `NO-SOURCE` |
| PC unit tests | `dotnet test WatchRemote/pcApp/OrbitPC.Tests/OrbitPC.Tests.csproj --nologo` | **Passed 59, Failed 0, Skipped 0** |
| Release APKs | `./gradlew.bat :wearApp:assembleRelease :phoneApp:assembleRelease :tvApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; phone 1,531,728 B, wear 3,450,281 B, TV 910,884 B |
| PC build | `pcApp/build-pc.ps1` (no `Orbit.exe` running at build time) | **Built `pcApp/dist/Orbit.exe`** |
| Manifest check | grep `AndroidManifest.xml` | phone has no `INTERNET`; wear lists `MODIFY_AUDIO_SETTINGS` and `ACCESS_NOTIFICATION_POLICY`; app ID unchanged |

Install check (2026-12-22 12:50, wireless ADB): `adb -s 10.0.0.5:35991 install -r phoneApp-release.apk` → **Success** (TECNO_LH8n, `lastUpdateTime` 12:50:25); `adb -s 10.0.0.2:35429 install -r wearApp-release.apk` → **Success** (SM_R965F, `lastUpdateTime` 12:50:28); TV APK pushed to phone `/sdcard/Download/Orbit-TV.apk` (910,884 B, device SHA-256 `b9dc52e6…` matched local). This is an install check only, not hardware verification.

New tests in this pass: `HubHitTestTest` (6), `QuickRouteTest` (+4 route tests), `CalibrationStoreKeysTest` (4), shared rules/tests already added in Tasks 1–3; PC tests grew with `WatchMute`/`InstallApk` validation. Hardware behavior remains unverified for all UI/device changes.

## Test environment

Date: 2026-12-21 (Android TV absolute Air Mouse + Ecosystem delivery: One Orbit, internet commands, watch music + files, approved 4A watch actions; **234/234** tests — shared 32, phone 46, wear 108, PC 48).
Environment: Windows 11, Android SDK `C:\Users\advaa\AppData\Local\Android\Sdk`, JBR 25, .NET SDK 8.0.428.

## Automated — passed (2026-12-21, Android TV absolute Air Mouse)
| Check | Command | Result |
| --- | --- | --- |
| Shared unit tests | `.\gradlew.bat :shared:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 32 tests, 0 failures, 0 skipped, 4 suites** (adds `TvProtocolTest.udpAbsoluteRoundTripsUnsignedCoordinatesAndRejectsTampering`) |
| Phone unit tests | `.\gradlew.bat :phoneApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 46 tests, 0 failures, 0 skipped, 11 suites** |
| Wear unit tests | `.\gradlew.bat :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 108 tests, 0 failures, 0 skipped, 16 suites** (adds `AbsolutePointerTest.clearAnchorDropsTheFrameUntilReanchored`) |
| TV unit tests | `.\gradlew.bat :tvApp:testDebugUnitTest --console=plain` | `NO-SOURCE` (tvApp has no unit tests) |
| PC unit tests | `& 'C:\Program Files\dotnet\dotnet.exe' test .\WatchRemote\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo` | **Passed 48, Failed 0, Skipped 0**, 109 ms |
| Release APKs | `.\gradlew.bat :phoneApp:assembleRelease :wearApp:assembleRelease :tvApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL in 2m 37s**; `phoneApp-release.apk` **1,529,964 bytes** (`09:14:25`, **0 `INTERNET`** via `aapt2 dump permissions`), `wearApp-release.apk` **3,433,773 bytes** (`10:54:41`), `tvApp-release.apk` **910,884 bytes** (`10:55:00`); `aapt2 dump badging` package `com.pieceofsheit.watchremote`, versionCode 1 / versionName 1.0 on all three |

Notes:
- Combined unit-test run after the final source edits: shared 32 (4 suites), phone 46 (11 suites), wear 108 (16 suites), PC 48 = **234 passed, 0 failed, 0 skipped**.
- TV absolute path verified by tests/protocol coverage only: `MOUSE_ABS` UDP unsigned 16-bit round-trip/clamp/HMAC tamper rejection and `AbsolutePointer.clearAnchor`; no Android TV ADB device was connected, so real TV install, pairing, cursor, clicks, dwell/twist, scroll and 5-pose calibration are unverified on hardware. Watch `SM-R965F` was not connected either.
- No manifests, dependency pins, signing keys or app IDs changed. `releases\Orbit-{Phone,Watch,TV}.apk` and `releases\OrbitSetup.exe` remain 2026-12-17 original-certificate artifacts (not overwritten); new APKs are under `WatchRemote\*\build\outputs\apk\release\`.

## Automated — passed (2026-12-21, Ecosystem Parts 1–4A)
| Check | Command | Result |
| --- | --- | --- |
| Shared unit tests | `.\gradlew.bat :shared:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 31 tests, 0 failures, 0 skipped, 4 suites** |
| Phone unit tests | `.\gradlew.bat :phoneApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 46 tests, 0 failures, 0 skipped, 11 suites** (adds `WatchActionSenderTest`, 3 tests) |
| Wear unit tests | `.\gradlew.bat :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 107 tests, 0 failures, 0 skipped, 16 suites** |
| PC unit tests | `& 'C:\Program Files\dotnet\dotnet.exe' test .\WatchRemote\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo` | **Passed 48, Failed 0, Skipped 0**, 81 ms (adds `RoutesFindPcOnlyWhenTheHandlerIsWired`, `NowPlayingPacketStaysInsideTheMtu`, `WatchActionRequestCarriesOnlyApprovedFields`, `WatchActionAckParsesApprovalAndPending`, `NowPlayingJsonIsEmptyWhenNothingPlays`, `FileMetaSanitizesNamesAndGuessesMime`) |
| PC release exe | `powershell -ExecutionPolicy Bypass -File .\WatchRemote\pcApp\build-pc.ps1` | **Built**; `releases\Orbit.exe` = `WatchRemote\pcApp\dist\Orbit.exe` **187,594,131 bytes** (`2026-12-21 09:12:37`); no installed copy updated (path absent); `OrbitSetup.exe` not rebuilt |
| Phone release APK | `.\gradlew.bat :phoneApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `phoneApp-release.apk` **1,529,964 bytes** (`2026-12-21 09:14:25`, **0 `INTERNET`** verified via `aapt2 dump permissions`) |
| Wear release APK | `.\gradlew.bat :wearApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL** (combined run `3m 9s`); `wearApp-release.apk` **3,417,389 bytes** (`2026-12-21 09:15:33`, adds `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MEDIA_PLAYBACK`) |
| TV release APK | `.\gradlew.bat :tvApp:assembleRelease --console=plain` | **UP-TO-DATE**; `tvApp-release.apk` `910,884 bytes` (`2026-12-17 19:04:18`, no tvApp changes) |

Notes:
- Unit tests ran after the final source edits: shared 31 (4 suites), phone 46 (11 suites), wear 107 (16 suites), PC 48 = **232 passed, 0 failed, 0 skipped**.
- PC build succeeded with 0 warnings / 0 errors. Android release build succeeded; phone APK has 0 `INTERNET` permissions.
- `releases\Orbit-{Phone,Watch,TV}.apk` were not overwritten (still 2026-12-17 original-certificate artifacts); only `releases\Orbit.exe` was refreshed.
- Real-device verification remains pending for all ecosystem behavior: watch music service/background playback, watch→phone beam, watch↔PC LAN files, Data Layer/LAN watch actions with approval, phone Home/Watch actions card, PC media watcher/now-playing, Find PC relay, and phone free-space check.
- **Installed in place (2026-12-21 10:25):** `adb install -r` over wireless ADB succeeded on phone `TECNO LH8n` and watch `SM-R965F`; on-device APK SHA-256 matched local (`phone 2a226484…`, `watch 2caaf9d0…`) and `firstInstallTime` was unchanged (data preserved). Installing is not hardware verification; the updated PC exe was not launched.

## Automated — passed (2026-12-19, Phone↔Watch Beam, Watch Files & Android Quick Controls)
| Check | Command | Result |
| --- | --- | --- |
| Shared unit tests | `.\gradlew.bat :shared:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 31 tests, 0 failures, 0 skipped, 4 suites** (`BeamProtocolTest`, `ProtocolTest`) |
| Phone unit tests | `.\gradlew.bat :phoneApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 37 tests, 0 failures, 0 skipped, 10 suites** (`BeamHistoryCodecTest`, `BeamProtocolJsonTest`, `ProtocolTest`) |
| Wear unit tests | `.\gradlew.bat :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 107 tests, 0 failures, 0 skipped, 16 suites** (`BeamFormatTest`) |
| PC unit tests | `dotnet test .\WatchRemote\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo` | **Passed 42, Failed 0, Skipped 0**, 213 ms |
| Phone release APK | `.\gradlew.bat :phoneApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `phoneApp-release.apk` 1,521,216 bytes (`2026-12-19 00:31:42`, **0 `INTERNET` permissions** verified via `aapt2 dump permissions`) |
| Wear release APK | `.\gradlew.bat :wearApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `wearApp-release.apk` 3,286,193 bytes (`2026-12-19 00:33:46`, includes `REQUEST_INSTALL_PACKAGES`) |
| TV release APK | `.\gradlew.bat :tvApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `tvApp-release.apk` 910,884 bytes |

Notes:
- Combined Gradle run (`:shared`, `:phoneApp`, `:wearApp` tests + `:phoneApp`, `:wearApp`, `:tvApp` release builds) completed with `BUILD SUCCESSFUL in 16m 10s` (0 compiler warnings).
- Real phone & watch hardware verification (Wear OS Data Layer streaming, Watch `MediaPlayer` / `PackageInstaller`, Installed-App APK beaming, Text note reader, DND/brightness/mute controls) remains unverified.

## Automated — passed (2026-12-18, watch surprise UI)
| Check | Command | Result |
| --- | --- | --- |
| Wear unit tests | `.\gradlew.bat :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 102 tests, 0 failures, 0 skipped, 15 suites** |
| Wear release APK | `.\gradlew.bat :wearApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL** (4m 22s combined run); `wearApp-release.apk` 3,219,997 bytes (22:31:21), new local debug certificate; `Live links` confirmed in `classes.dex` |
| Wear OS 5 emulator | AVD `OrbitWear` (API 34, x86_64, 454×454, round) + `adb install -r` of the release APK | **Installed & rendered** Hub, Settings Live links and Windows pairing; screenshots in `docs\mockups\wear-surprise-2026-12-18\` |

Notes:
- Only `wearApp` source changed (`HubScreen.kt`, `OrbitSettingsScreen.kt`, `OrbitTheme.kt`, `OrbitApp.kt`); shared/phone/PC results from 2026-12-17 (23 / 28 / 42 = 195 tests) are unaffected. Environment for this run: Windows 11, Android SDK `C:\Users\advaa\AppData\Local\Android\Sdk`, JBR 25.
- Emulator smoke only: no PC/phone peer on the emulator, so the comet's connected/connecting states, the hub TAP cue and the battery bar fill were not seen running. The Settings capture predates the final compact-label tweak; the final APK installed, but the T3 device daemon dropped before recapture. Real watch hardware remains unverified; the watch was not connected over ADB during this pass.

## Automated — passed (2026-12-09 18:04)
| Check | Command | Result |
| --- | --- | --- |
| Shared unit tests | `.\gradlew.bat :shared:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 7 tests, 0 failures, 0 skipped, 1 suite** |
| Phone unit tests | `.\gradlew.bat :phoneApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 28 tests, 0 failures, 0 skipped, 8 suites** |
| Wear unit tests | `.\gradlew.bat :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 85 tests, 0 failures, 0 skipped, 13 suites** |
| PC unit tests | `dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj -c Release --verbosity minimal` | **Passed 33, Failed 0, Skipped 0**, 375 ms |
| PC release exe | `dotnet publish .\pcApp\OrbitPC\OrbitPC.csproj -c Release -r win-x64 --self-contained -o .\pcApp\dist` | **Succeeded & startup verified (`--tray`)**; `Orbit.exe` 187,286,931 bytes (`18:01:24`, embedded `Assets/orbit.ico`) |
| Phone release APK | `.\gradlew.bat :phoneApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `phoneApp-release.apk` 1,434,828 bytes (`18:01:45`, **0 `INTERNET` permissions**) |
| Wear release APK | `.\gradlew.bat :wearApp:assembleRelease --console=plain` + `adb -s 10.0.0.4:46349 install -r` | **BUILD SUCCESSFUL & Installed (`Success`)** on `SM_R965F`; `wearApp-release.apk` 3,110,941 bytes (`18:03:05`) |

## Automated — passed (2026-12-09 17:52)
| Check | Command | Result |
| --- | --- | --- |
| Wear unit tests | `.\gradlew :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 85 tests, 0 failures, 0 skipped, 13 suites** (`parsesDirectDeviceRoutes`, `tileTargetsShowOnlyConnectedDevicesMaxThree` in `QuickRouteTest`) |
| Wear release APK | `.\gradlew :wearApp:assembleRelease --console=plain` + `adb -s 10.0.0.4:46349 install -r` | **BUILD SUCCESSFUL & Installed (`Success`)** on `SM_R965F`; `wearApp-release.apk` 3,110,945 bytes (`17:51:07`) |

## Automated — passed (2026-12-09 17:22)
| Check | Command | Result |
| --- | --- | --- |
| Wear unit tests | `.\gradlew :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 83 tests, 0 failures, 0 skipped, 13 suites** (added `validatesTvNavAndAppPackages` + TV routes in `QuickRouteTest`) |
| Wear release APK | `.\gradlew :wearApp:assembleRelease --console=plain` + `adb -s 10.0.0.4:46349 install -r` | **BUILD SUCCESSFUL & Installed (`Success`)** on `SM_R965F`; `wearApp-release.apk` 3,111,829 bytes (`17:21:07`) |

## Automated — passed (2026-12-09 17:10)
| Check | Command | Result |
| --- | --- | --- |
| Shared unit tests | `.\gradlew :shared:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 7 tests, 0 failures, 0 skipped, 1 suite** |
| Wear unit tests | `.\gradlew :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 82 tests, 0 failures, 0 skipped, 13 suites** |
| Phone unit tests | `.\gradlew :phoneApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 28 tests, 0 failures, 0 skipped, 8 suites** |
| PC unit tests | `dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --no-build` | **Passed 33, Failed 0, Skipped 0**, 39 ms |
| PC release exe | `dotnet publish .\pcApp\OrbitPC\OrbitPC.csproj -c Release -r win-x64 --self-contained -o .\pcApp\dist` | **Succeeded & running**; `Orbit.exe` 187,250,067 bytes (`17:04:19`) |
| TV release APK | `.\gradlew :tvApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `tvApp-release.apk` 867,820 bytes (`17:06:55`) |
| Phone release APK | `.\gradlew :phoneApp:assembleRelease --console=plain` + `adb -s 10.0.0.3:36723 install -r` | **BUILD SUCCESSFUL & Installed (`Success`)** on `TECNO_LH8n`; `phoneApp-release.apk` 1,434,812 bytes (`17:07:11`, **0 `INTERNET` permissions**) |
| Wear release APK | `.\gradlew :wearApp:assembleRelease --console=plain` + `adb -s 10.0.0.4:46349 install -r` | **BUILD SUCCESSFUL & Installed (`Success`)** on `SM_R965F`; `wearApp-release.apk` 3,111,385 bytes (`17:08:25`) |

## Automated — passed (2026-12-09 16:50)
| Check | Command | Result |
| --- | --- | --- |
| Shared unit tests | `.\gradlew :shared:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 7 tests, 0 failures, 0 skipped, 1 suite** |
| Wear unit tests | `.\gradlew :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 82 tests, 0 failures, 0 skipped, 13 suites** |
| Phone unit tests | `.\gradlew :phoneApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 28 tests, 0 failures, 0 skipped, 8 suites** |
| PC unit tests | `dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --no-build` | **Passed 33, Failed 0, Skipped 0**, 51 ms |
| PC release exe | `dotnet publish .\pcApp\OrbitPC\OrbitPC.csproj -c Release -r win-x64 --self-contained -o .\pcApp\dist` | **Succeeded & running**; `Orbit.exe` 187,250,067 bytes (`16:46:51`) |
| Phone release APK | `.\gradlew :phoneApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `phoneApp-release.apk` 1,434,776 bytes (`16:47:53`, **0 `INTERNET` permissions**) |
| TV release APK | `.\gradlew :tvApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `tvApp-release.apk` 867,820 bytes (`16:49:15`) |
| Wear release APK | `.\gradlew :wearApp:assembleRelease --console=plain` + `adb -s 10.0.0.5:35775 install -r` | **BUILD SUCCESSFUL & Installed (`Success`)** on `SM_R965F`; `wearApp-release.apk` 3,111,385 bytes (`16:48:55`) |

## Automated — passed (2026-12-09 16:16)
| Check | Command | Result |
| --- | --- | --- |
| Shared unit tests | `.\gradlew :shared:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 8 tests, 0 failures, 0 skipped, 1 suite** (added `TvAppInfo` JSON/chunk assembly, `TvApkUrlValidator`, `OrbitAccent`, `MUTE`/`PLAY_PAUSE` tests) |
| Wear unit tests | `.\gradlew :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 82 tests, 0 failures, 0 skipped, 13 suites** |
| Phone unit tests | `.\gradlew :phoneApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 28 tests, 0 failures, 0 skipped, 8 suites** |
| PC unit tests | `dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj` | **Passed 33, Failed 0, Skipped 0**, 51 ms |
| Phone release APK | `.\gradlew :phoneApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `phoneApp-release.apk` 1,434,596 bytes (`16:13:42`, **0 `INTERNET` permissions** verified in merged manifest) |
| TV release APK | `.\gradlew :tvApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `tvApp-release.apk` 867,800 bytes (`16:14:36`) |
| Wear release APK | `.\gradlew :wearApp:assembleRelease --console=plain` + `adb -s 10.0.0.5:35775 install -r` | **BUILD SUCCESSFUL & Installed (`Success`)** on `SM_R965F`; `wearApp-release.apk` 3,111,385 bytes (`16:15:31`) |

## Automated — passed (2026-12-09 15:59)
| Check | Command | Result |
| --- | --- | --- |
| Shared unit tests | `.\gradlew.bat :shared:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 5 tests, 0 failures, 0 skipped, 1 suite** (all 7 `OrbitCue` WAV chimes verified) |
| TV release APK | `.\gradlew.bat :tvApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `tvApp-release.apk` 850,832 bytes (`15:57:20`) |
| Wear release APK | `.\gradlew.bat :wearApp:assembleRelease --console=plain` + `adb -s 10.0.0.5:35775 install -r` | **BUILD SUCCESSFUL & Installed**; `wearApp-release.apk` 3,078,617 bytes (`15:58:05`) |
| Phone release APK | `.\gradlew.bat :phoneApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `phoneApp-release.apk` 1,433,476 bytes (`15:58:25`) |

## Automated — passed (2026-12-09 15:49)
| Check | Command | Result |
| --- | --- | --- |
| TV release APK | `.\gradlew.bat :tvApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `tvApp-release.apk` 834,448 bytes (`15:48:40`) |
| Watch APK install | `adb -s 10.0.0.5:35775 install -r ...wearApp-release.apk` | **Success** on `SM_R965F` |

## Automated — passed (2026-12-09 11:01)
| Check | Command | Result |
| --- | --- | --- |
| Shared unit tests | `.\gradlew.bat :shared:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 5 tests, 0 failures, 0 skipped, 1 suite** (`TvProtocolTest` LAN guard, ECDH+SAS, HMAC UDP motion/scroll, beacon, WAV sound DSP) |
| Wear unit tests | `.\gradlew.bat :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 82 tests, 0 failures, 0 skipped, 13 suites** (added 3-slice pie test in `HubHitTestTest`) |
| Phone unit tests | `.\gradlew.bat :phoneApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 28 tests, 0 failures, 0 skipped, 8 suites** |
| PC unit tests | `dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo --no-build` | **Passed 33, Failed 0, Skipped 0**, 91 ms |
| Wear release APK | `.\gradlew.bat :wearApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `wearApp-release.apk` 3,078,617 bytes (`10:56:15`) |
| Phone release APK | `.\gradlew.bat :phoneApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `phoneApp-release.apk` 1,433,336 bytes (`11:00:22`, **0 `INTERNET` permissions**) |
| TV release APK | `.\gradlew.bat :tvApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `tvApp-release.apk` 834,448 bytes (`10:50:04`) |
| PC self-contained exe | built 09:59:35 | `pcApp\dist\Orbit.exe` 187,241,875 bytes (live PID 1084) |

## Automated — passed (2026-12-09 10:25)
| Check | Command | Result |
| --- | --- | --- |
| Wear unit tests | `.\gradlew.bat :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 81 tests, 0 failures, 0 skipped, 13 suites** (added `twistRightDetectorFiresOnceOnDominantRollAndIgnoresAiming`) |
| Phone unit tests | `.\gradlew.bat :phoneApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 28 tests, 0 failures, 0 skipped, 8 suites** |
| PC unit tests | `dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo` | **Passed 33, Failed 0, Skipped 0** |
| Wear release APK | `.\gradlew.bat :wearApp:assembleRelease --console=plain` + `adb install -r` | **BUILD SUCCESSFUL & Installed**; `wearApp-release.apk` 3,012,913 bytes (`10:24:15`) |
| Phone release APK | `phoneApp-release.apk` (`09:32:23`) + `adb install -r` | **Installed** on `10.0.0.4:33039`; 1,430,532 bytes |
| PC self-contained exe | running live | `pcApp\dist\Orbit.exe` 187,241,875 bytes (`09:59:35`, PID 1084) |

## Automated — passed (2026-12-09 10:19)
| Check | Command | Result |
| --- | --- | --- |
| Wear unit tests | `.\gradlew.bat :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 80 tests, 0 failures, 0 skipped, 13 suites** (added `dwellDetectorRequiresMovementToArmAndFiresOnceWhenSteady`) |
| Phone unit tests | `.\gradlew.bat :phoneApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 28 tests, 0 failures, 0 skipped, 8 suites** |
| PC unit tests | `dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo` | **Passed 33, Failed 0, Skipped 0** |
| Wear release APK | `.\gradlew.bat :wearApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `wearApp-release.apk` 3,012,913 bytes (10:18:25); **pending ADB install** |
| PC self-contained exe | built 09:59:35 | `pcApp\dist\Orbit.exe` 187,241,875 bytes (no PC changes needed) |

## Automated — passed (2026-12-09 10:13)
| Check | Command | Result |
| --- | --- | --- |
| Wear unit tests | `.\gradlew.bat :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 79 tests, 0 failures, 0 skipped, 13 suites** (added `fullCalibrationOrthogonalizesPitchAxisAgainstGravity`) |
| Phone unit tests | `.\gradlew.bat :phoneApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 28 tests, 0 failures, 0 skipped, 8 suites** |
| PC unit tests | `dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo` | **Passed 33, Failed 0, Skipped 0** |
| Wear release APK | `.\gradlew.bat :wearApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `wearApp-release.apk` 3,012,913 bytes (10:12:04); **pending ADB install** |
| PC self-contained exe | built 09:59:35 | `pcApp\dist\Orbit.exe` 187,241,875 bytes (no PC code changes since 09:59) |

## Live log check (2026-12-09 10:06)
- `C:\Users\Teseract\AppData\Local\Orbit\orbit.log` confirmed `Launched PC app: Command Prompt` succeeded end-to-end (`10:06:24`). Earlier 15–16 s `BLE heartbeat missing` disconnects (`10:01–10:05`) match `MainActivity` going background/off (`onStop` -> `BleServer.stop()`).

## Automated — passed (2026-12-09 10:00)
| Check | Command | Result |
| --- | --- | --- |
| Wear unit tests | `.\gradlew.bat :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 73 tests, 0 failures, 12 suites** |
| Phone unit tests | `.\gradlew.bat :phoneApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL — 28 tests, 0 failures, 8 suites** |
| PC unit tests | `dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo` | **Passed 31, Failed 0, Skipped 0**, 105 ms |
| Wear release APK | `.\gradlew.bat :wearApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `wearApp-release.apk` 3,012,913 bytes; `com.pieceofsheit.watchremote`; **no INTERNET, no RECORD_AUDIO** |
| Phone release APK | `.\gradlew.bat :phoneApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**; `phoneApp-release.apk` 1,430,532 bytes; `com.pieceofsheit.watchremote`; **no INTERNET** |
| PC self-contained exe | `powershell -ExecutionPolicy Bypass -File .\pcApp\build-pc.ps1` | **Built** `pcApp\dist\Orbit.exe` 187,233,683 bytes (2026-12-09 09:32) |

New coverage: `PcProtocolTest` chunked UTF-8 English/Hindi/emoji/multiline framing and `TextStatus`; `TextTransferTests` multi-chunk reassembly, max-size rejection, password-field refusal, editable typing, and clipboard fallback; `ConfigStoreTests` legacy config preservation; `ProtocolTest` `InstalledApp` JSON round-trip, `RoutineValidator` bounds/URL checks, and `InstalledApps.filter`. Hardware feel, Gboard IME behavior on watch, app picker UI, BT toggle, mobile-data Data Layer, and 60 Hz UI perf remain **unverified on device**.

## Automated — passed (2026-12-09, earlier air-mouse rework)
| Check | Command | Result |
| --- | --- | --- |
| Wear unit tests | `.\gradlew.bat :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL** |
| Wear test count | parsed from the test XML reports | **75 tests, 0 failures, 0 errors, 13 suites** |
| Phone unit tests | `.\gradlew.bat :phoneApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL** (up-to-date, 26 tests unchanged) |
| PC unit tests | `dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo` | **Passed 46, Failed 0, Skipped 0**, 102 ms |
| Release artifacts | not rebuilt | watch APK/PC exe remain the 07:46–07:50 build |

New coverage: exact four-corner mapping incl. an asymmetric corner set and a
10°-rotated wrist path, centre exactness, deadband edges at each sensitivity,
tiny-movement latch, unstable-jitter rejection, tap-jolt exclusion, per-step
back/re-edit, quick-tune map preservation, and rejection of corners that do not
surround the centre. Hardware feel and calibration quality are still unverified.

## Automated — passed (2026-12-08)
| Check | Command | Result |
| --- | --- | --- |
| Wear unit tests | `.\gradlew.bat :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL** after the final UI edits |
| Wear test count | parsed from the test XML reports | **63 tests, 0 failures, 0 errors, 13 suites** |
| PC unit tests | `dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo` | **Passed 32, Failed 0, Skipped 0**, 127 ms |

## Automated — release builds (2026-12-08)
| Check | Command | Result |
| --- | --- | --- |
| Wear release APK | `.\gradlew.bat :wearApp:testDebugUnitTest :wearApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL**, 1 m 50 s; `wearApp-release.apk` 2,631,641 bytes, 19:57:16; applicationId `com.pieceofsheit.watchremote`; `RECORD_AUDIO` declared; **no INTERNET permission** |
| PC self-contained exe | `powershell -ExecutionPolicy Bypass -File .\pcApp\build-pc.ps1` | **Built** `pcApp\dist\Orbit.exe` 187,245,971 bytes, 2026-12-08 19:54 |
| PC exe smoke test | `Orbit.exe --tray`, process check after 8 s | **Alive**; log `Orbit started. Paired=True, FirstRun=False, Tray=True.`; process stopped. Window layout was not visually inspected |
| Phone release APK | not rebuilt (no phone/shared changes) | unchanged from 2026-12-07 |

## Automated — passed (2026-12-07, previous build)
| Check | Command | Result |
| --- | --- | --- |
| Android unit tests | `.\gradlew.bat :phoneApp:testDebugUnitTest :wearApp:testDebugUnitTest --console=plain` | **BUILD SUCCESSFUL**, 39 s (wear executed earlier; phone up-to-date) |
| Wear test count | parsed from the test XML reports | **44 tests, 0 failures, 0 errors, 9 suites** |
| Phone test count | parsed from the test XML reports | **26 tests, 0 failures, 0 errors, 8 suites** |
| PC unit tests | `dotnet test .\pcApp\OrbitPC.Tests\OrbitPC.Tests.csproj --nologo` | **Passed 25, Failed 0, Skipped 0**, 46 ms |

## Automated — release builds (2026-12-07, previous build)
| Check | Command | Result |
| --- | --- | --- |
| Wear release APK | `.\gradlew.bat :wearApp:assembleRelease --console=plain` | **BUILD SUCCESSFUL** (1 m 50 s); `wearApp-release.apk` 2,615,193 bytes, 22:46; installed with `adb install -r` (same debug cert, data preserved) |
| PC self-contained exe | `powershell -ExecutionPolicy Bypass -File .\pcApp\build-pc.ps1` | **Built** `pcApp\dist\Orbit.exe` 187,213,203 bytes, 22:50 |

## Test inventory
- Phone: `ProtocolTest`, `NodeSelectorTest`, `PlaybackPolicyTest`,
  `RecentsClearMatcherTest`, `RecorderSupportTest`, `RoutineTemplatesTest`,
  `ScriptParserTest`, `WatchBatteryAgeTest`.
- Wear: `AbsolutePointerTest`, `AdpcmTest`, `ClickDetectorTest`,
  `HubHitTestTest`, `LinkStateTest`, `MotionMathTest`, `MouseMapperTest`,
  `PairingLogicTest`, `PcProtocolTest`, `PointerCalibrationWizardTest`,
  `QuickRouteTest`, `RotaryClicksTest`, `SensitivityTest` (includes the Find
  phone / Flashlight routes).
- PC: `AudioTests`, `AutostartTests`, `BleProtocolTests`, `CommandRouterTests`,
  `ConfigStoreTests`, `LogTests`, `MouseAccumulatorTests`, `WindowFilterTests`.

## Hardware — verified 2026-12-07 (previous build)
### Pairing, end to end
- Watch advertised code `617815`; the PC pairing card showed the same code.
- Approve on the watch succeeded; the PC refreshed its token and logged
  `BLE session 1 authenticated; link active` at 22:49:27.
- Watch hub shows `TESERACT · Connected`; the PC card shows Connected, battery
  59%, and a live "last seen" time.
- Screenshots: `%TEMP%\watch-recover.png`, `%TEMP%\orbit-pc-recovered.png`.

### Watch→PC command path
- At 23:02:21, five seconds after session 4 authenticated, the PC log recorded
  `Minimized all windows` — the first end-to-end command observed after
  re-pairing. The triggering control (watch UI or tile) was not captured, and no
  other commands were exercised.

### Restart recovery (new watchdog)
- Watch app force-stopped ~22:49:39, then relaunched.
- Old failure mode reproduced before the fix: Windows kept the stale GATT link,
  the PC never reconnected, and the watch sat on "Connecting".
- With the fix, the PC logged `BLE heartbeat missing for 16 s; reconnecting` at
  22:49:55, ended session 1, and re-authenticated as session 2 at 22:50:05.
- Watch logged `BLE connected ... waiting for notifications` 22:50:02,
  `MTU 517` 22:50:03, `notifications enabled` 22:50:04.
- Both UIs then reported Connected. This was one trial, not the 10-minute gate.

### Tiles and app registration
- Both services are installed and reported by
  `dumpsys package com.pieceofsheit.watchremote`: `.wear.WindowsTileService` and
  `.wear.AndroidTileService`, both bound with
  `com.google.android.wearable.permission.BIND_TILE_PROVIDER`.
- **Not verified:** adding them to the carousel and rendering/using them.

### Navigation performance (60 Hz panel)
- Display reports a single mode, `480×480 @ 60.000004`.
- Baseline, 15 screen switches: 419 frames, **52 janky (12.41%)**, 50th 22 ms,
  90th 57 ms, 95th 101 ms, 99th 150 ms, 8 missed vsync, 47 slow UI frames.
- After removing the size animation and caching hub drawing: 345 frames, **45
  janky (13.04%)**, 50th 26 ms, 90th 69 ms, 42 slow UI frames.
- Repeated 3-switch rounds: ~8.5–8.9% janky frames. Across 12 cycles PSS stayed
  flat near 43 MB with 31 threads — **no cumulative leak**.
- Conclusion: the edits did not produce a repeatable win; per-screen composition
  dominates. A Perfetto trace is the next step if this must be reduced further.

### Air mouse layout and stationary cursor
- Layout captured at `%TEMP%\watch-airmouse2.png`: hint sits above the
  crosshair, no overlap; Back returns to the hub.
- Air Mouse open, watch untouched on a desk: cursor moved **0 px in 10 s**,
  consistent with bias calibration. Not conclusive on its own — a silent
  notification path would look identical — and a real motion test is still
  required.
- The closed-screen drift sample (89.5 px) was contaminated by physical mouse
  use and is **not** counted.

### Screen-off and reopen
- `MainActivity.onStop` stops the BLE server, so screen-off ends the session by
  design. At 22:54:37 the watch screen was forced off; the PC logged
  `BLE heartbeat missing for 16 s; reconnecting` at 22:54:53 and ended session 2.
- Reopening Orbit at 22:56:25 authenticated session 3; the watch hub showed
  `TESERACT · Connected`.
- This is expected foreground-only behavior. The PC cannot connect while Orbit is
  closed, but it no longer displays a stale Connected state.

### PC companion UI
- Paired and unpaired layouts captured with `PrintWindow(..., 2)`:
  `%TEMP%\orbit-ui7.png`, `%TEMP%\orbit-ui-unpaired2.png`,
  `%TEMP%\orbit-pc-recovered.png`.
- Paired window 470×750: full device name, status, battery, controls,
  read-only sensitivity, and settings footer all visible; no clipping.

## Hardware — unverified / blocking
- **Bezel clicks (new, 2026-12-08):** detent size (120 px assumed), clockwise =
  left / counter-clockwise = right, false positives while pointing, and one
  click per detent. If rotary is not delivered reliably, stop and ask for a
  fallback; do not change the mapping silently.
- **Two-finger drag (new):** two-finger detection on the real panel, the 100 ms
  hold gate, the 120 ms settle, cursor movement while the button is down, and
  release on lift, app stop, and disconnect.
- **Absolute pointing (new):** reach the whole 1366×768 screen from a comfortable
  wrist range, corners/small targets, stationary drift, slow vs fast motion,
  roll invariance, posture changes, and the five-pose calibration wizard.
- **Voice typing (new):** microphone permission prompt, capture level, MTU ≥ 517
  throughput, packet gaps, English/Hindi/mixed transcription, insertion into the
  focused field, password-field refusal, clipboard fallback, the 60 s cap, and
  that no audio/transcript is retained.
- **Air mouse feel (previous build):** the absolute mapping replaces the
  relative/twist path, so old latency/gain numbers no longer apply.
- **Tiles:** add both tiles to the carousel, check circular layout, and exercise
  every action (Air Mouse, media, Lock PC, Find phone, Flashlight).
- **Phone:** install/pair (needs a fresh 6-digit ADB pairing code); then the phone
  tile, battery/notifications, and quick actions.
- **BLE idle gate:** 10 minutes with Orbit in the foreground and the screen kept
  awake: one session, zero reconnects, heartbeat every 2 s, MTU ≥ 40. A first
  attempt held ~4.5 minutes before a deliberate screen-off ended it; that is not
  the gate.
- **Genuine radio drop:** Bluetooth off or out of range gives one disconnect and
  one reconnect (the app-restart case is verified; radio loss is not).
- **Battery:** 10 minutes of air-mouse drain versus screen-on idle.
- **Accessibility, OEM behavior, autostart/tray, second density.**
- **Pinch:** not implemented; no public API. Evidence is recorded in
  `PROGRESS.md`.

## Air-mouse accuracy + multi-provider voice (2026-12-08, later)

### Automated evidence
- `:wearApp:testDebugUnitTest` — 68 tests, 0 failures (13 suites).
  `AbsolutePointerTest` covers neutral centring, edge reach, centre precision,
  measured deadband, asymmetric ranges, range scaling, roll invariance and
  invalid poses. `PointerCalibrationWizardTest` covers per-side ranges
  (20°/24°/12°/8°), quick-tune range preservation, unstable-pose rejection,
  tiny-edge rejection and the drift settle window.
- `:phoneApp:testDebugUnitTest` — 26 tests, 0 failures (8 suites).
- `:phoneApp:assembleRelease`, `:wearApp:assembleRelease` — green. The watch APK
  still has applicationId `com.pieceofsheit.watchremote` and permissions
  `VIBRATE`, `RECORD_AUDIO`, Bluetooth; **no INTERNET** permission.
- `dotnet test` — 46/46 passed: provider registry, Anthropic unsupported,
  local-key/endpoint validation, legacy→per-provider config migration, and
  key redaction in error text and `VoiceRequest.ToString()`.
- `pcApp/build-pc.ps1` — rebuilt `pcApp\dist\Orbit.exe` (187,274,643 bytes,
  2026-12-09 07:46:43); the release exe started in tray mode without an exception.

### Install evidence (2026-12-09 07:57)
- Watch (SM-R965F, Android 16): `lastUpdateTime=2026-12-09 07:57:56`. Installed
  `base.apk` SHA-256 `bedbc5b2…7b2baf` equals `wearApp-release.apk` (2,648,025
  bytes, 07:50:25).
- Phone (TECNO LH8n, Android 14): `firstInstallTime=2026-12-09 07:57:51`.
  Installed `base.apk` SHA-256 `e94d1919…e091` equals `phoneApp-release.apk`
  (1,421,368 bytes, 2026-12-06 18:24).
- New-build smoke: PC connected at 07:59:48, MTU 517, authenticated; Minimize all
  executed at 08:01:04. This verifies install, link and one command path only.
  No Orbit process was running at 08:18; no Windows crash event was recorded.

### Live provider evidence (user-run, 2026-12-08 21:00–21:07)
- The watch (previous installed APK) connected to the new PC build at MTU 517 and
  Minimize all / Close all worked.
- The new Voice card sent real requests: a Gemini-style `HTTP 503` model-overload
  error and a DeepSeek-style `HTTP 402 Insufficient Balance` error were parsed
  and shown. No transcript was produced. (Key-fragment redaction was added later
  and is unit-tested.)
- This verifies provider selection, per-provider key storage, the test button and
  error handling on Windows; it does **not** verify successful transcription,
  OpenAI/OpenRouter/custom request shapes, or watch microphone capture.

### Not verified (this rework)
- The new calibration overlay, preview dot, quick tune and drift measurement have
  **not** run on the watch.
- No real pointing run, so the new curve/filter/deadband constants are untuned
  guesses; measure before claiming improved accuracy.
- The watch APK install gap is closed: the new watch and phone APKs are installed
  and hash-matched, but the new calibration/pointing/voice paths are still
  unexercised. The one smoke test only authenticated the link and ran Minimize
  all.
- Anthropic's unsupported path is unit-tested locally and has not been exercised
  through a watch session.
- Successful transcription is unverified: the live Gemini/DeepSeek attempts
  failed on model availability and account balance (see the live-evidence
  section). OpenAI, OpenRouter and custom endpoints were not tried.

## Test environment note
- The watch system `screen_off_timeout` is still `600000` ms from navigation
  benchmarking; `accelerometer_rotation=0`. Wireless ADB was online on
  2026-12-09 at `10.0.0.3:39497` (watch) and `10.0.0.4:39319` (phone). Set the
  watch screen timeout back to ~15 s after the hardware session.
- Auto-rotate was not enabled or written by this work and must remain off.

**No hardware item above may be reported as passed until it is run on devices.**
