# Builds the latest phone + watch APKs, connects both over wireless ADB,
# then installs the matching APK on each device.
#
# Interactive (prompts for pairing/debugging endpoints):
#   powershell -ExecutionPolicy Bypass -File .\connect-both.ps1
#
# Reuse an existing connection (no prompts when both are already connected):
#   .\connect-both.ps1
#
# Non-interactive after the first pairing:
#   .\connect-both.ps1 -Phone 192.168.1.100:41235 -Watch 192.168.1.101:5555
#
# Install existing APKs without rebuilding:
#   .\connect-both.ps1 -SkipBuild

[CmdletBinding()]
param(
    # Debugging IP:port from the main Wireless debugging screen.
    [string]$Phone,
    [string]$Watch,

    # Pairing IP:port from the "Pair device with pairing code" dialog.
    # The six-digit code is still requested at the prompt.
    [string]$PairPhone,
    [string]$PairWatch,

    # Use the APKs already in build\outputs instead of running Gradle.
    [switch]$SkipBuild
)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot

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
    $localStudio = $null
    $localAndroidStudio = $null
    if ($env:LOCALAPPDATA) {
        $localStudio = Join-Path $env:LOCALAPPDATA 'Programs\Android Studio\jbr'
        $localAndroidStudio = Join-Path $env:LOCALAPPDATA 'Programs\Android\android-studio\jbr'
    }
    $candidates = @(
        $env:JAVA_HOME,
        'C:\Program Files\Android\Android Studio\jbr',
        $localStudio,
        $localAndroidStudio
    )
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

    # adb writes routine failures to stderr; keep them as output instead of
    # letting $ErrorActionPreference = 'Stop' abort before we check the exit code.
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

function Get-DeviceKind {
    param([string]$Serial)

    $chars = (Invoke-Adb -AdbArguments @('-s', $Serial, 'shell', 'getprop', 'ro.build.characteristics')) -join ''
    if (-not $chars) { return 'unknown' }
    if ($chars -match 'watch') { return 'watch' }
    if ($chars -match 'tv|leanback') { return 'tv' }
    return 'phone'
}

function Invoke-Pairing {
    param(
        [string]$Name,
        [string]$PairEndpoint,
        [string]$PairExample,
        [string[]]$Detected
    )

    if (-not $PairEndpoint) {
        $hint = ''
        if (@($Detected).Count -gt 0) {
            $hint = " [detected: $($Detected -join ', ')]"
        }
        $PairEndpoint = Read-Text "Pairing IP:port for the $Name (blank to skip)$hint [example $PairExample]"
        if (-not $PairEndpoint) { return $true }
    }

    $pairCode = Read-Text 'Six-digit pairing code'
    if (-not $pairCode) {
        Write-Host "Pairing skipped: no code entered for the $Name." -ForegroundColor Yellow
        return $true
    }

    Write-Host "Pairing the $Name..."
    Invoke-Adb -AdbArguments @('pair', $PairEndpoint, $pairCode)
    if ($LASTEXITCODE -ne 0) {
        Write-Host "Pairing failed for the $Name. Check the code, the port, and that both are on the same Wi-Fi." -ForegroundColor Red
        return $false
    }
    return $true
}

function Resolve-ConnectEndpoint {
    param(
        [string]$Name,
        [string]$Given,
        [string]$Connected,
        [string[]]$Detected,
        [string]$ConnectExample
    )

    if ($Given) { return $Given.Trim() }

    if ($Connected) {
        Write-Host "Using the already-connected $Name at $Connected." -ForegroundColor Green
        return $Connected
    }

    $default = $null
    if (@($Detected).Count -gt 0) { $default = $Detected[0] }

    $hint = ''
    if ($default) { $hint = " [detected: $($Detected -join ', ')]" }

    $endpoint = Read-Text "Debugging IP:port from the main Wireless debugging screen for the $Name$hint [example $ConnectExample]"
    if (-not $endpoint) { $endpoint = $default }
    return $endpoint
}

function Connect-Endpoint {
    param(
        [string]$Name,
        [string]$Endpoint
    )

    if (-not $Endpoint) {
        Write-Host "No debugging endpoint entered for the $Name." -ForegroundColor Red
        return $null
    }

    Write-Host "Connecting to the $Name at $Endpoint..."
    Invoke-Adb -AdbArguments @('connect', $Endpoint) | Out-Host

    $state = 'unknown'
    for ($attempt = 0; $attempt -lt 12; $attempt++) {
        Start-Sleep -Milliseconds 500
        $state = Invoke-Adb -AdbArguments @('-s', $Endpoint, 'get-state') 2>$null
        if ($state -eq 'device') { break }
    }

    if ($state -ne 'device') {
        Write-Host "The $Name is not ready (state: $state)." -ForegroundColor Red
        Write-Host "If the $Name shows an 'Allow debugging?' prompt, accept it and run the script again." -ForegroundColor Yellow
        return $null
    }

    Write-Host "$Name connected: $Endpoint" -ForegroundColor Green
    return $Endpoint
}

$adb = Find-Adb
if (-not $adb) {
    Write-Host 'adb.exe was not found. Install Android SDK Platform-Tools first.' -ForegroundColor Red
    exit 1
}
$script:adb = $adb
Invoke-Adb -AdbArguments @('start-server') | Out-Null

$phoneApk = Join-Path $root 'phoneApp\build\outputs\apk\release\phoneApp-release.apk'
$watchApk = Join-Path $root 'wearApp\build\outputs\apk\release\wearApp-release.apk'

