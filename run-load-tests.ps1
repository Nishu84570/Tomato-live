param(

    [ValidateSet("Read", "SingleCustomer", "MultiCustomer")]
    [string]$Mode = "MultiCustomer",

    [ValidateRange(1, 10000)]
    [int]$Requests = 200,

    [ValidateRange(1, 100)]
    [int]$Workers = 20,

    [ValidateRange(1, 100)]
    [int]$Customers = 20,

    [ValidateRange(1, 60)]
    [int]$Timeout = 15
)

$ErrorActionPreference = "Stop"

Set-Location $PSScriptRoot

$baseUrl = "http://localhost:8081"

$orderAmount = 250

$environmentKeys = @(

    "LOAD_TEST_ENABLED",

    "LOAD_TEST_BASE_URL",

    "LOAD_TEST_REQUESTS",

    "LOAD_TEST_WORKERS",

    "LOAD_TEST_TIMEOUT",

    "LOAD_TEST_CUSTOMER_TOKEN",

    "LOAD_TEST_CUSTOMER_TOKENS",

    "LOAD_TEST_ORDER_PAYLOAD",

    "LOAD_TEST_READ_PATH"
)

$previousEnvironment = @{}

foreach ($key in $environmentKeys) {

    $previousEnvironment[$key] =

        [Environment]::GetEnvironmentVariable(
            $key,
            "Process"
        )
}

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

