# ChargeWatch ADB deep bridge (no root).
# Reads system-level data that the app cannot access directly:
#   dumpsys battery / thermalservice / batterystats, display, wifi, cpuinfo
# and writes it to the app's external files dir:
#   /sdcard/Android/data/com.chargewatch.app/files/adb_deep/latest.json
#
# Usage:
#   powershell -ExecutionPolicy Bypass -File tools\adb_deep_bridge.ps1
#   powershell -ExecutionPolicy Bypass -File tools\adb_deep_bridge.ps1 -IntervalSec 20
param(
    [int]$IntervalSec = 15,
    [string]$Serial = "",
    [switch]$Once
)

$ErrorActionPreference = "Stop"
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
    throw "adb not found. Set ANDROID_HOME or add adb to PATH."
}

$adb = Find-Adb
$adbArgs = @()
if (-not [string]::IsNullOrWhiteSpace($Serial)) { $adbArgs += @("-s", $Serial) }

function Sh([string]$Command) {
    (& $adb @adbArgs shell $Command 2>$null | Out-String)
}

function To-Double([string]$Text) {
    if ([string]::IsNullOrWhiteSpace($Text)) { return $null }
    $value = 0.0
    if ([double]::TryParse($Text.Trim(), [System.Globalization.NumberStyles]::Float,
            [System.Globalization.CultureInfo]::InvariantCulture, [ref]$value)) { return $value }
    return $null
}

function To-Int([string]$Text) {
    $v = To-Double $Text
    if ($null -eq $v) { return $null }
    return [int][math]::Round($v)
}

function Parse-DurationSec([string]$Text) {
    if ([string]::IsNullOrWhiteSpace($Text)) { return $null }
    $h = 0; $m = 0; $s = 0
    $mh = [regex]::Match($Text, '(\d+)\s*h')
    $mm = [regex]::Match($Text, '(\d+)\s*m(?!s)')
    $ms = [regex]::Match($Text, '(\d+)\s*s')
    if ($mh.Success) { $h = [int]$mh.Groups[1].Value }
    if ($mm.Success) { $m = [int]$mm.Groups[1].Value }
    if ($ms.Success) { $s = [int]$ms.Groups[1].Value }
    return ($h * 3600 + $m * 60 + $s)
}

function Parse-Battery([string]$Text) {
    function M($pattern) { [regex]::Match($Text, $pattern, 'Multiline') }
    $level = M '^\s*level:\s*(\d+)'
    $voltage = M '^\s*voltage:\s*(\d+)'
    $temp = M '^\s*temperature:\s*(-?\d+)'
    $counter = M '^\s*Charge counter:\s*(\d+)'
    $maxCur = M '^\s*Max charging current:\s*(\d+)'
    $maxVol = M '^\s*Max charging voltage:\s*(\d+)'
    $status = M '^\s*status:\s*(\d+)'
    return [ordered]@{
        level = if ($level.Success) { [int]$level.Groups[1].Value } else { $null }
        status = if ($status.Success) { [int]$status.Groups[1].Value } else { $null }
        voltageMv = if ($voltage.Success) { [int]$voltage.Groups[1].Value } else { $null }
        tempC = if ($temp.Success) { [double]$temp.Groups[1].Value / 10.0 } else { $null }
        chargeCounterMah = if ($counter.Success) { [double]$counter.Groups[1].Value / 1000.0 } else { $null }
        maxCurrentMa = if ($maxCur.Success) { [int][math]::Round([double]$maxCur.Groups[1].Value / 1000.0) } else { $null }
        maxVoltageMv = if ($maxVol.Success) { [int][math]::Round([double]$maxVol.Groups[1].Value / 1000.0) } else { $null }
        acPowered = ($Text -match 'AC powered:\s*true')
        wirelessPowered = ($Text -match 'Wireless powered:\s*true')
    }
}