if ($SkipBuild) {
    Write-Host 'Skipping the build (-SkipBuild).' -ForegroundColor Cyan
    if (-not (Test-Path $phoneApk) -or -not (Test-Path $watchApk)) {
        Write-Host 'An APK is missing. Run once without -SkipBuild first.' -ForegroundColor Red
        exit 1
    }
} else {
    $javaHome = Find-JavaHome
    if (-not $javaHome) {
        Write-Host 'Java was not found. Install JDK 17+ or Android Studio, then run again.' -ForegroundColor Red
        exit 1
    }
    $env:JAVA_HOME = $javaHome

    Write-Host 'Building the latest APKs...' -ForegroundColor Cyan
    Push-Location $root
    try {
        & .\gradlew.bat :phoneApp:assembleRelease :wearApp:assembleRelease --console=plain
        $buildExit = $LASTEXITCODE
    } finally {
        Pop-Location
    }
    if ($buildExit -ne 0) {
        Write-Host 'Build failed. Fix the error above, then run the script again.' -ForegroundColor Red
        exit 1
    }
    if (-not (Test-Path $phoneApk) -or -not (Test-Path $watchApk)) {
        Write-Host 'Build finished but an APK is missing.' -ForegroundColor Red
        exit 1
    }
}

# Use connections that are already up, so a rerun needs no endpoint typing.
$connectedPhone = $null
$connectedWatch = $null
$phones = @()
$watches = @()
foreach ($serial in (Get-ConnectedDevices)) {
    if ($serial -like 'emulator-*') { continue }  # never auto-install to an emulator
    switch (Get-DeviceKind $serial) {
        'phone' { $phones += $serial }
        'watch' { $watches += $serial }
    }
}
if ($phones.Count -eq 1) { $connectedPhone = $phones[0] }
if ($watches.Count -eq 1) { $connectedWatch = $watches[0] }

$connectDetected = @(Get-MdnsEndpoints 'connect')
$pairDetected = @(Get-MdnsEndpoints 'pairing')

Write-Host ''
Write-Host '=== Phone ===' -ForegroundColor Cyan
if ($connectedPhone -and -not $PairPhone) {
    Write-Host "The phone is already connected at $connectedPhone; skipping pairing." -ForegroundColor Green
} else {
    Write-Host 'Pairing is only needed the first time, or after the phone forgets this PC.'
    if (-not (Invoke-Pairing -Name 'phone' -PairEndpoint $PairPhone -PairExample '192.168.1.100:37123' -Detected $pairDetected)) {
        exit 1
    }
}
$phoneEndpoint = Resolve-ConnectEndpoint -Name 'phone' -Given $Phone -Connected $connectedPhone `
    -Detected $connectDetected -ConnectExample '192.168.1.100:41235'
$phoneEndpoint = Connect-Endpoint -Name 'phone' -Endpoint $phoneEndpoint

Write-Host ''
Write-Host '=== Watch ===' -ForegroundColor Cyan
if ($connectedWatch -and -not $PairWatch) {
    Write-Host "The watch is already connected at $connectedWatch; skipping pairing." -ForegroundColor Green
} else {
    Write-Host 'Pairing is only needed the first time, or after the watch forgets this PC.'
    if (-not (Invoke-Pairing -Name 'watch' -PairEndpoint $PairWatch -PairExample '192.168.1.101:37123' -Detected $pairDetected)) {
        exit 1
    }
}
$remainingDetected = @($connectDetected | Where-Object { $_ -ne $phoneEndpoint })
$watchEndpoint = Resolve-ConnectEndpoint -Name 'watch' -Given $Watch -Connected $connectedWatch `
    -Detected $remainingDetected -ConnectExample '192.168.1.101:5555'
$watchEndpoint = Connect-Endpoint -Name 'watch' -Endpoint $watchEndpoint

if ($phoneEndpoint -and $watchEndpoint -and $phoneEndpoint -eq $watchEndpoint) {
    Write-Host 'The phone and watch endpoints are the same. Run again with different ports.' -ForegroundColor Red
    exit 1
}

$installed = 0

if ($phoneEndpoint) {
    Write-Host ''
    Write-Host 'Installing the phone app...' -ForegroundColor Cyan
    Invoke-Adb -AdbArguments @('-s', $phoneEndpoint, 'install', '-r', $phoneApk)
    if ($LASTEXITCODE -eq 0) {
        $installed++
        Write-Host 'Phone app installed.' -ForegroundColor Green
    } else {
        Write-Host 'Phone install failed. If it says the signatures do not match, uninstall the old app and run again.' -ForegroundColor Red
    }
} else {
    Write-Host 'Skipped the phone.' -ForegroundColor Yellow
}

if ($watchEndpoint) {
    Write-Host ''
    Write-Host 'Installing the watch app...' -ForegroundColor Cyan
    Invoke-Adb -AdbArguments @('-s', $watchEndpoint, 'install', '-r', $watchApk)
    if ($LASTEXITCODE -eq 0) {
        $installed++
        Write-Host 'Watch app installed.' -ForegroundColor Green
    } else {
        Write-Host 'Watch install failed. If it says the signatures do not match, uninstall the old app and run again.' -ForegroundColor Red
    }
} else {
    Write-Host 'Skipped the watch.' -ForegroundColor Yellow
}

Write-Host ''
Write-Host 'Connected devices:' -ForegroundColor Cyan
Invoke-Adb -AdbArguments @('devices', '-l') | Out-Host

if ($installed -eq 2) {
    Write-Host 'Done. Both apps are up to date. Open Orbit on the watch.' -ForegroundColor Green
} else {
    Write-Host "Finished with $installed of 2 installs. Fix the messages above and run again." -ForegroundColor Yellow
}
