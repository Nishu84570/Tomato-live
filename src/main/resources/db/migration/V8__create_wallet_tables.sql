CREATE TABLE wallets (

    customer_id UUID PRIMARY KEY
        REFERENCES users(id),

    balance NUMERIC(16, 2) NOT NULL DEFAULT 0
        CHECK (balance >= 0),

    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()

);


CREATE TABLE wallet_transactions (

    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    customer_id UUID NOT NULL
        REFERENCES wallets(customer_id),

    transaction_type VARCHAR(20) NOT NULL
        CHECK (
            transaction_type IN ('CREDIT', 'DEBIT')
        ),

    reason VARCHAR(40) NOT NULL
        CHECK (
            reason IN (
                'WELCOME_BONUS',
                'DAILY_CHECK_IN',
                'AI_QUIZ',
                'WEEKLY_CHALLENGE',
                'ORDER_PAYMENT',
                'ORDER_REFUND',
                'DELIVERY_CASHBACK'
            )
        ),

    amount NUMERIC(16, 2) NOT NULL
        CHECK (amount > 0),

    balance_after NUMERIC(16, 2) NOT NULL
        CHECK (balance_after >= 0),

    reference_key VARCHAR(180) NOT NULL,

    created_at TIMESTAMPTZ NOT NULL
        DEFAULT clock_timestamp(),

    CONSTRAINT uk_wallet_transaction_reference
        UNIQUE (customer_id, reason, reference_key),

    CONSTRAINT chk_wallet_transaction_direction
        CHECK (
            (
                reason = 'ORDER_PAYMENT'
                AND transaction_type = 'DEBIT'
            )
            OR
            (
                reason <> 'ORDER_PAYMENT'
                AND transaction_type = 'CREDIT'
            )
        )
);


CREATE INDEX idx_wallet_transaction_history

    ON wallet_transactions(
        customer_id,
        created_at DESC,
        id DESC
    );