ALTER TABLE auth_refresh_sessions
    ADD COLUMN auth_version BIGINT NOT NULL DEFAULT 0
    CHECK (auth_version >= 0);