function Parse-Thermal([string]$Text) {
    $status = [regex]::Match($Text, 'Thermal Status:\s*(-?\d+)')
    $map = @{}
    $matches = [regex]::Matches($Text, 'Temperature\{mValue=([\d.]+),\s*mType=(\d+),\s*mName=([^,}]+)')
    foreach ($m in $matches) {
        $name = $m.Groups[3].Value.Trim()
        $val = 0.0
        if ([double]::TryParse($m.Groups[1].Value, [System.Globalization.NumberStyles]::Float,
                [System.Globalization.CultureInfo]::InvariantCulture, [ref]$val)) {
            $map[$name] = [ordered]@{ name = $name; tempC = $val; type = [int]$m.Groups[2].Value }
        }
    }
    $cpu = @($map.Keys | Where-Object { $_ -match '^CPU\d+$' } | ForEach-Object { $map[$_].tempC })
    $gpu = @($map.Keys | Where-Object { $_ -match '^GPU\d+$' } | ForEach-Object { $map[$_].tempC })
    $npu = @($map.Keys | Where-Object { $_ -match '^nsp\d+$' } | ForEach-Object { $map[$_].tempC })
    $cpuMax = if ($cpu.Count -gt 0) { ($cpu | Measure-Object -Maximum).Maximum } else { $null }
    $cpuAvg = if ($cpu.Count -gt 0) { ($cpu | Measure-Object -Average).Average } else { $null }
    $gpuMax = if ($gpu.Count -gt 0) { ($gpu | Measure-Object -Maximum).Maximum } else { $null }
    $npuMax = if ($npu.Count -gt 0) { ($npu | Measure-Object -Maximum).Maximum } else { $null }
    $zones = @($map.Values | Select-Object -First 24)
    return [ordered]@{
        status = if ($status.Success) { [int]$status.Groups[1].Value } else { $null }
        batteryC = if ($map.ContainsKey('battery')) { $map['battery'].tempC } else { $null }
        skinC = if ($map.ContainsKey('skin')) { $map['skin'].tempC } else { $null }
        cpuMaxC = $cpuMax
        cpuAvgC = $cpuAvg
        gpuMaxC = $gpuMax
        npuMaxC = $npuMax
        zones = $zones
    }
}

function Parse-Display([string]$Text) {
    $size = [regex]::Match($Text, 'DisplayDeviceInfo\{[^\r\n]*?(\d+) x (\d+)')
    $active = [regex]::Match($Text, 'mActiveModeId=(\d+)')
    $refresh = $null
    if ($active.Success) {
        $id = $active.Groups[1].Value
        $mode = [regex]::Match($Text, "DisplayMode\{id=$id,[^\r\n]*?peakRefreshRate=([\d.]+)")
        if ($mode.Success) { $refresh = [double]$mode.Groups[1].Value }
    }
    return [ordered]@{
        width = if ($size.Success) { [int]$size.Groups[1].Value } else { $null }
        height = if ($size.Success) { [int]$size.Groups[2].Value } else { $null }
        modeId = if ($active.Success) { [int]$active.Groups[1].Value } else { $null }
        refreshRate = $refresh
    }
}

function Parse-Wifi([string]$Text) {
    $ssid = [regex]::Match($Text, 'SSID:\s*"([^"]*)"')
    $rssi = [regex]::Match($Text, 'RSSI:\s*(-?\d+)')
    $link = [regex]::Match($Text, 'Link speed:\s*(\d+)Mbps')
    $freq = [regex]::Match($Text, 'Frequency:\s*(\d+)MHz')
    $std = [regex]::Match($Text, 'Wi-Fi standard:\s*([^,\s]+)')
    return [ordered]@{
        ssid = if ($ssid.Success) { $ssid.Groups[1].Value } else { $null }
        rssi = if ($rssi.Success) { [int]$rssi.Groups[1].Value } else { $null }
        linkSpeedMbps = if ($link.Success) { [int]$link.Groups[1].Value } else { $null }
        frequencyMhz = if ($freq.Success) { [int]$freq.Groups[1].Value } else { $null }
        standard = if ($std.Success) { $std.Groups[1].Value } else { $null }
    }
}

