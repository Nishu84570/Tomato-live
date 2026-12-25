CREATE TABLE delivery_confirmations (
    order_id UUID PRIMARY KEY
        REFERENCES orders(id) ON DELETE CASCADE,

    rider_id UUID NOT NULL
        REFERENCES users(id),

    otp VARCHAR(6) NOT NULL,

    arrived_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    verified_at TIMESTAMPTZ,

    CONSTRAINT valid_delivery_otp
        CHECK (otp ~ '^[0-9]{6}$')
);