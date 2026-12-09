# Pairs and connects to a Galaxy Watch over wireless ADB, then installs the watch APK.
# Run from the WatchRemote folder:
#   powershell -ExecutionPolicy Bypass -File .\connect-watch.ps1

$ErrorActionPreference = 'Stop'

$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
if (-not (Test-Path $adb)) {
    $found = Get-Command adb -ErrorAction SilentlyContinue
    if ($found) {
        $adb = $found.Source
    } else {
        Write-Host 'adb.exe was not found. Install Android SDK Platform-Tools first.' -ForegroundColor Red
        exit 1
    }
}

Write-Host ''
Write-Host 'On the watch: Settings > Developer options > Wireless debugging > Pair new device.'
Write-Host 'Keep that pairing screen open while you type the values below.'
Write-Host ''

$pairEndpoint = Read-Host 'Pairing IP:port shown in the "Pair new device" dialog (example 192.168.1.42:37123)'
$pairCode = Read-Host 'Six-digit pairing code shown on that same dialog'

Write-Host ''
Write-Host 'Pairing...'
& $adb pair $pairEndpoint $pairCode
if ($LASTEXITCODE -ne 0) {
    Write-Host ''
    Write-Host 'Pairing failed. Check the code, the port, and that the PC and watch are on the same Wi-Fi.' -ForegroundColor Red
    Write-Host 'Close the pairing dialog on the watch and tap "Pair new device" again for a fresh code.' -ForegroundColor Yellow
    exit 1
}

$defaultIp = ($pairEndpoint -split ':')[0]
Write-Host ''
Write-Host 'Now close the pairing dialog and open the main "Wireless debugging" screen on the watch.'
Write-Host 'Use the IP:port shown THERE. It is a different port from the pairing one.'
$connectEndpoint = Read-Host "Debugging IP:port (example ${defaultIp}:5555)"

Write-Host ''
Write-Host 'Connecting...'
& $adb connect $connectEndpoint
& $adb devices

$apk = Join-Path $PSScriptRoot 'wearApp\build\outputs\apk\release\wearApp-release.apk'
if (-not (Test-Path $apk)) {
    Write-Host "Watch APK not found: $apk" -ForegroundColor Red
    Write-Host 'Build it first: gradlew.bat :wearApp:assembleRelease' -ForegroundColor Yellow
    exit 1
}

Write-Host ''
Write-Host 'Installing the watch app...'
& $adb -s $connectEndpoint install -r $apk
if ($LASTEXITCODE -eq 0) {
    Write-Host ''
    Write-Host 'Done. Open "Orbit" from the watch app list.' -ForegroundColor Green
} else {
    Write-Host ''
    Write-Host 'Install failed. Run "adb devices" and make sure the watch is listed as "device" (not offline).' -ForegroundColor Red
    Write-Host "If it dropped, run: adb connect $connectEndpoint" -ForegroundColor Yellow
}
