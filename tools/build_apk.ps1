# ChargeWatch offline build helper.
# The workspace path may contain non-ASCII characters; Kotlin on Windows cannot handle
# them in compiler plugin classpaths. Sync sources to an ASCII temp dir, build there,
# then copy APKs back to dist/.
$ErrorActionPreference = "Stop"

$project = Split-Path -Parent $PSScriptRoot
$workspace = Split-Path -Parent $project
$root = Join-Path $env:TEMP "ChargeWatchBuild"
$src = Join-Path $root "src"
$gradleHome = Join-Path $root "gradle-home"
$androidHome = Join-Path $root "android-home"

# Locate Gradle 8.9+ (AGP 8.7.3 requires >= 8.9).
$gradleBat = Join-Path $env:USERPROFILE ".gradle\wrapper\dists\gradle-8.9-bin"
$gradleBat = $null
$gradleCandidates = @(
    "D:\ChargerLimitBuild\gradle-8.9\bin\gradle.bat",
    (Join-Path $env:USERPROFILE ".gradle\wrapper\dists\gradle-8.9-bin\*\gradle-8.9\bin\gradle.bat"),
    (Join-Path $env:USERPROFILE ".gradle\wrapper\dists\gradle-8.14.3-all\*\gradle-8.14.3\bin\gradle.bat")
)
foreach ($candidate in $gradleCandidates) {
    $resolved = Get-ChildItem $candidate -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty FullName
    if ($resolved) { $gradleBat = $resolved; break }
}
if (-not $gradleBat) {
    $command = Get-Command gradle -ErrorAction SilentlyContinue
    if ($command) { $gradleBat = $command.Source }
}
if (-not $gradleBat) { throw "Gradle 8.9+ not found. Install Gradle or set a path in tools/build_apk.ps1." }

# Locate Android SDK: env first, then local.properties, then common default.
$sdk = $env:ANDROID_HOME
if (-not $sdk) { $sdk = $env:ANDROID_SDK_ROOT }
if (-not $sdk) {
    $localProps = Join-Path $project "local.properties"
    if (Test-Path $localProps) {
        $line = Get-Content $localProps | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
        if ($line) {
            $sdk = $line.Substring(8).Replace('\:', ':').Replace('\\', '\')
        }
    }
}
if (-not $sdk) { $sdk = Join-Path $env:LOCALAPPDATA "Android\Sdk" }
if (-not (Test-Path $sdk)) { throw "Android SDK not found. Set ANDROID_HOME or edit local.properties." }

Write-Host "== Sync sources to $src"
New-Item -ItemType Directory -Force -Path $root | Out-Null
robocopy $project $src /E /XD build .gradle .kotlin dist /NFL /NDL /NJH /NJS /NP /R:1 /W:1 | Out-Null

if (-not (Test-Path (Join-Path $gradleHome "caches\modules-2"))) {
    Write-Host "== Copy Gradle dependency cache (first run)"
    New-Item -ItemType Directory -Force -Path (Join-Path $gradleHome "caches") | Out-Null
    $cacheSources = @(
        (Join-Path $env:USERPROFILE ".gradle\caches\modules-2"),
        (Join-Path $workspace ".gradle-user\caches\modules-2")
    )
    $cacheSource = $cacheSources | Where-Object { Test-Path $_ } | Select-Object -First 1
    if (-not $cacheSource) { throw "No Gradle dependency cache found" }
    robocopy $cacheSource (Join-Path $gradleHome "caches\modules-2") /E /NFL /NDL /NJH /NJS /NP /R:1 /W:1 | Out-Null
}

New-Item -ItemType Directory -Force -Path $androidHome | Out-Null

$env:GRADLE_USER_HOME = $gradleHome
$env:ANDROID_HOME = $sdk
$env:ANDROID_SDK_ROOT = $sdk
$env:ANDROID_USER_HOME = $androidHome

Write-Host "== Build (offline)"
Push-Location $src
& $gradleBat --offline -p $src :app:assembleDebug :app:assembleRelease
$exitCode = $LASTEXITCODE
Pop-Location
if ($exitCode -ne 0) {
    Write-Host "BUILD FAILED, exit code $exitCode"
    exit $exitCode
}

$dist = Join-Path $project "dist"
New-Item -ItemType Directory -Force -Path $dist | Out-Null
$debugApk = Join-Path $src "app\build\outputs\apk\debug\app-debug.apk"
$releaseApk = Join-Path $src "app\build\outputs\apk\release\app-release.apk"
Copy-Item $debugApk (Join-Path $dist "ChargeWatch-debug.apk") -Force
if (Test-Path $releaseApk) {
    Copy-Item $releaseApk (Join-Path $dist "ChargeWatch-v1.2.0.apk") -Force
    Write-Host "== BUILD OK: $(Join-Path $dist "ChargeWatch-v1.2.0.apk")"
} else {
    Write-Host "== BUILD OK (debug only): $(Join-Path $dist "ChargeWatch-debug.apk")"
}
