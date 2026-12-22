-- Persistent Dispatch Queue

CREATE TABLE dispatch_jobs (

    order_id UUID PRIMARY KEY,

    created_at TIMESTAMP WITH TIME ZONE NOT NULL,

    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL,

    attempt_count INTEGER NOT NULL DEFAULT 0,

    completed_at TIMESTAMP WITH TIME ZONE,

    last_error VARCHAR(250),

    CONSTRAINT fk_dispatch_job_order
        FOREIGN KEY (order_id)
        REFERENCES orders(id),

    CONSTRAINT chk_dispatch_attempt_count
        CHECK (attempt_count >= 0)
);

CREATE INDEX idx_dispatch_pending_jobs
    ON dispatch_jobs(next_attempt_at)
    WHERE completed_at IS NULL;


-- Rider Assignment Offers

CREATE TABLE rider_offers (

    id UUID PRIMARY KEY,

    order_id UUID NOT NULL,

    rider_id UUID NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

    created_at TIMESTAMP WITH TIME ZONE NOT NULL,

    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,

    responded_at TIMESTAMP WITH TIME ZONE,

    CONSTRAINT fk_offer_order
        FOREIGN KEY (order_id)
        REFERENCES orders(id),

    CONSTRAINT fk_offer_rider
        FOREIGN KEY (rider_id)
        REFERENCES rider_profiles(user_id),

    CONSTRAINT chk_offer_status
        CHECK (
            status IN (
                'PENDING',
                'ACCEPTED',
                'REJECTED',
                'EXPIRED'
            )
        ),

    CONSTRAINT chk_offer_expiration
        CHECK (expires_at > created_at),

    CONSTRAINT chk_offer_response
        CHECK (
            (
                status = 'PENDING'
                AND responded_at IS NULL
            )
            OR
            (
                status <> 'PENDING'
                AND responded_at IS NOT NULL
            )
        ),

    CONSTRAINT chk_accepted_offer_deadline
        CHECK (
            status <> 'ACCEPTED'
            OR responded_at < expires_at
        )
);


-- Maximum one pending or accepted offer per order.

CREATE UNIQUE INDEX uq_order_active_offer
    ON rider_offers(order_id)
    WHERE status IN ('PENDING', 'ACCEPTED');


-- Rider's pending offer lookup.

CREATE INDEX idx_rider_pending_offers
    ON rider_offers(rider_id, expires_at)
    WHERE status = 'PENDING';


-- Expired offer lookup.

CREATE INDEX idx_offer_expiration
    ON rider_offers(expires_at)
    WHERE status = 'PENDING';


-- Previous offer attempts for each order.

CREATE INDEX idx_offer_order_history
    ON rider_offers(order_id, rider_id, created_at DESC);


-- Recover existing ready and unassigned orders.

INSERT INTO dispatch_jobs (

    order_id,

    created_at,

    next_attempt_at,

    attempt_count

)
SELECT

    id,

    CURRENT_TIMESTAMP,

    CURRENT_TIMESTAMP,

    0

FROM orders

WHERE status = 'READY'

AND rider_id IS NULL

ON CONFLICT (order_id) DO NOTHING;