# Connects to an Android TV / Google TV over wireless ADB, builds (unless -SkipBuild)
# and installs the latest Orbit TV APK, then launches Orbit on the TV.
#
# Quick install of the already-built TV APK:
#   powershell -ExecutionPolicy Bypass -File .\connect-tv.ps1 -SkipBuild
#
# Rebuild TV APK first and install:
#   .\connect-tv.ps1
#
# Non-interactive with TV IP (defaults to port 5555 if omitted):
#   .\connect-tv.ps1 -SkipBuild -Tv 192.168.1.102
#
# Android 11+ TVs with Wireless Debugging pairing:
#   .\connect-tv.ps1 -SkipBuild -PairTv 192.168.1.102:37123 -PairCode 123456 -Tv 192.168.1.102:41235

[CmdletBinding()]
param(
    # Debugging IP or IP:port from TV Developer options (defaults to :5555 when port omitted).
    [string]$Tv,

    # Optional pairing IP:port for Android 11+ Wireless debugging ("Pair device with pairing code").
    [string]$PairTv,

    # Optional 6-digit pairing code (prompted interactively when -PairTv is used without -PairCode).
    [string]$PairCode,

    # Install the APK already built at tvApp\build\outputs\apk\release\tvApp-release.apk.
    [switch]$SkipBuild,

    # Do not launch Orbit TV automatically after installing.
    [switch]$NoLaunch
)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$tvApk = Join-Path $root 'tvApp\build\outputs\apk\release\tvApp-release.apk'

function Find-Adb {
    if ($env:LOCALAPPDATA) {
        $candidate = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
        if (Test-Path $candidate) { return $candidate }
    }
    $found = Get-Command adb -ErrorAction SilentlyContinue
    if ($found) { return $found.Source }
    return $null
}

function Find-JavaHome {
    $candidates = @(
        $env:JAVA_HOME,
        'C:\Program Files\Android\Android Studio\jbr'
    )
    if ($env:LOCALAPPDATA) {
        $candidates += Join-Path $env:LOCALAPPDATA 'Programs\Android\android-studio\jbr'
        $candidates += Join-Path $env:LOCALAPPDATA 'Programs\Android Studio\jbr'
    }
    foreach ($candidate in $candidates) {
        if ($candidate -and (Test-Path (Join-Path $candidate 'bin\java.exe'))) {
            return $candidate
        }
    }
    $java = Get-Command java -ErrorAction SilentlyContinue
    if ($java) {
        return (Split-Path (Split-Path $java.Source -Parent) -Parent)
    }
    return $null
}

function Invoke-Adb {
    param([string[]]$AdbArguments)

    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        & $script:adb @AdbArguments
    } finally {
        $ErrorActionPreference = $previous
    }
}

function Read-Text {
    param([string]$Prompt)

    $value = Read-Host $Prompt
    if ($null -eq $value) { return '' }
    return ([string]$value).Trim()
}

function Format-Endpoint {
    param([string]$Raw)

    $trimmed = $Raw.Trim()
    if (-not $trimmed) { return '' }
    if ($trimmed -notmatch ':') { return "${trimmed}:5555" }
    return $trimmed
}

function Get-MdnsEndpoints {
    param([string]$Service)

    $endpoints = @()
    $lines = Invoke-Adb -AdbArguments @('mdns', 'services')
    foreach ($line in $lines) {
        if ($line -match "_adb-tls-$Service\._tcp\.\s+(\S+)\s*$") {
            $endpoints += $Matches[1]
        }
    }
    return $endpoints
}

function Get-ConnectedDevices {
    $devices = @()
    $lines = Invoke-Adb -AdbArguments @('devices')
    foreach ($line in $lines) {
        if ($line -match '^(\S+)\s+device\s*$') {
            $devices += $Matches[1]
        }
    }
    return $devices
}

function Test-IsTvDevice {
    param([string]$Serial)

    $chars = (Invoke-Adb -AdbArguments @('-s', $Serial, 'shell', 'getprop', 'ro.build.characteristics')) -join ''
    if ($chars -match 'tv|leanback') { return $true }
    if ($chars -match 'watch') { return $false }
    $features = (Invoke-Adb -AdbArguments @('-s', $Serial, 'shell', 'pm', 'list', 'features')) -join "`n"
    return ($features -match 'android\.software\.leanback')
}

$adb = Find-Adb
if (-not $adb) {
    Write-Host 'adb.exe was not found. Install Android SDK Platform-Tools first.' -ForegroundColor Red
    exit 1
}
$script:adb = $adb
Invoke-Adb -AdbArguments @('start-server') | Out-Null

if ($SkipBuild) {
    Write-Host 'Skipping the build (-SkipBuild).' -ForegroundColor Cyan
    if (-not (Test-Path $tvApk)) {
        Write-Host "TV APK not found: $tvApk" -ForegroundColor Red
        Write-Host 'Run once without -SkipBuild to compile tvApp-release.apk.' -ForegroundColor Yellow
        exit 1
    }
} else {
    $javaHome = Find-JavaHome
    if (-not $javaHome) {
        Write-Host 'Java was not found. Install JDK 17+ or Android Studio, then run again.' -ForegroundColor Red
        exit 1
    }
    $env:JAVA_HOME = $javaHome

    Write-Host 'Building the latest Orbit TV APK...' -ForegroundColor Cyan
    Push-Location $root
    try {
        & .\gradlew.bat :tvApp:assembleRelease --console=plain
        $buildExit = $LASTEXITCODE
    } finally {
        Pop-Location
    }
    if ($buildExit -ne 0 -or -not (Test-Path $tvApk)) {
        Write-Host 'TV build failed. Fix the error above and run again.' -ForegroundColor Red
        exit 1
    }
}