function Invoke-TestSql {

    param(
        [string]$Sql
    )

    $output = & docker compose `
        -f docker-compose.test.yml `
        exec -T postgres-test `
        psql `
        -U tomato_test_user `
        -d tomato_test `
        -v ON_ERROR_STOP=1 `
        -t `
        -A `
        -c $Sql

    if ($LASTEXITCODE -ne 0) {

        throw "Database verification query failed"
    }

    return (($output | Out-String).Trim())
}

function Assert-Equal {

    param(

        $Expected,

        $Actual,

        [string]$Description
    )

    if ($Expected -ne $Actual) {

        throw "$Description failed. Expected: $Expected Actual: $Actual"
    }

    Write-Host `
        "[PASS] $Description : $Actual" `
        -ForegroundColor Green
}

try {

    Write-Host ""

    Write-Host "=========================================="

    Write-Host "      TOMATO AI AUTOMATED LOAD TESTS"

    Write-Host "=========================================="

    Write-Host ""

    Write-Host "Checking local test backend..."

    try {

        $health = Invoke-RestMethod `
            -Uri "$baseUrl/actuator/health" `
            -TimeoutSec 10

    } catch {

        throw "Start the backend with the test profile on port 8081."
    }

    if ($health.status -ne "UP") {

        throw "Test backend health is not UP."
    }

    Write-Host `
        "Backend health: UP" `
        -ForegroundColor Green

    if ($Mode -eq "SingleCustomer") {

        $Customers = 1
    }

    if ($Mode -eq "Read") {

        $Customers = 1
    }

    $effectiveWorkers = [Math]::Min(
        $Workers,
        $Requests
    )

    if ($Mode -eq "MultiCustomer") {

        if ($Customers -ne $effectiveWorkers) {

            throw "MultiCustomer mode requires one customer per effective worker."
        }
    }

    $restaurantCount = 1

    if ($Mode -eq "Read") {

        $restaurantCount = 0
    }

    Write-Host "Mode      : $Mode"

    Write-Host "Requests  : $Requests"

    Write-Host "Workers   : $effectiveWorkers"

    Write-Host "Customers : $Customers"

    Write-Host ""

    Write-Host "Creating dedicated evaluation actors..."

    $actorBody = @{

        riders = 0

        restaurants = $restaurantCount

        customers = $Customers

        rider_capacity = 1

        near = @{

            lat = 28.9845

            lng = 77.7064
        }

    } | ConvertTo-Json -Depth 4

    $actors = Invoke-RestMethod `
        -Method Post `
        -Uri "$baseUrl/api/eval/actors" `
        -ContentType "application/json" `
        -Body $actorBody `
        -TimeoutSec 120

    $customerActors = @($actors.customers)

    Assert-Equal `
        $Customers `
        $customerActors.Count `
        "Created customers"

    $tokens = @(

        $customerActors |

            ForEach-Object {

                if ([string]::IsNullOrWhiteSpace(
                    [string]$_.token
                )) {

                    throw "Customer token is missing"
                }

                [string]$_.token
            }
    )

    Assert-Equal `
        $Customers `
        @($tokens | Select-Object -Unique).Count `
        "Unique customer tokens"

    $customerIds = @(

        $customerActors |

            ForEach-Object {

                ([Guid]$_.id).ToString()
            }
    )

    Assert-Equal `
        $Customers `
        @($customerIds | Select-Object -Unique).Count `
        "Unique customer IDs"

    $env:LOAD_TEST_ENABLED = "true"

    $env:LOAD_TEST_BASE_URL = $baseUrl

    $env:LOAD_TEST_REQUESTS = "$Requests"

    $env:LOAD_TEST_WORKERS = "$effectiveWorkers"

    $env:LOAD_TEST_TIMEOUT = "$Timeout"

    $env:LOAD_TEST_CUSTOMER_TOKEN = $tokens[0]

    $env:LOAD_TEST_CUSTOMER_TOKENS = $tokens -join ","

    $env:LOAD_TEST_READ_PATH = "/api/orders/history"

    if ($Mode -eq "Read") {

        Remove-Item `
            Env:LOAD_TEST_ORDER_PAYLOAD `
            -ErrorAction SilentlyContinue

    } else {

        $restaurantId =

            ([Guid]$actors.restaurants[0].id).ToString()

        $env:LOAD_TEST_ORDER_PAYLOAD = @{

            restaurant_id = $restaurantId

            total = $orderAmount

            description = "Automated advanced load test"

            delivery_lat = 28.9900

            delivery_lng = 77.7100

        } | ConvertTo-Json -Compress
    }

    $quotedIds = @(

        $customerIds |

            ForEach-Object {

                "'$_'"
            }
    )

    $customerIdList = $quotedIds -join ","

    $beforeCount = Invoke-TestSql -Sql "

        SELECT COUNT(*)

        FROM orders

        WHERE customer_id IN ($customerIdList);
    "

    Assert-Equal `
        0 `
        ([long]$beforeCount) `
        "Initial order count"

    Write-Host ""

    Write-Host "Starting load simulation..."

    if (Test-Path ".\mvnw.cmd") {

        $maven = ".\mvnw.cmd"

    } else {

        $maven = "mvn"
    }

    Invoke-Checked `
        -Command $maven `
        -Arguments @(

            "test-compile",

            "org.codehaus.mojo:exec-maven-plugin:3.5.0:java",

            "-Dexec.mainClass=Tomato_live.load.LoadSimulationRunner",

            "-Dexec.classpathScope=test"
        )

    Write-Host ""

    Write-Host "=========================================="

    Write-Host "       DATABASE CONSISTENCY AUDIT"

    Write-Host "=========================================="

    $databaseResult = Invoke-TestSql -Sql "

        SELECT

            COUNT(*),

            COUNT(DISTINCT id),

            COUNT(DISTINCT (customer_id, idempotency_key)),

            COUNT(*) FILTER (
                WHERE status = 'PLACED'
            ),

            COUNT(*) FILTER (
                WHERE payment_status = 'PENDING'
            ),

            COALESCE(SUM(total), 0),

            COUNT(DISTINCT customer_id)

        FROM orders

        WHERE customer_id IN ($customerIdList);
    "

    $values = $databaseResult -split '\|'

    if ($values.Count -ne 7) {

        throw "Unexpected database audit result"
    }

    $expectedOrders = $Requests

    if ($Mode -eq "Read") {

        $expectedOrders = 0
    }

    Assert-Equal `
        $expectedOrders `
        ([long]$values[0]) `
        "Total database orders"

    Assert-Equal `
        $expectedOrders `
        ([long]$values[1]) `
        "Unique order IDs"

    Assert-Equal `
        $expectedOrders `
        ([long]$values[2]) `
        "Unique customer idempotency keys"

    Assert-Equal `
        $expectedOrders `
        ([long]$values[3]) `
        "PLACED orders"

    Assert-Equal `
        $expectedOrders `
        ([long]$values[4]) `
        "PENDING payments"

    $expectedAmount =

        [decimal]$expectedOrders * $orderAmount

    $actualAmount = [decimal]::Parse(

        $values[5],

        [System.Globalization.CultureInfo]::InvariantCulture
    )

    Assert-Equal `
        $expectedAmount `
        $actualAmount `
        "Total simulated order amount"

    if ($Mode -ne "Read") {

        Assert-Equal `
            $Customers `
            ([long]$values[6]) `
            "Customers with created orders"
    }

    if ($Mode -eq "MultiCustomer") {

        Write-Host ""

        Write-Host "Verifying per-customer order distribution..."

        $baseRequests = [int][Math]::Floor(

            $Requests / $effectiveWorkers
        )

        $remainingRequests =

            $Requests % $effectiveWorkers

        $distributionRows = Invoke-TestSql -Sql "

            SELECT customer_id, COUNT(*)

            FROM orders

            WHERE customer_id IN ($customerIdList)

            GROUP BY customer_id;
        "

        $actualCounts = @{}

        foreach ($row in ($distributionRows -split '\r?\n')) {

            if ([string]::IsNullOrWhiteSpace($row)) {

                continue
            }

            $parts = $row -split '\|'

            if ($parts.Count -ne 2) {

                throw "Unexpected customer distribution result"
            }

            $actualCounts[$parts[0]] =

                [long]$parts[1]
        }

        for ($i = 0; $i -lt $Customers; $i++) {

            $expected = $baseRequests

            if ($i -lt $remainingRequests) {

                $expected++
            }

            $customerId = $customerIds[$i]

            $actual = 0

            if ($actualCounts.ContainsKey($customerId)) {

                $actual = $actualCounts[$customerId]
            }

            Assert-Equal `
                $expected `
                $actual `
                "Customer $($i + 1) order count"
        }
    }

    Write-Host ""

    Write-Host "==========================================" `
        -ForegroundColor Green

    Write-Host "     LOAD TEST AND DATABASE AUDIT PASSED" `
        -ForegroundColor Green

    Write-Host "==========================================" `
        -ForegroundColor Green

} finally {

    foreach ($key in $environmentKeys) {

        [Environment]::SetEnvironmentVariable(

            $key,

            $previousEnvironment[$key],

            "Process"
        )
    }
}