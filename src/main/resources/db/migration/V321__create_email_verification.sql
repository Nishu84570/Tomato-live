ALTER TABLE users
    ADD COLUMN email_verified_at TIMESTAMPTZ;

CREATE TABLE email_verification_challenges (
    id UUID PRIMARY KEY,

    user_id UUID NOT NULL
        REFERENCES users(id) ON DELETE CASCADE,

    issued_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,

    attempt_count INTEGER NOT NULL DEFAULT 0,

    consumed_at TIMESTAMPTZ,
    invalidated_at TIMESTAMPTZ,

    CONSTRAINT email_verification_attempt_check
        CHECK (attempt_count >= 0)
);

CREATE INDEX idx_email_verification_user_issued
    ON email_verification_challenges (user_id, issued_at DESC);

CREATE UNIQUE INDEX uk_email_verification_active
    ON email_verification_challenges (user_id)
    WHERE consumed_at IS NULL
      AND invalidated_at IS NULL;