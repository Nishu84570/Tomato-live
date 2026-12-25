param(

    [ValidateRange(1, 1000)]
    [int]$Orders = 200,

    [ValidateRange(1, 200)]
    [int]$Riders = 100,

    [ValidateRange(1, 100)]
    [int]$Customers = 20,

    [ValidateRange(1, 20)]
    [int]$Restaurants = 5,

    [ValidateRange(1, 100)]
    [int]$Workers = 20,

    [ValidateRange(60, 1800)]
    [int]$Timeout = 600
)

$ErrorActionPreference = "Stop"

Set-Location $PSScriptRoot

$baseUrl = "http://localhost:8081"

$runId = [Guid]::NewGuid().ToString()

$description = "dispatch-stress-$runId"

$environmentKeys = @(

    "DISPATCH_STRESS_ENABLED",

    "DISPATCH_STRESS_BASE_URL",

    "DISPATCH_STRESS_ORDERS",

    "DISPATCH_STRESS_RIDERS",

    "DISPATCH_STRESS_CUSTOMERS",

    "DISPATCH_STRESS_RESTAURANTS",

    "DISPATCH_STRESS_WORKERS",

    "DISPATCH_STRESS_TIMEOUT",

    "DISPATCH_STRESS_REQUEST_TIMEOUT",

    "DISPATCH_STRESS_LAT",

    "DISPATCH_STRESS_LNG",

    "DISPATCH_STRESS_RUN_ID",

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

        throw "Database query failed"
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

function Find-IsolatedLocation {

    $culture =

        [System.Globalization.CultureInfo]::InvariantCulture

    for ($attempt = 0; $attempt -lt 100; $attempt++) {

        $lat = 10 + (Get-Random -Minimum 0 -Maximum 40) * 0.5

        $lng = 66 + (Get-Random -Minimum 0 -Maximum 55) * 0.5

        $latSql = $lat.ToString($culture)

        $lngSql = $lng.ToString($culture)

        $nearbyRestaurants = Invoke-TestSql -Sql "

            SELECT COUNT(*)

            FROM restaurant_profiles

            WHERE ABS(lat - $latSql) <= 0.25

              AND ABS(lng - $lngSql) <= 0.30;
        "

        if ([long]$nearbyRestaurants -eq 0) {

            return @{

                lat = $latSql

                lng = $lngSql
            }
        }
    }

    throw "Unable to find isolated stress test coordinates"
}

try {

    Write-Host ""

    Write-Host "=========================================="

    Write-Host "    TOMATO AI DISPATCH STRESS TESTING"

    Write-Host "=========================================="

    Write-Host ""

    $health = Invoke-RestMethod `
        -Uri "$baseUrl/actuator/health" `
        -TimeoutSec 10

    if ($health.status -ne "UP") {

        throw "Test backend is not healthy"
    }

    Write-Host `
        "Backend health: UP" `
        -ForegroundColor Green

    Write-Host "Selecting isolated test location..."

    $location = Find-IsolatedLocation

    Write-Host "Latitude  : $($location.lat)"

    Write-Host "Longitude : $($location.lng)"

    Write-Host "Run ID    : $runId"

    $env:DISPATCH_STRESS_ENABLED = "true"

    $env:DISPATCH_STRESS_BASE_URL = $baseUrl

    $env:DISPATCH_STRESS_ORDERS = "$Orders"

    $env:DISPATCH_STRESS_RIDERS = "$Riders"

    $env:DISPATCH_STRESS_CUSTOMERS = "$Customers"

    $env:DISPATCH_STRESS_RESTAURANTS = "$Restaurants"

    $env:DISPATCH_STRESS_WORKERS = "$Workers"

    $env:DISPATCH_STRESS_TIMEOUT = "$Timeout"

    $env:DISPATCH_STRESS_REQUEST_TIMEOUT = "15"

    $env:DISPATCH_STRESS_LAT = $location.lat

    $env:DISPATCH_STRESS_LNG = $location.lng

    $env:DISPATCH_STRESS_RUN_ID = $runId

    $env:PAYMENT_WEBHOOK_SECRET = "whsec_aiopen_r2_test"

    $beforeCount = Invoke-TestSql -Sql "

        SELECT COUNT(*)

        FROM orders

        WHERE description = '$description';
    "

    Assert-Equal `
        0 `
        ([long]$beforeCount) `
        "Initial stress order count"

    if (Test-Path ".\mvnw.cmd") {

        $maven = ".\mvnw.cmd"

    } else {

        $maven = "mvn"
    }

    Write-Host ""

    Write-Host "Starting end-to-end dispatch simulation..."

    $logFile = Join-Path `
        $env:TEMP `
        "tomato-dispatch-$runId.log"

    & $maven `
        test-compile `
        "org.codehaus.mojo:exec-maven-plugin:3.5.0:java" `
        "-Dexec.mainClass=Tomato_live.load.DispatchStressRunner" `
        "-Dexec.classpathScope=test" |
        Tee-Object -FilePath $logFile

    $mavenExitCode = $LASTEXITCODE

    if ($mavenExitCode -ne 0) {

        Write-Host ""

        Write-Host `
            "Stress runner failed. Partial database state:" `
            -ForegroundColor Yellow

        $partialState = Invoke-TestSql -Sql "

            SELECT status, payment_status, COUNT(*)

            FROM orders

            WHERE description = '$description'

            GROUP BY status, payment_status

            ORDER BY status, payment_status;
        "

        Write-Host $partialState

        Write-Host "Diagnostic log: $logFile"

        throw "Dispatch stress runner failed"
    }

    $riderLine = Get-Content $logFile |

        Where-Object {

            $_ -match '^STRESS_RIDER_IDS='
        } |

        Select-Object -Last 1

    if ([string]::IsNullOrWhiteSpace($riderLine)) {

        throw "Stress rider IDs were not recorded"
    }

    $riderIds = @(

        ($riderLine -replace '^STRESS_RIDER_IDS=', '') `
            -split ',' |

            ForEach-Object {

                ([Guid]$_.Trim()).ToString()
            }
    )

    Assert-Equal `
        $Riders `
        @($riderIds | Select-Object -Unique).Count `
        "Unique provisioned riders"

    $riderIdList = (

        $riderIds |

            ForEach-Object {

                "'$_'"
            }

    ) -join ","

    Write-Host ""

    Write-Host "=========================================="

    Write-Host "       DISPATCH DATABASE AUDIT"

    Write-Host "=========================================="

    $orderAudit = Invoke-TestSql -Sql "

        SELECT

            COUNT(*),

            COUNT(DISTINCT id),

            COUNT(*) FILTER (

                WHERE payment_status = 'SUCCEEDED'
            ),

            COUNT(*) FILTER (

                WHERE status = 'DELIVERED'
            ),

            COUNT(*) FILTER (

                WHERE rider_id IS NOT NULL
            ),

            COUNT(*) FILTER (

                WHERE rider_id IS NULL

                   OR rider_id NOT IN ($riderIdList)
            ),

            COALESCE(SUM(total), 0)

        FROM orders

        WHERE description = '$description';
    "

    $values = $orderAudit -split '\|'

    if ($values.Count -ne 7) {

        throw "Unexpected order audit response"
    }

    Assert-Equal `
        $Orders `
        ([long]$values[0]) `
        "Total stress orders"

    Assert-Equal `
        $Orders `
        ([long]$values[1]) `
        "Unique order IDs"

    Assert-Equal `
        $Orders `
        ([long]$values[2]) `
        "Successful order payments"

    Assert-Equal `
        $Orders `
        ([long]$values[3]) `
        "Delivered orders"

    Assert-Equal `
        $Orders `
        ([long]$values[4]) `
        "Orders with assigned riders"

    Assert-Equal `
        0 `
        ([long]$values[5]) `
        "Orders assigned outside stress rider pool"

    $amount = [decimal]::Parse(

        $values[6],

        [System.Globalization.CultureInfo]::InvariantCulture
    )

    Assert-Equal `
        ([decimal]$Orders * 250) `
        $amount `
        "Total simulated order amount"

    $paymentCount = Invoke-TestSql -Sql "

        SELECT COUNT(*)

        FROM payment_webhook_events p

        JOIN orders o ON o.id = p.order_id

        WHERE o.description = '$description';
    "

    Assert-Equal `
        $Orders `
        ([long]$paymentCount) `
        "Persisted payment webhook events"

    $acceptedOffers = Invoke-TestSql -Sql "

        SELECT COUNT(*)

        FROM rider_offers ro

        JOIN orders o ON o.id = ro.order_id

        WHERE o.description = '$description'

          AND ro.status = 'ACCEPTED';
    "

    Assert-Equal `
        $Orders `
        ([long]$acceptedOffers) `
        "Accepted rider offers"

    $duplicateAssignments = Invoke-TestSql -Sql "

        SELECT COUNT(*)

        FROM (

            SELECT ro.order_id

            FROM rider_offers ro

            JOIN orders o ON o.id = ro.order_id

            WHERE o.description = '$description'

              AND ro.status = 'ACCEPTED'

            GROUP BY ro.order_id

            HAVING COUNT(*) > 1

        ) duplicates;
    "

    Assert-Equal `
        0 `
        ([long]$duplicateAssignments) `
        "Duplicate accepted assignments"

    $missingAssignments = Invoke-TestSql -Sql "

        SELECT COUNT(*)

        FROM orders o

        WHERE o.description = '$description'

          AND NOT EXISTS (

              SELECT 1

              FROM rider_offers ro

              WHERE ro.order_id = o.id

                AND ro.rider_id = o.rider_id

                AND ro.status = 'ACCEPTED'
          );
    "

    Assert-Equal `
        0 `
        ([long]$missingAssignments) `
        "Orders without matching accepted offers"

    $expiredAcceptances = Invoke-TestSql -Sql "

        SELECT COUNT(*)

        FROM rider_offers ro

        JOIN orders o ON o.id = ro.order_id

        WHERE o.description = '$description'

          AND ro.status = 'ACCEPTED'

          AND (

              ro.responded_at IS NULL

              OR ro.responded_at >= ro.expires_at
          );
    "

    Assert-Equal `
        0 `
        ([long]$expiredAcceptances) `
        "Offers accepted after expiration"

    $pendingOffers = Invoke-TestSql -Sql "

        SELECT COUNT(*)

        FROM rider_offers ro

        JOIN orders o ON o.id = ro.order_id

        WHERE o.description = '$description'

          AND ro.status = 'PENDING';
    "

    Assert-Equal `
        0 `
        ([long]$pendingOffers) `
        "Remaining pending rider offers"

    $completedJobs = Invoke-TestSql -Sql "

        SELECT COUNT(*)

        FROM dispatch_jobs dj

        JOIN orders o ON o.id = dj.order_id

        WHERE o.description = '$description'

          AND dj.completed_at IS NOT NULL;
    "

    Assert-Equal `
        $Orders `
        ([long]$completedJobs) `
        "Completed dispatch jobs"

    $unfinishedJobs = Invoke-TestSql -Sql "

        SELECT COUNT(*)

        FROM dispatch_jobs dj

        JOIN orders o ON o.id = dj.order_id

        WHERE o.description = '$description'

          AND dj.completed_at IS NULL;
    "

    Assert-Equal `
        0 `
        ([long]$unfinishedJobs) `
        "Unfinished dispatch jobs"

    $riderAudit = Invoke-TestSql -Sql "

        SELECT

            COUNT(*),

            COALESCE(SUM(occupied_slots), 0),

            COUNT(*) FILTER (

                WHERE occupied_slots < 0

                   OR occupied_slots > capacity

                   OR capacity <> 1
            )

        FROM rider_profiles

        WHERE user_id IN ($riderIdList);
    "

    $riderValues = $riderAudit -split '\|'

    if ($riderValues.Count -ne 3) {

        throw "Unexpected rider audit response"
    }

    Assert-Equal `
        $Riders `
        ([long]$riderValues[0]) `
        "Verified rider profiles"

    Assert-Equal `
        0 `
        ([long]$riderValues[1]) `
        "Remaining occupied rider slots"

    Assert-Equal `
        0 `
        ([long]$riderValues[2]) `
        "Final rider capacity violations"

    $unpaidAcceptedOrders = Invoke-TestSql -Sql "

        SELECT COUNT(*)

        FROM orders

        WHERE description = '$description'

          AND accepted_at IS NOT NULL

          AND (

              paid_at IS NULL

              OR paid_at > accepted_at
          );
    "

    Assert-Equal `
        0 `
        ([long]$unpaidAcceptedOrders) `
        "Orders accepted before payment"

    $invalidTimeline = Invoke-TestSql -Sql "

        SELECT COUNT(*)

        FROM orders

        WHERE description = '$description'

          AND (

              paid_at IS NULL

              OR accepted_at IS NULL

              OR ready_at IS NULL

              OR assigned_at IS NULL

              OR picked_up_at IS NULL

              OR delivered_at IS NULL

              OR paid_at > accepted_at

              OR accepted_at > ready_at

              OR ready_at > assigned_at

              OR assigned_at > picked_up_at

              OR picked_up_at > delivered_at
          );
    "

    Assert-Equal `
        0 `
        ([long]$invalidTimeline) `
        "Invalid order lifecycle timestamps"

    # Check historical overlap using assignment intervals.
    # Capacity is exactly one for this stress test.

    $overlappingAssignments = Invoke-TestSql -Sql "

        SELECT COUNT(*)

        FROM orders a

        JOIN orders b

          ON a.rider_id = b.rider_id

         AND a.id < b.id

        WHERE a.description = '$description'

          AND b.description = '$description'

          AND a.assigned_at < b.delivered_at

          AND b.assigned_at < a.delivered_at;
    "

    Assert-Equal `
        0 `
        ([long]$overlappingAssignments) `
        "Overlapping historical rider assignments"

    Write-Host ""

    Write-Host "Rider utilization summary:"

    $utilization = Invoke-TestSql -Sql "

        SELECT

            COUNT(DISTINCT rider_id),

            COUNT(*) - COUNT(DISTINCT rider_id)

        FROM orders

        WHERE description = '$description';
    "

    $utilizationValues = $utilization -split '\|'

    Write-Host "Unique riders used: $($utilizationValues[0])"

    Write-Host "Additional deliveries after first assignment: $($utilizationValues[1])"

    Write-Host ""

    Write-Host "==========================================" `
        -ForegroundColor Green

    Write-Host "   DISPATCH STRESS AND DATABASE AUDIT PASSED" `
        -ForegroundColor Green

    Write-Host "==========================================" `
        -ForegroundColor Green

    Write-Host "Run ID: $runId"

    Write-Host "Diagnostic log: $logFile"

} finally {

    foreach ($key in $environmentKeys) {

        [Environment]::SetEnvironmentVariable(

            $key,

            $previousEnvironment[$key],

            "Process"
        )
    }
}