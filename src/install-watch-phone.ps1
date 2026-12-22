# Installs the release phone app on the phone, the release wear app on the
# watch (both over ADB), and copies the TV APK to the phone's Download folder.
#
# Usage (after wireless ADB or USB ADB shows both devices in `adb devices`):
#   powershell -ExecutionPolicy Bypass -File .\install-watch-phone.ps1
#   powershell -ExecutionPolicy Bypass -File .\install-watch-phone.ps1 -PhoneSerial 10.0.0.4:39319 -WatchSerial 10.0.0.5:35775

param(
    [string]$PhoneSerial = '',
    [string]$WatchSerial = ''
)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
if (-not (Test-Path $adb)) {
    $adbCmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($null -eq $adbCmd) {
        Write-Host 'adb.exe not found. Install Android platform-tools first.' -ForegroundColor Red
        exit 1
    }
    $adb = $adbCmd.Source
}

$phoneApk = Join-Path $root 'phoneApp\build\outputs\apk\release\phoneApp-release.apk'
$wearApk = Join-Path $root 'wearApp\build\outputs\apk\release\wearApp-release.apk'
$tvApk = Join-Path $root 'tvApp\build\outputs\apk\release\tvApp-release.apk'
foreach ($apk in @($phoneApk, $wearApk, $tvApk)) {
    if (-not (Test-Path $apk)) {
        Write-Host "Missing APK: $apk. Build release APKs first." -ForegroundColor Red
        exit 1
    }
}

function Get-AdbDevices {
    $result = & $adb devices
    $list = @()
    foreach ($line in $result) {
        if ($line -match '^(\S+)\s+device$') { $list += $Matches[1] }
    }
    return $list
}

function Test-IsWatch([string]$Serial) {
    $model = (& $adb -s $Serial shell getprop ro.product.model 2>$null | Out-String).Trim()
    $chars = (& $adb -s $Serial shell getprop ro.build.characteristics 2>$null | Out-String).Trim()
    $name = (& $adb -s $Serial shell getprop ro.product.name 2>$null | Out-String).Trim()
    return ($model -match 'SM-R|Galaxy Watch|Watch\d') -or ($chars -match 'watch') -or ($name -match 'watch')
}

$devices = Get-AdbDevices
if ($devices.Count -eq 0) {
    Write-Host 'No ADB devices connected.' -ForegroundColor Red
    Write-Host 'Enable Wireless debugging on the phone and watch, connect both with adb connect <ip:port>, then run this script again.'
    exit 1
}

if (-not $PhoneSerial -or -not $WatchSerial) {
    foreach ($serial in $devices) {
        if (Test-IsWatch $serial) {
            if (-not $WatchSerial) { $WatchSerial = $serial }
        } else {
            if (-not $PhoneSerial) { $PhoneSerial = $serial }
        }
    }
}

if (-not $PhoneSerial -or -not $WatchSerial) {
    Write-Host "Could not identify both devices. Connected: $($devices -join ', ')" -ForegroundColor Red
    Write-Host 'Pass -PhoneSerial and -WatchSerial explicitly.'
    exit 1
}

if ($PhoneSerial -eq $WatchSerial) {
    Write-Host 'Phone and watch serials are the same. Pass different serials.' -ForegroundColor Red
    exit 1
}

Write-Host "Phone: $PhoneSerial -> phoneApp-release.apk" -ForegroundColor Cyan
& $adb -s $PhoneSerial install -r $phoneApk
if ($LASTEXITCODE -ne 0) { Write-Host 'Phone install failed.' -ForegroundColor Red; exit 1 }

Write-Host "Watch: $WatchSerial -> wearApp-release.apk" -ForegroundColor Cyan
& $adb -s $WatchSerial install -r $wearApk
if ($LASTEXITCODE -ne 0) { Write-Host 'Watch install failed.' -ForegroundColor Red; exit 1 }

Write-Host "Copying TV APK to phone Download folder..." -ForegroundColor Cyan
& $adb -s $PhoneSerial push $tvApk /sdcard/Download/Orbit-TV.apk
if ($LASTEXITCODE -ne 0) { Write-Host 'TV APK copy failed.' -ForegroundColor Red; exit 1 }

Write-Host 'Done: phone app installed, watch app installed, TV APK copied to phone Download/Orbit-TV.apk.' -ForegroundColor Green
