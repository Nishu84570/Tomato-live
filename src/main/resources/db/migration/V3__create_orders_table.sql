CREATE TABLE orders (

    id UUID PRIMARY KEY,

    customer_id UUID NOT NULL,

    restaurant_id UUID NOT NULL,

    rider_id UUID,

    status VARCHAR(20) NOT NULL DEFAULT 'PLACED',

    payment_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

    total NUMERIC(12, 2) NOT NULL,

    description VARCHAR(800) NOT NULL,

    idempotency_key VARCHAR(180) NOT NULL,

    request_hash VARCHAR(64) NOT NULL,

    pickup_lat DOUBLE PRECISION NOT NULL,

    pickup_lng DOUBLE PRECISION NOT NULL,

    delivery_lat DOUBLE PRECISION NOT NULL,

    delivery_lng DOUBLE PRECISION NOT NULL,

    auto_managed BOOLEAN NOT NULL DEFAULT FALSE,

    created_at TIMESTAMP WITH TIME ZONE NOT NULL,

    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,

    paid_at TIMESTAMP WITH TIME ZONE,

    accepted_at TIMESTAMP WITH TIME ZONE,

    preparation_due_at TIMESTAMP WITH TIME ZONE,

    ready_at TIMESTAMP WITH TIME ZONE,

    assigned_at TIMESTAMP WITH TIME ZONE,

    picked_up_at TIMESTAMP WITH TIME ZONE,

    delivered_at TIMESTAMP WITH TIME ZONE,

    cancelled_at TIMESTAMP WITH TIME ZONE,

    hidden_at TIMESTAMP WITH TIME ZONE,

    version BIGINT NOT NULL DEFAULT 0,


    CONSTRAINT fk_order_customer
        FOREIGN KEY (customer_id)
        REFERENCES users(id),

    CONSTRAINT fk_order_restaurant
        FOREIGN KEY (restaurant_id)
        REFERENCES restaurant_profiles(user_id),

    CONSTRAINT fk_order_rider
        FOREIGN KEY (rider_id)
        REFERENCES rider_profiles(user_id),


    CONSTRAINT uq_customer_idempotency
        UNIQUE (customer_id, idempotency_key),

    CONSTRAINT chk_order_total
        CHECK (total > 0),

    CONSTRAINT chk_order_status
        CHECK (
            status IN (
                'PLACED',
                'ACCEPTED',
                'READY',
                'PICKED_UP',
                'DELIVERED',
                'CANCELLED'
            )
        ),

    CONSTRAINT chk_payment_status
        CHECK (
            payment_status IN (
                'PENDING',
                'SUCCEEDED',
                'REFUNDED'
            )
        ),

    CONSTRAINT chk_pickup_coordinates
        CHECK (
            pickup_lat BETWEEN -90 AND 90
            AND pickup_lng BETWEEN -180 AND 180
        ),

    CONSTRAINT chk_delivery_coordinates
        CHECK (
            delivery_lat BETWEEN -90 AND 90
            AND delivery_lng BETWEEN -180 AND 180
        ),

    CONSTRAINT chk_active_order_payment
        CHECK (
            status NOT IN (
                'ACCEPTED',
                'READY',
                'PICKED_UP',
                'DELIVERED'
            )
            OR payment_status = 'SUCCEEDED'
        ),

    CONSTRAINT chk_delivery_rider
        CHECK (
            status NOT IN ('PICKED_UP', 'DELIVERED')
            OR rider_id IS NOT NULL
        )
);


CREATE INDEX idx_orders_customer_history
    ON orders(customer_id, hidden_at, created_at DESC);

CREATE INDEX idx_orders_restaurant_status
    ON orders(restaurant_id, status);

CREATE INDEX idx_orders_rider_status
    ON orders(rider_id, status);

CREATE INDEX idx_orders_ready
    ON orders(status, ready_at);