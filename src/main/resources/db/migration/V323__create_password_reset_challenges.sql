ALTER TABLE users
    ADD COLUMN password_changed_at TIMESTAMPTZ;

CREATE TABLE password_reset_challenges (
    id UUID PRIMARY KEY,

    user_id UUID NOT NULL
        REFERENCES users(id) ON DELETE CASCADE,

    issued_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,

    attempt_count INTEGER NOT NULL DEFAULT 0,

    consumed_at TIMESTAMPTZ,
    invalidated_at TIMESTAMPTZ,

    CONSTRAINT password_reset_attempt_check
        CHECK (attempt_count >= 0)
);

CREATE INDEX idx_password_reset_user_issued
    ON password_reset_challenges (user_id, issued_at DESC);

CREATE UNIQUE INDEX uk_password_reset_active
    ON password_reset_challenges (user_id)
    WHERE consumed_at IS NULL
      AND invalidated_at IS NULL;