function Parse-BatteryStats([string]$Text, $uidMap) {
    function M($pattern) { [regex]::Match($Text, $pattern) }
    $estimated = M 'Estimated battery capacity:\s*(\d+)\s*mAh'
    $learned = M 'Last learned battery capacity:\s*(\d+)\s*mAh'
    $minLearned = M 'Min learned battery capacity:\s*(\d+)\s*mAh'
    $maxLearned = M 'Max learned battery capacity:\s*(\d+)\s*mAh'
    $timeOnBattery = M 'Time on battery:\s*([0-9hms ]+)'
    $screenOn = M 'Screen on:\s*([0-9hms ]+)'
    $discharge = M 'Discharge:\s*([\d.]+)\s*mAh'
    $screenOff = M 'Screen off discharge:\s*([\d.]+)\s*mAh'
    $screenOnDischarge = M 'Screen on discharge:\s*([\d.]+)\s*mAh'
    $wifi = M 'WiFi Battery drain:\s*([\d.]+)mAh'
    $bt = M 'Bluetooth Battery drain:\s*([\d.]+)mAh'
    $wakelock = M 'Total partial wakelock time:\s*([0-9hms ]+)'

    $topApps = @()
    foreach ($line in ($Text -split "`r?`n")) {
        $lm = [regex]::Match($line, '^\s*UID u0a(\d+):\s+([\d.]+)\s*(.*)$')
        if (-not $lm.Success) { continue }
        $appId = [int]$lm.Groups[1].Value
        $uid = 10000 + $appId
        $rest = $lm.Groups[3].Value
        $fg = [regex]::Match($rest, 'fg:\s*([\d.]+)\s*\(([^)]+)\)')
        $bg = [regex]::Match($rest, 'bg:\s*([\d.]+)\s*\(([^)]+)\)')
        $fgs = [regex]::Match($rest, 'fgs:\s*([\d.]+)\s*\(([^)]+)\)')
        $packageName = $null
        if ($uidMap.ContainsKey($uid)) { $packageName = $uidMap[$uid] }
        $topApps += [ordered]@{
            uid = $uid
            package = $packageName
            mah = [double]$lm.Groups[2].Value
            fgSec = if ($fg.Success) { Parse-DurationSec $fg.Groups[2].Value } else { $null }
            bgSec = if ($bg.Success) { Parse-DurationSec $bg.Groups[2].Value } else { $null }
            fgsSec = if ($fgs.Success) { Parse-DurationSec $fgs.Groups[2].Value } else { $null }
        }
    }
    $topApps = @($topApps | Sort-Object { $_.mah } -Descending | Select-Object -First 12)

    return [ordered]@{
        estimatedCapacityMah = if ($estimated.Success) { [double]$estimated.Groups[1].Value } else { $null }
        learnedCapacityMah = if ($learned.Success) { [double]$learned.Groups[1].Value } else { $null }
        minLearnedMah = if ($minLearned.Success) { [double]$minLearned.Groups[1].Value } else { $null }
        maxLearnedMah = if ($maxLearned.Success) { [double]$maxLearned.Groups[1].Value } else { $null }
        timeOnBatterySec = if ($timeOnBattery.Success) { Parse-DurationSec $timeOnBattery.Groups[1].Value } else { $null }
        screenOnSec = if ($screenOn.Success) { Parse-DurationSec $screenOn.Groups[1].Value } else { $null }
        dischargeMah = if ($discharge.Success) { [double]$discharge.Groups[1].Value } else { $null }
        screenOnDischargeMah = if ($screenOnDischarge.Success) { [double]$screenOnDischarge.Groups[1].Value } else { $null }
        screenOffDischargeMah = if ($screenOff.Success) { [double]$screenOff.Groups[1].Value } else { $null }
        wifiDrainMah = if ($wifi.Success) { [double]$wifi.Groups[1].Value } else { $null }
        bluetoothDrainMah = if ($bt.Success) { [double]$bt.Groups[1].Value } else { $null }
        partialWakelockSec = if ($wakelock.Success) { Parse-DurationSec $wakelock.Groups[1].Value } else { $null }
        topApps = $topApps
    }
}

