# Pairs and connects to an Android phone over wireless ADB, then installs the phone APK.
# Run from the WatchRemote folder:
#   powershell -ExecutionPolicy Bypass -File .\connect-phone.ps1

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
Write-Host 'On the phone: Settings > Developer options > Wireless debugging.'
Write-Host 'Tap "Pair device with pairing code" and keep that dialog open.'
Write-Host 'The phone and this PC must be on the same Wi-Fi network.'
Write-Host ''

$pairEndpoint = Read-Host 'Pairing IP:port shown on the phone (example 192.168.1.50:37123)'
$pairCode = Read-Host 'Six-digit pairing code shown on the phone'

Write-Host ''
Write-Host 'Pairing...'
& $adb pair $pairEndpoint $pairCode
if ($LASTEXITCODE -ne 0) {
    Write-Host ''
    Write-Host 'Pairing failed. Check the code, the port, and that the PC and phone are on the same Wi-Fi.' -ForegroundColor Red
    Write-Host 'Close the pairing dialog on the phone and tap "Pair device with pairing code" again.' -ForegroundColor Yellow
    exit 1
}

$defaultIp = ($pairEndpoint -split ':')[0]
Write-Host ''
Write-Host 'Now close the pairing dialog and look at the main "Wireless debugging" screen.'
Write-Host 'Use the IP:port shown THERE. It is a different port from the pairing one.'
$connectEndpoint = Read-Host "Debugging IP:port (example ${defaultIp}:5555)"

Write-Host ''
Write-Host 'Connecting...'
& $adb connect $connectEndpoint
& $adb devices

$apk = Join-Path $PSScriptRoot 'phoneApp\build\outputs\apk\release\phoneApp-release.apk'
if (-not (Test-Path $apk)) {
    Write-Host "Phone APK not found: $apk" -ForegroundColor Red
    Write-Host 'Build it first: gradlew.bat :phoneApp:assembleRelease' -ForegroundColor Yellow
    exit 1
}

Write-Host ''
Write-Host 'Installing the phone app...'
& $adb -s $connectEndpoint install -r $apk
if ($LASTEXITCODE -eq 0) {
    Write-Host ''
    Write-Host 'Done. Open "Orbit" on the phone and grant the permissions it asks for.' -ForegroundColor Green
} else {
    Write-Host ''
    Write-Host 'Install failed. Run "adb devices" and make sure the phone is listed as "device" (not offline).' -ForegroundColor Red
    Write-Host "If it dropped, run: adb connect $connectEndpoint" -ForegroundColor Yellow
}
