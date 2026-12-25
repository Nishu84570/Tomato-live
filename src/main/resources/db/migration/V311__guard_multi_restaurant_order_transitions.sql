-- ==========================================
-- MULTI-RESTAURANT ORDER STATE PROTECTION
-- ==========================================

CREATE OR REPLACE FUNCTION
    validate_multi_restaurant_order_transition()

RETURNS TRIGGER

LANGUAGE plpgsql

AS $$

BEGIN

    -- Ignore updates that do not change status.

    IF NEW.status IS NOT DISTINCT FROM OLD.status THEN

        RETURN NEW;

    END IF;


    -- Existing single-restaurant and evaluation
    -- orders must continue using their original flow.

    IF NOT EXISTS (

        SELECT 1

        FROM order_pickup_stops

        WHERE order_id = NEW.id

    ) THEN

        RETURN NEW;

    END IF;


    -- ======================================
    -- VALIDATE LEGAL STATE TRANSITIONS
    -- ======================================

    IF NOT (

        (
            OLD.status = 'PLACED'

            AND NEW.status IN (
                'ACCEPTED',
                'CANCELLED'
            )
        )

        OR

        (
            OLD.status = 'ACCEPTED'

            AND NEW.status IN (
                'READY',
                'CANCELLED'
            )
        )

        OR

        (
            OLD.status = 'READY'

            AND NEW.status = 'PICKED_UP'
        )

        OR

        (
            OLD.status = 'PICKED_UP'

            AND NEW.status = 'DELIVERED'
        )

    ) THEN

        RAISE EXCEPTION
            'Illegal multi-restaurant order transition'

        USING ERRCODE = '23514';

    END IF;


    -- ======================================
    -- PAYMENT VALIDATION
    -- ======================================

    IF NEW.status IN (

        'ACCEPTED',

        'READY',

        'PICKED_UP',

        'DELIVERED'

    )

    AND NEW.payment_status <> 'SUCCEEDED'

    THEN

        RAISE EXCEPTION
            'Payment must succeed before progressing the order'

        USING ERRCODE = '23514';

    END IF;


    -- ======================================
    -- ALL RESTAURANTS MUST ACCEPT
    -- ======================================

    IF NEW.status = 'ACCEPTED' THEN

        IF EXISTS (

            SELECT 1

            FROM order_pickup_stops

            WHERE order_id = NEW.id

              AND accepted_at IS NULL

        ) THEN

            RAISE EXCEPTION
                'All restaurants must accept the order first'

            USING ERRCODE = '23514';

        END IF;

    END IF;


    -- ======================================
    -- ALL RESTAURANTS MUST BE READY
    -- ======================================

    IF NEW.status = 'READY' THEN

        IF EXISTS (

            SELECT 1

            FROM order_pickup_stops

            WHERE order_id = NEW.id

              AND ready_at IS NULL

        ) THEN

            RAISE EXCEPTION
                'All restaurant pickups must be ready before dispatch'

            USING ERRCODE = '23514';

        END IF;

    END IF;


    -- ======================================
    -- ALL PICKUPS MUST BE COMPLETED
    -- ======================================

    IF NEW.status IN (

        'PICKED_UP',

        'DELIVERED'

    ) THEN

        IF NEW.rider_id IS NULL THEN

            RAISE EXCEPTION
                'An assigned rider is required'

            USING ERRCODE = '23514';

        END IF;


        IF EXISTS (

            SELECT 1

            FROM order_pickup_stops

            WHERE order_id = NEW.id

              AND (

                    collected_at IS NULL

                    OR collected_by IS DISTINCT FROM NEW.rider_id

              )

        ) THEN

            RAISE EXCEPTION
                'All restaurant pickups must be collected by the assigned rider'

            USING ERRCODE = '23514';

        END IF;

    END IF;


    RETURN NEW;

END;

$$;


CREATE TRIGGER trg_multi_restaurant_order_transition

BEFORE UPDATE OF status

ON orders

FOR EACH ROW

EXECUTE FUNCTION

    validate_multi_restaurant_order_transition();