function Get-UidMap {
    $map = @{}
    $text = Sh "cmd package list packages -U"
    foreach ($m in [regex]::Matches($text, 'package:(\S+)\s+uid:(\d+)')) {
        $uid = [int]$m.Groups[2].Value
        $map[$uid] = $m.Groups[1].Value
    }
    return $map
}

Write-Host "== ChargeWatch deep bridge; Ctrl+C to stop"

$model = (Sh "getprop ro.product.model").Trim()
$version = (Sh "getprop ro.build.version.release").Trim()
$uidMap = Get-UidMap
$uidMapAt = Get-Date
$stats = $null
$display = $null
$heavyAt = [datetime]::MinValue

while ($true) {
    try {
        if (((Get-Date) - $uidMapAt).TotalMinutes -gt 10) {
            $uidMap = Get-UidMap
            $uidMapAt = Get-Date
        }
        $batteryText = Sh "dumpsys battery"
        $thermalText = Sh "dumpsys thermalservice"
        $wifiText = Sh "cmd wifi status"
        $cpuText = Sh "dumpsys cpuinfo"

        # batterystats/display 输出大且变化慢：每 60 秒重读一次，其余时间复用
        if ($null -eq $stats -or ((Get-Date) - $heavyAt).TotalSeconds -ge 60) {
            $statsText = Sh "dumpsys batterystats --charged"
            $displayText = Sh "dumpsys display"
            $stats = Parse-BatteryStats $statsText $uidMap
            $display = Parse-Display $displayText
            $heavyAt = Get-Date
        }

        $battery = Parse-Battery $batteryText
        $thermal = Parse-Thermal $thermalText
        $wifi = Parse-Wifi $wifiText
        $cpu = [ordered]@{
            totalPercent = if ([regex]::IsMatch($cpuText, '([\d.]+)%\s*TOTAL')) {
                [double]([regex]::Match($cpuText, '([\d.]+)%\s*TOTAL').Groups[1].Value)
            } else { $null }
        }

        $payload = [ordered]@{
            generatedAt = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
            device = $model
            android = $version
            battery = $battery
            thermal = $thermal
            batterystats = $stats
            display = $display
            wifi = $wifi
            cpu = $cpu
        }
        $json = $payload | ConvertTo-Json -Depth 8 -Compress
        $tmp = Join-Path $env:TEMP "chargewatch_deep_latest.json"
        [System.IO.File]::WriteAllText($tmp, $json, (New-Object System.Text.UTF8Encoding($false)))
        $b64 = [Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes($json))
        $b64 = $b64.Replace('+', '-').Replace('/', '_').TrimEnd('=')
        $adbPrefix = if ($adbArgs.Count -gt 0) { ($adbArgs -join " ") + " " } else { "" }
        $component = "$package/.data.DeepBridgeReceiver"
        & cmd /c "`"$adb`" $adbPrefix shell am broadcast --include-stopped-packages -n $component -a com.chargewatch.app.action.ADB_DEEP_DATA --es token chargewatch-deep-2026 --es b64 $b64 2>nul" | Out-Null

        $stamp = Get-Date -Format "HH:mm:ss"
        Write-Host ("[{0}] {1}% {2}C  CPU {3}C  {4}  apps {5}" -f `
            $stamp, $battery.level, `
            ($(if ($null -ne $thermal.batteryC) { [math]::Round($thermal.batteryC, 1) } else { "-" })), `
            ($(if ($null -ne $thermal.cpuMaxC) { [math]::Round($thermal.cpuMaxC, 1) } else { "-" })), `
            ($(if ($null -ne $display.refreshRate) { "$([int]$display.refreshRate)Hz" } else { "-" })), `
            $(if ($null -ne $stats) { $stats.topApps.Count } else { 0 }))
        if ($Once) { exit 0 }
    } catch {
        Write-Host "bridge error: $($_.Exception.Message)" -ForegroundColor Yellow
    }
    Start-Sleep -Seconds ([math]::Max(5, $IntervalSec))
}
