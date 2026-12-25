param(
    [ValidateSet(
        "Compile",
        "Unit",
        "Context",
        "Integration",
        "Contract",
        "All"
    )]
    [string]$Mode = "All"
)

$ErrorActionPreference = "Stop"

Set-Location $PSScriptRoot

Write-Host ""
Write-Host "========================================" -ForegroundColor Cyan
Write-Host "       TOMATO AI AUTOMATED TESTS" -ForegroundColor Green
Write-Host "========================================" -ForegroundColor Cyan

# ==========================================
# MAVEN DETECTION
# ==========================================

if (Test-Path ".\mvnw.cmd") {

    $Maven = ".\mvnw.cmd"

}
elseif (Get-Command mvn -ErrorAction SilentlyContinue) {

    $Maven = "mvn"

}
else {

    throw "Maven or Maven Wrapper is required."

}

# ==========================================
# COMMAND EXECUTION
# ==========================================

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

# ==========================================
# TEST ENVIRONMENT
# ==========================================

$env:TEST_DB_URL = "jdbc:postgresql://localhost:5434/tomato_test"

$env:TEST_DB_USERNAME = "tomato_test_user"

$env:TEST_DB_PASSWORD = "tomato_test_password"

$env:TEST_REDIS_HOST = "localhost"

$env:TEST_REDIS_PORT = "6380"

$env:EVAL_TEST_BASE_URL = "http://localhost:8081"

$env:EVAL_CONTRACT_TEST_ENABLED = "false"

$env:CONTEXT_TEST_ENABLED = "false"

$env:LOAD_TEST_ENABLED = "false"

$env:JWT_SECRET = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="

$env:PAYMENT_WEBHOOK_SECRET = "whsec_aiopen_r2_test"

# ==========================================
# TEST INFRASTRUCTURE
# ==========================================

function Start-TestInfrastructure {

    Write-Host ""
    Write-Host "Starting PostgreSQL and Redis..." `
        -ForegroundColor Yellow

    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {

        throw "Docker is required for integration testing."

    }

    Invoke-Checked -Command "docker" -Arguments @(
        "compose",
        "-f",
        "docker-compose.test.yml",
        "up",
        "-d",
        "--wait"
    )

    Write-Host "Test infrastructure is ready." `
        -ForegroundColor Green
}

# ==========================================
# CLEAN COMPILATION
# ==========================================

function Run-Compilation {

    Write-Host ""
    Write-Host "Compiling backend and test source..." `
        -ForegroundColor Cyan

    Invoke-Checked -Command $Maven -Arguments @(
        "clean",
        "test-compile"
    )

    Write-Host "Compilation completed successfully." `
        -ForegroundColor Green
}

# ==========================================
# UNIT TESTS
# ==========================================

function Run-UnitTests {

    Write-Host ""
    Write-Host "Running JUnit and Mockito unit tests..." `
        -ForegroundColor Cyan

    Invoke-Checked -Command $Maven -Arguments @(
        "test",
        "-Dtest=*Test,!*IntegrationTest,!TomatoLiveApplicationTests"
    )

    Write-Host "Unit tests completed." `
        -ForegroundColor Green
}

# ==========================================
# APPLICATION CONTEXT TEST
# ==========================================

function Run-ContextTest {

    Write-Host ""
    Write-Host "Testing Spring Boot application context..." `
        -ForegroundColor Cyan

    $env:CONTEXT_TEST_ENABLED = "true"

    try {

        Invoke-Checked -Command $Maven -Arguments @(
            "test",
            "-Dtest=TomatoLiveApplicationTests"
        )

    }
    finally {

        $env:CONTEXT_TEST_ENABLED = "false"

    }

    Write-Host "Application context test completed." `
        -ForegroundColor Green
}

# ==========================================
# DATABASE AND REDIS INTEGRATION TESTS
# ==========================================

function Run-IntegrationTests {

    Write-Host ""
    Write-Host "Running PostgreSQL and Redis integration tests..." `
        -ForegroundColor Cyan

    $tests = @(
        "OrderIdempotencyIntegrationTest",
        "ConcurrentDispatchIntegrationTest",
        "RiderCapacityIntegrationTest",
        "PaymentWebhookIntegrationTest",
        "RedisLocationIntegrationTest"
    ) -join ","

    Invoke-Checked -Command $Maven -Arguments @(
        "test",
        "-Dtest=$tests"
    )

    Write-Host "Integration tests completed." `
        -ForegroundColor Green
}

# ==========================================
# API CONTRACT TESTS
# ==========================================

function Run-ContractTests {

    Write-Host ""
    Write-Host "Checking local test backend..." `
        -ForegroundColor Yellow

    try {

        $health = Invoke-RestMethod `
            -Uri "http://localhost:8081/actuator/health" `
            -TimeoutSec 5

        if ($health.status -ne "UP") {

            throw "Backend health is not UP."

        }

    }
    catch {

        throw "Start the backend with the test profile on port 8081 before contract testing."

    }

    $env:EVAL_CONTRACT_TEST_ENABLED = "true"

    try {

        $actorBody = @{
            riders = 0
            restaurants = 0
            customers = 1

            near = @{
                lat = 28.9845
                lng = 77.7064
            }

            rider_capacity = 1

        } | ConvertTo-Json -Depth 4

        $actors = Invoke-RestMethod `
            -Method Post `
            -Uri "http://localhost:8081/api/eval/actors" `
            -ContentType "application/json" `
            -Body $actorBody

        $token = $actors.customers[0].token

        if ([string]::IsNullOrWhiteSpace($token)) {

            throw "Evaluation customer token is missing."

        }

        $env:EVAL_TEST_CUSTOMER_TOKEN = $token

        $tests = @(
            "EvaluationContractIntegrationTest",
            "EvaluationActorIntegrationTest",
            "OrderLifecycleIntegrationTest"
        ) -join ","

        Invoke-Checked -Command $Maven -Arguments @(
            "test",
            "-Dtest=$tests"
        )

    }
    finally {

        $env:EVAL_CONTRACT_TEST_ENABLED = "false"

        Remove-Item Env:EVAL_TEST_CUSTOMER_TOKEN `
            -ErrorAction SilentlyContinue

    }

    Write-Host "API contract tests completed." `
        -ForegroundColor Green
}

# ==========================================
# TEST MODE SELECTION
# ==========================================

switch ($Mode) {

    "Compile" {

        Run-Compilation

    }

    "Unit" {

        Run-UnitTests

    }

    "Context" {

        Start-TestInfrastructure

        Run-ContextTest

    }

    "Integration" {

        Start-TestInfrastructure

        Run-IntegrationTests

    }

    "Contract" {

        Run-ContractTests

    }

    "All" {

        Run-Compilation

        Run-UnitTests

        Start-TestInfrastructure

        Run-ContextTest

        Run-IntegrationTests

        Run-ContractTests

    }
}

# ==========================================
# FINAL REPORT
# ==========================================

Write-Host ""
Write-Host "========================================" `
    -ForegroundColor Cyan

Write-Host "SELECTED TEST SUITES COMPLETED" `
    -ForegroundColor Green

Write-Host "========================================" `
    -ForegroundColor Cyan

Write-Host "Reports: target/surefire-reports" `
    -ForegroundColor Cyan