ALTER TABLE customer_checkout_details
    DROP CONSTRAINT IF EXISTS
    customer_checkout_details_postal_code_check;

ALTER TABLE customer_checkout_details
    ALTER COLUMN postal_code TYPE VARCHAR(16);

ALTER TABLE customer_checkout_details
    ADD CONSTRAINT chk_checkout_postal_code
    CHECK (
        CHAR_LENGTH(postal_code) BETWEEN 2 AND 16
        AND (
            LOWER(country) <> 'india'
            OR postal_code ~ '^[1-9][0-9]{5}$'
        )
    );

ALTER TABLE customer_checkout_details
    ADD COLUMN simulated BOOLEAN NOT NULL DEFAULT FALSE;