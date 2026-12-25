CREATE TABLE order_pickup_stops (

    order_id UUID NOT NULL
        REFERENCES orders(id),

    stop_no INTEGER NOT NULL
        CHECK (stop_no BETWEEN 1 AND 50),

    restaurant_id UUID NOT NULL
        REFERENCES restaurant_profiles(user_id),

    restaurant_name VARCHAR(255) NOT NULL,

    pickup_lat DOUBLE PRECISION NOT NULL
        CHECK (pickup_lat BETWEEN -90 AND 90),

    pickup_lng DOUBLE PRECISION NOT NULL
        CHECK (pickup_lng BETWEEN -180 AND 180),

    preparation_seconds INTEGER NOT NULL
        CHECK (preparation_seconds BETWEEN 5 AND 8100),

    auto_managed BOOLEAN NOT NULL DEFAULT FALSE,

    accepted_at TIMESTAMPTZ,

    ready_at TIMESTAMPTZ,

    collected_at TIMESTAMPTZ,

    collected_by UUID
        REFERENCES rider_profiles(user_id),

    created_at TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),

    PRIMARY KEY (
        order_id,
        stop_no
    ),

    CONSTRAINT uk_pickup_order_restaurant
        UNIQUE (
            order_id,
            restaurant_id
        ),

    CONSTRAINT chk_pickup_ready
        CHECK (
            ready_at IS NULL
            OR (
                accepted_at IS NOT NULL
                AND ready_at >= accepted_at
            )
        ),

    CONSTRAINT chk_pickup_collected
        CHECK (
            (
                collected_at IS NULL
                AND collected_by IS NULL
            )
            OR (
                collected_at IS NOT NULL
                AND collected_by IS NOT NULL
                AND ready_at IS NOT NULL
                AND collected_at >= ready_at
            )
        )
);


CREATE TABLE order_pickup_items (

    order_id UUID NOT NULL,

    stop_no INTEGER NOT NULL,

    menu_item_id UUID NOT NULL,

    PRIMARY KEY (
        order_id,
        menu_item_id
    ),

    CONSTRAINT fk_pickup_item_stop
        FOREIGN KEY (
            order_id,
            stop_no
        )
        REFERENCES order_pickup_stops (
            order_id,
            stop_no
        ),

    CONSTRAINT fk_pickup_order_item
        FOREIGN KEY (
            order_id,
            menu_item_id
        )
        REFERENCES order_items (
            order_id,
            menu_item_id
        )
);


CREATE INDEX idx_pickup_restaurant_pending
    ON order_pickup_stops (
        restaurant_id,
        order_id
    )
    WHERE collected_at IS NULL;


CREATE INDEX idx_pickup_auto_kitchen
    ON order_pickup_stops (
        accepted_at,
        order_id
    )
    WHERE auto_managed = TRUE
      AND ready_at IS NULL;


CREATE INDEX idx_pickup_next_stop
    ON order_pickup_stops (
        order_id,
        stop_no
    )
    WHERE collected_at IS NULL;


CREATE INDEX idx_pickup_items_stop
    ON order_pickup_items (
        order_id,
        stop_no
    );