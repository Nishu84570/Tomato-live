$ErrorActionPreference = "Stop"

$root = $PSScriptRoot

$checkoutPath = Join-Path $root "frontend/src/pages/CheckoutPage.jsx"
$addressPath = Join-Path $root "frontend/src/components/DeliveryAddressForm.jsx"
$foodFolder = Join-Path $root "frontend/public/food"

$utf8 = New-Object System.Text.UTF8Encoding($false)

# ==========================================
# COMPACT CHECKOUT
# ==========================================

$checkout = [IO.File]::ReadAllText($checkoutPath)
$address = [IO.File]::ReadAllText($addressPath)

if (-not $checkout.Contains("da-compact-consent")) {

    $paymentStart = $checkout.IndexOf('{step === 2 && (')

    if ($paymentStart -lt 0) {
        throw "Payment section not found."
    }

    $prefix = $checkout.Substring(0, $paymentStart)
    $payment = $checkout.Substring($paymentStart)

    $start = $payment.IndexOf('{address.addressLine && (')
    $end = $payment.IndexOf('<div className="cs-methods">')

    if ($start -lt 0 -or $end -le $start) {
        throw "Payment information panels not found."
    }

    $payment = $payment.Remove($start, $end - $start)

    $start = $payment.IndexOf('<section className="cs-panel">')
    $end = $payment.IndexOf('{insufficient && (')

    if ($start -lt 0 -or $end -le $start) {
        throw "Bill details section not found."
    }

    $compactNote = @'
{simulated && (
    <div className="da-compact-consent">
        {!pendingCheckout ? (
            <label className="da-demo-consent">
                <input
                    type="checkbox"
                    checked={acceptedSimulation}
                    disabled={busy}
                    onChange={event =>
                        setAcceptedSimulation(event.target.checked)
                    }
                />
                Continue with simulated delivery
            </label>
        ) : (
            <small>Resuming simulated delivery</small>
        )}
    </div>
)}

'@

    $payment = $payment.Remove($start, $end - $start)
    $payment = $payment.Insert($start, $compactNote)

    $payment = $payment.Replace(
        '? "Pay with Tomato Coins"',
        '? `Balance: ${wallet ? coins(wallet.balance) : "Loading..."}`'
    )

    $checkout = $prefix + $payment
}

# Remove address explanation.

$address = [regex]::Replace(
    $address,
    '(?s)<small className="cs-muted">\s*PIN lookup uses approximate area coordinates\..*?</small>',
    ''
)

# Move GeoNames attribution to the credits file.

$address = [regex]::Replace(
    $address,
    '(?s)\{isIndia && \(\s*<small className="cs-muted">\s*Postal data:.*?</small>\s*\)\}',
    ''
)

[IO.File]::WriteAllText(
    $checkoutPath,
    $checkout,
    $utf8
)

[IO.File]::WriteAllText(
    $addressPath,
    $address,
    $utf8
)

Write-Host "[PASS] Checkout layout simplified" -ForegroundColor Green

# ==========================================
# FOOD PHOTO CATALOGUE
# ==========================================

$foods = [ordered]@{
    "paneer-butter-masala" = "Paneer Butter Masala.jpg"
    "dal-makhani" = "Dal-Makhani.jpg"
    "butter-naan" = "ButterNaan.JPG"
    "veg-biryani" = "Vegetable-biryani.jpg"
    "chicken-biryani" = "ChickenBiryani.jpg"
    "royal-thali" = "Indian Vegetarian Thali.jpg"

    "margherita" = "Margherita pizza.jpg"
    "farmhouse" = "Vegetable pizza food.jpg"
    "paneer-pizza" = "Indian-style paneer tikka cheese pizza served on a round wooden platter in India.jpg"
    "chicken-pizza" = "Chicken pizza 01.jpg"
    "garlic-bread" = "Garlic bread.jpg"
    "white-pasta" = "White Sauce Pasta.jpg"

    "aloo-burger" = "Aloo Tikki Burger.jpg"
    "cheese-burger" = "Veggie burger with feta flickr user moe creative commons.jpg"
    "chicken-burger" = "Chicken Burger.jpg"
    "fries" = "French Fries.jpg"
    "burger-combo" = "Jalapeno Veggie Burger and Fries (4928797964).jpg"
    "cold-coffee" = "Cold coffee.jpg"

    "masala-dosa" = "Masala Dosa.jpg"
    "plain-dosa" = "Plain dosa.jpg"
    "idli" = "Idli with sambar.jpg"
    "vada" = "Medu Vada.jpg"
    "uttapam" = "Onion Uttapam.jpg"
    "south-thali" = "An ideal South Indian Thali.jpg"

    "hakka-noodles" = "Hakka Noodles Veg.jpg"
    "fried-rice" = "Vegetable fried rice.jpg"
    "manchurian" = "Vegetable manchurian.jpg"
    "chicken-noodles" = "Chicken noodles.jpg"
    "spring-roll" = "Veg Spring Roll.jpg"
    "momos" = "Veg Momos.jpg"

    "brownie" = "Chocolate brownie.jpg"
    "ice-cream" = "Vanilla ice cream.jpg"
    "gulab-jamun" = "Gulab Jamun.jpg"
    "chocolate-shake" = "Chocolate Milkshake.jpg"
    "waffle" = "Chocolate waffle.jpg"
    "dessert-combo" = "Brownie and Ice Cream.jpg"
}

