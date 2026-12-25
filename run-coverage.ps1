param(

    [switch]$Enforce,

    [switch]$IncludeStress
)

$ErrorActionPreference = "Stop"

Set-Location $PSScriptRoot

. ".\coverage\coverage-common.ps1"

. ".\coverage\coverage-backend.ps1"

. ".\coverage\coverage-report.ps1"

. ".\coverage\coverage-gate.ps1"

$environment = @{

    "TEST_DB_URL" = "jdbc:postgresql://127.0.0.1:5434/tomato_test"

    "TEST_DB_USERNAME" = "tomato_test_user"

    "TEST_DB_PASSWORD" = "tomato_test_password"

    "TEST_REDIS_HOST" = "127.0.0.1"

    "TEST_REDIS_PORT" = "6380"

    "DB_URL" = "jdbc:postgresql://127.0.0.1:5434/tomato_test"

    "DB_USERNAME" = "tomato_test_user"

    "DB_PASSWORD" = "tomato_test_password"

    "REDIS_HOST" = "127.0.0.1"

    "REDIS_PORT" = "6380"

    "SPRING_DATASOURCE_URL" = "jdbc:postgresql://127.0.0.1:5434/tomato_test"

    "SPRING_DATASOURCE_USERNAME" = "tomato_test_user"

    "SPRING_DATASOURCE_PASSWORD" = "tomato_test_password"

    "SPRING_DATA_REDIS_HOST" = "127.0.0.1"

    "SPRING_DATA_REDIS_PORT" = "6380"

    "JWT_SECRET" = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="

    "PAYMENT_WEBHOOK_SECRET" = "whsec_aiopen_r2_test"

    "EVAL_ENABLED" = "true"

    "EVAL_TEST_BASE_URL" = "http://localhost:8081"

    "EVAL_CONTRACT_TEST_ENABLED" = "false"

    "EVAL_TEST_CUSTOMER_TOKEN" = ""

    "CONTEXT_TEST_ENABLED" = "true"

    "DISPATCH_RESILIENCE_ENABLED" = "false"

    "DISPATCH_STRESS_ENABLED" = "false"

    "LOAD_TEST_ENABLED" = "false"

    "SIMULATION_ENABLED" = "false"

    "DEMO_ENABLED" = "false"

    "AI_ENABLED" = "false"

    "RATE_LIMIT_ENABLED" = "false"

    "DISPATCH_OPTIMIZATION_ENABLED" = "false"

    "DISPATCH_BATCHING_ENABLED" = "false"

    "DISPATCH_SURGE_ENABLED" = "false"
}

$previousEnvironment = @{}

foreach ($key in $environment.Keys) {

    $previousEnvironment[$key] =

        [Environment]::GetEnvironmentVariable($key, "Process")
}

$previousEnvironment["JAVA_HOME"] =

    [Environment]::GetEnvironmentVariable("JAVA_HOME", "Process")

$backend = $null

$stopwatch = [System.Diagnostics.Stopwatch]::StartNew()

$runId = (Get-Date -Format "yyyyMMdd-HHmmss") + "-" +

    ([Guid]::NewGuid().ToString().Substring(0, 8))

$runDirectory = "target\coverage\$runId"

