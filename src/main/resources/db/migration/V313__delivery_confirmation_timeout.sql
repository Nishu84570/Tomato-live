-- Delivery confirmation timeout and cancellation audit.

ALTER TABLE orders
    ADD COLUMN cancellation_reason VARCHAR(50);

ALTER TABLE delivery_confirmations
    ADD COLUMN expires_at TIMESTAMPTZ,
    ADD COLUMN expired_at TIMESTAMPTZ;

-- Existing waiting orders receive a fresh grace period
-- when this feature is introduced.
UPDATE delivery_confirmations
SET expires_at = CASE
    WHEN verified_at IS NULL THEN
        GREATEST(
            arrived_at + INTERVAL '10 minutes',
            clock_timestamp() + INTERVAL '10 minutes'
        )
    ELSE arrived_at + INTERVAL '10 minutes'
END;

ALTER TABLE delivery_confirmations
    ALTER COLUMN expires_at SET NOT NULL,
    ALTER COLUMN expires_at SET DEFAULT
        (clock_timestamp() + INTERVAL '10 minutes');

ALTER TABLE delivery_confirmations
    ADD CONSTRAINT chk_delivery_timeout_consistency
    CHECK (
        expired_at IS NULL
        OR (
            verified_at IS NULL
            AND expired_at >= expires_at
        )
    );

ALTER TABLE orders
    ADD CONSTRAINT chk_customer_unavailable_cancellation
    CHECK (
        cancellation_reason IS NULL
        OR (
            cancellation_reason = 'CUSTOMER_UNAVAILABLE'
            AND status = 'CANCELLED'
            AND payment_status = 'SUCCEEDED'
            AND auto_managed = TRUE
            AND rider_id IS NOT NULL
        )
    );

CREATE INDEX idx_delivery_confirmation_expiry
    ON delivery_confirmations(expires_at)
    WHERE verified_at IS NULL
      AND expired_at IS NULL;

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

            AND (
                NEW.status = 'DELIVERED'

                OR (
                    NEW.status = 'CANCELLED'
                    AND NEW.auto_managed = TRUE
                    AND NEW.cancellation_reason = 'CUSTOMER_UNAVAILABLE'
                    AND NEW.payment_status = 'SUCCEEDED'
                    AND NEW.rider_id IS NOT NULL
                    AND NEW.rider_id = OLD.rider_id

                    AND EXISTS (
                        SELECT 1
                        FROM delivery_confirmations dc
                        WHERE dc.order_id = NEW.id
                          AND dc.rider_id = NEW.rider_id
                          AND dc.verified_at IS NULL
                          AND dc.expired_at IS NOT NULL
                          AND dc.expired_at >= dc.expires_at
                    )
                )
            )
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


