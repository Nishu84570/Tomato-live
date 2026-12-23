-- Efficient lookup of unassigned READY orders.

CREATE INDEX IF NOT EXISTS idx_dispatch_ready_orders

    ON orders (created_at, restaurant_id)

    WHERE status = 'READY'

      AND rider_id IS NULL;


-- Efficient lookup of rider's active deliveries.

CREATE INDEX IF NOT EXISTS idx_dispatch_rider_active_orders

    ON orders (rider_id, status)

    WHERE rider_id IS NOT NULL

      AND status IN ('READY', 'PICKED_UP');


-- Efficient restaurant workload calculation.

CREATE INDEX IF NOT EXISTS idx_dispatch_restaurant_workload

    ON orders (restaurant_id, status)

    WHERE status IN ('PLACED', 'ACCEPTED', 'READY');


-- Efficient cashback worker lookup.

CREATE INDEX IF NOT EXISTS idx_delivered_paid_orders

    ON orders (updated_at, id)

    WHERE status = 'DELIVERED'

      AND payment_status = 'SUCCEEDED';