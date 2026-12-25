$ErrorActionPreference = "Stop"

# ==========================================
# SECURE PASSWORD INPUT
# ==========================================

function Read-PasswordHex {

    param (
        [string]$Prompt
    )

    $securePassword = Read-Host `
        $Prompt -AsSecureString

    $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR(
        $securePassword
    )

    try {

        $password = [Runtime.InteropServices.Marshal]::PtrToStringBSTR(
            $pointer
        )

        $bytes = [System.Text.Encoding]::UTF8.GetBytes(
            $password
        )

        if (
            $password.Length -lt 12 -or
            $bytes.Length -gt 72 -or
            $password -match '[\x00-\x1F\x7F]'
        ) {

            throw "Password must contain at least 12 characters and no more than 72 UTF-8 bytes."
        }

        return [System.BitConverter]::ToString(
            $bytes
        ).Replace("-", "")

    }
    finally {

        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR(
            $pointer
        )

        if ($bytes) {
            [Array]::Clear($bytes, 0, $bytes.Length)
        }

        $password = $null
    }
}


Write-Host ""
Write-Host "==========================================" -ForegroundColor Cyan
Write-Host "      TOMATO AI STAFF ACCOUNT SETUP" -ForegroundColor Cyan
Write-Host "==========================================" -ForegroundColor Cyan
Write-Host ""


# ==========================================
# PASSWORD CONFIGURATION
# ==========================================

$adminHex = Read-PasswordHex `
    "Enter Admin password"

$restaurantHex = Read-PasswordHex `
    "Enter Restaurant password"

$riderHex = Read-PasswordHex `
    "Enter Rider password"


if (
    $adminHex -eq $restaurantHex -or
    $adminHex -eq $riderHex -or
    $restaurantHex -eq $riderHex
) {

    throw "Please use different passwords for all three accounts."
}


# ==========================================
# DATABASE TRANSACTION
# ==========================================

$sql = @'

BEGIN;

CREATE EXTENSION IF NOT EXISTS pgcrypto;

DO $staff$

BEGIN

    INSERT INTO users (

        id,
        name,
        email,
        password,
        role,
        enabled,
        created_at

    )

    VALUES (

        gen_random_uuid(),

        'Tomato Administrator',

        'admin@tomato.invalid',

        crypt(
            convert_from(
                decode('__ADMIN_PASSWORD__', 'hex'),
                'UTF8'
            ),
            gen_salt('bf', 12)
        ),

        'ADMIN',

        TRUE,

        CURRENT_TIMESTAMP

    )

    ON CONFLICT (email)

    DO UPDATE SET

        password = EXCLUDED.password

    WHERE users.role = 'ADMIN'
      AND users.enabled = TRUE;


    IF NOT FOUND THEN

        RAISE EXCEPTION
            'Admin account conflict';

    END IF;


    UPDATE users

    SET password = crypt(

        convert_from(
            decode(
                '__RESTAURANT_PASSWORD__',
                'hex'
            ),
            'UTF8'
        ),

        gen_salt('bf', 12)

    )

    WHERE email =
        'demo-restaurant-pizza-planet@tomato.invalid'

      AND role = 'RESTAURANT'

      AND enabled = TRUE;


    IF NOT FOUND THEN

        RAISE EXCEPTION
            'Restaurant account not found';

    END IF;


    UPDATE users

    SET password = crypt(

        convert_from(
            decode(
                '__RIDER_PASSWORD__',
                'hex'
            ),
            'UTF8'
        ),

        gen_salt('bf', 12)

    )

    WHERE email =
        'demo-rider-001@tomato.invalid'

      AND role = 'RIDER'

      AND enabled = TRUE;


    IF NOT FOUND THEN

        RAISE EXCEPTION
            'Rider account not found';

    END IF;

END

$staff$;


COMMIT;


SELECT

    name,

    email,

    role,

    enabled

FROM users

WHERE email IN (

    'admin@tomato.invalid',

    'demo-restaurant-pizza-planet@tomato.invalid',

    'demo-rider-001@tomato.invalid'
)

ORDER BY role;

'@


# ==========================================
# INSERT PASSWORD VALUES
# ==========================================

$sql = $sql.Replace(
    "__ADMIN_PASSWORD__",
    $adminHex
)

$sql = $sql.Replace(
    "__RESTAURANT_PASSWORD__",
    $restaurantHex
)

$sql = $sql.Replace(
    "__RIDER_PASSWORD__",
    $riderHex
)


# ==========================================
# EXECUTE DATABASE SETUP
# ==========================================

try {

    $sql | docker exec -i tomato-postgres `
        psql `
        -X `
        -v ON_ERROR_STOP=1 `
        -U tomato_user `
        -d tomato_db

    if ($LASTEXITCODE -ne 0) {

        throw "Staff account setup failed."
    }


    Write-Host ""
    Write-Host "==========================================" -ForegroundColor Green
    Write-Host "      STAFF ACCOUNT SETUP SUCCESSFUL" -ForegroundColor Green
    Write-Host "==========================================" -ForegroundColor Green


    Write-Host ""
    Write-Host "[PASS] Admin account configured" -ForegroundColor Green

    Write-Host "[PASS] Restaurant login configured" -ForegroundColor Green

    Write-Host "[PASS] Rider login configured" -ForegroundColor Green

    Write-Host "[PASS] BCrypt password hashing" -ForegroundColor Green

    Write-Host "[PASS] Existing orders preserved" -ForegroundColor Green

    Write-Host ""
    Write-Host "ADMIN LOGIN:" -ForegroundColor Cyan
    Write-Host "admin@tomato.invalid"

    Write-Host ""
    Write-Host "RESTAURANT LOGIN:" -ForegroundColor Cyan
    Write-Host "demo-restaurant-pizza-planet@tomato.invalid"

    Write-Host ""
    Write-Host "RIDER LOGIN:" -ForegroundColor Cyan
    Write-Host "demo-rider-001@tomato.invalid"

}
finally {

    $adminHex = $null

    $restaurantHex = $null

    $riderHex = $null

    $sql = $null
}