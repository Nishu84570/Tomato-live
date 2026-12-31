ALTER TABLE users
    ADD COLUMN auth_version BIGINT NOT NULL DEFAULT 0
    CHECK (auth_version >= 0);


CREATE OR REPLACE FUNCTION tomato_increment_auth_version()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN

    NEW.auth_version := OLD.auth_version + 1;

    RETURN NEW;

END;
$$;


CREATE TRIGGER trg_tomato_increment_auth_version

BEFORE UPDATE OF password, enabled, role

ON users

FOR EACH ROW

WHEN (
    OLD.password IS DISTINCT FROM NEW.password
    OR OLD.enabled IS DISTINCT FROM NEW.enabled
    OR OLD.role IS DISTINCT FROM NEW.role
)

EXECUTE FUNCTION tomato_increment_auth_version();