CREATE OR REPLACE FUNCTION tomato_notify_password_reset_completed()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN

    INSERT INTO notifications (
        recipient_id,
        notification_type,
        title,
        message,
        event_key,
        created_at
    )
    VALUES (
        NEW.user_id,
        'PASSWORD_CHANGED',
        'Password changed successfully',
        'Your Tomato Live password has been changed. If this was not you, secure your account immediately.',
        'PASSWORD_CHANGED:' || NEW.id::TEXT,
        NEW.reset_completed_at
    )
    ON CONFLICT (recipient_id, event_key)
    DO NOTHING;

    RETURN NEW;

END;
$$;

CREATE TRIGGER trg_tomato_password_reset_completed

AFTER UPDATE OF reset_completed_at
ON password_reset_challenges

FOR EACH ROW

WHEN (
    OLD.reset_completed_at IS NULL
    AND NEW.reset_completed_at IS NOT NULL
)

EXECUTE FUNCTION tomato_notify_password_reset_completed();


-- Restore missing notifications for completed resets.

INSERT INTO notifications (
    recipient_id,
    notification_type,
    title,
    message,
    event_key,
    created_at
)
SELECT
    c.user_id,
    'PASSWORD_CHANGED',
    'Password changed successfully',
    'Your Tomato Live account password was changed.',
    'PASSWORD_CHANGED:' || c.id::TEXT,
    c.reset_completed_at
FROM password_reset_challenges c
WHERE c.reset_completed_at IS NOT NULL
ON CONFLICT (recipient_id, event_key)
DO NOTHING;