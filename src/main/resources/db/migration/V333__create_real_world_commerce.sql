CREATE TABLE real_restaurants (

    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    name VARCHAR(150) NOT NULL,
    description VARCHAR(500) NOT NULL DEFAULT '',
    city VARCHAR(100) NOT NULL,

    environment VARCHAR(10) NOT NULL DEFAULT 'TEST'
        CHECK (environment = 'TEST'),

    active BOOLEAN NOT NULL DEFAULT FALSE,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_real_restaurants_active
    ON real_restaurants(name, id)
    WHERE active = TRUE;

CREATE TABLE real_menu_items (

    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    restaurant_id UUID NOT NULL REFERENCES real_restaurants(id),

    name VARCHAR(150) NOT NULL,
    description VARCHAR(500) NOT NULL DEFAULT '',

    price_paise BIGINT NOT NULL
        CHECK (price_paise BETWEEN 100 AND 1000000),

    available BOOLEAN NOT NULL DEFAULT TRUE,

    UNIQUE (id, restaurant_id)
);

CREATE INDEX idx_real_menu_available
    ON real_menu_items(restaurant_id, name, id)
    WHERE available = TRUE;

CREATE TABLE real_orders (

    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    customer_id UUID NOT NULL REFERENCES users(id),
    restaurant_id UUID NOT NULL REFERENCES real_restaurants(id),

    environment VARCHAR(10) NOT NULL DEFAULT 'TEST'
        CHECK (environment = 'TEST'),

    status VARCHAR(32) NOT NULL DEFAULT 'PAYMENT_PENDING'
        CHECK (status IN (
            'PAYMENT_PENDING',
            'TEST_PAYMENT_VERIFIED',
            'CANCELLED'
        )),

    total_paise BIGINT NOT NULL
        CHECK (total_paise BETWEEN 100 AND 1000000),

    idempotency_key VARCHAR(128) NOT NULL,
    request_hash VARCHAR(64) NOT NULL
        CHECK (char_length(request_hash) = 64),

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    payment_verified_at TIMESTAMPTZ,

    UNIQUE (customer_id, idempotency_key),
    UNIQUE (id, restaurant_id),
    UNIQUE (id, customer_id, total_paise),

    CHECK (
        status <> 'TEST_PAYMENT_VERIFIED'
        OR payment_verified_at IS NOT NULL
    )
);

CREATE INDEX idx_real_orders_customer_history
    ON real_orders(customer_id, created_at DESC);

CREATE TABLE real_order_items (

    order_id UUID NOT NULL,
    restaurant_id UUID NOT NULL,
    menu_item_id UUID NOT NULL,

    item_name VARCHAR(150) NOT NULL,

    unit_price_paise BIGINT NOT NULL
        CHECK (unit_price_paise BETWEEN 100 AND 1000000),

    quantity INTEGER NOT NULL
        CHECK (quantity BETWEEN 1 AND 20),

    PRIMARY KEY (order_id, menu_item_id),

    FOREIGN KEY (order_id, restaurant_id)
        REFERENCES real_orders(id, restaurant_id),

    FOREIGN KEY (menu_item_id, restaurant_id)
        REFERENCES real_menu_items(id, restaurant_id)
);

CREATE FUNCTION tomato_guard_real_order_owner()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN

    IF NOT EXISTS (
        SELECT 1
        FROM users u
        WHERE u.id = NEW.customer_id
          AND u.enabled = TRUE
          AND u.role = 'CUSTOMER'
          AND u.email_verified_at IS NOT NULL
          AND (
              u.account_world = 'REAL'
              OR u.real_world_enrolled_at IS NOT NULL
          )
    ) THEN

        RAISE EXCEPTION 'Verified Real World account required'
            USING ERRCODE = '23514';

    END IF;

    RETURN NEW;

END;
$$;

CREATE TRIGGER trg_guard_real_order_owner
BEFORE INSERT ON real_orders
FOR EACH ROW
EXECUTE FUNCTION tomato_guard_real_order_owner();

-- Razorpay has not been activated yet.
-- Stop rather than deleting unexpected existing payment records.

DO $$
BEGIN

    IF EXISTS (SELECT 1 FROM razorpay_test_payments) THEN

        RAISE EXCEPTION
            'Existing test payments require reconciliation before migration';

    END IF;

END;
$$;

ALTER TABLE razorpay_test_payments
    DROP CONSTRAINT razorpay_test_payments_order_id_fkey;

ALTER TABLE razorpay_test_payments
    ADD CONSTRAINT fk_razorpay_real_order_owner_amount
    FOREIGN KEY (order_id, customer_id, amount_paise)
    REFERENCES real_orders(id, customer_id, total_paise);
