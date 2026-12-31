CREATE TABLE razorpay_test_payments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id UUID NOT NULL UNIQUE REFERENCES orders(id),
    customer_id UUID NOT NULL REFERENCES users(id),

    amount_paise BIGINT NOT NULL
        CHECK (amount_paise BETWEEN 100 AND 1000000),

    currency VARCHAR(3) NOT NULL DEFAULT 'INR'
        CHECK (currency = 'INR'),

    status VARCHAR(32) NOT NULL DEFAULT 'CREATING'
        CHECK (status IN (
            'CREATING',
            'CREATED',
            'CREATE_UNCERTAIN',
            'VERIFIED',
            'REVIEW_REQUIRED'
        )),

    provider_order_id VARCHAR(80) UNIQUE,
    provider_payment_id VARCHAR(80) UNIQUE,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    verified_at TIMESTAMPTZ,

    CONSTRAINT chk_razorpay_verified_payment CHECK (
        status <> 'VERIFIED'
        OR (
            provider_order_id IS NOT NULL
            AND provider_payment_id IS NOT NULL
            AND verified_at IS NOT NULL
        )
    )
);

CREATE INDEX idx_razorpay_test_customer
    ON razorpay_test_payments(customer_id, created_at DESC);

CREATE INDEX idx_razorpay_test_pending
    ON razorpay_test_payments(updated_at)
    WHERE status IN (
        'CREATING',
        'CREATE_UNCERTAIN',
        'REVIEW_REQUIRED'
    );
