ALTER TABLE users
    ADD COLUMN real_world_enrolled_at TIMESTAMPTZ;

ALTER TABLE auth_refresh_sessions
    ADD COLUMN active_world VARCHAR(16);

ALTER TABLE auth_refresh_sessions
    ADD CONSTRAINT chk_refresh_active_world
    CHECK (
        active_world IS NULL
        OR active_world IN ('REAL', 'VIRTUAL')
    );

CREATE OR REPLACE FUNCTION tomato_email_job_has_real_account(
    job_template TEXT,
    job_reference UUID,
    job_recipient TEXT
)
RETURNS BOOLEAN
LANGUAGE SQL
STABLE
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM users u
        WHERE u.email = job_recipient
          AND u.role = 'CUSTOMER'
          AND (
              u.account_world = 'REAL'
              OR u.real_world_enrolled_at IS NOT NULL
          )
          AND u.enabled = TRUE
          AND (
              (
                  job_template = 'WELCOME'
                  AND u.id = job_reference
              )
              OR (
                  job_template = 'VERIFY_EMAIL'
                  AND EXISTS (
                      SELECT 1
                      FROM email_verification_challenges c
                      WHERE c.id = job_reference
                        AND c.user_id = u.id
                  )
              )
              OR (
                  job_template IN (
                      'PASSWORD_RESET',
                      'PASSWORD_CHANGED'
                  )
                  AND EXISTS (
                      SELECT 1
                      FROM password_reset_challenges c
                      WHERE c.id = job_reference
                        AND c.user_id = u.id
                  )
              )
          )
    );
$$;
