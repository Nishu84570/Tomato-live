CREATE FUNCTION tomato_email_job_has_real_account(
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
          AND u.account_world = 'REAL'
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

UPDATE email_outbox
SET status = 'DEAD',
    last_error_code = 'WORLD_NOT_REAL',
    lease_token = NULL,
    lease_until = NULL,
    updated_at = CURRENT_TIMESTAMP
WHERE status IN ('PENDING', 'PROCESSING')
  AND NOT tomato_email_job_has_real_account(
      template_key,
      reference_id,
      recipient_email
  );

CREATE FUNCTION tomato_guard_email_outbox_insert()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN

    IF NOT tomato_email_job_has_real_account(
        NEW.template_key,
        NEW.reference_id,
        NEW.recipient_email
    ) THEN

        RETURN NULL;

    END IF;

    RETURN NEW;

END;
$$;

CREATE TRIGGER trg_guard_real_world_email_outbox
BEFORE INSERT ON email_outbox
FOR EACH ROW
EXECUTE FUNCTION tomato_guard_email_outbox_insert();
