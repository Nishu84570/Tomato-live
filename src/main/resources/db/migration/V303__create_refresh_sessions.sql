CREATE TABLE auth_refresh_sessions (

    id UUID PRIMARY KEY

        DEFAULT gen_random_uuid(),


    user_id UUID NOT NULL

        REFERENCES users(id)

        ON DELETE CASCADE,


    token_hash VARCHAR(64) NOT NULL UNIQUE,


    expires_at TIMESTAMPTZ NOT NULL,


    absolute_expires_at TIMESTAMPTZ NOT NULL,


    created_at TIMESTAMPTZ NOT NULL

        DEFAULT clock_timestamp(),


    last_used_at TIMESTAMPTZ NOT NULL

        DEFAULT clock_timestamp(),


    revoked_at TIMESTAMPTZ

);


CREATE INDEX idx_auth_refresh_sessions_user

ON auth_refresh_sessions(user_id);


CREATE INDEX idx_auth_refresh_sessions_expiry

ON auth_refresh_sessions(expires_at);