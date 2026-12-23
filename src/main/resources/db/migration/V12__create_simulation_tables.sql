CREATE TABLE simulated_riders (

    rider_id UUID PRIMARY KEY
        REFERENCES users(id),

    enabled BOOLEAN NOT NULL DEFAULT FALSE,

    current_lat DOUBLE PRECISION NOT NULL
        CHECK (current_lat BETWEEN -90 AND 90),

    current_lng DOUBLE PRECISION NOT NULL
        CHECK (current_lng BETWEEN -180 AND 180),

    speed_kmh DOUBLE PRECISION NOT NULL DEFAULT 25.0
        CHECK (speed_kmh > 0 AND speed_kmh <= 100),

    simulation_state VARCHAR(30) NOT NULL DEFAULT 'IDLE'
        CHECK (

            simulation_state IN (

                'IDLE',

                'MOVING_TO_PICKUP',

                'MOVING_TO_CUSTOMER'
            )
        ),

    active_order_id UUID
        REFERENCES orders(id),

    last_tick_at TIMESTAMPTZ,

    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_simulated_rider_state

        CHECK (

            (
                simulation_state = 'IDLE'
                AND active_order_id IS NULL
            )

            OR

            (
                simulation_state <> 'IDLE'
                AND active_order_id IS NOT NULL
            )
        )

);


CREATE INDEX idx_simulated_riders_enabled

    ON simulated_riders(rider_id)

    WHERE enabled = TRUE;


CREATE UNIQUE INDEX uk_simulated_active_order

    ON simulated_riders(active_order_id)

    WHERE active_order_id IS NOT NULL;