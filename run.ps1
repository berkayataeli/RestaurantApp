# One command to build, test, start and try the application (Windows). Run it through run.cmd:
#
#   run                run the tests, start the app in the background, run the demo
#   run --skip-tests   same, without running the tests
#   run stop           stop the app
#   run -Port 9090     use another port (default 8080)
param([string]$Command = "", [switch]$SkipTests, [int]$Port = 8080)

$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$BaseUrl = "http://localhost:$Port"
$Jar = "target\RestaurantApp-0.0.1-SNAPSHOT.jar"
# each port gets its own copy of the jar and its own log, so a rebuild or a second instance
# never touches a running instance's files
$RunJar = "target\run\RestaurantApp-$Port.jar"
$LogFile = "target\app-$Port.log"

function Test-PortInUse {
    [bool](Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue)
}

function Test-OurApp {
    try {
        $content = (Invoke-WebRequest "$BaseUrl/api/restaurants/1/menus/monday" -UseBasicParsing -TimeoutSec 3).Content
        return $content -match "Arancini"
    } catch {
        return $false
    }
}

function Stop-App {
    $connection = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $connection) {
        Write-Host "RestaurantApp is not running on port $Port."
        return
    }
    # on Windows the PID of "java" may belong to a launcher, so stop the process that owns the port,
    # but only if it really is this application
    $process = Get-CimInstance Win32_Process -Filter "ProcessId=$($connection.OwningProcess)"
    if (-not (Test-OurApp) -or $process.CommandLine -notmatch "RestaurantApp") {
        Write-Host "Port $Port is used by another program ($($process.Name)); not stopping it."
        return
    }
    Stop-Process -Id $process.ProcessId -Force
    Write-Host "Stopped RestaurantApp on port $Port (PID $($process.ProcessId))."
}

