-- PREMIUM CUSTOMER NOTIFICATIONS


-- ==========================================
-- COMMON NOTIFICATION FUNCTION
-- ==========================================

CREATE OR REPLACE FUNCTION tomato_create_notification(

    p_recipient_id UUID,
    p_type TEXT,
    p_title TEXT,
    p_message TEXT,
    p_order_id UUID,
    p_event_key TEXT

)
RETURNS VOID
LANGUAGE SQL

AS $$

    INSERT INTO notifications (

        recipient_id,
        notification_type,
        title,
        message,
        order_id,
        event_key

    )

    VALUES (

        p_recipient_id,
        p_type,
        p_title,
        p_message,
        p_order_id,
        p_event_key

    )

    ON CONFLICT (
        recipient_id,
        event_key
    )

    DO NOTHING;

$$;


-- ==========================================
-- RIDER ARRIVED AT CUSTOMER DESTINATION
-- ==========================================

CREATE OR REPLACE FUNCTION tomato_notify_order_arrival()

RETURNS TRIGGER
LANGUAGE PLPGSQL

AS $$

DECLARE

    v_customer_id UUID;

BEGIN

    IF NEW.arrived_at IS NULL THEN
        RETURN NEW;
    END IF;

    IF TG_OP = 'UPDATE' THEN

        IF OLD.arrived_at IS NOT NULL THEN
            RETURN NEW;
        END IF;

    END IF;

    SELECT customer_id

    INTO v_customer_id

    FROM orders

    WHERE id = NEW.order_id

      AND status = 'PICKED_UP';

    IF v_customer_id IS NULL THEN
        RETURN NEW;
    END IF;

    PERFORM tomato_create_notification(

        v_customer_id,

        'ORDER_ARRIVED',

        'Your order has arrived!',

        'Your delivery partner is at your destination. Please receive your order.',

        NEW.order_id,

        'ORDER_ARRIVED:' || NEW.order_id::TEXT
    );

    RETURN NEW;

END;

$$;


-- Install the arrival trigger when the
-- delivery confirmation module is available.

DO $$

BEGIN

    IF to_regclass('delivery_confirmations') IS NOT NULL THEN

        DROP TRIGGER IF EXISTS
            trg_tomato_order_arrival
            ON delivery_confirmations;

        CREATE TRIGGER trg_tomato_order_arrival

        AFTER INSERT OR UPDATE OF arrived_at

        ON delivery_confirmations

        FOR EACH ROW

        EXECUTE FUNCTION tomato_notify_order_arrival();

    ELSE

        RAISE WARNING
            'Delivery confirmations table not found. Arrival notification trigger was not installed.';

    END IF;

END;

$$;


-- ==========================================
-- ORDER SUCCESSFULLY DELIVERED
-- ==========================================

CREATE OR REPLACE FUNCTION tomato_notify_order_delivered()

RETURNS TRIGGER
LANGUAGE PLPGSQL

AS $$

BEGIN

    IF NEW.status = 'DELIVERED'

       AND OLD.status IS DISTINCT FROM NEW.status

    THEN

        PERFORM tomato_create_notification(

            NEW.customer_id,

            'ORDER_DELIVERED',

            'Delivery completed!',

            'Your order has been received successfully. Enjoy your meal!',

            NEW.id,

            'ORDER_DELIVERED:' || NEW.id::TEXT
        );

    END IF;

    RETURN NEW;

END;

$$;


DROP TRIGGER IF EXISTS
    trg_tomato_order_delivered
    ON orders;


CREATE TRIGGER trg_tomato_order_delivered

AFTER UPDATE OF status

ON orders

FOR EACH ROW

EXECUTE FUNCTION tomato_notify_order_delivered();


-- ==========================================
-- INDIVIDUAL DAILY QUIZ RESULTS
-- ==========================================

CREATE OR REPLACE FUNCTION tomato_notify_quiz_result()

RETURNS TRIGGER
LANGUAGE PLPGSQL

AS $$

DECLARE

    v_difficulty TEXT;

    v_reward NUMERIC;

    v_message TEXT;

BEGIN

    IF NEW.status <> 'SUBMITTED' THEN

        RETURN NEW;

    END IF;


    IF TG_OP = 'UPDATE' THEN

        IF OLD.status = 'SUBMITTED' THEN

            RETURN NEW;

        END IF;

    END IF;


    SELECT INITCAP(LOWER(difficulty))

    INTO v_difficulty

    FROM quiz_sets

    WHERE id = NEW.quiz_id;


    v_difficulty := COALESCE(
        v_difficulty,
        'Daily'
    );


    v_reward := COALESCE(
        NEW.reward_amount,
        0
    );


    IF v_reward > 0 THEN

        v_message :=

            'You earned '

            || TRIM_SCALE(v_reward)::TEXT

            || ' Tomato Coins in the '

            || v_difficulty

            || ' challenge. Congratulations!';

    ELSE

        v_message :=

            'Sorry, you earned no coins in the '

            || v_difficulty

            || ' challenge. Better luck next time!';

    END IF;


    PERFORM tomato_create_notification(

        NEW.customer_id,

        'QUIZ_REWARD',

        v_difficulty || ' challenge completed',

        v_message,

        NULL,

        'QUIZ_REWARD:' || NEW.id::TEXT
    );


    RETURN NEW;

END;

$$;


DROP TRIGGER IF EXISTS
    trg_tomato_quiz_result
    ON quiz_attempts;


CREATE TRIGGER trg_tomato_quiz_result

AFTER INSERT OR UPDATE OF status

ON quiz_attempts

FOR EACH ROW

EXECUTE FUNCTION tomato_notify_quiz_result();


-- ==========================================
-- OPTIMIZED NOTIFICATION INDEX
-- ==========================================

CREATE INDEX IF NOT EXISTS
    idx_notifications_premium_history

ON notifications (

    recipient_id,

    created_at DESC,

    id DESC

)

WHERE notification_type IN (

    'ACCOUNT_SIGNED_IN',

    'PAYMENT_SUCCEEDED',

    'ORDER_ARRIVED',

    'ORDER_DELIVERED',

    'DAILY_CHECK_IN_REWARD',

    'WEEKLY_REWARD_CREDITED',

    'QUIZ_REWARD'

);