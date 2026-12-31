ALTER TABLE real_orders
    ADD COLUMN fulfillment_status VARCHAR(32)
        NOT NULL DEFAULT 'LEGACY',
    ADD COLUMN delivery_address VARCHAR(300),
    ADD COLUMN delivery_city VARCHAR(100),
    ADD COLUMN delivery_pincode VARCHAR(6),
    ADD COLUMN placed_at TIMESTAMPTZ;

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
                    fulfillment_status = 'PLACED'
                    AND status = 'TEST_PAYMENT_VERIFIED'
                    AND payment_verified_at IS NOT NULL
                    AND placed_at IS NOT NULL
                )
            )
        )
    );

CREATE INDEX idx_real_orders_restaurant_placed
    ON real_orders(restaurant_id, placed_at, id)
    WHERE fulfillment_status = 'PLACED';

CREATE FUNCTION tomato_guard_real_order_placement()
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
        RAISE EXCEPTION 'Order delivery details are immutable'
            USING ERRCODE = '23514';
    END IF;

    IF NEW.fulfillment_status IS DISTINCT FROM
       OLD.fulfillment_status THEN

        IF OLD.fulfillment_status <> 'AWAITING_PAYMENT'
           OR NEW.fulfillment_status <> 'PLACED'
           OR NOT EXISTS (
                SELECT 1
                FROM razorpay_test_payments p
                WHERE p.order_id = NEW.id
                  AND p.customer_id = NEW.customer_id
                  AND p.amount_paise = NEW.total_paise
                  AND p.status = 'VERIFIED'
                  AND p.provider_payment_id IS NOT NULL
                  AND p.verified_at IS NOT NULL
           ) THEN
            RAISE EXCEPTION
                'Order placement requires verified test payment'
                USING ERRCODE = '23514';
        END IF;

    ELSIF NEW.placed_at IS DISTINCT FROM OLD.placed_at THEN
        RAISE EXCEPTION 'Placement timestamp cannot be changed'
            USING ERRCODE = '23514';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_guard_real_order_placement
BEFORE INSERT OR UPDATE ON real_orders
FOR EACH ROW
EXECUTE FUNCTION tomato_guard_real_order_placement();
