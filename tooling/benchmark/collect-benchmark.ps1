# Runs InferenceBenchmarkDeviceTest on real devices and saves each device's results as JSON.
#
#   ./tooling/benchmark/collect-benchmark.ps1                         BrowserStack App Automate (Espresso)
#   ./tooling/benchmark/collect-benchmark.ps1 -Adb                    the device attached over ADB
#   ./tooling/benchmark/collect-benchmark.ps1 -AppLive                upload the app to BrowserStack App Live for a manual run
#   ./tooling/benchmark/collect-benchmark.ps1 -FromLog device.log     parse a saved logcat or BrowserStack device log
#
# Manual run on App Live: open the uploaded app on a device, tap "CPU (XNNPACK)" then "RUN BENCHMARK", tap
# "GPU (OpenCL)" then "RUN BENCHMARK", save the logcat lines tagged NeuroShieldBench to a file, and pass it to -FromLog.
#
# BrowserStack needs BROWSERSTACK_USERNAME / BROWSERSTACK_ACCESS_KEY in the environment. They never go on a
# command line: curl reads them from stdin. Results from an emulator are refused, never written.
param(
    [switch]$Adb,
    [switch]$AppLive,
    [string]$FromLog = "",
    [string[]]$Devices = @("Google Pixel 9-16.0", "Samsung Galaxy S24-14.0", "Motorola Moto G71 5G-11.0"),
    [string]$Out = "docs/benchmarks/v0.5",
    [string]$AdbPath = "adb"
)
$ErrorActionPreference = "Stop"
$testClass = "dev.antigravity.neuroshield.app.InferenceBenchmarkDeviceTest"
$appApk = "app/build/outputs/apk/debug/app-debug.apk"
$testApk = "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"

# The test logs one JSON object per accelerator: "... NeuroShieldBench: {...}".
function Get-BenchResults([string[]]$logLines) {
    foreach ($line in $logLines) {
        if ($line -match 'NeuroShieldBench\s*:\s*(\{.*\})\s*$') { $Matches[1] | ConvertFrom-Json }
    }
}

function Save-Results($results, [string]$source) {
    if (-not $results) { throw "No NeuroShieldBench result found in the log ($source)" }
    foreach ($group in ($results | Group-Object { "$($_.manufacturer) $($_.model)" })) {
        if ($group.Group | Where-Object { $_.emulator }) {
            throw "Refusing results from an emulator ($($group.Name)). Benchmarks are published from real devices only."
        }
        New-Item -ItemType Directory -Force $Out | Out-Null
        $file = Join-Path $Out (($group.Name -replace '[^A-Za-z0-9.-]+', '_') + ".json")
        [ordered]@{ source = $source; collectedAt = (Get-Date).ToUniversalTime().ToString("s") + "Z"; results = @($group.Group) } |
            ConvertTo-Json -Depth 6 | Set-Content $file -Encoding utf8
        foreach ($r in $group.Group) {
            Write-Host ("{0} | Android {1} | requested {2}, ran on {3} | p50 {4} ms, p95 {5} ms, init {6} ms" -f `
                $group.Name, $r.android, $r.requested, $r.accelerator, $r.p50Ms, $r.p95Ms, $r.initMs)
        }
        Write-Host "saved $file"
    }
}

if ($FromLog) {
    Save-Results @(Get-BenchResults (Get-Content $FromLog)) "log:$(Split-Path $FromLog -Leaf)"
    return
}

& ./gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest --console=plain -q
if ($LASTEXITCODE) { throw "build failed" }

if ($Adb) {
    & $AdbPath install -r $appApk | Out-Null
    & $AdbPath install -r -t $testApk | Out-Null
    & $AdbPath logcat -c
    & $AdbPath shell am instrument -w -e class $testClass dev.antigravity.neuroshield.test/androidx.test.runner.AndroidJUnitRunner
    Save-Results @(Get-BenchResults (& $AdbPath logcat -d -s NeuroShieldBench:I)) "adb"
    return
}

if (-not $env:BROWSERSTACK_USERNAME -or -not $env:BROWSERSTACK_ACCESS_KEY) { throw "Set BROWSERSTACK_USERNAME and BROWSERSTACK_ACCESS_KEY" }
$api = "https://api-cloud.browserstack.com/app-automate/espresso/v2"
# curl takes the credential as a config line on stdin (-K -), so it is not in the process arguments.
$curlAuth = 'user = "' + ("$($env:BROWSERSTACK_USERNAME):$($env:BROWSERSTACK_ACCESS_KEY)" -replace '([\\"])', '\$1') + '"'
function Invoke-Curl { $curlAuth | & curl.exe -s -K - @args }
function Invoke-Api([string]$path) { Invoke-Curl "$api/$path" | ConvertFrom-Json }

function Send-Apk([string]$path, [string]$endpoint) {
    $json = Invoke-Curl -X POST "$api/$endpoint" -F "file=@$path"
    $response = $json | ConvertFrom-Json
    if ($response.app_url) { return $response.app_url }
    if ($response.test_suite_url) { return $response.test_suite_url }
    throw "BrowserStack refused the upload of ${path}: $json"
}

if ($AppLive) {
    $json = Invoke-Curl -X POST "https://api-cloud.browserstack.com/app-live/upload" -F "file=@$appApk"
    if (-not ($json | ConvertFrom-Json).app_url) { throw "BrowserStack App Live refused the upload: $json" }
    Write-Host "Uploaded. Open https://app-live.browserstack.com, pick a device and the uploaded app, then follow the manual steps at the top of this script."
    return
}

$body = @{
    app = Send-Apk $appApk "app"; testSuite = Send-Apk $testApk "test-suite"
    devices = $Devices; class = @($testClass)
    project = "neuroshield-core"; buildName = "v0.5-benchmark"; deviceLogs = $true
} | ConvertTo-Json -Depth 4
$bodyFile = New-TemporaryFile
try {
    Set-Content $bodyFile $body -Encoding ascii
    $build = Invoke-Curl -X POST "$api/build" -H "Content-Type: application/json" -d "@$bodyFile" | ConvertFrom-Json
} finally { Remove-Item $bodyFile }
if ($build.message -ne "Success") { throw "BrowserStack did not start the build: $($build | ConvertTo-Json)" }
Write-Host "build $($build.build_id)"

do {
    Start-Sleep 30
    $status = Invoke-Api "builds/$($build.build_id)"
    Write-Host "status $($status.status)"
} while ($status.status -in @("queued", "running"))

$lines = @()
foreach ($device in $status.devices) {
    foreach ($session in $device.sessions) {
        $detail = Invoke-Api "builds/$($build.build_id)/sessions/$($session.id)"
        foreach ($class in $detail.testcases.data) {
            foreach ($test in $class.testcases) {
                if ($test.device_log) { $lines += (Invoke-Curl -L $test.device_log) -split "`n" }
            }
        }
    }
}
Save-Results @(Get-BenchResults $lines) "browserstack:$($build.build_id)"