function Get-JavaMajor([string]$JavaExe) {
    # through cmd so that "java -version" writing to stderr is not treated as a PowerShell error
    $line = cmd /c "`"$JavaExe`" -version 2>&1" | Select-Object -First 1
    if ("$line" -match 'version "(\d+)') { return [int]$Matches[1] }
    return 0
}

# Java 21+ is required (virtual threads): JAVA_HOME, then PATH, then the usual install folders.
function Find-Java21 {
    $candidates = @()
    if ($env:JAVA_HOME) { $candidates += Join-Path $env:JAVA_HOME "bin\java.exe" }
    $onPath = (Get-Command java -ErrorAction SilentlyContinue).Source
    if ($onPath) { $candidates += $onPath }
    foreach ($root in "$env:ProgramFiles\Eclipse Adoptium", "$env:ProgramFiles\Java", "$env:ProgramFiles\Microsoft",
                      "$env:ProgramFiles\Amazon Corretto", "$env:ProgramFiles\Zulu", "$env:USERPROFILE\.jdks") {
        if (Test-Path $root) {
            $candidates += Get-ChildItem $root -Directory | Sort-Object Name -Descending |
                ForEach-Object { Join-Path $_.FullName "bin\java.exe" }
        }
    }
    foreach ($candidate in $candidates) {
        if ((Test-Path $candidate) -and (Get-JavaMajor $candidate) -ge 21) { return $candidate }
    }
    return $null
}

switch ($Command) {
    { $_ -in "stop", "--stop" } { Stop-App; exit 0 }
    { $_ -in "--skip-tests", "-skip-tests" } { $SkipTests = $true }
    "" { }
    default { Write-Host "Usage: run [--skip-tests | stop] [-Port 8080]"; exit 1 }
}

$java = Find-Java21
if (-not $java) {
    Write-Host "Java 21+ is required. Install it (e.g. winget install EclipseAdoptium.Temurin.21.JDK) or set JAVA_HOME." -ForegroundColor Red
    exit 1
}
# make the Maven Wrapper build with the same JDK
$env:JAVA_HOME = Split-Path (Split-Path $java -Parent) -Parent

if (Test-PortInUse) {
    if (Test-OurApp) {
        Write-Host "RestaurantApp is already running on port $Port. Stop it first: run stop" -ForegroundColor Yellow
    } else {
        Write-Host "Port $Port is used by another program. Use another port: run -Port 9090" -ForegroundColor Yellow
    }
    exit 1
}

function Show-TestSummary {
    $total = 0
    foreach ($report in Get-ChildItem "target\surefire-reports\TEST-*.xml") {
        [xml]$xml = Get-Content $report.FullName -Raw -Encoding UTF8
        $suite = $xml.testsuite
        $total += [int]$suite.tests
        Write-Host ("  {0,-38} {1,3} tests" -f $suite.name.Split(".")[-1], $suite.tests)
    }
    Write-Host "All $total tests passed." -ForegroundColor Green
}

Write-Host "Using Java $(Get-JavaMajor $java): $env:JAVA_HOME"
if ($SkipTests) {
    Write-Host "== Building (tests skipped) =="
    & .\mvnw.cmd -q package -DskipTests
} else {
    Write-Host "== Building and running the unit and integration tests =="
    Remove-Item "target\surefire-reports" -Recurse -Force -ErrorAction SilentlyContinue
    & .\mvnw.cmd -q package
}
if ($LASTEXITCODE -ne 0) {
    Write-Host "Build or tests failed: see the output above and target\surefire-reports." -ForegroundColor Red
    exit 1
}
if (-not $SkipTests) { Show-TestSummary }

Write-Host ""
Write-Host "== Starting the application on port $Port =="
# Started through WMI so the app is fully detached: it inherits neither this console nor its output
# handles, keeps running after this script ends, and piping this script's output does not hang.
# DEBUG for the event package prints each outbox event as the relay publishes it (Kafka is off locally).
New-Item -ItemType Directory -Force "target\run" | Out-Null
Copy-Item $Jar $RunJar -Force
$commandLine = "cmd.exe /c `"`"$java`" -jar `"$RunJar`" --server.port=$Port " +
               "--logging.level.com.example.restaurantapp.event=DEBUG > `"$LogFile`" 2>&1`""
$result = Invoke-CimMethod -ClassName Win32_Process -MethodName Create `
    -Arguments @{ CommandLine = $commandLine; CurrentDirectory = $PSScriptRoot }
if ($result.ReturnValue -ne 0) {
    Write-Host "Could not start the application (error $($result.ReturnValue))." -ForegroundColor Red
    exit 1
}
$started = $false
for ($i = 0; $i -lt 60; $i++) {
    if (Test-OurApp) { $started = $true; break }
    if (-not (Get-Process -Id $result.ProcessId -ErrorAction SilentlyContinue)) { break }
    Start-Sleep -Seconds 1
}
if (-not $started) {
    Write-Host "The application failed to start. Last lines of ${LogFile}:" -ForegroundColor Red
    Get-Content $LogFile -Tail 30 -Encoding UTF8
    exit 1
}
Write-Host "Started."

Write-Host ""
& "$PSScriptRoot\demo.ps1" -BaseUrl $BaseUrl
Start-Sleep -Seconds 1 # let the outbox relay publish the last events

Write-Host ""
Write-Host "== From the application log: orders and the events relayed for them =="
Get-Content $LogFile -Encoding UTF8 |
    Select-String "Order \d+ (created|status)|Idempotent replay|Concurrent update|Kafka disabled, event" | Select-Object -Last 12 |
    ForEach-Object { ($_.Line -replace '.*\] \S+ +: ', '') -replace 'Kafka disabled, event', 'event' }

Write-Host ""
Write-Host "The application keeps running:"
Write-Host "  Menu     $BaseUrl/api/restaurants/1/menus/monday"
Write-Host "  Swagger  $BaseUrl/swagger-ui.html"
Write-Host "  Logs     $LogFile"
$stopCommand = if ($Port -eq 8080) { "run stop" } else { "run stop -Port $Port" }
Write-Host "  Stop     $stopCommand"
