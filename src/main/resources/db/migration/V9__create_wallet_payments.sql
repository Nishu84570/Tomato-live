CREATE TABLE wallet_order_payments (

    order_id UUID PRIMARY KEY
        REFERENCES orders(id),

    customer_id UUID NOT NULL
        REFERENCES wallets(customer_id),

    payment_transaction_id UUID NOT NULL UNIQUE
        REFERENCES wallet_transactions(id),

    refund_transaction_id UUID UNIQUE
        REFERENCES wallet_transactions(id),

    amount NUMERIC(12, 2) NOT NULL
        CHECK (amount > 0),

    paid_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    refunded_at TIMESTAMPTZ,

    CONSTRAINT chk_wallet_refund_information

        CHECK (

            (
                refund_transaction_id IS NULL

                AND refunded_at IS NULL
            )

            OR

            (
                refund_transaction_id IS NOT NULL

                AND refunded_at IS NOT NULL
            )
        )
);


CREATE INDEX idx_wallet_payments_customer

    ON wallet_order_payments(customer_id);


CREATE TABLE mock_payment_refunds (

    order_id UUID PRIMARY KEY
        REFERENCES orders(id),

    amount NUMERIC(12, 2) NOT NULL
        CHECK (amount > 0),

    refunded_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);