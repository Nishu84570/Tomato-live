CREATE TABLE payment_webhook_events (

    event_id VARCHAR(180) PRIMARY KEY,

    event_type VARCHAR(40) NOT NULL,

    order_id UUID NOT NULL,

    amount NUMERIC(12, 2) NOT NULL,

    payload_hash VARCHAR(64) NOT NULL,

    signature_timestamp BIGINT NOT NULL,

    processed_at TIMESTAMP WITH TIME ZONE NOT NULL,

    CONSTRAINT fk_payment_order
        FOREIGN KEY (order_id)
        REFERENCES orders(id),

    CONSTRAINT chk_payment_amount
        CHECK (amount > 0),

    CONSTRAINT chk_event_type
        CHECK (event_type = 'payment.succeeded'),

    CONSTRAINT uq_successful_payment_order
        UNIQUE (order_id)
);

CREATE INDEX idx_payment_processed_at
    ON payment_webhook_events(processed_at DESC);