$connectedTv = $null
$knownOthers = @()
foreach ($serial in (Get-ConnectedDevices)) {
    if ($serial -like 'emulator-*') { continue }
    if (Test-IsTvDevice $serial) {
        $connectedTv = $serial
        break
    } else {
        $knownOthers += $serial
    }
}

$tvEndpoint = $null
if ($Tv) {
    $tvEndpoint = Format-Endpoint $Tv
} elseif ($connectedTv -and -not $PairTv) {
    Write-Host "Using already-connected Android TV at $connectedTv." -ForegroundColor Green
    $tvEndpoint = $connectedTv
} else {
    $pairDetected = @(Get-MdnsEndpoints 'pairing')
    $connectDetected = @(Get-MdnsEndpoints 'connect' | Where-Object { $_ -notin $knownOthers })

    Write-Host ''
    Write-Host '=== Orbit Android TV Setup ===' -ForegroundColor Cyan
    Write-Host 'Make sure your TV and this PC are on the same Wi-Fi network.'
    Write-Host 'Option A (Classic Android TV): Settings -> Device Preferences -> Developer options -> Network/ADB debugging (uses port 5555).'
    Write-Host 'Option B (Android 11+ / Google TV): Wireless debugging -> use Pair device only if not paired with this PC yet.'
    Write-Host ''

    if ($PairTv -or @($pairDetected).Count -gt 0) {
        $pairTarget = $PairTv
        if (-not $pairTarget) {
            $hint = " [detected: $($pairDetected -join ', ')]"
            $pairTarget = Read-Text "Optional pairing IP:port (press Enter to skip for port 5555)$hint"
        }
        if ($pairTarget) {
            $code = $PairCode
            if (-not $code) { $code = Read-Text 'Six-digit pairing code shown on the TV' }
            if ($code) {
                Write-Host "Pairing with TV at $pairTarget..."
                Invoke-Adb -AdbArguments @('pair', $pairTarget, $code)
                if ($LASTEXITCODE -ne 0) {
                    Write-Host 'TV pairing failed. Check the code, port, and Wi-Fi network.' -ForegroundColor Red
                    exit 1
                }
            }
        }
    }

    $hint = if (@($connectDetected).Count -gt 0) { " [detected: $($connectDetected -join ', ')]" } else { '' }
    $rawInput = Read-Text "Enter TV IP or IP:port$hint [example 192.168.1.102 or 192.168.1.102:41235]"
    if (-not $rawInput -and @($connectDetected).Count -gt 0) {
        $rawInput = $connectDetected[0]
    }
    $tvEndpoint = Format-Endpoint $rawInput
}

if (-not $tvEndpoint) {
    Write-Host 'No Android TV IP/endpoint provided.' -ForegroundColor Red
    exit 1
}

Write-Host ''
Write-Host "Connecting to Android TV at $tvEndpoint..." -ForegroundColor Cyan
Invoke-Adb -AdbArguments @('connect', $tvEndpoint) | Out-Host

$state = 'unknown'
for ($attempt = 0; $attempt -lt 16; $attempt++) {
    Start-Sleep -Milliseconds 500
    $state = (Invoke-Adb -AdbArguments @('-s', $tvEndpoint, 'get-state') 2>$null) -join ''
    if ($state -eq 'device') { break }
}

if ($state -ne 'device') {
    Write-Host "TV is not ready yet (state: $state)." -ForegroundColor Yellow
    Write-Host 'Look at your TV screen for an "Allow USB/Network debugging?" popup, check "Always allow from this computer", select Allow, and run this script again.' -ForegroundColor Yellow
    exit 1
}

Write-Host "TV connected ($tvEndpoint). Installing Orbit TV..." -ForegroundColor Cyan
$installOut = Invoke-Adb -AdbArguments @('-s', $tvEndpoint, 'install', '-r', $tvApk) 2>&1
$installOut | Out-Host
if ($LASTEXITCODE -ne 0) {
    if (($installOut -join "`n") -match 'INSTALL_FAILED_UPDATE_INCOMPATIBLE') {
        Write-Host 'Signature mismatch with an older build. Reinstalling cleanly...' -ForegroundColor Yellow
        Invoke-Adb -AdbArguments @('-s', $tvEndpoint, 'uninstall', 'com.pieceofsheit.watchremote') | Out-Host
        Invoke-Adb -AdbArguments @('-s', $tvEndpoint, 'install', $tvApk) | Out-Host
        if ($LASTEXITCODE -ne 0) { exit 1 }
    } else {
        Write-Host 'TV APK installation failed.' -ForegroundColor Red
        exit 1
    }
}

Write-Host 'Orbit TV APK installed successfully!' -ForegroundColor Green

if (-not $NoLaunch) {
    Write-Host 'Launching Orbit on the TV...' -ForegroundColor Cyan
    Invoke-Adb -AdbArguments @('-s', $tvEndpoint, 'shell', 'am', 'start', '-n', 'com.pieceofsheit.watchremote/com.pieceofsheit.watchremote.tv.TvActivity') | Out-Host
    Write-Host 'Reminder: on first launch, enable Orbit under TV Accessibility Settings so cursor, clicks, and bezel scroll work across apps.' -ForegroundColor Yellow
}
