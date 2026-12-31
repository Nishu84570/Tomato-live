-- Enable account emails independently of the abandoned
-- Real World enrollment requirement.
--
-- Preserve the existing function name for compatibility
-- with the email outbox trigger and worker.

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
          AND u.enabled = TRUE
          AND (
              (
                  job_template = 'WELCOME'
                  AND u.id = job_reference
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

-- Cancel unfinished registration verification emails.
-- Do not delete previously delivered emails or account data.

UPDATE email_outbox
SET status = 'DEAD',
    last_error_code = 'VERIFY_DISABLED',
    lease_token = NULL,
    lease_until = NULL,
    updated_at = CURRENT_TIMESTAMP
WHERE template_key = 'VERIFY_EMAIL'
  AND status IN ('PENDING', 'PROCESSING');