New-Item `
    -ItemType Directory `
    -Force `
    -Path $foodFolder | Out-Null

function Convert-PlainText($value) {

    if (-not $value) {
        return ""
    }

    $plain = [regex]::Replace(
        [string]$value,
        "<[^>]*>",
        ""
    )

    return [System.Net.WebUtility]::HtmlDecode($plain)
}

# Fetch image URLs and attribution metadata.

$titles = (
    $foods.Values | ForEach-Object {
        "File:$_"
    }
) -join "|"

$encodedTitles = [uri]::EscapeDataString($titles)

$metadataUrl = (
    "https://commons.wikimedia.org/w/api.php" +
    "?action=query" +
    "&format=json" +
    "&formatversion=2" +
    "&prop=imageinfo" +
    "&iiprop=url%7Cextmetadata" +
    "&iiurlwidth=500" +
    "&titles=$encodedTitles"
)

$userAgent = "TomatoLiveFoodAssets/1.0 (Educational food delivery demo)"

$metadata = Invoke-RestMethod `
    -Uri $metadataUrl `
    -UserAgent $userAgent

$credits = @(
    "# Tomato Live — Asset Credits",
    "",
    "Food photographs are illustrative menu images from Wikimedia Commons.",
    "Some combo photographs show representative rather than identical meals.",
    "Images may be resized for display.",
    "",
    "Postal code dataset: [GeoNames](https://www.geonames.org/).",
    "Postal code data license: CC BY 3.0.",
    "",
    "## Food photographs",
    ""
)

$failed = @()
$success = 0

# Verify JPEG file signatures.

function Test-JpegFile($path) {

    if (-not (Test-Path $path)) {
        return $false
    }

    $bytes = [IO.File]::ReadAllBytes($path)

    return (
        $bytes.Length -gt 500 -and
        $bytes[0] -eq 255 -and
        $bytes[1] -eq 216 -and
        $bytes[2] -eq 255
    )
}

# ==========================================
# DOWNLOAD IMAGES
# ==========================================

foreach ($entry in $foods.GetEnumerator()) {

    $key = $entry.Key
    $title = "File:$($entry.Value)"

    $page = $metadata.query.pages |
        Where-Object { $_.title -ceq $title } |
        Select-Object -First 1

    if (-not $page -or -not $page.imageinfo) {

        Write-Host "[FAILED] $key - metadata missing" `
            -ForegroundColor Red

        $failed += $key
        continue
    }

    $info = $page.imageinfo[0]

    $target = Join-Path $foodFolder "$key.jpg"
    $temporary = "$target.tmp"

    if (-not (Test-JpegFile $target)) {

        $downloadUrl = $info.url

        if (-not $downloadUrl) {
            $downloadUrl = $info.url
        }

        $downloaded = $false

        for ($attempt = 1; $attempt -le 3; $attempt++) {

            try {

                Invoke-WebRequest `
                    -Uri $downloadUrl `
                    -UserAgent $userAgent `
                    -UseBasicParsing `
                    -OutFile $temporary `
                    -TimeoutSec 40

                if (-not (Test-JpegFile $temporary)) {
                    throw "Invalid JPEG response."
                }

                Move-Item `
                    -Path $temporary `
                    -Destination $target `
                    -Force

                $downloaded = $true
                break

            } catch {

                if (Test-Path $temporary) {
                    Remove-Item $temporary -Force
                }

                Start-Sleep -Seconds ($attempt * 3)
            }
        }

        if (-not $downloaded) {

            $failed += $key

            Write-Host "[FAILED] $key - download unavailable" `
                -ForegroundColor Red

            continue
        }

        Start-Sleep -Milliseconds 1200
    }

    $author = Convert-PlainText $info.extmetadata.Artist.value
    $license = Convert-PlainText $info.extmetadata.LicenseShortName.value
    $licenseUrl = $info.extmetadata.LicenseUrl.value

    $credits += "### $key"
    $credits += "- File: $($entry.Value)"
    $credits += "- Author: $author"
    $credits += "- License: $license"
    $credits += "- License URL: $licenseUrl"
    $credits += "- Source: $($info.descriptionurl)"
    $credits += ""

    $success++

    Write-Host "[PASS] $key" -ForegroundColor Green
}

$creditsPath = Join-Path $foodFolder "CREDITS.md"

[IO.File]::WriteAllLines(
    $creditsPath,
    [string[]]$credits,
    $utf8
)

$readmePath = Join-Path $root "README.md"

if (Test-Path $readmePath) {

    $readme = [IO.File]::ReadAllText($readmePath)

    if (-not $readme.Contains("frontend/public/food/CREDITS.md")) {

        $readme += "`r`n`r`n## Data and Image Credits`r`n"
        $readme += "- Postal data: [GeoNames](https://www.geonames.org/).`r`n"
        $readme += "- Food photography: [Asset credits](frontend/public/food/CREDITS.md).`r`n"

        [IO.File]::WriteAllText(
            $readmePath,
            $readme,
            $utf8
        )
    }
}

Write-Host ""
Write-Host "==========================================" -ForegroundColor Cyan
Write-Host "      TOMATO FOOD IMAGE REPORT" -ForegroundColor Cyan
Write-Host "==========================================" -ForegroundColor Cyan
Write-Host "Expected images : $($foods.Count)"
Write-Host "Available images: $success"
Write-Host "Failed images   : $($failed.Count)"

if ($failed.Count -gt 0) {

    Write-Host ""
    Write-Host "Failed items:" -ForegroundColor Yellow

    $failed | ForEach-Object {
        Write-Host $_ -ForegroundColor Yellow
    }

} else {

    Write-Host "ALL 36 FOOD IMAGES READY" -ForegroundColor Green
}

Write-Host "Credits: frontend/public/food/CREDITS.md"
Write-Host "==========================================" -ForegroundColor Cyan