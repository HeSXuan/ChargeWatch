# ChargeWatch ADB setup helper (no root).
# Installs the app, grants usable special access, disables battery optimization for it,
# and starts the deep bridge instructions.
param(
    [string]$Apk = "",
    [string]$Serial = ""
)

$ErrorActionPreference = "Stop"
$project = Split-Path -Parent $PSScriptRoot
$package = "com.chargewatch.app"

function Find-Adb {
    $candidates = @()
    if (-not [string]::IsNullOrWhiteSpace($env:ANDROID_HOME)) {
        $candidates += (Join-Path $env:ANDROID_HOME "platform-tools\adb.exe")
    }
    if (-not [string]::IsNullOrWhiteSpace($env:ANDROID_SDK_ROOT)) {
        $candidates += (Join-Path $env:ANDROID_SDK_ROOT "platform-tools\adb.exe")
    }
    $candidates += (Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe")
    $candidates += "adb.exe"
    foreach ($c in $candidates) {
        if ([string]::IsNullOrWhiteSpace($c)) { continue }
        if (Test-Path $c) { return (Resolve-Path $c).Path }
        $cmd = Get-Command $c -ErrorAction SilentlyContinue
        if ($cmd) { return $cmd.Source }
    }
    throw "adb not found. Set ANDROID_HOME or pass adb in PATH."
}

$adb = Find-Adb
$adbArgs = @()
if (-not [string]::IsNullOrWhiteSpace($Serial)) { $adbArgs += @("-s", $Serial) }

function Invoke-Adb([string[]]$Arguments) {
    & $adb @adbArgs @Arguments
}

$devices = & $adb devices
if (-not ($devices -match "\sdevice\s*$")) {
    throw "No authorized device. Enable USB debugging and approve the RSA prompt."
}

if ([string]::IsNullOrWhiteSpace($Apk)) {
    $candidates = @(
        (Join-Path $project "dist\ChargeWatch-v1.2.0.apk"),
        (Join-Path $project "dist\ChargeWatch-v1.1.0.apk"),
        (Join-Path $project "dist\ChargeWatch-debug.apk")
    )
    $Apk = $candidates | Where-Object { Test-Path $_ } | Select-Object -First 1
}
if (-not $Apk -or -not (Test-Path $Apk)) { throw "APK not found in dist/." }

Write-Host "== Install $Apk"
Invoke-Adb @("install", "-r", $Apk)

Write-Host "== Grant notifications (Android 13+)"
Invoke-Adb @("shell", "pm", "grant", $package, "android.permission.POST_NOTIFICATIONS") 2>$null

Write-Host "== Grant usage access (appops)"
foreach ($op in @("GET_USAGE_STATS", "android:get_usage_stats")) {
    Invoke-Adb @("shell", "cmd", "appops", "set", $package, $op, "allow") 2>$null
}
Invoke-Adb @("shell", "cmd", "appops", "set", "--user", "0", $package, "GET_USAGE_STATS", "allow") 2>$null

Write-Host "== Battery optimization whitelist"
Invoke-Adb @("shell", "dumpsys", "deviceidle", "whitelist", "+$package") 2>$null
Invoke-Adb @("shell", "am", "set-standby-bucket", $package, "active") 2>$null
Invoke-Adb @("shell", "cmd", "appops", "set", $package, "RUN_IN_BACKGROUND", "allow") 2>$null

Write-Host "== Start app"
$adbPrefix = if ($adbArgs.Count -gt 0) { ($adbArgs -join " ") + " " } else { "" }
& cmd /c "`"$adb`" $adbPrefix shell monkey -p $package -c android.intent.category.LAUNCHER 1 2>nul" | Out-Null

Write-Host ""
Write-Host "Done. Next: start the deep bridge from the PC:"
Write-Host "  powershell -ExecutionPolicy Bypass -File tools\adb_deep_bridge.ps1"
Write-Host "Keep the phone connected via USB."
