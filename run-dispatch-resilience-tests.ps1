param(

    [ValidateSet(
        "Expiration",
        "LateAcceptance",
        "Reassignment",
        "Offline",
        "Concurrency",
        "All"
    )]

    [string]$Mode = "All"
)

$ErrorActionPreference = "Stop"

Set-Location $PSScriptRoot

$environmentKeys = @(

    "DISPATCH_RESILIENCE_ENABLED",

    "TEST_DB_URL",

    "TEST_DB_USERNAME",

    "TEST_DB_PASSWORD",

    "TEST_REDIS_HOST",

    "TEST_REDIS_PORT",

    "PAYMENT_WEBHOOK_SECRET"
)

$previousEnvironment = @{}

foreach ($key in $environmentKeys) {

    $previousEnvironment[$key] =

        [Environment]::GetEnvironmentVariable(

            $key,

            "Process"
        )
}

$stopwatch =

    [System.Diagnostics.Stopwatch]::StartNew()

function Invoke-Checked {

    param(

        [string]$Command,

        [string[]]$Arguments
    )

    & $Command @Arguments

    if ($LASTEXITCODE -ne 0) {

        throw "Command failed: $Command"
    }
}

function Assert-TestInfrastructure {

    Write-Host ""

    Write-Host `
        "Checking PostgreSQL and Redis..." `
        -ForegroundColor Yellow

    Invoke-Checked `
        -Command "docker" `
        -Arguments @(

            "compose",

            "-f",

            "docker-compose.test.yml",

            "up",

            "-d",

            "--wait"
        )

    Write-Host `
        "[PASS] Test infrastructure ready" `
        -ForegroundColor Green
}

function Assert-BackendHealth {

    Write-Host ""

    Write-Host "Checking backend health..." -ForegroundColor Yellow

    try {

        $health = Invoke-RestMethod -Uri "http://localhost:8081/actuator/health" -TimeoutSec 10

        if ($health.status -ne "UP") {

            throw "Backend is not healthy"

        }

    } catch {

        throw "Start the backend using the test profile on port 8081. Error: $($_.Exception.Message)"

    }

    Write-Host "[PASS] Backend health: UP" -ForegroundColor Green
}

function Get-SelectedTests {

    param(

        [string]$SelectedMode
    )

    switch ($SelectedMode) {

        "Expiration" {

            return @(
                "OfferExpirationIntegrationTest"
            )
        }

        "LateAcceptance" {

            return @(
                "LateOfferAcceptanceIntegrationTest"
            )
        }

        "Reassignment" {

            return @(
                "RiderReassignmentIntegrationTest"
            )
        }

        "Offline" {

            return @(
                "RiderOfflineIntegrationTest"
            )
        }

        "Concurrency" {

            return @(
                "ConcurrentOfferAcceptanceIntegrationTest"
            )
        }

        "All" {

            return @(

                "OfferExpirationIntegrationTest",

                "LateOfferAcceptanceIntegrationTest",

                "RiderReassignmentIntegrationTest",

                "RiderOfflineIntegrationTest",

                "ConcurrentOfferAcceptanceIntegrationTest"
            )
        }
    }
}

function Show-TestReport {

    param(

        [string[]]$Tests
    )

    $totalTests = 0

    $totalFailures = 0

    $totalErrors = 0

    $totalSkipped = 0

    Write-Host ""

    Write-Host "=========================================="

    Write-Host "       DISPATCH RESILIENCE REPORT"

    Write-Host "=========================================="

    foreach ($test in $Tests) {

        $reportPath = Join-Path "target\surefire-reports" "TEST-Tomato_live.integration.$test.xml"

        if (-not (Test-Path $reportPath)) {

            throw "Missing test report: $reportPath"
        }

        [xml]$report =

            Get-Content $reportPath -Raw

        $suite = $report.testsuite

        $testsRun = [int]$suite.tests

        $failures = [int]$suite.failures

        $errors = [int]$suite.errors

        $skipped = [int]$suite.skipped

        $totalTests += $testsRun

        $totalFailures += $failures

        $totalErrors += $errors

        $totalSkipped += $skipped

        if ($testsRun -eq 0) {

            throw "No tests executed for $test"
        }

        if (

            $failures -eq 0 -and

            $errors -eq 0 -and

            $skipped -eq 0

        ) {

            Write-Host `
                "[PASS] $test : $testsRun" `
                -ForegroundColor Green

        } else {

            Write-Host `
                "[FAIL] $test" `
                -ForegroundColor Red
        }
    }

    Write-Host ""

    Write-Host "Total tests : $totalTests"

    Write-Host "Failures    : $totalFailures"

    Write-Host "Errors      : $totalErrors"

    Write-Host "Skipped     : $totalSkipped"

    if (

        $totalTests -eq 0 -or

        $totalFailures -ne 0 -or

        $totalErrors -ne 0 -or

        $totalSkipped -ne 0

    ) {

        throw "Dispatch resilience assertions failed"
    }
}

try {

    Write-Host ""

    Write-Host "==========================================" `
        -ForegroundColor Cyan

    Write-Host "    TOMATO AI DISPATCH RESILIENCE TESTS" `
        -ForegroundColor Green

    Write-Host "==========================================" `
        -ForegroundColor Cyan

    Write-Host ""

    Write-Host "Mode: $Mode"

    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {

        throw "Docker is required"
    }

    if (Test-Path ".\mvnw.cmd") {

        $maven = ".\mvnw.cmd"

    } elseif (

        Get-Command mvn -ErrorAction SilentlyContinue

    ) {

        $maven = "mvn"

    } else {

        throw "Maven or Maven Wrapper is required"
    }

    $env:DISPATCH_RESILIENCE_ENABLED = "true"

    $env:TEST_DB_URL = `
        "jdbc:postgresql://127.0.0.1:5434/tomato_test"

    $env:TEST_DB_USERNAME = "tomato_test_user"

    $env:TEST_DB_PASSWORD = "tomato_test_password"

    $env:TEST_REDIS_HOST = "127.0.0.1"

    $env:TEST_REDIS_PORT = "6380"

    $env:PAYMENT_WEBHOOK_SECRET = "whsec_aiopen_r2_test"

    Assert-TestInfrastructure

    Assert-BackendHealth

    $selectedTests = @(

        Get-SelectedTests -SelectedMode $Mode
    )

    $testArgument = $selectedTests -join ","

    Write-Host ""

    Write-Host "Selected test classes:" `
        -ForegroundColor Cyan

    foreach ($test in $selectedTests) {

        Write-Host " - $test"
    }

    Write-Host ""

    Write-Host "Starting automated resilience testing..."

   Invoke-Checked -Command $maven -Arguments @(
    "test",
    "-Dtest=$testArgument",
    "-DfailIfNoTests=true",
    "-Djunit.jupiter.execution.parallel.enabled=false"
)

    Show-TestReport -Tests $selectedTests

    $stopwatch.Stop()

    Write-Host ""

    Write-Host (

        "Execution time: {0:N2} seconds" -f

        $stopwatch.Elapsed.TotalSeconds
    )

    Write-Host ""

    Write-Host "==========================================" `
        -ForegroundColor Green

    Write-Host "    DISPATCH RESILIENCE TESTS PASSED" `
        -ForegroundColor Green

    Write-Host "==========================================" `
        -ForegroundColor Green

    Write-Host ""

    Write-Host "Reports: target/surefire-reports"

} finally {

    foreach ($key in $environmentKeys) {

        [Environment]::SetEnvironmentVariable(

            $key,

            $previousEnvironment[$key],

            "Process"
        )
    }
}