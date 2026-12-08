# Run the pure-Kotlin calculation self-test on the JVM (no Android device needed).
# Requires the Gradle dependency cache from this machine.
$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

$project = Split-Path -Parent $PSScriptRoot
$root = Join-Path $env:TEMP "ChargeWatchLogicCheck"
$src = Join-Path $root "src"
$out = Join-Path $root "out"
$cache = Join-Path $env:USERPROFILE ".gradle\caches\modules-2\files-2.1"

function Find-Jar([string]$pattern) {
    $jar = Get-ChildItem $cache -Recurse -Filter $pattern -ErrorAction SilentlyContinue |
        Select-Object -First 1 -ExpandProperty FullName
    if (-not $jar) { throw "Jar not found: $pattern" }
    return $jar
}

$compiler = Find-Jar "kotlin-compiler-embeddable-2.0.21.jar"
$stdlib = Find-Jar "kotlin-stdlib-2.0.21.jar"
$coroutines = Find-Jar "kotlinx-coroutines-core-jvm-1.8.1.jar"
$trove = Find-Jar "trove4j-1.0.20200330.jar"
$annotations = Find-Jar "annotations-23.0.0.jar"

Remove-Item -Recurse -Force $root -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $src, $out | Out-Null

$coreFiles = @(
    "app\src\main\java\com\chargewatch\app\core\model\Models.kt",
    "app\src\main\java\com\chargewatch\app\core\power\PowerMath.kt",
    "app\src\main\java\com\chargewatch\app\core\format\Formatters.kt",
    "app\src\main\java\com\chargewatch\app\core\session\SessionAnalyzer.kt",
    "app\src\main\java\com\chargewatch\app\core\session\DischargeAnalyzer.kt",
    "app\src\main\java\com\chargewatch\app\core\export\CsvExporter.kt",
    "app\src\main\java\com\chargewatch\app\core\diagnostics\SelfTest.kt"
)
foreach ($file in $coreFiles) {
    Copy-Item (Join-Path $project $file) (Join-Path $src (Split-Path $file -Leaf))
}
Copy-Item (Join-Path $project "tools\jvmcheck\LogicCheck.kt") (Join-Path $src "LogicCheck.kt")

$files = Get-ChildItem $src -Filter *.kt | ForEach-Object { $_.FullName }
$compilerCp = "$compiler;$stdlib;$coroutines;$trove;$annotations"
& java "-Dfile.encoding=UTF-8" -cp $compilerCp org.jetbrains.kotlin.cli.jvm.K2JVMCompiler `
    -no-stdlib -no-reflect -jvm-target 17 -classpath "$stdlib;$coroutines" -d $out $files
$compileExit = $LASTEXITCODE
if ($compileExit -ne 0) { exit $compileExit }

& java "-Dfile.encoding=UTF-8" -cp "$out;$stdlib;$coroutines" LogicCheckKt
exit $LASTEXITCODE
