CREATE TABLE simulation_pickup_waits (

    rider_id UUID PRIMARY KEY
        REFERENCES simulated_riders(rider_id)
        ON DELETE CASCADE,

    order_id UUID NOT NULL
        REFERENCES orders(id)
        ON DELETE CASCADE,

    stop_no INTEGER NOT NULL DEFAULT 0,

    arrived_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT simulation_pickup_waits_stop_no_check
        CHECK (stop_no >= 0)
);

CREATE INDEX idx_simulation_pickup_waits_order
    ON simulation_pickup_waits(order_id);