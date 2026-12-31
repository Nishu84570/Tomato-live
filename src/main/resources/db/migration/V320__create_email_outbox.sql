CREATE TABLE email_outbox (
    id UUID PRIMARY KEY,

    dedupe_key VARCHAR(200) NOT NULL UNIQUE,
    template_key VARCHAR(50) NOT NULL,
    reference_id UUID NOT NULL,

    recipient_email VARCHAR(254) NOT NULL,
    recipient_name VARCHAR(100) NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

    attempt_count INTEGER NOT NULL DEFAULT 0,
    available_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    lease_token UUID,
    lease_until TIMESTAMPTZ,

    provider_message_id VARCHAR(255),
    last_error_code VARCHAR(100),

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    sent_at TIMESTAMPTZ,

    CONSTRAINT email_outbox_status_check
        CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'DEAD')),

    CONSTRAINT email_outbox_attempt_check
        CHECK (attempt_count >= 0)
);

CREATE INDEX idx_email_outbox_pending
    ON email_outbox (available_at, id)
    WHERE status = 'PENDING';

CREATE INDEX idx_email_outbox_processing
    ON email_outbox (lease_until, id)
    WHERE status = 'PROCESSING';