# Interactive All-in-One Installer for Orbit (PC + Watch + Phone + TV)
# Usage:
#   powershell -ExecutionPolicy Bypass -File .\Install-All.ps1
[CmdletBinding()]
param(
    [switch]$PcOnly,
    [switch]$SkipPc,
    [string]$WatchEndpoint,
    [string]$PhoneEndpoint,
    [string]$TvEndpoint
)

$ErrorActionPreference = 'Stop'
$scriptDir = $PSScriptRoot
$rootDir = Split-Path $scriptDir -Parent
$binDir = Join-Path $rootDir 'binaries'

Write-Host '=== Orbit Multi-Device Installer ===' -ForegroundColor Cyan

# 1. Windows PC Desktop Installation
if (-not $SkipPc) {
    $setupExe = Join-Path $scriptDir 'OrbitSetup.exe'
    $portableExe = Join-Path $binDir 'windows\Orbit.exe'
    if (Test-Path $setupExe) {
        $choice = Read-Host 'Install Orbit desktop app on this PC (Start Menu, Desktop, Startup)? [Y/n]'
        if ($choice -eq '' -or $choice -match '^[Yy]') {
            Write-Host 'Running OrbitSetup.exe --silent...' -ForegroundColor Yellow
            $proc = Start-Process -FilePath $setupExe -ArgumentList '--silent' -Wait -PassThru
            if ($proc.ExitCode -ne 0) { throw "OrbitSetup.exe failed with exit code $($proc.ExitCode)" }
            Write-Host 'Installed Orbit on PC (Start Menu, Desktop, Startup Apps enabled).' -ForegroundColor Green
        }
    } elseif (Test-Path $portableExe) {
        Write-Host "OrbitSetup.exe not found; portable exe available at $portableExe" -ForegroundColor Yellow
    } else {
        Write-Host 'No Windows executable found under installer/ or binaries/windows/.' -ForegroundColor Red
    }
}

if ($PcOnly) { exit 0 }

# 2. Android Devices via ADB (Watch, Phone, TV)
$adb = Get-Command adb -ErrorAction SilentlyContinue | Select-Object -ExpandProperty Source
if (-not $adb) {
    $sdkAdb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
    if (Test-Path $sdkAdb) { $adb = $sdkAdb }
}

if (-not $adb) {
    Write-Host ''
    Write-Host 'ADB (Android Platform Tools) was not found on this PC.' -ForegroundColor Yellow
    Write-Host 'To sideload APKs to Watch, Phone, or TV, install platform-tools or use binaries\:' -ForegroundColor Gray
    Write-Host "  Watch: $(Join-Path $binDir 'watch\Orbit-Watch.apk')"
    Write-Host "  Phone: $(Join-Path $binDir 'phone\Orbit-Phone.apk')"
    Write-Host "  TV:    $(Join-Path $binDir 'tv\Orbit-TV.apk')"
    exit 0
}

function Install-DeviceApk {
    param(
        [string]$Label,
        [string]$ApkRelativePath,
        [string]$PresetEndpoint
    )
    $apk = Join-Path $binDir $ApkRelativePath
    if (-not (Test-Path $apk)) {
        Write-Host "Missing $Label APK at $apk" -ForegroundColor Red
        return
    }
    $ans = Read-Host "Install Orbit on $Label now? [y/N]"
    if ($ans -notmatch '^[Yy]') { return }

    if ($PresetEndpoint) {
        & $adb connect $PresetEndpoint | Out-Host
    } else {
        Write-Host 'Connected ADB devices:' -ForegroundColor Gray
        & $adb devices -l | Out-Host
        $ep = Read-Host "Enter $Label wireless ADB ip:port (or leave blank if already attached via USB/Wi-Fi)"
        if ($ep) {
            if ($ep -notmatch ':') { $ep = "$ep:5555" }
            & $adb connect $ep | Out-Host
        }
    }

    $connected = (& $adb devices) | Select-String '\tdevice$' | ForEach-Object { ($_ -split '\s+')[0] }
    if (-not $connected) {
        Write-Host "No active ADB device found for $Label." -ForegroundColor Red
        return
    }
    if ($connected.Count -eq 1) {
        $target = $connected[0]
    } else {
        Write-Host 'Select device serial:' -ForegroundColor Gray
        for ($i = 0; $i -lt $connected.Count; $i++) { Write-Host "  [$i] $($connected[$i])" }
        $idx = [int](Read-Host 'Index')
        $target = $connected[$idx]
    }
    Write-Host "Installing $Label APK to $target..." -ForegroundColor Yellow
    & $adb -s $target install -r $apk | Out-Host
}

Write-Host ''
Install-DeviceApk -Label 'Galaxy Watch / Wear OS' -ApkRelativePath 'watch\Orbit-Watch.apk' -PresetEndpoint $WatchEndpoint
Install-DeviceApk -Label 'Android Phone' -ApkRelativePath 'phone\Orbit-Phone.apk' -PresetEndpoint $PhoneEndpoint
Install-DeviceApk -Label 'Android TV / Google TV' -ApkRelativePath 'tv\Orbit-TV.apk' -PresetEndpoint $TvEndpoint

Write-Host ''
Write-Host 'Setup complete! See docs\PAIRING_AND_SETUP.md to pair your devices.' -ForegroundColor Green
