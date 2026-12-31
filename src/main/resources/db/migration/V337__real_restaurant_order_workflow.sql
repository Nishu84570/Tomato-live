ALTER TABLE real_orders
    DROP CONSTRAINT ck_real_order_placement;

ALTER TABLE real_orders
    ADD CONSTRAINT ck_real_order_placement CHECK (
        (
            fulfillment_status = 'LEGACY'
            AND delivery_address IS NULL
            AND delivery_city IS NULL
            AND delivery_pincode IS NULL
            AND placed_at IS NULL
        )
        OR (
            delivery_address IS NOT NULL
            AND char_length(btrim(delivery_address)) BETWEEN 5 AND 300
            AND delivery_city IS NOT NULL
            AND char_length(btrim(delivery_city)) BETWEEN 2 AND 100
            AND delivery_pincode IS NOT NULL
            AND delivery_pincode ~ '^[1-9][0-9]{5}$'
            AND (
                (
                    fulfillment_status = 'AWAITING_PAYMENT'
                    AND status = 'PAYMENT_PENDING'
                    AND placed_at IS NULL
                )
                OR (
                    fulfillment_status IN (
                        'PLACED',
                        'ACCEPTED',
                        'PREPARING',
                        'READY_FOR_PICKUP',
                        'REJECTION_REQUESTED'
                    )
                    AND status = 'TEST_PAYMENT_VERIFIED'
                    AND payment_verified_at IS NOT NULL
                    AND placed_at IS NOT NULL
                )
            )
        )
    );

CREATE OR REPLACE FUNCTION tomato_guard_real_order_placement()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN

    IF TG_OP = 'INSERT' THEN
        IF NEW.fulfillment_status NOT IN (
            'LEGACY', 'AWAITING_PAYMENT'
        ) THEN
            RAISE EXCEPTION 'Order must start before placement'
                USING ERRCODE = '23514';
        END IF;

        RETURN NEW;
    END IF;

    IF ROW(
        NEW.delivery_address,
        NEW.delivery_city,
        NEW.delivery_pincode
    ) IS DISTINCT FROM ROW(
        OLD.delivery_address,
        OLD.delivery_city,
        OLD.delivery_pincode
    ) THEN
        RAISE EXCEPTION 'Delivery details are immutable'
            USING ERRCODE = '23514';
    END IF;

    IF NEW.placed_at IS DISTINCT FROM OLD.placed_at
       AND NOT (
           OLD.fulfillment_status = 'AWAITING_PAYMENT'
           AND NEW.fulfillment_status = 'PLACED'
       ) THEN
        RAISE EXCEPTION 'Placement timestamp is immutable'
            USING ERRCODE = '23514';
    END IF;

    IF NEW.fulfillment_status IS DISTINCT FROM
       OLD.fulfillment_status THEN

        IF NOT (
            (
                OLD.fulfillment_status = 'AWAITING_PAYMENT'
                AND NEW.fulfillment_status = 'PLACED'
            )
            OR (
                OLD.fulfillment_status = 'PLACED'
                AND NEW.fulfillment_status IN (
                    'ACCEPTED', 'REJECTION_REQUESTED'
                )
            )
            OR (
                OLD.fulfillment_status = 'ACCEPTED'
                AND NEW.fulfillment_status = 'PREPARING'
            )
            OR (
                OLD.fulfillment_status = 'PREPARING'
                AND NEW.fulfillment_status = 'READY_FOR_PICKUP'
            )
        ) THEN
            RAISE EXCEPTION 'Invalid fulfillment transition'
                USING ERRCODE = '23514';
        END IF;

        IF NOT EXISTS (
            SELECT 1
            FROM razorpay_test_payments p
            WHERE p.order_id = NEW.id
              AND p.customer_id = NEW.customer_id
              AND p.amount_paise = NEW.total_paise
              AND p.status = 'VERIFIED'
              AND p.provider_payment_id IS NOT NULL
              AND p.verified_at IS NOT NULL
        ) THEN
            RAISE EXCEPTION 'Verified payment required'
                USING ERRCODE = '23514';
        END IF;
    END IF;

    RETURN NEW;
END;
$$;

CREATE TABLE real_order_fulfillment_events (

    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    order_id UUID NOT NULL,
    restaurant_id UUID NOT NULL,

    actor_id UUID NOT NULL REFERENCES users(id),

    from_status VARCHAR(32) NOT NULL,
    to_status VARCHAR(32) NOT NULL,

    reason VARCHAR(300) NOT NULL DEFAULT '',

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (order_id, restaurant_id)
        REFERENCES real_orders(id, restaurant_id),

    UNIQUE (order_id, to_status),

    CHECK (
        (from_status = 'PLACED'
            AND to_status IN ('ACCEPTED', 'REJECTION_REQUESTED'))
        OR
        (from_status = 'ACCEPTED'
            AND to_status = 'PREPARING')
        OR
        (from_status = 'PREPARING'
            AND to_status = 'READY_FOR_PICKUP')
    ),

    CHECK (
        to_status <> 'REJECTION_REQUESTED'
        OR char_length(btrim(reason)) >= 3
    )
);

CREATE INDEX idx_real_restaurant_paid_orders
    ON real_orders(restaurant_id, placed_at DESC, id)
    WHERE status = 'TEST_PAYMENT_VERIFIED'
      AND placed_at IS NOT NULL;
