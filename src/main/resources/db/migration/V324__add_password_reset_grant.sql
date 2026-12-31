ALTER TABLE password_reset_challenges
    ADD COLUMN reset_token_hash VARCHAR(64),
    ADD COLUMN reset_token_expires_at TIMESTAMPTZ,
    ADD COLUMN reset_completed_at TIMESTAMPTZ;