function Run-InstrumentedTests {

    param(

        [string]$Maven,

        [string]$TestSelection,

        [string]$RunDirectory
    )

    $agent = "target/coverage-tools/org.jacoco.agent-0.8.13-runtime.jar"

    $destination = "$RunDirectory/tests.exec".Replace("\", "/")

    $agentArgument = "-javaagent:${agent}=destfile=$destination,append=true,includes=Tomato_live.*"

    Write-Host ""

    Write-Host "Running instrumented tests:" -ForegroundColor Cyan

    Write-Host $TestSelection

    Invoke-CoverageCommand -Command $Maven -Arguments @(

        "test",

        "-Dtest=$TestSelection",

        "-DfailIfNoTests=true",

        "-DforkCount=1",

        "-DreuseForks=true",

        "-Djunit.jupiter.execution.parallel.enabled=false",

        "-DargLine=$agentArgument"
    )
}

function Initialize-CoverageContractToken {

    $body = @{

        riders = 0

        restaurants = 0

        customers = 1

        rider_capacity = 1

        near = @{

            lat = 28.9845

            lng = 77.7064
        }

    } | ConvertTo-Json -Depth 4

    $request = @{

        Method = "POST"

        Uri = "http://127.0.0.1:8081/api/eval/actors"

        ContentType = "application/json"

        Body = $body

        TimeoutSec = 30
    }

    $actors = Invoke-RestMethod @request

    $token = $actors.customers[0].token

    if ([string]::IsNullOrWhiteSpace($token)) {

        throw "Evaluation customer token was not generated."
    }

    $env:EVAL_TEST_CUSTOMER_TOKEN = $token

    Write-Host "[PASS] Evaluation customer token initialized" -ForegroundColor Green
}

try {

    Write-Host ""

    Write-Host "==========================================" -ForegroundColor Cyan

    Write-Host "       TOMATO AI JACOCO COVERAGE" -ForegroundColor Green

    Write-Host "==========================================" -ForegroundColor Cyan

    Write-Host ""

    Write-Host "Run ID: $runId"

    Assert-CoveragePortFree -Port 8081

    Assert-CoveragePortFree -Port 6300

    foreach ($key in $environment.Keys) {

        [Environment]::SetEnvironmentVariable(

            $key,

            $environment[$key],

            "Process"
        )
    }

    $java = Get-CoverageJava

    $env:JAVA_HOME = Split-Path (Split-Path $java -Parent) -Parent

    $maven = Get-CoverageMaven

    Write-Host ""

    Write-Host "Starting test PostgreSQL and Redis..." -ForegroundColor Yellow

    Invoke-CoverageCommand -Command "docker" -Arguments @(

        "compose",

        "-f",

        "docker-compose.test.yml",

        "up",

        "-d",

        "--wait"
    )

    Write-Host "[PASS] Test infrastructure ready" -ForegroundColor Green

    Write-Host ""

    Write-Host "Building executable Spring Boot JAR..." -ForegroundColor Cyan

    Invoke-CoverageCommand -Command $maven -Arguments @(

    "package",

    "-DskipTests"
)

    New-Item -Path $runDirectory -ItemType Directory -Force |

        Out-Null

    Install-CoverageTools -Maven $maven

    $initialFingerprint = Get-CoverageClassFingerprint

    # ==========================================
    # UNIT AND MOCKITO TESTS
    # ==========================================

    Run-InstrumentedTests -Maven $maven -RunDirectory $runDirectory -TestSelection "*Test,!*IntegrationTest,!TomatoLiveApplicationTests"

    # ==========================================
    # APPLICATION CONTEXT TEST
    # ==========================================

    Run-InstrumentedTests -Maven $maven -RunDirectory $runDirectory -TestSelection "TomatoLiveApplicationTests"

    $env:CONTEXT_TEST_ENABLED = "false"

    # ==========================================
    # POSTGRESQL AND REDIS INTEGRATION TESTS
    # ==========================================

    $databaseTests = @(

        "OrderIdempotencyIntegrationTest",

        "ConcurrentDispatchIntegrationTest",

        "RiderCapacityIntegrationTest",

        "PaymentWebhookIntegrationTest",

        "RedisLocationIntegrationTest"

    ) -join ","

    Run-InstrumentedTests -Maven $maven -RunDirectory $runDirectory -TestSelection $databaseTests

    # ==========================================
    # START INSTRUMENTED BACKEND
    # ==========================================

    $backend = Start-CoverageBackend -Java $java -RunDirectory $runDirectory

    Wait-CoverageBackend -Process $backend -RunDirectory $runDirectory

    # ==========================================
    # REAL HTTP API CONTRACT TESTS
    # ==========================================

    Initialize-CoverageContractToken

    $env:EVAL_CONTRACT_TEST_ENABLED = "true"

    $contractTests = @(

        "EvaluationContractIntegrationTest",

        "EvaluationActorIntegrationTest",

        "OrderLifecycleIntegrationTest"

    ) -join ","

    Run-InstrumentedTests -Maven $maven -RunDirectory $runDirectory -TestSelection $contractTests

    $env:EVAL_CONTRACT_TEST_ENABLED = "false"

    # ==========================================
    # DISPATCH RESILIENCE TESTS
    # ==========================================

    $env:DISPATCH_RESILIENCE_ENABLED = "true"

    $resilienceTests = @(

        "OfferExpirationIntegrationTest",

        "LateOfferAcceptanceIntegrationTest",

        "RiderReassignmentIntegrationTest",

        "RiderOfflineIntegrationTest",

        "ConcurrentOfferAcceptanceIntegrationTest"

    ) -join ","

    Run-InstrumentedTests -Maven $maven -RunDirectory $runDirectory -TestSelection $resilienceTests

    $env:DISPATCH_RESILIENCE_ENABLED = "false"

    # ==========================================
    # OPTIONAL DISPATCH STRESS WORKLOAD
    # ==========================================

    if ($IncludeStress) {

        Write-Host ""

        Write-Host "Including dispatch stress coverage..." -ForegroundColor Cyan

        $stressParameters = @{

            Orders      = 200

            Riders      = 100

            Customers   = 20

            Restaurants = 5

            Workers     = 20

            Timeout     = 600
        }

        & ".\run-dispatch-stress.ps1" @stressParameters
    }

    # ==========================================
    # COLLECT LIVE BACKEND COVERAGE
    # ==========================================

    Export-BackendCoverage -Java $java -RunDirectory $runDirectory

    Stop-CoverageBackend -Process $backend

    $backend = $null

    # ==========================================
    # VERIFY CLASS CONSISTENCY
    # ==========================================

    $finalFingerprint = Get-CoverageClassFingerprint

    if ($initialFingerprint -ne $finalFingerprint) {

        throw "Production classes changed during testing. Coverage data cannot be safely merged."
    }

    Write-Host "[PASS] Production class fingerprint verified" -ForegroundColor Green

    # ==========================================
    # GENERATE MERGED COVERAGE REPORT
    # ==========================================

    New-CombinedCoverageReport -Java $java -RunDirectory $runDirectory

    Show-CombinedCoverageReport -RunDirectory $runDirectory

    # ==========================================
    # COVERAGE QUALITY GATE
    # ==========================================

    $gatePassed = Invoke-CoverageQualityGate -RunDirectory $runDirectory

    $latestFile = "target\coverage\latest.txt"

    Set-Content -Path $latestFile -Value $runDirectory -Encoding UTF8

    $stopwatch.Stop()

    Write-Host ""

    Write-Host "==========================================" -ForegroundColor Cyan

    Write-Host "      COVERAGE COLLECTION COMPLETED" -ForegroundColor Green

    Write-Host "==========================================" -ForegroundColor Cyan

    Write-Host ""

    Write-Host ("Duration: {0:N2} seconds" -f $stopwatch.Elapsed.TotalSeconds)

    Write-Host "Reports: $runDirectory"

    if (-not $gatePassed) {

        if ($Enforce) {

            throw "Strict coverage quality gate failed."
        }

        Write-Host "Initial coverage collected. Improvement targets identified." -ForegroundColor Yellow

    } else {

        Write-Host "All configured coverage thresholds satisfied." -ForegroundColor Green
    }

} finally {

    if ($null -ne $backend) {

        Stop-CoverageBackend -Process $backend
    }

    foreach ($key in $previousEnvironment.Keys) {

        [Environment]::SetEnvironmentVariable(

            $key,

            $previousEnvironment[$key],

            "Process"
        )
    }
}